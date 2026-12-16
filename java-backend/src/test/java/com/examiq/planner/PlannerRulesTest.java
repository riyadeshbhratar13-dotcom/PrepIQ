package com.examiq.planner;

import com.examiq.student.BadInput;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PlannerRulesTest {
    @Test
    void adjacentSessionsDoNotOverlapButSharedMinutesDo() {
        assertFalse(PlannerRules.overlaps("10:00", "11:00", "09:00", "10:00"));
        assertFalse(PlannerRules.overlaps("08:00", "09:00", "09:00", "10:00"));
        assertTrue(PlannerRules.overlaps("09:55", "11:00", "09:00", "10:00"));
        assertTrue(PlannerRules.overlaps("08:00", "12:00", "09:00", "10:00"));
        assertTrue(PlannerRules.overlaps("09:00", "10:00", "09:00", "10:00"));
    }

    @Test
    void endMustBeAfterStart() {
        PlannerRules.endAfterStart("11:55", "12:00");
        assertThrows(BadInput.class, () -> PlannerRules.endAfterStart("10:00", "10:00"));
        assertThrows(BadInput.class, () -> PlannerRules.endAfterStart("13:00", "01:00"));
    }

    @Test
    void timesAre24Hour() {
        assertEquals("00:00", PlannerRules.time("00:00", "t"));
        for (Object bad : new Object[]{"24:00", "9:00", "09:60", "09:00 AM", "", null, 900}) {
            assertThrows(BadInput.class, () -> PlannerRules.time(bad, "t"));
        }
    }

    @Test
    void datesHandleLeapYearsAndYearChange() {
        assertEquals(LocalDate.of(2028, 2, 29), PlannerRules.date("2028-02-29"));
        assertThrows(BadInput.class, () -> PlannerRules.date("2027-02-29"));
        assertThrows(BadInput.class, () -> PlannerRules.date("12/16/2026"));
        PlannerRules.range(LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 1), 2);
        assertThrows(BadInput.class, () -> PlannerRules.range(LocalDate.of(2027, 1, 1), LocalDate.of(2026, 12, 31), 2));
        assertEquals(2, PlannerRules.dayOf(LocalDate.of(2026, 12, 16)));   // a Wednesday
    }

    @Test
    void fieldsAreChecked() {
        assertEquals(6, PlannerRules.day(6));
        for (Object bad : new Object[]{7, -1, "1", 1.5, null}) {
            assertThrows(BadInput.class, () -> PlannerRules.day(bad));
        }
        assertEquals("mauve", PlannerRules.theme("mauve"));
        assertThrows(BadInput.class, () -> PlannerRules.theme("dark"));
        assertEquals("Learning", PlannerRules.sessionType(null));
        assertThrows(BadInput.class, () -> PlannerRules.sessionType("Nap"));
        assertThrows(BadInput.class, () -> PlannerRules.text("  ", "subject", 45, true));
        assertThrows(BadInput.class, () -> PlannerRules.text("x".repeat(46), "subject", 45, true));
        assertEquals(List.of("a", "", ""), PlannerRules.priorities(List.of(" a ")));
        assertThrows(BadInput.class, () -> PlannerRules.priorities(List.of("a", "b", "c", "d")));
        assertEquals(" line\n", PlannerRules.notes(" line\n"));
        assertThrows(BadInput.class, () -> PlannerRules.done("true"));
    }
}
