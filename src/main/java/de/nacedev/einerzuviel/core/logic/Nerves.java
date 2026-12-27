package de.nacedev.einerzuviel.core.logic;

/**
 * Schaetzt aus der Kamerabewegung, wie nervoes der Spieler ist (0 bis 1). Gezaehlt wird der Blick ueber die
 * Schulter: schnell umdrehen und kurz darauf wieder zurueck. Eine einzelne Wende ist normales Spielen.
 * Wer sich staendig umsieht, erschreckt sich gerade selbst, dann haelt sich die Regie zurueck.
 */
public final class Nerves {
    private static final int WINDOW = 14;
    private static final float DECAY = 0.9994f;

    private final float[] yaw = new float[WINDOW];
    private int filled;
    private int cursor;
    private int pause;
    private int turnAge = 1000;
    private float turnSign;
    private float value;
    private int lookBehinds;

    /** Einmal pro Tick aufrufen. @return true, wenn sich der Spieler gerade ruckartig umgedreht hat */
    public boolean tick(float currentYaw) {
        value *= DECAY;
        turnAge++;
        float old = yaw[cursor];
        yaw[cursor] = currentYaw;
        cursor = (cursor + 1) % WINDOW;
        if (filled < WINDOW) {
            filled++;
            return false;
        }
        if (pause > 0) {
            pause--;
            return false;
        }
        float turn = wrap(currentYaw - old);
        if (Math.abs(turn) <= 125f) return false;
        if (turnAge < 70 && Math.signum(turn) != turnSign) {
            value = Math.min(1f, value + 0.22f);
            lookBehinds++;
            turnAge = 1000;
        } else {
            turnAge = 0;
            turnSign = Math.signum(turn);
        }
        pause = WINDOW;
        return true;
    }

    public void startle(float amount) {
        value = Math.min(1f, value + amount);
    }

    public float value() {
        return value;
    }

    /** Anzahl der Umdreher seit dem letzten Abholen (fuer die Gewohnheiten). */
    public int takeLookBehinds() {
        int n = lookBehinds;
        lookBehinds = 0;
        return n;
    }

    static float wrap(float deg) {
        float d = deg % 360f;
        if (d >= 180f) d -= 360f;
        if (d < -180f) d += 360f;
        return d;
    }
}
