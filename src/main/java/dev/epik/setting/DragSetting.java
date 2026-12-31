// All Rights Reserved © Epik 2026
package dev.epik.setting;

import java.util.Random;

public class DragSetting extends Setting<Double> {
    private final double rangeMin;
    private final double rangeMax;
    private final double increment;
    private double first;
    private double second;
    private final Random random = new Random();

    public DragSetting(String name, double first, double second, double rangeMin, double rangeMax) {
        this(name, first, second, rangeMin, rangeMax, 0);
    }

    public DragSetting(String name, double first, double second, double rangeMin, double rangeMax, double increment) {
        super(name, (first + second) / 2.0);
        this.rangeMin = rangeMin;
        this.rangeMax = rangeMax;
        this.increment = increment;
        this.first = clamp(Math.min(first, second));
        this.second = clamp(Math.max(first, second));
    }

    public double getFirst() {
        return first;
    }

    public void setFirst(double value) {
        this.first = Math.min(clamp(value), second);
    }

    public double getSecond() {
        return second;
    }

    public void setSecond(double value) {
        this.second = Math.max(clamp(value), first);
    }

    public double getRandomValue() {
        double min = Math.min(first, second);
        double max = Math.max(first, second);

        if (max <= min) {
            return min;
        }

        return min + random.nextDouble() * (max - min);
    }

    public void setValue() {
        super.setValue(getRandomValue());
    }

    public double getRangeMin() {
        return rangeMin;
    }

    public double getRangeMax() {
        return rangeMax;
    }

    private double clamp(double value) {
        double clamped = Math.max(rangeMin, Math.min(rangeMax, value));
        if (increment <= 0) {
            return clamped;
        }

        double rounded = Math.round(clamped / increment) * increment;
        return Math.max(rangeMin, Math.min(rangeMax, rounded));
    }
}
