package com.example.flightlog.util;

/** Преобразует координату дорожки в ограниченное целочисленное значение с заданным шагом. */
public final class DiscreteSliderMath {
    private DiscreteSliderMath() { }

    public static int snap(int minimum, int maximum, int step, int requestedValue) {
        validate(minimum, maximum, step);
        int bounded = Math.max(minimum, Math.min(maximum, requestedValue));
        int steps = Math.round((bounded - minimum) / (float) step);
        return Math.max(minimum, Math.min(maximum, minimum + steps * step));
    }

    public static int valueAtFraction(int minimum, int maximum, int step, float fraction) {
        validate(minimum, maximum, step);
        float boundedFraction = Math.max(0f, Math.min(1f, fraction));
        int totalSteps = (maximum - minimum) / step;
        int selectedStep = Math.round(boundedFraction * totalSteps);
        return minimum + selectedStep * step;
    }

    private static void validate(int minimum, int maximum, int step) {
        if (maximum < minimum) throw new IllegalArgumentException("Максимум должен быть не меньше минимума.");
        if (step < 1) throw new IllegalArgumentException("Шаг должен быть положительным.");
    }
}
