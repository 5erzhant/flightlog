package com.example.flightlog;

import com.example.flightlog.domain.model.Flight;
import com.example.flightlog.domain.model.FlightType;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class FlightSheetTest {
    private final List<Flight> flights = Arrays.asList(
            new Flight(1, LocalDate.of(2025, 1, 3), FlightType.DAY, false, 5, 1500),
            new Flight(2, LocalDate.of(2025, 2, 4), FlightType.NIGHT, true, 2, 180),
            new Flight(3, LocalDate.of(2026, 1, 2), FlightType.DAY, true, 1, 45));

    private void minutes(Map<String, String> sheet, String cell, int expected) {
        assertEquals(cell, expected, Double.parseDouble(sheet.get(cell)) * 1440, 0.00001);
    }

    @Test public void monthlyYearlyAndLifetime() {
        Map<String, String> s = FlightSheet.build(flights, 2025, false, 60000, 0, 100, 0);
        minutes(s, "J4", 1025 * 60);
        minutes(s, "J5", 1028 * 60);
        minutes(s, "J15", 1028 * 60);
        minutes(s, "B5", 180);
        minutes(s, "H5", 1680);
        minutes(s, "B17", 1680);
        assertEquals("105", s.get("O4"));
        assertEquals("107", s.get("O5"));
        assertEquals("7", s.get("I5"));
        assertEquals("7", s.get("E17"));
    }

    @Test public void previousYearsAndBp() {
        Map<String, String> s = FlightSheet.build(flights, 2026, true, 30, 0, 1, 0);
        minutes(s, "J4", 255);
        minutes(s, "K4", 75);
        minutes(s, "M4", 180);
        minutes(s, "H4", 45);
        assertEquals("4", s.get("O4"));
        assertEquals("1", s.get("I4"));
        assertFalse(s.containsKey("B17"));
    }

    @Test public void dateLimitsIncludeJanuaryFirstAndToday() {
        LocalDate today = LocalDate.of(2026, 3, 5);
        assertFalse(LogPeriod.allows(LocalDate.of(2025, 12, 31), 2026, today));
        assertTrue(LogPeriod.allows(LocalDate.of(2026, 1, 1), 2026, today));
        assertTrue(LogPeriod.allows(today, 2026, today));
        assertFalse(LogPeriod.allows(today.plusDays(1), 2026, today));
        assertEquals(2025, LogPeriod.latestStart(flights, today));
        assertEquals(2026, LogPeriod.latestStart(java.util.Collections.emptyList(), today));
    }

    @Test public void currentTotalsExcludeFutureAndSeparateBp() {
        LocalDate today = LocalDate.of(2025, 2, 4);
        LogPeriod.Totals total = new LogPeriod.Totals(60000, 0, 100, 0);
        total.accumulate(flights, false, 2025, today);
        assertEquals(1028 * 60, total.dayMinutes + total.nightMinutes);
        assertEquals(107, total.dayCount + total.nightCount);
        LogPeriod.Totals bp = new LogPeriod.Totals(0, 0, 0, 0);
        bp.accumulate(flights, true, 2025, today);
        assertEquals(0, bp.dayMinutes);
        assertEquals(180, bp.nightMinutes);
        assertEquals(2, bp.nightCount);
    }

    @Test public void januaryResetsYearButRetainsPreviousTotals() {
        Map<String, String> s = FlightSheet.build(flights, 2026, false, 60000, 0, 100, 0);
        minutes(s, "J4", 1028 * 60 + 45);
        minutes(s, "H4", 45);
        assertEquals("108", s.get("O4"));
        assertEquals("1", s.get("I4"));
    }

    @Test public void rowsStopAtLastFlightOnEachSheet() {
        List<Flight> records = Arrays.asList(flights.get(1),
                new Flight(4, LocalDate.of(2025, 5, 1), FlightType.DAY, false, 1, 60));
        for (boolean bp : new boolean[]{false, true}) {
            Map<String, String> sheet = FlightSheet.build(records, 2025, bp, 60000, 0, 100, 0);
            int lastRow = bp ? 5 : 8;
            minutes(sheet, "J" + lastRow, bp ? 60180 : 60240);
            for (int row = lastRow + 1; row <= 15; row++) {
                for (char column = 'B'; column <= 'Q'; column++) {
                    assertFalse(sheet.containsKey("" + column + row));
                }
            }
            if (!bp) minutes(sheet, "B17", 240);
        }
        assertFalse(FlightSheet.build(records, 2026, true, 60000, 0, 100, 0).containsKey("J4"));
    }

    @Test public void backdatedFlightCarriesThroughDecemberAndIntoAugust() {
        List<Flight> records = Arrays.asList(
                new Flight(1, LocalDate.of(2026, 8, 1), FlightType.DAY, true, 2, 180),
                new Flight(2, LocalDate.of(2025, 7, 1), FlightType.NIGHT, true, 5, 1500));
        for (boolean bp : new boolean[]{false, true}) {
            Map<String, String> a = FlightSheet.build(records, 2025, bp, 48000, 12000, 80, 20);
            Map<String, String> b = FlightSheet.build(records, 2026, bp, 48000, 12000, 80, 20);
            minutes(a, "J3", 60000);
            for (int row = 10; row <= 15; row++) minutes(a, "J" + row, 61500);
            for (String col : new String[]{"J","K","M","O","P","Q"}) {
                assertNotNull(b.get(col + "3"));
                assertEquals(a.get(col + "15"), b.get(col + "3"));
            }
            assertEquals("105", b.get("O3"));
            for (int row = 4; row <= 10; row++) minutes(b, "J" + row, 61500);
            minutes(b, "J11", 61680);
            minutes(b, "H11", 180);
            assertFalse(b.containsKey("J12"));
            if (!bp) minutes(b, "B17", 180);
        }
    }

    @Test public void fullYearWithoutFlightsKeepsOpeningBalance() {
        Map<String, String> s = FlightSheet.build(flights, 2024, false, 60000, 0, 100, 0);
        minutes(s, "J15", 60000);
        minutes(s, "B17", 0);
        assertEquals("100", s.get("O15"));
    }

    @Test public void openingBalanceBeforeFirstFlightOfNewYear() {
        List<Flight> prior = flights.subList(0, 2);
        Map<String, String> sheet = FlightSheet.build(prior, 2026, false, 60000, 0, 100, 0);
        minutes(sheet, "J3", 1028 * 60);
        minutes(sheet, "K3", 1025 * 60);
        minutes(sheet, "M3", 180);
        assertEquals("107", sheet.get("O3"));
        assertEquals("105", sheet.get("P3"));
        assertEquals("2", sheet.get("Q3"));
        assertFalse(sheet.containsKey("J4"));
        minutes(sheet, "B17", 0);
    }
}
