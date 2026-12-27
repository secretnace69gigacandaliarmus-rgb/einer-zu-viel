package de.nacedev.einerzuviel.selftest;

import net.minecraftforge.common.ForgeConfigSpec;

import java.lang.reflect.Field;

/**
 * Aendert Einstellungen nur im Speicher. ConfigValue.set wuerde jedes Mal die Datei schreiben, und die Tests
 * aendern so schnell so viel, dass Forge sie halb geschrieben wieder einlesen wuerde.
 */
final class Settings {
    private Settings() {}

    static <T> void set(ForgeConfigSpec.ConfigValue<T> value, T v) {
        try {
            Field cached = ForgeConfigSpec.ConfigValue.class.getDeclaredField("cachedValue");
            cached.setAccessible(true);
            cached.set(value, v);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    static <T> void reset(ForgeConfigSpec.ConfigValue<T> value) {
        set(value, value.getDefault());
    }
}
