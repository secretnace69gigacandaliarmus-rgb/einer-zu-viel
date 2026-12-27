package de.nacedev.einerzuviel.event;

import de.nacedev.einerzuviel.core.Ctx;
import de.nacedev.einerzuviel.core.logic.PresenceState;

import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Beschreibung eines Ereignisses. Der Ablauf selbst steckt in der {@link Scene}.
 *
 * @param group     Gruppe fuer den Wiederholungsschutz (ton, luege, spur, gestalt, welt, gefahr)
 * @param stage     ab dieser Phase moeglich
 * @param weight    relative Wahrscheinlichkeit
 * @param cooldown  Sperrzeit in Minecraft-Tagen
 * @param tension   wie stark es die Anspannung erhoeht
 * @param states    Zustaende des Wesens, in denen es passt (leer = ueberall)
 * @param once      nur einmal pro Durchlauf
 */
public record HorrorEvent(String id, String group, int stage, float weight, float cooldown, float tension,
                          Set<PresenceState> states, boolean once, Predicate<Ctx> condition, Function<Ctx, Scene> scene) {

    public long cooldownTicks() {
        return (long) (cooldown * 24000f);
    }

    public boolean possible(Ctx ctx) {
        if (ctx.mind().stage() < stage) return false;
        if (!states.isEmpty() && !states.contains(ctx.mind().presence.state())) return false;
        if (once && ctx.mind().seen(id).thisCycle) return false;
        return condition.test(ctx);
    }
}
