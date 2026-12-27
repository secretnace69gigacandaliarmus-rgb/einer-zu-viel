package de.nacedev.einerzuviel.event.scene;

import de.nacedev.einerzuviel.core.Ctx;
import de.nacedev.einerzuviel.core.logic.PresenceState;
import de.nacedev.einerzuviel.event.Scene;
import de.nacedev.einerzuviel.memory.Routine;
import de.nacedev.einerzuviel.memory.Trail;
import de.nacedev.einerzuviel.net.EffectMessage;
import de.nacedev.einerzuviel.net.Net;
import de.nacedev.einerzuviel.net.WhisperMessage;
import de.nacedev.einerzuviel.presence.Spots;
import de.nacedev.einerzuviel.registry.ModRegistry;
import de.nacedev.einerzuviel.util.Play;
import de.nacedev.einerzuviel.util.Sight;
import de.nacedev.einerzuviel.util.WorldGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Ereignisse, die man nur hoert. */
public final class SoundScenes {
    private SoundScenes() {}

    // ================================================================== Ein Schritt zu viel

    /** Der Spieler bleibt stehen. Hinter ihm geht noch jemand ein, zwei Schritte weiter. */
    public static final class StepTooMany extends Scene {
        private int walked;
        private int rounds;
        private int maxRounds;
        private int left;
        private int wait;
        private double offset;
        private boolean active;

        public StepTooMany(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean start() {
            maxRounds = dice.between(1, 3);
            return true;
        }

        @Override
        public boolean waiting() {
            return !active;
        }

        @Override
        protected void tick() {
            if (age > 3600) {
                finish();
                return;
            }
            if (active) {
                playSteps();
                return;
            }
            if (mind.trail.movingTicks() > 0) walked++;
            if (walked > 90 && mind.trail.stillTicks() == 4 && !now().danger() && !mind.busy()) {
                // Je besser es dich kennt, desto weniger Schritte sind es zu viel.
                left = switch (mind.stage()) {
                    case 1 -> dice.between(2, 3);
                    case 2 -> 2;
                    case 3 -> dice.between(1, 2);
                    default -> 1;
                };
                offset = dice.between(4.5f, 8.5f);
                wait = dice.between(1, 4);
                active = true;
            }
        }

        private void playSteps() {
            if (mind.trail.stillTicks() == 0) {
                // Er geht schon weiter. Dann war da nichts.
                pause();
                return;
            }
            if (--wait > 0) return;
            Trail.Step step = mind.trail.behind(offset);
            if (step == null || Sight.angleTo(player, step.pos()) < 55) {
                // Er schaut schon hin. Dann ist da natuerlich nichts.
                finish();
                return;
            }
            trigger();
            Play.step(player, step.ground(), step.pos(), 1.7f);
            mind.presence.force(PresenceState.FOLLOWS, step.pos());
            offset -= Trail.STRIDE;
            wait = dice.between(6, 9);
            if (--left <= 0 || offset < 2.2) pause();
        }

        private void pause() {
            active = false;
            walked = 0;
            if (++rounds >= maxRounds) finish();
        }
    }

    // ================================================================== Versatz

    /** Die eigenen Schritte kommen rund eine halbe Sekunde spaeter von hinten noch einmal. */
    public static final class EchoSteps extends Scene {
        private int length;

        public EchoSteps(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean start() {
            length = dice.between(400, 800);
            Net.effect(player, EffectMessage.Effect.ECHO_STEPS, length, dice.between(9f, 12f));
            trigger();
            return true;
        }

        @Override
        protected void tick() {
            if (age > length || age > 100 && mind.trail.stillTicks() > 120) finish();
        }

        @Override
        protected void end() {
            Net.effect(player, EffectMessage.Effect.ECHO_STEPS, 0, 0f);
        }
    }

    // ================================================================== Nachhall

    /** Aus dem eigenen Haus klingt die letzte eigene Runde: Schritte, Tuer, Truhe. */
    public static final class Reverb extends Scene {
        private Routine routine;
        private Vec3 last;
        private double walked;

        public Reverb(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean start() {
            if (mind.routines.isEmpty()) return cannot("no_routine");
            routine = mind.routines.get(dice.chance(0.6f) ? mind.routines.size() - 1 : dice.between(0, mind.routines.size() - 1));
            double d = routine.start().distanceTo(player.position());
            if (d < 8 || d > 52) return cannot("distance_sound");
            last = routine.start();
            mind.presence.force(PresenceState.IN_HOUSE, last);
            return true;
        }

        @Override
        protected void tick() {
            Vec3 pos = routine.positionAt(age);
            // Kommt der Spieler naeher, bricht es mitten im Schritt ab.
            if (age >= routine.ticks() || age > 900 || pos.distanceTo(player.position()) < 6.5) {
                finish();
                return;
            }
            mind.presence.moveTo(pos);
            walked += pos.subtract(last).horizontalDistance();
            last = pos;
            if (walked >= Trail.STRIDE) {
                walked = 0;
                trigger();
                Play.distantStep(player, RoutineSounds.groundAt(level, pos), pos, 0.11f);
            }
            for (Routine.Event e : routine.events()) {
                if (e.frame() * Routine.FRAME_TICKS == age - 1) {
                    trigger();
                    RoutineSounds.play(player, level, e.act(), e.pos(), 0.24f);
                }
            }
        }
    }

