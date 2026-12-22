package com.example.flightlog.util;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** Проверяет границы и точное попадание дорожки в целые значения. */
public class DiscreteSliderMathTest {
    @Test
    public void yearSliderMapsMinimumMiddleAndMaximum() {
        assertEquals(2016, DiscreteSliderMath.valueAtFraction(2016, 2036, 1, 0f));
        assertEquals(2026, DiscreteSliderMath.valueAtFraction(2016, 2036, 1, 0.5f));
        assertEquals(2036, DiscreteSliderMath.valueAtFraction(2016, 2036, 1, 1f));
    }

    @Test
    public void minuteSliderClampsOutsideTheTrack() {
        assertEquals(0, DiscreteSliderMath.valueAtFraction(0, 59, 1, -0.5f));
        assertEquals(59, DiscreteSliderMath.valueAtFraction(0, 59, 1, 1.5f));
    }

    @Test
    public void monthSliderUsesTwelveDiscreteValues() {
        assertEquals(7, DiscreteSliderMath.valueAtFraction(1, 12, 1, 0.5f));
    }
}
