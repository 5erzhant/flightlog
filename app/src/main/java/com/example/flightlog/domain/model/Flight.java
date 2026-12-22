package com.example.flightlog.domain.model;

import java.time.LocalDate;

/** Модель записи о полёте. Продолжительность хранится в минутах. */
public final class Flight {
    private final long id;
    private final LocalDate date;
    private final FlightType type;
    private final boolean bp;
    private final int flightCount;
    private final int durationMinutes;

    public Flight(long id, LocalDate date, FlightType type, boolean bp,
                  int flightCount, int durationMinutes) {
        if (date == null || type == null) throw new IllegalArgumentException("Date and type are required");
        if (flightCount < 1) throw new IllegalArgumentException("Flight count must be positive");
        if (durationMinutes < 0) throw new IllegalArgumentException("Duration cannot be negative");
        this.id = id;
        this.date = date;
        this.type = type;
        this.bp = bp;
        this.flightCount = flightCount;
        this.durationMinutes = durationMinutes;
    }

    public long getId() { return id; }
    public LocalDate getDate() { return date; }
    public FlightType getType() { return type; }
    public boolean isBp() { return bp; }
    public int getFlightCount() { return flightCount; }
    public int getDurationMinutes() { return durationMinutes; }
}