    // ================================================================== Nachgemacht

    /** Du schliesst eine Truhe oder Tuer und gehst weg. Kurz darauf macht es jemand noch einmal. */
    public static final class Aftersound extends Scene {
        private Routine.Act act;
        private BlockPos pos;
        private int due = -1;
        private int second = -1;

        public Aftersound(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean start() {
            return true;
        }

        @Override
        public boolean waiting() {
            return second < 0;
        }

        @Override
        public void onAct(Routine.Act a, BlockPos p) {
            if (due >= 0) return;
            if (a == Routine.Act.CONTAINER_CLOSE || a == Routine.Act.DOOR_CLOSE || a == Routine.Act.DOOR_OPEN) {
                act = a;
                pos = p;
                due = age + dice.between(120, 400);
            }
        }

        @Override
        protected void tick() {
            if (second >= 0) {
                if (age >= second) {
                    RoutineSounds.play(player, level, closing(), pos, 0.3f);
                    finish();
                }
                return;
            }
            if (age > 9600) {
                finish();
                return;
            }
            if (due < 0 || age < due) return;
            Vec3 center = Vec3.atCenterOf(pos);
            double d = center.distanceTo(player.position());
            if (d < 5 || d > 28 || Sight.sees(player, center, 60) || mind.busy() || now().danger()) {
                if (age > due + 500) due = -1;
                return;
            }
            trigger();
            mind.presence.force(PresenceState.IN_HOUSE, center);
            RoutineSounds.play(player, level, opening(), pos, 0.3f);
            second = age + dice.between(11, 28);
        }

        private Routine.Act opening() {
            return act == Routine.Act.CONTAINER_CLOSE ? Routine.Act.CONTAINER_OPEN : Routine.Act.DOOR_OPEN;
        }

        private Routine.Act closing() {
            return act == Routine.Act.CONTAINER_CLOSE ? Routine.Act.CONTAINER_CLOSE : Routine.Act.DOOR_CLOSE;
        }
    }

    // ================================================================== Falscher Ruf

    private static final Map<EntityType<?>, SoundEvent> CALLS = Map.of(
            EntityType.COW, SoundEvents.COW_AMBIENT,
            EntityType.SHEEP, SoundEvents.SHEEP_AMBIENT,
            EntityType.PIG, SoundEvents.PIG_AMBIENT,
            EntityType.CHICKEN, SoundEvents.CHICKEN_AMBIENT,
            EntityType.HORSE, SoundEvents.HORSE_AMBIENT,
            EntityType.WOLF, SoundEvents.WOLF_AMBIENT,
            EntityType.CAT, SoundEvents.CAT_AMBIENT,
            EntityType.FOX, SoundEvents.FOX_AMBIENT,
            EntityType.VILLAGER, SoundEvents.VILLAGER_AMBIENT);

    /** Etwas uebt Tierstimmen. Zu tief, und es hoert zu frueh auf. */
    public static final class WrongCall extends Scene {
        private SoundEvent sound;
        private Vec3 pos;
        private int calls;
        private int next = 1;
        private int cut = -1;

        public WrongCall(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean start() {
            List<SoundEvent> known = new ArrayList<>();
            for (Mob m : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(56, 20, 56))) {
                SoundEvent s = CALLS.get(m.getType());
                if (s != null && !known.contains(s)) known.add(s);
            }
            if (known.isEmpty()) known = List.of(SoundEvents.COW_AMBIENT, SoundEvents.SHEEP_AMBIENT, SoundEvents.PIG_AMBIENT);
            sound = known.get(dice.between(0, known.size() - 1));
            Vec3 there = mind.presence.position();
            double d = there == null ? 0 : there.distanceTo(player.position());
            pos = d >= 16 && d <= 34 ? there : Spots.open(player, 18, 30, 60, 170, false, dice);
            if (pos == null) return cannot("no_spot");
            mind.presence.force(PresenceState.WATCHES, pos);
            calls = dice.between(1, 2);
            trigger();
            return true;
        }

        @Override
        protected void tick() {
            if (cut >= 0 && age >= cut) {
                Play.stop(player, sound, SoundSource.NEUTRAL);
                cut = -1;
                if (calls <= 0) finish();
            }
            if (calls > 0 && age >= next) {
                Play.distant(player, sound, SoundSource.NEUTRAL, pos.add(0, 1, 0), 0.32f, dice.between(0.52f, 0.68f));
                calls--;
                cut = age + dice.between(12, 22);
                next = age + dice.between(80, 170);
            }
        }
    }

