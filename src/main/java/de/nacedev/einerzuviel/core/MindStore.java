package de.nacedev.einerzuviel.core;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Speichert die Gedaechtnisse aller Spieler in den Weltdaten der Oberwelt. */
public final class MindStore extends SavedData {
    private static final String NAME = "einerzuviel";

    private final Map<UUID, PlayerMind> minds = new HashMap<>();

    public static MindStore get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(MindStore::load, MindStore::new, NAME);
    }

    public PlayerMind of(UUID player) {
        return minds.computeIfAbsent(player, k -> {
            setDirty();
            return new PlayerMind();
        });
    }

    public void reset(UUID player) {
        PlayerMind old = minds.remove(player);
        if (old != null) old.stopScenes();
        setDirty();
    }

    public static MindStore load(CompoundTag tag) {
        MindStore store = new MindStore();
        CompoundTag players = tag.getCompound("Players");
        for (String key : players.getAllKeys()) {
            store.minds.put(UUID.fromString(key), PlayerMind.load(players.getCompound(key)));
        }
        return store;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        CompoundTag players = new CompoundTag();
        minds.forEach((id, mind) -> players.put(id.toString(), mind.save()));
        tag.put("Players", players);
        return tag;
    }
}
