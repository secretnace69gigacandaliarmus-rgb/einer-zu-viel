package de.nacedev.einerzuviel.event.scene;

import de.nacedev.einerzuviel.core.Ctx;
import de.nacedev.einerzuviel.core.logic.PresenceState;
import de.nacedev.einerzuviel.event.Scene;
import de.nacedev.einerzuviel.memory.Routine;
import de.nacedev.einerzuviel.memory.Trail;
import de.nacedev.einerzuviel.net.EffectMessage;
import de.nacedev.einerzuviel.net.Net;
import de.nacedev.einerzuviel.net.WhisperMessage;
import de.nacedev.einerzuviel.presence.PresenceEntity;
import de.nacedev.einerzuviel.presence.Spots;
import de.nacedev.einerzuviel.registry.ModRegistry;
import de.nacedev.einerzuviel.util.Sight;
import de.nacedev.einerzuviel.util.WorldGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/**
 * Sichtungen. Grundregel: Am besten ist die Gestalt weg, waehrend niemand hinschaut. Muss sie vor den Augen des
 * Spielers gehen, tritt sie hinter etwas. Nur wenn beides nicht geht, blendet sie schnell aus.
 */
public final class SightScenes {
    private SightScenes() {}

    /** Gemeinsames fuer alle Szenen mit sichtbarer Gestalt. */
    private abstract static class Figure extends Scene {
        protected PresenceEntity body;

        Figure(Ctx ctx) {
            super(ctx);
        }

        protected final void show(Vec3 pos, PresenceState state) {
            mind.presence.force(state, pos);
            body = mind.presence.appear(player, mind, pos, dice);
        }

        protected final Vec3 head() {
            return body.position().add(0, 1.55, 0);
        }

        protected final double angle() {
            return Sight.angleTo(player, head());
        }

        protected final boolean clear() {
            return Sight.clear(level, player.getEyePosition(), head(), player);
        }

        protected final double distance() {
            return body.position().distanceTo(player.position());
        }

        /** Sofort weg, wenn es niemand sieht, sonst schnell ausblenden. */
        protected final void vanish() {
            boolean seen = body != null && angle() < Sight.SCREEN && clear();
            mind.presence.dissolve(seen);
            finish();
        }

        @Override
        protected void end() {
            mind.presence.dissolve(false);
        }
    }

    /**
     * Eine Gestalt, die einen glaubwuerdigen Platz braucht. Gibt es gerade keinen, wartet sie eine Weile, bis
     * der Spieler an einer passenden Stelle vorbeikommt.
     */
    private abstract static class Sighting extends Figure {
        private static final int PATIENCE = 1500;
        private static final int LOOK_EVERY = 30;
        private boolean placed;
        private int placedAt;

        Sighting(Ctx ctx) {
            super(ctx);
        }

        /** Sucht einen Platz und laesst die Gestalt erscheinen. @return null bei Erfolg, sonst der Grund */
        @Nullable
        protected abstract String place();

        protected abstract void act();

        /** Ticks, seit die Gestalt da ist. */
        protected final int shown() {
            return age - placedAt;
        }

        @Override
        protected final boolean start() {
            String problem = place();
            placed = problem == null;
            return placed || !onDemand() || cannot(problem);
        }

        @Override
        public final boolean waiting() {
            return !placed;
        }

        @Override
        protected final void tick() {
            if (placed) {
                act();
            } else if (age > PATIENCE) {
                finish();
            } else if (age % LOOK_EVERY == 0 && calm() && stillFits() && place() == null) {
                placed = true;
                placedAt = age;
            }
        }
    }

    // ================================================================== Am Waldrand

    /** Halb hinter einem Stamm. Sieht man hin, tritt sie ganz dahinter. */
    public static final class TreeLine extends Sighting {
        private Spots.Tree tree;
        private int looked;
        private int needed;
        private int retreat = -1;

