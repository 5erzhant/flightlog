package com.example.flightlog.domain.model;

import java.time.YearMonth;

/** Итоги за месяц и с начала года; продолжительность указана в минутах. */
public final class MonthlySummary {
    public final YearMonth month;
    public final int totalMinutes, dayMinutes, nightMinutes;
    public final int totalFlights, dayFlights, nightFlights;
    public final int yearToDateMinutes, yearToDateFlights;

    public MonthlySummary(YearMonth month, int totalMinutes, int dayMinutes, int nightMinutes,
                          int totalFlights, int dayFlights, int nightFlights,
                          int yearToDateMinutes, int yearToDateFlights) {
        this.month = month;
        this.totalMinutes = totalMinutes;
        this.dayMinutes = dayMinutes;
        this.nightMinutes = nightMinutes;
        this.totalFlights = totalFlights;
        this.dayFlights = dayFlights;
        this.nightFlights = nightFlights;
        this.yearToDateMinutes = yearToDateMinutes;
        this.yearToDateFlights = yearToDateFlights;
    }
}
