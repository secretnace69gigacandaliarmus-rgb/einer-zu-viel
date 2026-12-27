package de.nacedev.einerzuviel.core.logic;

import java.util.List;

/**
 * Waehlt aus den gerade moeglichen Ereignissen eines aus. Gegen Wiederholungen wirken vier Mechanismen:
 * feste Sperrzeit, langsam zurueckkehrendes Gewicht, Abnutzung durch haeufige Nutzung und eine Bremse
 * fuer Ereignisse derselben Gruppe.
 */
public final class EventPicker {
    private EventPicker() {}

    /** @param lastUsed Zeitpunkt der letzten Nutzung in Ticks, negativ = noch nie */
    public record Option(String id, String group, float weight, long lastUsed, int uses, long cooldown) {}

    /** Anteil der Gelegenheiten, die absichtlich ohne Ereignis verstreichen. */
    public static float nothingShare(float nerves) {
        return Math.min(0.7f, 0.24f + 0.4f * nerves);
    }

    public static float effectiveWeight(Option o, long now, List<String> recentGroups) {
        float w = o.weight();
        if (w <= 0f) return 0f;
        if (o.lastUsed() >= 0) {
            long age = now - o.lastUsed();
            if (age < o.cooldown()) return 0f;
            float recovery = o.cooldown() <= 0 ? 1f : (float) age / (o.cooldown() * 3f);
            w *= Math.max(0.25f, Math.min(1f, recovery));
        }
        w /= 1f + 0.22f * o.uses();
        int n = recentGroups.size();
        if (n >= 1 && recentGroups.get(n - 1).equals(o.group())) w *= 0.2f;
        if (n >= 2 && recentGroups.get(n - 2).equals(o.group())) w *= 0.6f;
        return w;
    }

    /** @return ausgewaehlte Option oder null, wenn nichts passt */
    public static Option pick(List<Option> options, long now, List<String> recentGroups, Dice dice) {
        float total = 0f;
        for (Option o : options) total += effectiveWeight(o, now, recentGroups);
        if (total <= 0f) return null;
        float r = dice.nextFloat() * total;
        Option last = null;
        for (Option o : options) {
            float w = effectiveWeight(o, now, recentGroups);
            if (w <= 0f) continue;
            last = o;
            r -= w;
            if (r <= 0f) return o;
        }
        return last;
    }
}
