package app.carecontinuo.agent;

import app.carecontinuo.care.Episodes;
import app.carecontinuo.common.Problems;
import app.carecontinuo.followup.Followups.Draft;
import app.carecontinuo.followup.Followups.Kind;
import app.carecontinuo.identity.Accounts;
import app.carecontinuo.identity.Accounts.Actor;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.Set;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
public class AgentCandidateFeedback {
    public record Origin(@Positive long jobId, @NotNull @PositiveOrZero @Max(11) Integer candidateIndex) { }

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

    public void recordSaved(Actor actor, Episodes.Episode episode, Origin origin, Draft draft, long revisionId) {
        var suggestion = candidate(actor, episode, origin);
        String decision = unchanged(suggestion, draft) ? "USED" : "EDITED";
        jdbc.sql("""
                insert into agent_candidate_feedback(job_id, candidate_index, actor_id, decision, revision_id)
                values (?, ?, ?, ?, ?) on conflict (job_id, candidate_index) do update
                set actor_id = excluded.actor_id, decision = excluded.decision, revision_id = excluded.revision_id,
                    recorded_at = excluded.recorded_at
                where agent_candidate_feedback.decision = 'DISMISSED'
                """).params(origin.jobId(), origin.candidateIndex(), actor.id(), decision, revisionId).update();
    }

    private JsonNode candidate(Actor actor, Episodes.Episode episode, Origin origin) {
        if (!actor.has("FOLLOWUP")) throw Problems.missing();
        episodes.authorized(actor, episode.id());
        var job = jdbc.sql("""
                select source_version, status, outcome::text as outcome from agent_job where id = ? and episode_id = ?
                """).params(origin.jobId(), episode.id()).query(CandidateJob.class).optional().orElseThrow(Problems::missing);
        if (job.sourceVersion() != episode.sourceVersion() || !job.status().equals("READY")) {
            throw Problems.conflict("该候选已失效或暂不可采用，请查看当前资料。");
        }
        var result = json.readTree(job.outcome()).path("candidates").path(origin.candidateIndex());
        if (result.isMissingNode()) throw Problems.missing();
        return result;
    }

    private static boolean unchanged(JsonNode candidate, Draft draft) {
        Set<Long> cited = new HashSet<>();
        candidate.path("references").forEach(ref -> cited.add(ref.path("segmentId").asLong()));
        if (!candidate.path("kind").asString().equals(draft.kind().name())
                || !candidate.path("title").asString().strip().equals(draft.title().strip())
                || !candidate.path("instructions").asString().strip().equals(draft.instructions().strip())
                || !cited.equals(new HashSet<>(draft.segmentIds()))) return false;
        if (candidate.path("dueDate").isNull()) return true;
        var date = LocalDate.parse(candidate.path("dueDate").asString());
        if (draft.kind() == Kind.REVISIT) {
            return date.equals(draft.revisitFrom()) && date.equals(draft.revisitTo());
        }
        return date.equals(draft.dueAt().atZoneSameInstant(ZoneId.of("Asia/Shanghai")).toLocalDate());
    }

    private record CandidateJob(int sourceVersion, String status, String outcome) { }
}
