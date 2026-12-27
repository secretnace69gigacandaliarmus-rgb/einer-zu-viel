package de.nacedev.einerzuviel.event.scene;

import de.nacedev.einerzuviel.core.Ctx;
import de.nacedev.einerzuviel.core.logic.PresenceState;
import de.nacedev.einerzuviel.event.Scene;
import de.nacedev.einerzuviel.net.EffectMessage;
import de.nacedev.einerzuviel.net.Net;
import de.nacedev.einerzuviel.presence.Spots;
import de.nacedev.einerzuviel.util.Play;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Ereignisse, die die Umgebung betreffen. */
public final class WorldScenes {
    private WorldScenes() {}

    /** Tiere und Dorfbewohner, die gerade in Ruhe in der Naehe sind. */
    static List<Mob> witnesses(ServerPlayer player) {
        return player.serverLevel().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(24, 8, 24),
                m -> (m instanceof Animal || m instanceof AbstractVillager) && m.isAlive() && !m.isSleeping() && !m.isVehicle()
                        && !m.isLeashed() && m.getTarget() == null);
    }

    public static boolean enoughWitnesses(ServerPlayer player) {
        List<Mob> list = witnesses(player);
        return list.size() >= 3 || list.stream().anyMatch(m -> ownPet(m, player));
    }

    private static boolean ownPet(Mob m, ServerPlayer player) {
        return m instanceof TamableAnimal t && t.isTame() && player.getUUID().equals(t.getOwnerUUID());
    }

    // ================================================================== Alle schauen

    /** Alle bleiben stehen und sehen zur selben leeren Stelle: dorthin, wo es gerade ist. */
    public static final class AllStare extends Scene {
        private List<Mob> mobs;
        private Vec3 target;
        private int length;
        private int growlAt;

        public AllStare(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean start() {
            mobs = new ArrayList<>(witnesses(player));
            if (!enoughWitnesses(player)) return cannot("no_animals");
            Vec3 there = mind.presence.position();
            double d = there == null ? 0 : there.distanceTo(player.position());
            if (there == null || d < 7 || d > 90) {
                there = Spots.open(player, 16, 30, 40, 180, Spots.Visible.NOTHING, dice);
                if (there == null) return cannot("no_spot");
                mind.presence.force(PresenceState.WATCHES, there);
            }
            target = there.add(0, 1.5, 0);
            length = dice.between(100, 180);
            growlAt = dice.between(25, 50);
            trigger();
            return true;
        }

        @Override
        protected void tick() {
            if (age > length) {
                finish();
                return;
            }
            for (Mob m : mobs) {
                if (!m.isAlive()) continue;
                // Jeder einzelne reagiert ein kleines bisschen spaeter als der andere
                if (age < m.getId() % 9) continue;
                hold(m, true);
                m.getNavigation().stop();
                m.getLookControl().setLookAt(target.x, target.y, target.z, 14f, 30f);
                if (m instanceof AbstractVillager) {
                    m.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
                    m.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new BlockPosTracker(BlockPos.containing(target)));
                }
                if (age == growlAt) {
                    if (m instanceof Wolf) Play.at(player, SoundEvents.WOLF_GROWL, SoundSource.NEUTRAL, m.position(), 0.7f, 0.85f);
                    if (m instanceof Cat && ownPet(m, player)) Play.at(player, SoundEvents.CAT_HISS, SoundSource.NEUTRAL, m.position(), 0.5f, 0.9f);
                }
            }
        }

        private static void hold(Mob m, boolean still) {
            m.goalSelector.setControlFlag(Goal.Flag.MOVE, !still);
            m.goalSelector.setControlFlag(Goal.Flag.LOOK, !still);
            m.goalSelector.setControlFlag(Goal.Flag.JUMP, !still);
        }

        @Override
        protected void end() {
            if (mobs != null) mobs.forEach(m -> hold(m, false));
        }
    }

    // ================================================================== Der Nebel

    /** Die Sichtweite schrumpft ueber Minuten. Es gibt keinen Moment, in dem man es bemerkt. */
    public static final class SlowFog extends Scene {
        private int length;

        public SlowFog(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean start() {
            length = dice.between(3600, 6000);
            Net.effect(player, EffectMessage.Effect.FOG, length, dice.between(0.32f, 0.5f));
            trigger();
            return true;
        }

        /** Andere Ereignisse duerfen im Nebel stattfinden. */
        @Override
        public boolean waiting() {
            return true;
        }

        @Override
        protected void tick() {
            if (age > length) finish();
        }

        @Override
        protected void end() {
            if (age < length) Net.effect(player, EffectMessage.Effect.FOG, 0, 1f);
        }
    }
}
