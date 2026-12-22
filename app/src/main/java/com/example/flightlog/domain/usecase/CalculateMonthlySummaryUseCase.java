package com.example.flightlog.domain.usecase;

import com.example.flightlog.domain.model.Flight;
import com.example.flightlog.domain.model.FlightType;
import com.example.flightlog.domain.model.MonthlySummary;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/** Рассчитывает помесячные и накопительные итоги по списку полётов. */
public final class CalculateMonthlySummaryUseCase {
    public List<MonthlySummary> execute(int year, int lastMonth, List<Flight> flights) {
        if (lastMonth < 1 || lastMonth > 12) throw new IllegalArgumentException("Месяц должен быть от 1 до 12.");
        List<MonthlySummary> result = new ArrayList<>();
        int yearMinutes = 0;
        int yearFlights = 0;
        for (int month = 1; month <= lastMonth; month++) {
            int totalMinutes = 0, dayMinutes = 0, nightMinutes = 0;
            int totalFlights = 0, dayFlights = 0, nightFlights = 0;
            for (Flight flight : flights) {
                if (flight.getDate().getYear() != year || flight.getDate().getMonthValue() != month) continue;
                totalMinutes += flight.getDurationMinutes();
                totalFlights += flight.getFlightCount();
                if (flight.getType() == FlightType.DAY) {
                    dayMinutes += flight.getDurationMinutes();
                    dayFlights += flight.getFlightCount();
                } else {
                    nightMinutes += flight.getDurationMinutes();
                    nightFlights += flight.getFlightCount();
                }
            }
            yearMinutes += totalMinutes;
            yearFlights += totalFlights;
            result.add(new MonthlySummary(YearMonth.of(year, month), totalMinutes, dayMinutes,
                    nightMinutes, totalFlights, dayFlights, nightFlights, yearMinutes, yearFlights));
        }
        return result;
    }
}
