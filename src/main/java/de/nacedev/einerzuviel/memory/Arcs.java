package de.nacedev.einerzuviel.memory;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** Laengere Handlungsboegen, die ueber viele Tage laufen und gespeichert werden muessen. */
public final class Arcs {
    /** Die Blumenreihe: Start an der Tuer, waechst jeden Tag darauf zu. */
    public static final class Flowers {
        public BlockPos door;
        public Direction outward = Direction.NORTH;
        public String flower = "minecraft:oxeye_daisy";
        public int nextStep;
        public long lastDay = -1;
        public final List<BlockPos> placed = new ArrayList<>();
    }

    @Nullable
    public Flowers flowers;
    @Nullable
    public BlockPos room;
    @Nullable
    public BlockPos nest;
    @Nullable
    public BlockPos pumpkin;
    /** Letzte Fackeln, die der Spieler gesetzt hat. */
    public final List<BlockPos> torches = new ArrayList<>();
    /** Vorlage des Schlafzimmers, aufgenommen beim Schlafen. */
    @Nullable
    public CompoundTag roomTemplate;

    public void torchPlaced(BlockPos pos) {
        torches.add(pos.immutable());
        if (torches.size() > 40) torches.remove(0);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        if (flowers != null) {
            CompoundTag f = new CompoundTag();
            f.putLong("Door", flowers.door.asLong());
            f.putByte("Dir", (byte) flowers.outward.get2DDataValue());
            f.putString("Flower", flowers.flower);
            f.putInt("Step", flowers.nextStep);
            f.putLong("Day", flowers.lastDay);
            f.put("Placed", longs(flowers.placed));
            tag.put("Flowers", f);
        }
        if (room != null) tag.putLong("Room", room.asLong());
        if (nest != null) tag.putLong("Nest", nest.asLong());
        if (pumpkin != null) tag.putLong("Pumpkin", pumpkin.asLong());
        tag.put("Torches", longs(torches));
        if (roomTemplate != null) tag.put("Template", roomTemplate);
        return tag;
    }

    public void load(CompoundTag tag) {
        flowers = null;
        if (tag.contains("Flowers")) {
            CompoundTag f = tag.getCompound("Flowers");
            flowers = new Flowers();
            flowers.door = BlockPos.of(f.getLong("Door"));
            flowers.outward = Direction.from2DDataValue(f.getByte("Dir"));
            flowers.flower = f.getString("Flower");
            flowers.nextStep = f.getInt("Step");
            flowers.lastDay = f.getLong("Day");
            for (long l : f.getLongArray("Placed")) flowers.placed.add(BlockPos.of(l));
        }
        room = tag.contains("Room") ? BlockPos.of(tag.getLong("Room")) : null;
        nest = tag.contains("Nest") ? BlockPos.of(tag.getLong("Nest")) : null;
        pumpkin = tag.contains("Pumpkin") ? BlockPos.of(tag.getLong("Pumpkin")) : null;
        torches.clear();
        for (long l : tag.getLongArray("Torches")) torches.add(BlockPos.of(l));
        roomTemplate = tag.contains("Template") ? tag.getCompound("Template") : null;
    }

    private static LongArrayTag longs(List<BlockPos> list) {
        return new LongArrayTag(list.stream().mapToLong(BlockPos::asLong).toArray());
    }
}
