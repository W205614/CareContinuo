package app.carecontinuo.scheduling;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class RevisitWindowTest {
    private static final LocalDate DAY = LocalDate.of(2027, 1, 1);
    private static final OffsetDateTime MIDNIGHT = OffsetDateTime.parse("2026-12-31T16:00:00Z");
    private final RevisitWindow window = new RevisitWindow(DAY, DAY, 3L);

    @Test
    void checksBothEndsOfTheBeijingCalendarDay() {
        assertFalse(window.matches(MIDNIGHT.minusNanos(1), 3));
        assertTrue(window.matches(MIDNIGHT, 3));
        assertTrue(window.matches(MIDNIGHT.plusDays(1).minusNanos(1), 3));
        assertFalse(window.matches(MIDNIGHT.plusDays(1), 3));
    }

    @Test
    void rejectsAnotherDepartmentEvenOnTheRightDay() {
        var error = assertThrows(ResponseStatusException.class, () -> window.requireMatch(MIDNIGHT, 4));
        assertEquals(409, error.getStatusCode().value());
    }

    @Test
    void publishedLegacyPlanKeepsItsOriginalUnrestrictedWindow() {
        var legacy = new RevisitWindow(null, null, null);
        assertFalse(legacy.configured());
        assertDoesNotThrow(() -> legacy.requireMatch(MIDNIGHT, 4));
    }
}