    // ================================================================== Stille

    /** Tiere, Regen und Musik verstummen. Nur die eigenen Schritte und Monster bleiben. */
    public static final class Hush extends Scene {
        private int length;

        public Hush(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean start() {
            length = dice.between(500, 1200);
            Net.effect(player, EffectMessage.Effect.SILENCE, length, 1f);
            trigger();
            return true;
        }

        @Override
        protected void tick() {
            if (age < length) return;
            // Meistens kommt danach nichts. Genau das ist der Punkt.
            Trail.Step step = mind.trail.behind(5);
            if (step != null && dice.chance(0.25f) && Sight.angleTo(player, step.pos()) > 70) {
                Play.step(player, step.ground(), step.pos(), 1.8f);
            }
            finish();
        }

        @Override
        protected void end() {
            Net.effect(player, EffectMessage.Effect.SILENCE, 0, 0f);
        }
    }

    // ================================================================== Klopfen

    /** Drei leise Schlaege an der Tuer. Oeffnest du, ist niemand da. Dann klopft es woanders. */
    public static final class Knocking extends Scene {
        private BlockPos door;
        private int knocks;
        private int next;
        private int waitUntil = -1;
        private int elsewhereAt = -1;

        public Knocking(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean start() {
            for (BlockPos p : mind.home.doors(level)) {
                if (closedNear(p)) {
                    door = p;
                    break;
                }
            }
            if (door == null) {
                for (BlockPos p : BlockPos.betweenClosed(player.blockPosition().offset(-12, -3, -12), player.blockPosition().offset(12, 4, 12))) {
                    if (closedNear(p)) {
                        door = p.immutable();
                        break;
                    }
                }
            }
            if (door == null) return cannot("no_closed_door");
            knocks = 3;
            next = 1;
            mind.presence.force(PresenceState.WATCHES, Vec3.atBottomCenterOf(door));
            trigger();
            return true;
        }

        private boolean closedNear(BlockPos p) {
            BlockState s = level.getBlockState(p);
            return s.getBlock() instanceof DoorBlock d && d.type().canOpenByHand() && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER
                    && !s.getValue(DoorBlock.OPEN) && p.closerToCenterThan(player.position(), 18);
        }

        @Override
        protected void tick() {
            if (knocks > 0) {
                if (age >= next) {
                    knock(Vec3.atCenterOf(door).add(0, 0.6, 0), 0.9f);
                    next = age + dice.between(8, 13);
                    if (--knocks == 0) waitUntil = age + 400;
                }
                return;
            }
            if (elsewhereAt < 0) {
                BlockState s = level.getBlockState(door);
                boolean opened = s.getBlock() instanceof DoorBlock && s.getValue(DoorBlock.OPEN);
                if (opened) elsewhereAt = age + dice.between(200, 480);
                else if (age >= waitUntil) {
                    if (dice.chance(0.4f)) elsewhereAt = age + 40;
                    else finish();
                }
            } else if (age >= elsewhereAt) {
                knock(oppositeWall(), 0.8f);
                finish();
            }
        }

        private void knock(Vec3 pos, float volume) {
            Net.whisper(player, ModRegistry.KNOCK.get(), WhisperMessage.Where.WORLD, pos, volume, dice.between(0.93f, 1.05f));
        }

        /** Die Wand auf der anderen Seite des Raums. */
        private Vec3 oppositeWall() {
            Vec3 dir = player.position().subtract(Vec3.atBottomCenterOf(door)).multiply(1, 0, 1);
            dir = dir.lengthSqr() < 0.5 ? new Vec3(1, 0, 0) : dir.normalize();
            Vec3 eye = player.getEyePosition();
            for (double d = 1; d < 12; d += 0.5) {
                Vec3 p = eye.add(dir.scale(d));
                BlockPos b = BlockPos.containing(p);
                if (!level.getBlockState(b).getCollisionShape(level, b).isEmpty()) return p;
            }
            return eye.add(dir.scale(6));
        }
    }

    // ================================================================== Unter den Dielen

    /** Etwas kratzt unter dem Fussboden. Sobald man reagiert, ist es still. */
    public static final class UnderFloor extends Scene {
        private Vec3 pos;
        private Vec3 stoodAt;
        private int length;
        private int next;
        private int lastAt = -1;