        public TreeLine(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected String place() {
            tree = Spots.tree(player, 16, 38, dice);
            if (tree == null) return "no_tree";
            show(tree.peek(), PresenceState.WATCHES);
            needed = dice.between(14, 50);
            return null;
        }

        @Override
        protected void act() {
            if (retreat >= 0) {
                float t = Math.min(1f, retreat++ / 7f);
                Vec3 pos = tree.peek().lerp(tree.hidden(), t);
                body.place(pos, PresenceEntity.yawTo(tree.peek(), tree.hidden()));
                if (retreat > 12) {
                    mind.presence.dissolve(false);
                    finish();
                }
                return;
            }
            body.place(tree.peek(), PresenceEntity.yawTo(tree.peek(), player.position()));
            double angle = angle();
            boolean clear = clear();
            if (angle < 30 && clear) trigger();
            if (angle < 12 && clear) looked++;
            if (looked >= needed || distance() < 12) {
                retreat = 0;
                trigger();
                if (dice.chance(0.5f)) {
                    Net.whisper(player, ModRegistry.RUSTLE.get(), WhisperMessage.Where.WORLD, body.position().add(0, 0.6, 0), 0.6f, dice.between(0.85f, 1f));
                }
            } else if (shown() > 900) {
                vanish();
            }
        }
    }

    // ================================================================== Augenwinkel

    /** Ein Umriss am Rand des Bildes. Weg, bevor man ihn scharf sieht. */
    public static final class EyeCorner extends Sighting {
        public EyeCorner(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected String place() {
            Vec3 pos = Spots.open(player, 8, 16, 31, 42, Spots.Visible.HEAD, dice);
            if (pos == null) return "no_corner";
            show(pos, PresenceState.FOLLOWS);
            trigger();
            return null;
        }

        @Override
        protected void act() {
            body.place(body.position(), PresenceEntity.yawTo(body.position(), player.position()));
            double angle = angle();
            if (angle < 23 || angle > 80 || shown() > 110) {
                mind.presence.dissolve(false);
                finish();
            }
        }
    }

    // ================================================================== Auf dem Huegel

    /** Jemand steht auf dem Kamm. Starrt man, dreht er sich um und geht auf der anderen Seite hinunter. */
    public static final class Ridge extends Sighting {
        private Vec3 pos;
        private int stared;
        private int patience;
        private int leaving = -1;
        private int hidden;

        public Ridge(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected String place() {
            pos = Spots.ridge(player, 45, 110, dice);
            if (pos == null) pos = Spots.open(player, 42, 76, 8, 55, Spots.Visible.HEAD, dice);
            if (pos == null) return "no_ridge";
            patience = dice.between(60, 130);
            show(pos, PresenceState.WATCHES);
            return null;
        }

        @Override
        protected void act() {
            boolean clear = clear();
            if (leaving >= 0) {
                leaving++;
                Vec3 away = pos.subtract(player.position()).multiply(1, 0, 1).normalize().scale(0.12);
                Vec3 next = pos.add(away);
                BlockPos floor = Spots.nearestFloor(level, Mth.floor(next.x), Mth.floor(pos.y), Mth.floor(next.z));
                double y = floor == null || Math.abs(floor.getY() - pos.y) > 2.5 ? pos.y : pos.y + Mth.clamp(floor.getY() - pos.y, -0.3, 0.3);
                pos = new Vec3(next.x, y, next.z);
                body.setStaring(leaving < 26);
                body.place(pos, PresenceEntity.yawTo(Vec3.ZERO, away));
                hidden = clear ? 0 : hidden + 1;
                if (hidden > 5 || leaving > 240) vanish();
                return;
            }
            body.place(pos, PresenceEntity.yawTo(pos, player.position()));
            double angle = angle();
            if (clear && angle < 25) trigger();
            if (clear && angle < 8) stared++;
            if (stared > patience || distance() < 32) leaving = 0;
            else if (shown() > 1200) vanish();
        }
    }

    // ================================================================== Der Gruss

    /**
     * Sie macht nach, was du tust: ducken, springen, zur Seite gehen. Erst mit Verzoegerung, spaeter fast
     * gleichzeitig. Wer gruesst (zweimal ducken), hat eine Weile Ruhe, aber es lernt schneller.
     */
    public static final class Greeting extends Sighting {
        private record Moment(boolean crouch, double hop, Vec3 move) {}

        private final ArrayDeque<Moment> delayed = new ArrayDeque<>();
        private Vec3 pos;
        private Vec3 lastPlayer;
        private double groundY;
        private int delay;
        private int length;
        private int bows;
        private boolean wasCrouching;
        private boolean greeted;
        private int away;

