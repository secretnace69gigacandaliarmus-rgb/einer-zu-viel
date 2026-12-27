package de.nacedev.einerzuviel.memory;

import net.minecraft.nbt.CompoundTag;

/** Kleine Statistik ueber den Spieler. Sie taucht spaeter in einem Buch wieder auf, das er nie geschrieben hat. */
public final class Habits {
    public int doors;
    public int containers;
    public int lookBehinds;
    public int secondsStill;
    public int nights;
    public int steps;
    public int torches;
    public int greetings;
    public int blackouts;

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putIntArray("V", new int[]{doors, containers, lookBehinds, secondsStill, nights, steps, torches, greetings, blackouts});
        return t;
    }

    public void load(CompoundTag t) {
        int[] v = t.getIntArray("V");
        if (v.length < 9) return;
        doors = v[0];
        containers = v[1];
        lookBehinds = v[2];
        secondsStill = v[3];
        nights = v[4];
        steps = v[5];
        torches = v[6];
        greetings = v[7];
        blackouts = v[8];
    }
}