        public UnderFloor(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean start() {
            BlockPos nest = mind.arcs.nest;
            stoodAt = player.position();
            pos = nest != null && nest.closerToCenterThan(player.position(), 22) ? Vec3.atCenterOf(nest)
                    : player.position().add(dice.between(-2.5f, 2.5f), -dice.between(4f, 6.5f), dice.between(-2.5f, 2.5f));
            length = dice.between(300, 800);
            next = 1;
            mind.presence.force(PresenceState.BELOW, pos);
            trigger();
            return true;
        }

        @Override
        protected void tick() {
            if (lastAt >= 0) {
                if (age >= lastAt) {
                    // Jetzt steht es nicht mehr unter dem Boden. Eine Diele gibt nach, direkt hinter dir.
                    float yaw = player.getYRot() * Mth.DEG_TO_RAD;
                    Vec3 behind = player.position().add(Mth.sin(yaw) * 1.6, 0, -Mth.cos(yaw) * 1.6);
                    Net.whisper(player, ModRegistry.CREAK.get(), WhisperMessage.Where.WORLD, behind, 0.6f, dice.between(0.9f, 1.05f));
                    finish();
                }
                return;
            }
            boolean reacted = !player.onGround() || player.position().distanceTo(stoodAt) > 3.5;
            if (reacted) {
                if (dice.chance(0.3f)) lastAt = age + dice.between(140, 280);
                else finish();
                return;
            }
            if (age > length) {
                finish();
                return;
            }
            if (age >= next) {
                boolean knock = dice.chance(0.2f);
                Vec3 p = pos.add(dice.between(-0.8f, 0.8f), 0, dice.between(-0.8f, 0.8f));
                Net.whisper(player, knock ? ModRegistry.KNOCK.get() : ModRegistry.SCRATCH.get(), WhisperMessage.Where.WORLD, p,
                        knock ? 0.55f : 0.75f, knock ? 0.7f : dice.between(0.85f, 1.05f));
                next = age + dice.between(24, 110);
            }
        }

        @Override
        public void onBlockBroken(BlockPos p, BlockState state) {
            finish();
        }
    }

    // ================================================================== Stimme im Stein

    /** Murmeln im Fels. Graebt man darauf zu, weicht es zurueck. Gibt es das Zimmer, fuehrt es dorthin. */
    public static final class VoiceInStone extends Scene {
        private Vec3 pos;
        private int length;
        private int next;

        public VoiceInStone(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean start() {
            BlockPos room = mind.arcs.room;
            if (room != null && room.closerToCenterThan(player.position(), 80)) {
                Vec3 dir = Vec3.atCenterOf(room).subtract(player.position());
                pos = player.position().add(dir.normalize().scale(Math.min(16, dir.length())));
            } else {
                pos = Spots.inRock(player, 13, 19, dice);
            }
            if (pos == null) return cannot("no_rock");
            length = dice.between(600, 1400);
            mind.presence.force(PresenceState.BELOW, pos);
            trigger();
            return true;
        }

        @Override
        protected void tick() {
            if (age > length) {
                finish();
                return;
            }
            double d = pos.distanceTo(player.position());
            if (d < 9) {
                Vec3 away = pos.subtract(player.position()).normalize();
                Vec3 further = player.position().add(away.scale(14));
                BlockPos b = BlockPos.containing(further);
                if (!WorldGuard.loaded(level, b) || !WorldGuard.natural(level.getBlockState(b))) {
                    finish();
                    return;
                }
                pos = further;
                mind.presence.moveTo(pos);
            } else if (d > 26) {
                finish();
                return;
            }
            if (age >= next) {
                Net.whisper(player, ModRegistry.VOICE.get(), WhisperMessage.Where.WORLD, pos, 0.8f, dice.between(0.86f, 1.02f));
                next = age + dice.between(90, 190);
            }
        }
    }

    // ================================================================== Atem

    /** Wer lange still im Dunkeln steht, hoert jemanden atmen. Es hoert auf, sobald man sich bewegt. */
    public static final class Breath extends Scene {
        private boolean active;
        private boolean left;
        private int breaths;
        private int next;

        public Breath(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean start() {
            left = dice.chance(0.5f);
            breaths = dice.between(2, 4);
            return true;
        }

        @Override
        public boolean waiting() {
            return !active;
        }

        @Override
        protected void tick() {
            if (!active) {
                if (age > 4800) finish();
                else if (mind.trail.stillTicks() >= 240 && now().dark() && now().alone() && !now().danger() && !mind.busy() && !player.isSleeping()) {
                    active = true;
                    next = age;
                    trigger();
                }
                return;
            }
            if (mind.trail.movingTicks() > 0 || breaths <= 0) {
                finish();
                return;
            }
            if (age >= next) {
                Net.whisper(player, ModRegistry.BREATH.get(), left ? WhisperMessage.Where.LEFT_EAR : WhisperMessage.Where.RIGHT_EAR,
                        Vec3.ZERO, 0.5f, dice.between(0.95f, 1.03f));
                next = age + dice.between(62, 84);
                breaths--;
            }
        }
    }
}
