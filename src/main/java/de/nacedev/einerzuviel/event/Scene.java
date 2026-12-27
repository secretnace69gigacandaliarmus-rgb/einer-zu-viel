package de.nacedev.einerzuviel.event;

import de.nacedev.einerzuviel.core.Ctx;
import de.nacedev.einerzuviel.core.PlayerMind;
import de.nacedev.einerzuviel.core.Snapshot;
import de.nacedev.einerzuviel.core.logic.Dice;
import de.nacedev.einerzuviel.memory.Routine;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;

/**
 * Ein laufendes Ereignis. Manche Szenen sind zuerst nur vorgemerkt ({@link #waiting()}) und warten darauf,
 * dass der Spieler etwas Bestimmtes tut. Erst {@link #trigger()} zaehlt als "passiert".
 * {@link #end()} wird immer aufgerufen, auch bei Fehlern, Tod oder Abmeldung.
 */
public abstract class Scene {
    protected final ServerPlayer player;
    protected final ServerLevel level;
    protected final PlayerMind mind;
    protected final Dice dice;
    protected int age;
    private HorrorEvent event;
    private boolean done;
    private boolean closed;
    private boolean triggered;
    private boolean onDemand;
    private String problem;

    protected Scene(Ctx ctx) {
        this.player = ctx.player();
        this.level = ctx.level();
        this.mind = ctx.mind();
        this.dice = ctx.dice();
    }

    // ------------------------------------------------------------------ von der Regie benutzt

    /** @param onDemand per Befehl gestartet: lieber sofort den Grund melden als auf eine Gelegenheit warten */
    public final boolean begin(HorrorEvent event, boolean onDemand) {
        this.event = event;
        this.onDemand = onDemand;
        return start();
    }

    public final void run() {
        age++;
        tick();
    }

    public final void close() {
        if (closed) return;
        closed = true;
        done = true;
        end();
    }

    public final boolean isDone() {
        return done;
    }

    public final HorrorEvent event() {
        return event;
    }

    public final boolean wasTriggered() {
        return triggered;
    }

    /** Vorgemerkt, aber noch nicht eingetreten. */
    public final boolean isArmed() {
        return waiting() && !triggered;
    }

    @Nullable
    public final String problem() {
        return problem;
    }

    // ------------------------------------------------------------------ vom Ereignis umgesetzt

    /** @return false, wenn es hier und jetzt nicht geht (dann {@link #cannot} benutzen) */
    protected abstract boolean start();

    protected abstract void tick();

    /** Aufraeumen. Wird genau einmal aufgerufen. */
    protected void end() {
    }

    /** Wartet noch auf den Spieler und stoert andere Ereignisse nicht. */
    public boolean waiting() {
        return false;
    }

    /** Bricht ab, sobald der Spieler in echter Gefahr ist. */
    public boolean yieldsToDanger() {
        return true;
    }

    // ------------------------------------------------------------------ Meldungen aus dem Spiel

    /** Der Spieler hat eine Tuer, Truhe usw. benutzt. */
    public void onAct(Routine.Act act, BlockPos pos) {
    }

    /** Der Spieler klickt auf sein Bett. @return true, um das Schlafen dieses Mal zu verhindern */
    public boolean onBed(BlockPos pos) {
        return false;
    }

    public void onBlockBroken(BlockPos pos, BlockState state) {
    }

    public void onTurnedAround() {
    }

    // ------------------------------------------------------------------ Hilfen

    protected final Snapshot now() {
        return mind.snapshot;
    }

    protected final boolean onDemand() {
        return onDemand;
    }

    /** Gelten die Bedingungen des Ereignisses immer noch? */
    protected final boolean stillFits() {
        return event.condition().test(Ctx.of(player, mind));
    }

    /** Guter Moment fuer ein vorgemerktes Ereignis: keine Gefahr, nichts anderes laeuft oder lief gerade eben. */
    protected final boolean calm() {
        return !mind.snapshot.danger() && mind.calm(level.getGameTime());
    }

    protected final void trigger() {
        if (triggered) return;
        triggered = true;
        long now = level.getGameTime();
        mind.remember(event, now);
        // Ein Ereignis, das lange vorgemerkt war, soll nicht direkt vor dem naechsten liegen.
        if (age > 40) mind.nextBeat = Math.max(mind.nextBeat, now + dice.between(1400, 3200));
    }

    protected final void finish() {
        done = true;
    }

    /** @param reason Schluessel fuer reason.einerzuviel.* in den Sprachdateien */
    protected final boolean cannot(String reason) {
        problem = reason;
        return false;
    }
}
