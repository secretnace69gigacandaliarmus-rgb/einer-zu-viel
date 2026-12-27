package de.nacedev.einerzuviel.event.scene;

import de.nacedev.einerzuviel.config.Config;
import de.nacedev.einerzuviel.core.Ctx;
import de.nacedev.einerzuviel.core.HorrorDirector;
import de.nacedev.einerzuviel.core.logic.Place;
import de.nacedev.einerzuviel.core.logic.PresenceState;
import de.nacedev.einerzuviel.event.Events;
import de.nacedev.einerzuviel.event.Scene;
import de.nacedev.einerzuviel.memory.Trail;
import de.nacedev.einerzuviel.net.EffectMessage;
import de.nacedev.einerzuviel.net.Net;
import de.nacedev.einerzuviel.net.WhisperMessage;
import de.nacedev.einerzuviel.presence.Spots;
import de.nacedev.einerzuviel.registry.ModRegistry;
import de.nacedev.einerzuviel.util.Play;
import de.nacedev.einerzuviel.util.Sight;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.phys.Vec3;

/**
 * Die einzige Szene mit einer Folge. Alles verstummt, dann kommen Schritte von hinten, die nicht mehr stehen
 * bleiben. Zu sehen ist nie etwas. Vier Reaktionen beenden sie: hinsehen haelt es auf, Licht vertreibt es, im
 * eigenen Haus hinter geschlossener Tuer ist man sicher, und wer sich duckt und stillhaelt, wird verschont.
 */
public final class Approach extends Scene {
    private static final int MAX_AGE = 1000;
    private static final double TOUCH = 1.7;
    /** Schnellstes Tempo in Bloecken pro Tick: etwas schneller als Gehen, langsamer als Rennen. */
    private static final double TOP_SPEED = 0.225;

    private Vec3 pos;
    private double stride;
    private int hesitate;
    private int inLight;
    private int atHome;
    private int humble;
    private boolean warned;

    public Approach(Ctx ctx) {
        super(ctx);
    }

    @Override
    protected boolean start() {
        Trail.Step step = mind.trail.behind(18);
        if (step != null && step.pos().distanceTo(player.position()) > 11) pos = step.pos();
        else pos = Spots.open(player, 14, 20, 125, 180, Spots.Visible.NOTHING, dice);
        if (pos == null) return cannot("nothing_behind");
        hesitate = 70;
        Net.effect(player, EffectMessage.Effect.SILENCE, MAX_AGE + 40, 1f);
        Net.whisper(player, ModRegistry.PRESSURE.get(), WhisperMessage.Where.HEAD, Vec3.ZERO, 0.5f, 1f);
        mind.presence.force(PresenceState.APPROACHES, pos);
        trigger();
        return true;
    }

    @Override
    protected void tick() {
        if (age > MAX_AGE) {
            retreat();
            return;
        }
        double distance = pos.distanceTo(player.position());
        if (distance > 46 || defended(distance)) {
            retreat();
            return;
        }
        // Solange der Spieler in seine Richtung schaut, bewegt es sich nicht.
        if (Sight.angleTo(player, pos.add(0, 1.2, 0)) < 62) {
            hesitate = Math.max(hesitate, dice.between(12, 32));
            return;
        }
        if (hesitate-- > 0) return;
        if (humble > 0 && distance < 2.6) return;

        double speed = Math.min(TOP_SPEED, 0.105 + age * 0.00017);
        Vec3 way = player.position().subtract(pos).multiply(1, 0, 1);
        if (way.length() > 0.01) way = way.normalize().scale(Math.min(speed, way.length()));
        Vec3 next = pos.add(way);
        BlockPos floor = Spots.nearestFloor(level, Mth.floor(next.x), Mth.floor(pos.y), Mth.floor(next.z));
        double y = floor != null && Math.abs(floor.getY() - pos.y) <= 3 ? floor.getY() : Mth.lerp(0.2, pos.y, player.getY());
        pos = new Vec3(next.x, y, next.z);
        mind.presence.moveTo(pos);
        stride += way.length();
        if (stride >= Trail.STRIDE) {
            stride = 0;
            Play.step(player, RoutineSounds.groundAt(level, pos), pos, 2.4f);
        }
        // Hoerbare Warnung: Jetzt ist es fast da. Danach bleiben noch etwa zwei Sekunden zum Reagieren.
        if (distance > 9) warned = false;
        if (distance < 6 && !warned) {
            warned = true;
            Net.whisper(player, ModRegistry.WHISPER.get(), WhisperMessage.Where.WORLD, pos.add(0, 1.5, 0), 0.7f, dice.between(0.92f, 1.02f));
        }
        if (distance < TOUCH) touch();
    }

    /** Vier Arten von Gegenwehr. */
    private boolean defended(double distance) {
        inLight = level.getBrightness(LightLayer.BLOCK, player.blockPosition()) >= 9 ? inLight + 1 : Math.max(0, inLight - 1);
        if (inLight > 60) return true;

        atHome = now().place() == Place.HOME && now().indoors() && doorsClosed() ? atHome + 1 : 0;
        if (atHome > 30) return true;

        humble = player.isCrouching() && mind.trail.stillTicks() > 8 ? humble + 1 : 0;
        if (humble > 80 && distance < 9 || humble > 170) {
            Net.whisper(player, ModRegistry.BREATH.get(), dice.chance(0.5f) ? WhisperMessage.Where.LEFT_EAR : WhisperMessage.Where.RIGHT_EAR,
                    Vec3.ZERO, 0.6f, 0.95f);
            mind.presence.irritate(-1f);
            mind.learn(2f);
            return true;
        }
        return false;
    }

    private boolean doorsClosed() {
        for (BlockPos p : mind.home.doors(level)) {
            if (p.closerToCenterThan(player.position(), 16) && level.getBlockState(p).getValue(DoorBlock.OPEN)) return false;
        }
        return true;
    }

    private void touch() {
        finish();
        if (Config.BLACKOUTS.get() && !now().danger()) {
            HorrorDirector.launch(Ctx.of(player, mind), Events.BLACKOUT);
        }
    }

    private void retreat() {
        finish();
    }

    @Override
    protected void end() {
        Net.effect(player, EffectMessage.Effect.SILENCE, 0, 0f);
        mind.presence.rest();
    }
}
