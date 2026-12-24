package com.example.flightlog;

import com.example.flightlog.domain.model.Flight;
import java.time.LocalDate;
import java.util.List;

final class LogPeriod {
    static boolean allows(LocalDate date, int start, LocalDate today) {
        return date.getYear() >= start && !date.isAfter(today);
    }

    static int latestStart(List<Flight> flights, LocalDate today) {
        int latest = today.getYear();
        for (Flight flight : flights) latest = Math.min(latest, flight.getDate().getYear());
        return latest;
    }

    static final class Totals {
        int dayMinutes, nightMinutes, dayCount, nightCount;

        Totals(int dayMinutes, int nightMinutes, int dayCount, int nightCount) {
            this.dayMinutes = dayMinutes;
            this.nightMinutes = nightMinutes;
            this.dayCount = dayCount;
            this.nightCount = nightCount;
        }

        void accumulate(List<Flight> flights, boolean bp, int start, LocalDate today) {
            for (Flight flight : flights) {
                if (!allows(flight.getDate(), start, today) || (bp && !flight.isBp())) continue;
                if (flight.getType() == com.example.flightlog.domain.model.FlightType.DAY) {
                    dayMinutes += flight.getDurationMinutes();
                    dayCount += flight.getFlightCount();
                } else {
                    nightMinutes += flight.getDurationMinutes();
                    nightCount += flight.getFlightCount();
                }
            }
        }
    }
}
