package de.nacedev.einerzuviel.core.logic;

/**
 * Anspannung von 0 bis 100. Ereignisse und Nervositaet erhoehen sie, Zeit und Geborgenheit senken sie.
 * Sie baut sich ueber mehrere Ereignisse auf. Ab {@link #PEAK} wird eine Pause erzwungen, die erst unter
 * {@link #RESUME} endet. So entstehen Wellen, und auf jeden Hoehepunkt folgt garantiert Ruhe.
 */
public final class Tension {
    public static final float PEAK = 45f;
    public static final float RESUME = 12f;
    private static final float DECAY_BUILDING = 0.018f;
    private static final float DECAY_RESTING = 0.07f;

    private float value;
    private boolean resting;

    public void secondPassed(boolean feelsSafe, float nerves) {
        float decay = (resting ? DECAY_RESTING : DECAY_BUILDING) * (feelsSafe ? 1.35f : 1f);
        value = Math.max(0f, value - decay + (resting ? 0f : nerves * 0.02f));
        if (resting && value <= RESUME) {
            resting = false;
        }
    }

    public void add(float amount) {
        value = Math.max(0f, Math.min(100f, value + amount));
        if (value >= PEAK) {
            resting = true;
        }
    }

    public float value() {
        return value;
    }

    /** 0 = ganz ruhig, 1 = kurz vor dem Hoehepunkt. */
    public float buildUp() {
        return Math.min(1f, value / PEAK);
    }

    public boolean resting() {
        return resting;
    }

    public void restore(float value, boolean resting) {
        this.value = value;
        this.resting = resting;
    }
}