        public Greeting(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected String place() {
            pos = Spots.open(player, 22, 40, 6, 42, Spots.Visible.WHOLE, dice);
            if (pos == null) return "no_open";
            delay = mind.stage() >= 4 ? 4 : 13;
            length = dice.between(400, 900);
            lastPlayer = player.position();
            groundY = player.getY();
            show(pos, PresenceState.WATCHES);
            return null;
        }

        @Override
        protected void act() {
            boolean crouch = player.isCrouching();
            if (player.onGround()) groundY = player.getY();
            delayed.addLast(new Moment(crouch, Mth.clamp(player.getY() - groundY, 0, 1.4), player.position().subtract(lastPlayer)));
            lastPlayer = player.position();
            if (crouch && !wasCrouching) bows++;
            wasCrouching = crouch;

            Moment m = delayed.size() > delay ? delayed.removeFirst() : new Moment(false, 0, Vec3.ZERO);
            step(m.move());
            body.setCrouching(m.crouch());
            body.place(pos.add(0, m.hop(), 0), PresenceEntity.yawTo(pos, player.position()));

            double angle = angle();
            boolean visible = angle < 40 && clear();
            if (visible) trigger();
            if (visible && bows >= 2 && !greeted) {
                greeted = true;
                mind.habits.greetings++;
                mind.learn(1.5f);
                mind.presence.irritate(-0.6f);
                mind.nextBeat = Math.max(mind.nextBeat, level.getGameTime() + 7200);
                length = Math.min(length, shown() + 160);
            }
            if (distance() < 13) {
                // Wer auf sie zurennt, verjagt sie, aber das merkt sie sich.
                mind.presence.irritate(greeted ? 0f : 0.3f);
                vanish();
                return;
            }
            away = angle > 62 ? away + 1 : 0;
            if (wasTriggered() && away > 30 || shown() > length + 240) vanish();
            else if (shown() > length && angle > 45) vanish();
        }

        /** Wie ein Spiegelbild: seitlich in dieselbe Richtung, vor und zurueck umgekehrt. */
        private void step(Vec3 move) {
            if (move.horizontalDistanceSqr() < 1.0e-5) return;
            Vec3 line = player.position().subtract(pos).multiply(1, 0, 1).normalize();
            double forward = move.dot(line);
            Vec3 next = pos.add(move.x - 2 * forward * line.x, 0, move.z - 2 * forward * line.z);
            BlockPos floor = Spots.nearestFloor(level, Mth.floor(next.x), Mth.floor(pos.y), Mth.floor(next.z));
            if (floor == null || Math.abs(floor.getY() - pos.y) > 1.3) return;
            pos = new Vec3(next.x, floor.getY(), next.z);
        }
    }

    // ================================================================== Am Fenster

    /** Jemand steht dicht hinter der Scheibe und weicht aus, sobald man hinsieht. */
    public static final class AtWindow extends Sighting {
        private Spots.Window window;
        private Vec3 escape;
        private int looked;
        private int needed;
        private int leaving = -1;
        private boolean tapped;

        public AtWindow(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected String place() {
            window = Spots.window(player, dice);
            if (window == null) return "no_window";
            needed = dice.between(7, 16);
            show(window.stand(), PresenceState.WATCHES);
            return null;
        }

        @Override
        protected void act() {
            if (leaving >= 0) {
                float t = Math.min(1f, leaving++ / 5f);
                body.setCrouching(escape.y < window.stand().y);
                body.place(window.stand().lerp(escape, t), body.getYRot());
                if (leaving > 9) {
                    mind.presence.dissolve(false);
                    finish();
                }
                return;
            }
            body.place(window.stand(), PresenceEntity.yawTo(window.stand(), player.position()));
            double angle = angle();
            boolean clear = clear();
            if (angle < 50 && clear) trigger();
            if (angle < 15 && clear) looked++;
            if (looked >= needed) {
                escape = Spots.escape(player, window);
                if (escape == null) vanish();
                else leaving = 0;
            } else if (!tapped && shown() > 160 && !wasTriggered()) {
                // Er hat es nicht bemerkt. Ein Fingerknoechel an der Scheibe hilft nach.
                tapped = true;
                Net.whisper(player, ModRegistry.KNOCK.get(), WhisperMessage.Where.WORLD, Vec3.atCenterOf(window.glass()), 0.4f, 1.7f);
            } else if (shown() > 460) {
                vanish();
            }
        }
    }

    // ================================================================== Die Probe

    /** Im eigenen Haus geht jemand deine aufgezeichnete Runde. Der Kopf bleibt die ganze Zeit auf dich gerichtet. */
    public static final class Rehearsal extends Figure {
        private Routine routine;
        private Vec3 last;
        private double walked;
        private int reachUntil;
        private final Map<BlockPos, BlockState> doors = new HashMap<>();

