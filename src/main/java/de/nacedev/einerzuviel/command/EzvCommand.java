package de.nacedev.einerzuviel.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.nacedev.einerzuviel.config.Config;
import de.nacedev.einerzuviel.core.Ctx;
import de.nacedev.einerzuviel.core.HorrorDirector;
import de.nacedev.einerzuviel.core.MindStore;
import de.nacedev.einerzuviel.core.PlayerMind;
import de.nacedev.einerzuviel.core.Snapshot;
import de.nacedev.einerzuviel.core.logic.Progress;
import de.nacedev.einerzuviel.event.Events;
import de.nacedev.einerzuviel.event.HorrorEvent;
import de.nacedev.einerzuviel.event.Scene;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/**
 * /einerzuviel (kurz /ezv). Fuer Administratoren zum Einstellen und Ausprobieren, dazu
 * /einerzuviel ich an|aus fuer jeden Spieler.
 */
public final class EzvCommand {
    private EzvCommand() {}

    private interface Action {
        int run(CommandContext<CommandSourceStack> ctx, ServerPlayer player) throws CommandSyntaxException;
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        for (String name : new String[]{"einerzuviel", "ezv"}) {
            dispatcher.register(Commands.literal(name)
                    .then(Commands.literal("ich")
                            .then(Commands.literal("aus").executes(c -> optOut(c, true)))
                            .then(Commands.literal("an").executes(c -> optOut(c, false))))
                    .then(admin("status", EzvCommand::status))
                    .then(admin("protokoll", EzvCommand::protocol))
                    .then(admin("weiter", EzvCommand::resume))
                    .then(admin("reset", EzvCommand::reset))
                    .then(admin("zuhause", EzvCommand::home))
                    .then(Commands.literal("liste").requires(s -> s.hasPermission(2)).executes(EzvCommand::list))
                    .then(Commands.literal("pause").requires(s -> s.hasPermission(2))
                            .executes(c -> pause(c, self(c), 60))
                            .then(Commands.argument("minuten", IntegerArgumentType.integer(1, 100000))
                                    .executes(c -> pause(c, self(c), IntegerArgumentType.getInteger(c, "minuten")))
                                    .then(target((c, p) -> pause(c, p, IntegerArgumentType.getInteger(c, "minuten"))))))
                    .then(Commands.literal("stufe").requires(s -> s.hasPermission(2))
                            .then(Commands.argument("phase", IntegerArgumentType.integer(1, 4))
                                    .executes(c -> stage(c, self(c)))
                                    .then(target(EzvCommand::stage))))
                    .then(Commands.literal("ereignis").requires(s -> s.hasPermission(2))
                            .then(Commands.argument("name", StringArgumentType.word())
                                    .suggests((c, b) -> SharedSuggestionProvider.suggest(Events.ids(), b))
                                    .executes(c -> event(c, self(c)))
                                    .then(target(EzvCommand::event)))));
        }
    }

