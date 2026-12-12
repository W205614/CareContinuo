package app.carecontinuo.scheduling;

public interface RevisitPlans {
    // A standalone appointment has no plan. Lock linked plans before acquiring any slot locks.
    RevisitWindow lockWindowForReschedule(long appointmentId);
    void completeAssistance(long appointmentId, long actorId);
}
