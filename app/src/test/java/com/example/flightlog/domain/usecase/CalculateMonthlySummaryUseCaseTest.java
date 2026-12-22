package com.example.flightlog.domain.usecase;

import com.example.flightlog.domain.model.Flight;
import com.example.flightlog.domain.model.FlightType;
import com.example.flightlog.domain.model.MonthlySummary;

import org.junit.Test;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;

/** Проверяет месячные итоги и накопительные значения с начала года. */
public class CalculateMonthlySummaryUseCaseTest {
    @Test
    public void calculatesMonthAndYearToDateTotals() {
        List<Flight> flights = Arrays.asList(
                new Flight(1, LocalDate.of(2026, 1, 4), FlightType.DAY, false, 2, 90),
                new Flight(2, LocalDate.of(2026, 2, 8), FlightType.NIGHT, true, 1, 40));

        List<MonthlySummary> result = new CalculateMonthlySummaryUseCase().execute(2026, 2, flights);

        assertEquals(2, result.size());
        assertEquals(90, result.get(0).totalMinutes);
        assertEquals(2, result.get(0).dayFlights);
        assertEquals(130, result.get(1).yearToDateMinutes);
        assertEquals(3, result.get(1).yearToDateFlights);
        assertEquals(40, result.get(1).nightMinutes);
    }
}
