package de.nacedev.einerzuviel.core.logic;

/**
 * Entscheidet, was das Wesen als Naechstes tut. Jeder Zustand bekommt aus der Lage einen Nutzen, dazu kommen
 * Traegheit (es wechselt nicht staendig) und Zufall (es bleibt schwer vorhersehbar).
 */
public final class PresenceBrain {
    private PresenceBrain() {}

    public record Situation(int stage, boolean night, Place place, boolean indoors, boolean moving, boolean alone,
                            boolean homeKnown, double homeDistance, boolean resting) {}

    public static PresenceState next(PresenceState current, int secondsInState, Situation s, Dice dice) {
        if (s.resting()) return PresenceState.RESTS;
        if (current == PresenceState.APPROACHES) return current;

        PresenceState best = current;
        float bestScore = -1f;
        for (PresenceState state : PresenceState.values()) {
            float score = utility(state, s);
            if (score <= 0f) continue;
            if (state == current) {
                score += 0.55f * Math.max(0f, 1f - secondsInState / 200f);
            }
            score += dice.nextFloat() * 0.55f;
            if (score > bestScore) {
                bestScore = score;
                best = state;
            }
        }
        return bestScore < 0f ? PresenceState.FAR : best;
    }

    static float utility(PresenceState state, Situation s) {
        boolean home = s.place() == Place.HOME;
        switch (state) {
            case RESTS:
                // Manchmal ist es einfach nicht da, tagsueber oefter.
                return s.night() ? 0.18f : 0.42f;
            case FAR:
                return s.night() ? 0.35f : 0.55f;
            case WATCHES: {
                if (s.place() == Place.CAVE || s.place() == Place.WATER) return 0f;
                float u = s.stage() >= 2 ? 0.45f : 0.15f;
                if (s.night()) u += 0.3f;
                if (s.place() == Place.FOREST) u += 0.2f;
                if (home) u += s.night() && s.stage() >= 2 ? 0.15f : -0.2f;
                return u;
            }
            case FOLLOWS: {
                if (home || s.indoors() || s.place() == Place.WATER) return 0f;
                float u = 0.5f + (s.moving() ? 0.2f : 0f);
                if (s.night()) u += 0.15f;
                if (!s.alone()) u -= 0.35f;
                return u;
            }
            case IN_HOUSE: {
                if (!s.homeKnown() || s.indoors() && home) return 0f;
                if (s.homeDistance() < 10) return 0f;
                float u = 0.4f + 0.08f * s.stage();
                if (s.homeDistance() > 220) u -= 0.3f;
                return u;
            }
            case BELOW: {
                if (s.place() == Place.CAVE) return 0.95f;
                return home && s.stage() >= 2 ? 0.42f : 0f;
            }
            default:
                return 0f;
        }
    }
}
