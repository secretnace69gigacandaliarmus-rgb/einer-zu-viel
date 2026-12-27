package de.nacedev.einerzuviel.core.logic;

/**
 * Abstand bis zur naechsten Gelegenheit. Die Zeiten sind lognormal verteilt: meistens mittellang, manchmal
 * ueberraschend kurz, manchmal sehr lang. Ein fester Rhythmus waere nach kurzer Zeit durchschaubar.
 * Je hoeher die Anspannung, desto dichter folgen die Ereignisse, bis der Hoehepunkt die Pause ausloest.
 */
public final class Pacing {
    private Pacing() {}

    private static final int[] MEDIAN_SECONDS = {450, 390, 345, 325};
    private static final double SPREAD = 0.55;

    public static int nextDelayTicks(Dice dice, int stage, boolean night, boolean alone, float buildUp, float frequency) {
        double median = MEDIAN_SECONDS[Math.max(1, Math.min(4, stage)) - 1];
        median *= night ? 0.75 : 1.35;
        if (!alone) median *= 1.4;
        median *= 1.15 - 0.5 * Math.max(0f, Math.min(1f, buildUp));
        median /= Math.max(0.05f, frequency);
        double factor = Math.exp(dice.nextGaussian() * SPREAD);
        factor = Math.max(0.3, Math.min(3.2, factor));
        return (int) Math.max(200, median * factor * 20.0);
    }

    /** Kurzer Aufschub, wenn gerade ein schlechter Moment ist (Kampf, Fallen, kein passendes Ereignis). */
    public static int postponeTicks(Dice dice) {
        return (int) (20 * dice.between(25f, 70f));
    }
}
