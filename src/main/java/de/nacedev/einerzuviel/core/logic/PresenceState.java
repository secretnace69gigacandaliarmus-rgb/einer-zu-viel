package de.nacedev.einerzuviel.core.logic;

/** Die sieben Zustaende des Wesens. */
public enum PresenceState {
    /** Nicht da. Es passiert nichts. */
    RESTS,
    /** Zieht weit entfernt mit. */
    FAR,
    /** Steht in Deckung und schaut. */
    WATCHES,
    /** Geht auf der Spur des Spielers. */
    FOLLOWS,
    /** Ist im Haus des Spielers. */
    IN_HOUSE,
    /** Ist unter dem Haus oder im Fels neben dem Spieler. */
    BELOW,
    /** Kommt naeher. Wird nur von der passenden Szene gesetzt. */
    APPROACHES
}