    private static LiteralArgumentBuilder<CommandSourceStack> admin(String name, Action action) {
        return Commands.literal(name).requires(s -> s.hasPermission(2))
                .executes(c -> action.run(c, self(c)))
                .then(target(action));
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, ?> target(Action action) {
        return Commands.argument("spieler", EntityArgument.player())
                .executes(c -> action.run(c, EntityArgument.getPlayer(c, "spieler")));
    }

    private static ServerPlayer self(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return c.getSource().getPlayerOrException();
    }

    private static PlayerMind mind(ServerPlayer p) {
        return MindStore.get(p.server).of(p.getUUID());
    }

    private static void say(CommandContext<CommandSourceStack> c, Component text) {
        c.getSource().sendSuccess(() -> text, false);
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("commands.einerzuviel." + key, args);
    }

    public static Component title(String eventId) {
        return Component.translatable("event.einerzuviel." + eventId);
    }

    // ------------------------------------------------------------------ fuer alle

    private static int optOut(CommandContext<CommandSourceStack> c, boolean out) throws CommandSyntaxException {
        ServerPlayer p = self(c);
        if (out && !Config.ALLOW_OPT_OUT.get()) {
            c.getSource().sendFailure(tr("optout.forbidden"));
            return 0;
        }
        PlayerMind mind = mind(p);
        if (out) HorrorDirector.quiet(p, mind);
        mind.optedOut = out;
        MindStore.get(p.server).setDirty();
        say(c, tr(out ? "optout.out" : "optout.in"));
        return 1;
    }

    // ------------------------------------------------------------------ fuer Administratoren

    private static int status(CommandContext<CommandSourceStack> c, ServerPlayer p) {
        PlayerMind m = mind(p);
        Snapshot s = Snapshot.probe(p, m);
        long now = p.level().getGameTime();
        Vec3 there = m.presence.position();
        say(c, tr("status.title", p.getDisplayName()).copy().withStyle(ChatFormatting.GRAY));
        say(c, tr("status.stage", m.stage(), String.format(Locale.ROOT, "%.1f", m.imitation), m.cycle + 1));
        say(c, tr("status.tension", Math.round(m.tension.value()), m.tension.resting() ? tr("status.resting") : tr("status.open"),
                Math.round(m.nerves.value() * 100)));
        say(c, tr("status.presence", Component.translatable("state.einerzuviel." + m.presence.state().name().toLowerCase(Locale.ROOT)),
                there == null ? "-" : String.valueOf(Math.round(there.distanceTo(p.position())))));
        say(c, tr("status.place", Component.translatable("place.einerzuviel." + s.place().name().toLowerCase(Locale.ROOT)), s.light(), s.danger() ? tr("status.danger") : tr("status.calm")));
        say(c, tr("status.memory", m.home.center() == null ? "-" : m.home.center().toShortString(), m.routines.size(), m.lost.size()));
        say(c, tr("status.next", Math.max(0, (m.nextBeat - now) / 20), m.pausedUntil > now ? (m.pausedUntil - now) / 1200 : 0));
        say(c, tr("status.cost", String.format(Locale.ROOT, "%.0f", HorrorDirector.averageMicros())));
        MutableComponent scenes = Component.empty();
        for (Scene x : m.scenes) {
            scenes.append(title(x.event().id())).append(x.waiting() ? " (...)  " : "  ");
        }
        if (!m.scenes.isEmpty()) say(c, tr("status.scenes", scenes));
        return m.stage();
    }

    private static int protocol(CommandContext<CommandSourceStack> c, ServerPlayer p) {
        PlayerMind m = mind(p);
        long now = p.level().getGameTime();
        if (m.log.isEmpty()) say(c, tr("protocol.empty"));
        for (PlayerMind.LogEntry e : m.log) {
            Component what = Events.byId(e.event()) != null ? title(e.event()) : Component.literal(e.event());
            say(c, tr("protocol.line", (now - e.time()) / 1200, what));
        }
        return m.log.size();
    }

    private static int list(CommandContext<CommandSourceStack> c) {
        int n = 0;
        for (HorrorEvent e : Events.all()) {
            say(c, tr("list.line", e.id(), title(e.id()), e.stage()));
            n++;
        }
        return n;
    }

    private static int event(CommandContext<CommandSourceStack> c, ServerPlayer p) {
        HorrorEvent e = Events.byId(StringArgumentType.getString(c, "name"));
        if (e == null) {
            c.getSource().sendFailure(tr("event.unknown"));
            return 0;
        }
        PlayerMind m = mind(p);
        m.snapshot = Snapshot.probe(p, m);
        HorrorDirector.quiet(p, m);
        m.lastHappened = -100000;
        String problem = HorrorDirector.launch(Ctx.of(p, m), e);
        if (problem != null) {
            c.getSource().sendFailure(tr("event.failed", title(e.id()), Component.translatable("reason.einerzuviel." + problem)));
            return 0;
        }
        boolean waiting = m.scenes.stream().anyMatch(s -> s.event() == e && s.waiting());
        say(c, tr(waiting ? "event.waiting" : "event.started", title(e.id()), Component.translatable("event.einerzuviel." + e.id() + ".hint")));
        return 1;
    }

    private static int stage(CommandContext<CommandSourceStack> c, ServerPlayer p) {
        PlayerMind m = mind(p);
        int stage = IntegerArgumentType.getInteger(c, "phase");
        m.imitation = Progress.stageStart(stage) + (stage == 4 ? 20f : 6f);
        m.pausedUntil = 0;
        m.nextBeat = Math.min(m.nextBeat, p.level().getGameTime() + 1200);
        MindStore.get(p.server).setDirty();
        say(c, tr("stage.set", stage));
        return stage;
    }

    private static int pause(CommandContext<CommandSourceStack> c, ServerPlayer p, int minutes) {
        PlayerMind m = mind(p);
        HorrorDirector.quiet(p, m);
        m.pausedUntil = p.level().getGameTime() + minutes * 1200L;
        say(c, tr("pause.set", minutes));
        return minutes;
    }

    private static int resume(CommandContext<CommandSourceStack> c, ServerPlayer p) {
        PlayerMind m = mind(p);
        m.pausedUntil = 0;
        m.nextBeat = p.level().getGameTime() + 400;
        say(c, tr("pause.over"));
        return 1;
    }

    private static int reset(CommandContext<CommandSourceStack> c, ServerPlayer p) {
        HorrorDirector.quiet(p, mind(p));
        MindStore.get(p.server).reset(p.getUUID());
        say(c, tr("reset.done"));
        return 1;
    }

    private static int home(CommandContext<CommandSourceStack> c, ServerPlayer p) {
        mind(p).home.fix(p.blockPosition());
        say(c, tr("home.set", p.blockPosition().toShortString()));
        return 1;
    }
}
