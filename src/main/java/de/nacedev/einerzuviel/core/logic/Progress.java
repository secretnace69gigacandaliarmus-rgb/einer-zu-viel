package de.nacedev.einerzuviel.core.logic;

/** Wie gut das Wesen den Spieler schon nachahmt (0 bis 100) und welche Phase daraus folgt. */
public final class Progress {
    private Progress() {}

    /** Grundtempo: rund 12,6 Punkte pro Spielstunde, dazu kommen beobachtete Gewohnheiten. */
    public static final float PER_SECOND = 0.0035f;
    public static final float PER_ROUTINE = 1.2f;
    public static final float PER_HOME_ACTION = 0.03f;
    /** Nach einem vollen Durchlauf beginnt es hier von vorn. */
    public static final float RESTART_AT = 45f;

    private static final float[] STAGE_START = {0f, 12f, 35f, 65f};

    public static int stage(float imitation) {
        int stage = 1;
        for (int i = 1; i < STAGE_START.length; i++) {
            if (imitation >= STAGE_START[i]) stage = i + 1;
        }
        return stage;
    }

    public static float stageStart(int stage) {
        return STAGE_START[Math.max(1, Math.min(4, stage)) - 1];
    }

    /** Wie stark der eigene Skin durch den Umriss scheint: 0 = schwarze Silhouette, 1 = du. */
    public static float reveal(float imitation) {
        float t = Math.max(0f, Math.min(1f, (imitation - 30f) / 65f));
        return t * t * (3f - 2f * t);
    }
}
