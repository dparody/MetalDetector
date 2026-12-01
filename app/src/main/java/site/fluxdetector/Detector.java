package site.fluxdetector;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;

final class Detector {
    static final long WINDOW_MS = 20_000;
    private static final long CALIBRATION_MS = 1_200;
    private static final int MIN_SAMPLES = 6;
    private static final int SAMPLE_INTERVAL_MS = 32;

    static class Point {
        long time;
        float field;

        Point(long time, float field) {
            this.time = time;
            this.field = field;
        }
    }

    static final class Spike extends Point {
        float change;

        Spike(long time, float field, float change) {
            super(time, field);
            this.change = change;
        }
    }

    final Deque<Point> points = new ArrayDeque<>();
    final Deque<Spike> spikes = new ArrayDeque<>();
    private final ArrayList<Float> calibration = new ArrayList<>();

    long lastSample = -1;
    private long firstSample = -1;
    float field = Float.NaN;
    float baseline = Float.NaN;
    float change;
    float peak = Float.NaN;
    boolean detected;
    private Spike activeSpike;

    void reset() {
        points.clear();
        spikes.clear();
        calibration.clear();
        lastSample = -1;
        firstSample = -1;
        field = Float.NaN;
        baseline = Float.NaN;
        change = 0;
        peak = Float.NaN;
        detected = false;
        activeSpike = null;
    }

    boolean record(long now, float strength, int threshold) {
        if ((Float.isNaN(strength) || Float.isInfinite(strength)) || strength < 0 ||
                (lastSample >= 0 && now - lastSample < SAMPLE_INTERVAL_MS)) return false;
        lastSample = now;
        field = strength;
        points.addLast(new Point(now, strength));
        prune(now);
        if (Float.isNaN(baseline)) {
            if (firstSample < 0) firstSample = now;
            calibration.add(strength);
            if (now - firstSample < CALIBRATION_MS || calibration.size() < MIN_SAMPLES) return true;
            Collections.sort(calibration);
            int middle = calibration.size() / 2;
            baseline = calibration.size() % 2 == 0
                    ? (calibration.get(middle - 1) + calibration.get(middle)) / 2
                    : calibration.get(middle);
            calibration.clear();
        }

        change = Math.abs(strength - baseline);
        peak = Float.isNaN(peak) ? change : Math.max(peak, change);
        if (activeSpike != null && change < threshold * .75f) activeSpike = null;
        if (activeSpike == null && change >= threshold) {
            activeSpike = new Spike(now, strength, change);
            spikes.addLast(activeSpike);
            detected = true;
        } else if (activeSpike != null && change > activeSpike.change) {
            activeSpike.time = now;
            activeSpike.field = strength;
            activeSpike.change = change;
            if (!spikes.contains(activeSpike)) spikes.addLast(activeSpike);
        }
        return true;
    }

    void prune(long now) {
        long start = now - WINDOW_MS;
        while (!points.isEmpty() && points.getFirst().time < start) points.removeFirst();
        while (!spikes.isEmpty() && spikes.getFirst().time < start) spikes.removeFirst();
    }

    boolean spikeActive() {
        return activeSpike != null;
    }

    void endSpike() {
        activeSpike = null;
    }

    static float pitchHz(float change) {
        return Math.min(880, 220 + change * 22);
    }
}
