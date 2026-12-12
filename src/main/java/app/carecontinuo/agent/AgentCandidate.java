package app.carecontinuo.agent;

import java.time.LocalDate;
import java.util.List;

public record AgentCandidate(String kind, String title, String instructions, LocalDate dueDate, List<Reference> references) {
    public record Reference(long segmentId, String quote) { }
}
