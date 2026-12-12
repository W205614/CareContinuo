package app.carecontinuo.followup;

import app.carecontinuo.audit.AuditLog;
import app.carecontinuo.notification.Notifications;
import java.time.OffsetDateTime;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class HandoffOutcomes {
    private static final String WORK = "FOLLOWUP_HANDOFF";
    private final JdbcClient jdbc;
    private final Notifications notices;
    private final AuditLog audit;

    HandoffOutcomes(JdbcClient jdbc, Notifications notices, AuditLog audit) {
        this.jdbc = jdbc;
        this.notices = notices;
        this.audit = audit;
    }

    void requested(long id, long sender, long recipient, OffsetDateTime due) {
        notices.openWork(WORK, id, "FOLLOWUP", recipient, due);
        audit.record(sender, WORK, id, "REQUEST");
    }

    // Invalidate under the episode lock before a second transfer can restore the original assignee.
    void invalidatePending(long taskId, OffsetDateTime now) {
        jdbc.sql("select id, due_at from followup_handoff where task_id = ? and status = 'PENDING'")
                .param(taskId).query(Pending.class).optional()
                .ifPresent(row -> invalidate(row.id(), row.dueAt(), now));
    }

    void invalidate(long id, OffsetDateTime dueAt, OffsetDateTime now) {
        if (now.isBefore(dueAt)) resolve(id, "SUPERSEDED", null, now, null, "随访已变更");
        else resolve(id, "TIMED_OUT", null, now, null, "交接超时");
    }

    void resolve(long id, String status, Long actor, OffsetDateTime now, String reason, String resolution) {
        jdbc.sql("update followup_handoff set status = ?, resolved_at = ?, return_reason = ? where id = ?")
                .params(status, now, reason, id).update();
        notices.closeWork(WORK, id, actor, resolution);
        audit.record(actor, WORK, id, status);
    }

    private record Pending(long id, OffsetDateTime dueAt) { }
}
