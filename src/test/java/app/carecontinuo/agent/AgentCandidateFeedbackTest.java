package app.carecontinuo.agent;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import app.carecontinuo.agent.AgentCandidate.Reference;
import app.carecontinuo.agent.AgentCandidateFeedback.SavedCandidate;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class AgentCandidateFeedbackTest {
    private static final LocalDate DUE = LocalDate.of(2099, 12, 5);
    private static final AgentCandidate SUGGESTION = new AgentCandidate("REVISIT", "复诊", "按期复诊", DUE,
            List.of(new Reference(1, "2099-12-05"), new Reference(2, "按期复诊")));

    @Test
    void citationOrderAndOuterWhitespaceDoNotCountAsEdits() {
        assertTrue(new SavedCandidate("REVISIT", " 复诊 ", "按期复诊\n", List.of(2L, 1L), DUE, DUE).matches(SUGGESTION));
    }

    @Test
    void changingEvidenceOrExtendingTheDateWindowCountsAsAnEdit() {
        assertFalse(new SavedCandidate("REVISIT", "复诊", "按期复诊", List.of(2L), DUE, DUE).matches(SUGGESTION));
        assertFalse(new SavedCandidate("REVISIT", "复诊", "按期复诊", List.of(1L, 2L), DUE, DUE.plusDays(1)).matches(SUGGESTION));
    }

    @Test
    void addingARequiredDeadlineDoesNotChangeAnUndatedSuggestion() {
        var candidate = new AgentCandidate("PENDING_RESULT", "检查进度", "等待结果", null, List.of(new Reference(3, "待查")));
        assertTrue(new SavedCandidate("PENDING_RESULT", "检查进度", "等待结果", List.of(3L), DUE, DUE).matches(candidate));
    }
}
