package com.example.flightlog.util;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** Проверяет преобразование и отображение времени полёта. */
public class FlightTimeTest {
    @Test
    public void convertsHoursAndMinutesToTotalMinutes() {
        assertEquals(130, FlightTime.toMinutes(2, 10));
    }

    @Test
    public void formatsTotalMinutesAsHoursAndMinutes() {
        assertEquals("2:10", FlightTime.format(130));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsMinuteValueOver59() {
        FlightTime.toMinutes(1, 60);
    }
}