        public Rehearsal(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean start() {
            if (mind.routines.isEmpty()) return cannot("no_routine");
            routine = mind.routines.get(mind.routines.size() - 1);
            double d = routine.start().distanceTo(player.position());
            if (d < 6 || d > 48) return cannot("distance_view");
            last = routine.start();
            show(last, PresenceState.IN_HOUSE);
            return true;
        }

        @Override
        protected void tick() {
            Vec3 pos = routine.positionAt(age);
            Vec3 move = pos.subtract(last);
            last = pos;
            body.setCrouching(routine.crouchingAt(age));
            body.setReaching(age < reachUntil);
            body.place(pos, routine.yawAt(age));

            boolean visible = clear() && angle() < 55;
            if (visible) trigger();
            walked += move.horizontalDistance();
            if (walked >= Trail.STRIDE) {
                walked = 0;
                if (distance() < 24) de.nacedev.einerzuviel.util.Play.distantStep(player, RoutineSounds.groundAt(level, pos), pos, 0.07f);
            }
            for (Routine.Event e : routine.events()) {
                if (e.frame() * Routine.FRAME_TICKS != age) continue;
                reachUntil = age + 9;
                RoutineSounds.play(player, level, e.act(), e.pos(), 0.2f);
                if (e.act() == Routine.Act.DOOR_OPEN || e.act() == Routine.Act.DOOR_CLOSE) swing(e.pos(), e.act() == Routine.Act.DOOR_OPEN);
            }
            if (age >= routine.ticks() || age > 960 || distance() < 6 || now().indoors()) vanish();
        }

        /** Die echte Tuer bewegt sich mit, am Ende steht sie wieder wie vorher. */
        private void swing(BlockPos p, boolean open) {
            if (!WorldGuard.allowed(level) || !WorldGuard.loaded(level, p)) return;
            BlockState s = level.getBlockState(p);
            if (!(s.getBlock() instanceof DoorBlock) || s.getValue(DoorBlock.OPEN) == open) return;
            doors.putIfAbsent(p, s);
            level.setBlock(p, s.setValue(DoorBlock.OPEN, open), Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE);
        }

        @Override
        protected void end() {
            super.end();
            doors.forEach((p, before) -> {
                BlockState s = level.getBlockState(p);
                if (s.is(before.getBlock())) {
                    level.setBlock(p, s.setValue(DoorBlock.OPEN, before.getValue(DoorBlock.OPEN)), Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE);
                }
            });
        }
    }

    // ================================================================== Der stille Schreck

    /** Ein Drittel einer Sekunde steht es direkt vor dir. Ohne jeden Ton. Danach ist alles normal. */
    public static final class SilentFright extends Figure {
        private int shown = -1;

        public SilentFright(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean start() {
            return true;
        }

        @Override
        public boolean waiting() {
            return shown < 0;
        }

        @Override
        public void onAct(Routine.Act act, BlockPos pos) {
            if (act == Routine.Act.CONTAINER_CLOSE) strike();
        }

        @Override
        public void onTurnedAround() {
            if (dice.chance(0.35f)) strike();
        }

        private void strike() {
            if (shown >= 0 || age < 100 || !calm() || !now().dark() && !now().night()) return;
            float yaw = (player.getYRot() + dice.between(-14f, 14f)) * Mth.DEG_TO_RAD;
            Vec3 dir = new Vec3(-Mth.sin(yaw), 0, Mth.cos(yaw));
            for (double d = 2.4; d <= 3.4; d += 0.5) {
                Vec3 p = player.position().add(dir.scale(d));
                BlockPos floor = Spots.nearestFloor(level, Mth.floor(p.x), player.getBlockY(), Mth.floor(p.z));
                if (floor == null || Math.abs(floor.getY() - player.getY()) > 1.1) continue;
                Vec3 spot = new Vec3(p.x, floor.getY(), p.z);
                if (!Sight.clear(level, player.getEyePosition(), spot.add(0, 1.55, 0), player)) continue;
                shown = 0;
                Net.effect(player, EffectMessage.Effect.SILENCE, 26, 2f);
                show(spot, PresenceState.WATCHES);
                trigger();
                return;
            }
        }

        @Override
        protected void tick() {
            if (shown < 0) {
                if (age > 12000) finish();
                return;
            }
            body.place(body.position(), PresenceEntity.yawTo(body.position(), player.position()));
            if (++shown > 6) {
                mind.presence.dissolve(false);
                finish();
            }
        }
    }
}
