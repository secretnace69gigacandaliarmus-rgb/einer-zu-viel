package de.nacedev.einerzuviel.core.logic;

/**
 * Zufallsquelle ohne Abhaengigkeit zu Minecraft, damit Regie und Wesen auch ausserhalb des Spiels
 * simuliert und getestet werden koennen.
 */
public interface Dice {
    float nextFloat();

    double nextGaussian();

    default float between(float min, float max) {
        return min + nextFloat() * (max - min);
    }

    default int between(int min, int maxInclusive) {
        return min + (int) (nextFloat() * (maxInclusive - min + 1) * 0.999999f);
    }

    default boolean chance(float probability) {
        return nextFloat() < probability;
    }
}
