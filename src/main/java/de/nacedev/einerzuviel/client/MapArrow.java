package de.nacedev.einerzuviel.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Setzt einen weiteren Spielerpfeil auf die Karte in der Hand. Es ist derselbe Pfeil, den Minecraft fuer
 * Mitspieler benutzt. Er existiert nur in der Anzeige dieses Spielers.
 */
final class MapArrow {
    private MapArrow() {}

    private static final float EDGE = 63f;

    private static MapDecoration ours;
    private static MapItemSavedData shownOn;

    /**
     * Jeden Tick neu, weil der Server die Liste der Pfeile regelmaessig ueberschreibt.
     *
     * @param at Stelle auf der Karte, vom Server umgerechnet (null = keinen Pfeil zeigen)
     */
    static void tick(Minecraft mc, @Nullable Vec3 at, int rotation) {
        MapItemSavedData map = at == null || mc.player == null ? null : heldMap(mc);
        if (map == null || Math.abs(at.x) >= EDGE || Math.abs(at.z) >= EDGE) {
            remove();
            return;
        }
        if (shownOn != map) remove();
        List<MapDecoration> list = without(map);
        ours = new MapDecoration(MapDecoration.Type.PLAYER, pixel(at.x), pixel(at.z), (byte) (rotation & 15), null);
        shownOn = map;
        list.add(ours);
        map.addClientSideDecorations(list);
    }

    /** Gleiche Rundung wie im Originalspiel. */
    private static byte pixel(double v) {
        return (byte) (int) (v * 2.0 + 0.5);
    }

    @Nullable
    private static MapItemSavedData heldMap(Minecraft mc) {
        for (ItemStack stack : new ItemStack[]{mc.player.getMainHandItem(), mc.player.getOffhandItem()}) {
            if (stack.is(Items.FILLED_MAP)) {
                MapItemSavedData data = MapItem.getSavedData(stack, mc.level);
                if (data != null) return data;
            }
        }
        return null;
    }

    private static void remove() {
        if (shownOn != null) shownOn.addClientSideDecorations(without(shownOn));
        shownOn = null;
        ours = null;
    }

    private static List<MapDecoration> without(MapItemSavedData map) {
        List<MapDecoration> list = new ArrayList<>();
        for (MapDecoration d : map.getDecorations()) {
            if (d != ours) list.add(d);
        }
        return list;
    }
}
