package com.trueseasons.season;

/** A piecewise-linear curve over the season year, wrapping from the last keyframe back to the first. */
final class Curve {
    private final float[] days;
    private final float[] values;

    private Curve(float[] days, float[] values) {
        this.days = days;
        this.values = values;
    }

    /** @param keys alternating day / value pairs with days ascending in [0, {@link SeasonState#YEAR}) */
    static Curve of(float... keys) {
        int count = keys.length / 2;
        float[] days = new float[count];
        float[] values = new float[count];
        for (int i = 0; i < count; i++) {
            days[i] = keys[i * 2];
            values[i] = keys[i * 2 + 1];
        }
        return new Curve(days, values);
    }

    float at(float day) {
        int count = days.length;
        int next = 0;
        while (next < count && days[next] <= day) {
            next++;
        }
        int from = (next + count - 1) % count;
        int to = next % count;
        float start = days[from];
        float end = days[to];
        if (next == 0) {
            start -= SeasonState.YEAR;
        } else if (next == count) {
            end += SeasonState.YEAR;
        }
        float t = end == start ? 0 : (day - start) / (end - start);
        return values[from] + (values[to] - values[from]) * t;
    }
}
