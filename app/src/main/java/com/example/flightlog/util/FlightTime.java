package com.example.flightlog.util;

import java.util.Locale;

/** Вспомогательные методы для преобразования и отображения продолжительности. */
public final class FlightTime {
    private FlightTime() { }

    public static int toMinutes(int hours, int minutes) {
        if (hours < 0) throw new IllegalArgumentException("Hours cannot be negative");
        if (minutes < 0 || minutes > 59) throw new IllegalArgumentException("Minutes must be between 0 and 59");
        return Math.addExact(Math.multiplyExact(hours, 60), minutes);
    }

    public static String format(int totalMinutes) {
        if (totalMinutes < 0) throw new IllegalArgumentException("Duration cannot be negative");
        return String.format(Locale.ROOT, "%d:%02d", totalMinutes / 60, totalMinutes % 60);
    }
}
