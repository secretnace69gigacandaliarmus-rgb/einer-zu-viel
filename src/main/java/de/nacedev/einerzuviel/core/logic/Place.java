package de.nacedev.einerzuviel.core.logic;

/** Grobe Einordnung, wo sich der Spieler gerade aufhaelt. */
public enum Place {
    HOME, CAVE, FOREST, OPEN, WATER, OTHER;

    public boolean outdoors() {
        return this == FOREST || this == OPEN;
    }
}
