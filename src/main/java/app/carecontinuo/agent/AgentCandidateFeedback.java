package app.carecontinuo.agent;

import app.carecontinuo.care.Episodes;
import app.carecontinuo.common.Problems;
import app.carecontinuo.identity.Accounts;
import app.carecontinuo.identity.Accounts.Actor;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Service
public class AgentCandidateFeedback {
    public record Origin(@Positive long jobId, @NotNull @PositiveOrZero @Max(11) Integer candidateIndex) { }

    public record Adoption(long jobId, int candidateIndex, String model, String decision, AgentCandidate candidate) { }

    public record SavedCandidate(String kind, String title, String instructions, List<Long> segmentIds,
                                 LocalDate from, LocalDate to) {
        boolean matches(AgentCandidate candidate) {
            var cited = new HashSet<Long>();
            candidate.references().forEach(ref -> cited.add(ref.segmentId()));
            return candidate.kind().equals(kind) && candidate.title().strip().equals(title.strip())
                    && candidate.instructions().strip().equals(instructions.strip())
                    && cited.equals(new HashSet<>(segmentIds))
                    && (candidate.dueDate() == null || candidate.dueDate().equals(from) && candidate.dueDate().equals(to));
        }
    }

    private final JdbcClient jdbc;
    private final Episodes episodes;
    private final Accounts accounts;
    private final JsonMapper json;

    AgentCandidateFeedback(JdbcClient jdbc, Episodes episodes, Accounts accounts, JsonMapper json) {
        this.jdbc = jdbc;
        this.episodes = episodes;
        this.accounts = accounts;
        this.json = json;
    }

    @Transactional
    void dismiss(Actor actor, long episodeId, Origin origin) {
        if (!actor.has("FOLLOWUP")) throw Problems.missing();
        var episode = episodes.lock(episodeId);
        var current = accounts.actorById(actor.id());
        candidate(current, episode, origin);
        jdbc.sql("""
                insert into agent_candidate_feedback(job_id, candidate_index, actor_id, decision)
                values (?, ?, ?, 'DISMISSED') on conflict (job_id, candidate_index) do nothing
                """).params(origin.jobId(), origin.candidateIndex(), actor.id()).update();
    }

    public void recordSaved(Actor actor, Episodes.Episode episode, Origin origin, SavedCandidate draft, long revisionId) {
        var suggestion = candidate(actor, episode, origin);
        String decision = draft.matches(suggestion) ? "USED" : "EDITED";
        int saved = jdbc.sql("""
                insert into agent_candidate_feedback(job_id, candidate_index, actor_id, decision, revision_id)
                values (?, ?, ?, ?, ?) on conflict (job_id, candidate_index) do update
                set actor_id = excluded.actor_id, decision = excluded.decision, revision_id = excluded.revision_id,
                    recorded_at = excluded.recorded_at
                where agent_candidate_feedback.decision = 'DISMISSED'
                """).params(origin.jobId(), origin.candidateIndex(), actor.id(), decision, revisionId).update();
        if (saved == 0) throw Problems.conflict("该候选已用于随访草稿，请刷新后查看。");
    }

    public Adoption forRevision(long episodeId, int sourceVersion, long revisionId) {
        return jdbc.sql("""
                select f.job_id, f.candidate_index, f.decision, j.outcome ->> 'model' as model,
                       (j.outcome -> 'candidates' -> f.candidate_index)::text as candidate
                from agent_candidate_feedback f join agent_job j on j.id = f.job_id
                join care_episode e on e.id = j.episode_id and e.source_version = j.source_version
                where j.episode_id = ? and j.source_version = ? and j.status = 'READY'
                  and f.revision_id = ? and f.decision in ('USED', 'EDITED')
                """).params(episodeId, sourceVersion, revisionId)
                .query((row, index) -> new Adoption(row.getLong("job_id"), row.getInt("candidate_index"),
                        row.getString("model"), row.getString("decision"),
                        json.readValue(row.getString("candidate"), AgentCandidate.class)))
                .optional().orElse(null);
    }

    private AgentCandidate candidate(Actor actor, Episodes.Episode episode, Origin origin) {
        if (!actor.has("FOLLOWUP")) throw Problems.missing();
        episodes.authorized(actor, episode.id());
        var job = jdbc.sql("""
                select source_version, status, (outcome -> 'candidates' -> cast(? as integer))::text as candidate
                from agent_job where id = ? and episode_id = ?
                """).params(origin.candidateIndex(), origin.jobId(), episode.id()).query(CandidateJob.class)
                .optional().orElseThrow(Problems::missing);
        if (job.sourceVersion() != episode.sourceVersion() || !job.status().equals("READY")) {
            throw Problems.conflict("该候选已失效或暂不可采用，请查看当前资料。");
        }
        if (job.candidate() == null) throw Problems.missing();
        return json.readValue(job.candidate(), AgentCandidate.class);
    }

    private record CandidateJob(int sourceVersion, String status, String candidate) { }
}
