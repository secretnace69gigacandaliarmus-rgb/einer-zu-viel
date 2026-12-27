package de.nacedev.einerzuviel.event.scene;

import de.nacedev.einerzuviel.core.Ctx;
import de.nacedev.einerzuviel.core.logic.PresenceState;
import de.nacedev.einerzuviel.event.Scene;
import de.nacedev.einerzuviel.net.EffectMessage;
import de.nacedev.einerzuviel.net.Net;
import de.nacedev.einerzuviel.presence.PresenceEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CompassItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** Ereignisse, bei denen Minecraft selbst die Unwahrheit sagt. Alle Texte stammen aus dem Originalspiel. */
public final class LieScenes {
    private LieScenes() {}

    // ================================================================== Bett belegt

    public static final class BedTaken extends Scene {
        public BedTaken(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean start() {
            return true;
        }

        @Override
        public boolean waiting() {
            return true;
        }

        @Override
        protected void tick() {
            if (age > 36000) finish();
        }

        @Override
        public boolean onBed(BlockPos pos) {
            if (isDone() || !calm()) return false;
            player.displayClientMessage(Component.translatable("block.minecraft.bed.occupied"), true);
            trigger();
            finish();
            return true;
        }
    }

    // ================================================================== Einer von zwei

    public static final class OneOfTwo extends Scene {
        public OneOfTwo(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean start() {
            if (level.players().size() != 1) return cannot("not_alone");
            return true;
        }

        @Override
        public boolean waiting() {
            return true;
        }

        @Override
        protected void tick() {
            if (age > 36000) {
                finish();
                return;
            }
            if (player.isSleeping() && player.getSleepTimer() == 15 && calm() && level.players().size() == 1) {
                int sleeping = mind.stage() >= 4 ? 2 : 1;
                player.displayClientMessage(Component.translatable("sleep.players_sleeping", sleeping, 2), true);
                trigger();
                finish();
            }
        }
    }

    // ================================================================== Der zweite Pfeil

    public static final class SecondArrow extends Scene {
        private Vec3 pos;
        private int until = -1;

        public SecondArrow(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean start() {
            return true;
        }

        @Override
        public boolean waiting() {
            return until < 0;
        }

        @Nullable
        private MapItemSavedData heldMap() {
            for (ItemStack stack : new ItemStack[]{player.getMainHandItem(), player.getOffhandItem()}) {
                if (!stack.is(Items.FILLED_MAP)) continue;
                MapItemSavedData data = MapItem.getSavedData(stack, level);
                if (data != null && data.dimension == level.dimension()) return data;
            }
            return null;
        }

        private static boolean onMap(MapItemSavedData map, Vec3 p) {
            double half = 60.0 * (1 << map.scale);
            return Math.abs(p.x - map.centerX) < half && Math.abs(p.z - map.centerZ) < half;
        }

        @Override
        protected void tick() {
            MapItemSavedData map = heldMap();
            if (until < 0) {
                if (age > 12000) {
                    finish();
                    return;
                }
                if (map == null || !calm() || !onMap(map, player.position())) return;
                Vec3 there = mind.presence.position();
                if (there == null || !onMap(map, there) || there.distanceTo(player.position()) < 12 * (1 << map.scale)) {
                    there = null;
                    double d = 38.0 * (1 << map.scale);
                    // Am Kartenrand liegen viele Richtungen ausserhalb.
                    for (int i = 0; i < 12 && there == null; i++) {
                        float a = dice.between(0f, 6.283f);
                        Vec3 p = player.position().add(Math.cos(a) * d, 0, Math.sin(a) * d);
                        if (onMap(map, p)) there = p;
                    }
                    if (there == null) return;
                }
                pos = there;
                // Der Pfeil ist kein Trugbild: Ab jetzt ist es wirklich genau dort.
                mind.presence.force(PresenceState.FAR, pos);
                until = age + dice.between(240, 500);
                trigger();
                send(map);
                return;
            }
            if (map == null || age > until) {
                finish();
                return;
            }
            if (age % 8 == 0) {
                // Der Pfeil bewegt sich, langsam und genau auf dich zu.
                Vec3 way = player.position().subtract(pos).multiply(1, 0, 1);
                if (way.length() > 14) pos = pos.add(way.normalize().scale(1.5));
                mind.presence.moveTo(pos);
                send(map);
            }
        }

        /** Der Client kennt den Mittelpunkt einer Karte nicht. Deshalb rechnet der Server die Position um. */
        private void send(MapItemSavedData map) {
            double scale = 1 << map.scale;
            int rotation = Math.floorMod(Math.round(PresenceEntity.yawTo(pos, player.position()) * 16f / 360f), 16);
            Net.effect(player, EffectMessage.Effect.MAP_ARROW, 30, rotation,
                    new Vec3((pos.x - map.centerX) / scale, 0, (pos.z - map.centerZ) / scale));
        }

        @Override
        protected void end() {
            if (until >= 0) Net.effect(player, EffectMessage.Effect.MAP_ARROW, 0, 0f);
        }
    }

    // ================================================================== Die Nadel

    public static final class Needle extends Scene {
        private int until = -1;

        public Needle(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean start() {
            return true;
        }

        @Override
        public boolean waiting() {
            return until < 0;
        }

        static boolean holdsCompass(ServerPlayer p) {
            for (ItemStack stack : new ItemStack[]{p.getMainHandItem(), p.getOffhandItem()}) {
                if (stack.is(Items.COMPASS) && !CompassItem.isLodestoneCompass(stack)) return true;
            }
            return false;
        }

        @Override
        protected void tick() {
            if (until < 0) {
                if (age > 12000) finish();
                else if (holdsCompass(player) && calm()) {
                    if (mind.presence.position() == null) {
                        float a = dice.between(0f, 6.283f);
                        mind.presence.force(PresenceState.FAR, player.position().add(Math.cos(a) * 110, 0, Math.sin(a) * 110));
                    }
                    until = age + dice.between(200, 400);
                    trigger();
                }
                return;
            }
            Vec3 there = mind.presence.position();
            if (age > until || there == null || !holdsCompass(player)) {
                finish();
                return;
            }
            if (age % 10 == 1) Net.effect(player, EffectMessage.Effect.COMPASS, 30, 1f, there);
        }

        @Override
        protected void end() {
            if (until >= 0) Net.effect(player, EffectMessage.Effect.COMPASS, 0, 0f);
        }
    }
}
