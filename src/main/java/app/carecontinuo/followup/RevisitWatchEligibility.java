package app.carecontinuo.followup;

import app.carecontinuo.common.Problems;
import app.carecontinuo.notification.Notifications;
import app.carecontinuo.scheduling.AppointmentWindow;
import java.time.Clock;
import java.time.OffsetDateTime;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class RevisitWatchEligibility implements Notifications.SlotWatchDelivery {
    private final JdbcClient jdbc;
    private final Clock clock;

    RevisitWatchEligibility(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    boolean eligible(long taskId, Long appointmentId) {
        if (appointmentId == null) {
            return jdbc.sql("""
                    select not exists(select 1 from followup_appointment r join appointment a on a.id = r.appointment_id
                        where r.task_id = ? and a.status in ('BOOKED', 'CHECKED_IN', 'IN_CONSULT', 'COMPLETED', 'STOPPED'))
                    """).param(taskId).query(Boolean.class).single();
        }
        var visit = jdbc.sql("""
                select a.status, s.starts_at from followup_appointment r join appointment a on a.id = r.appointment_id
                join schedule_slot s on s.id = a.slot_id where r.task_id = ? and a.id = ?
                """).params(taskId, appointmentId).query(Visit.class).optional().orElseThrow(Problems::missing);
        return visit.status().equals("STOPPED") || visit.status().equals("BOOKED")
                && new AppointmentWindow(visit.startsAt()).acceptsBookingChangesAt(OffsetDateTime.now(clock));
    }

    @Override
    public boolean validateForDelivery(long eventId) {
        var watch = jdbc.sql("""
                select w.id, w.task_id, w.appointment_id from outbox_event e join revisit_watch w
                  on w.id = split_part(e.dedupe_key, ':', 2)::bigint and w.task_id = e.object_id
                where e.id = ?
                """).param(eventId).query(Watch.class).single();
        if (eligible(watch.taskId(), watch.appointmentId())) return true;
        jdbc.sql("update revisit_watch set status = 'CANCELLED', notified_at = null where id = ?")
                .param(watch.id()).update();
        return false;
    }

    private record Visit(String status, OffsetDateTime startsAt) { }
    private record Watch(long id, long taskId, Long appointmentId) { }
}
