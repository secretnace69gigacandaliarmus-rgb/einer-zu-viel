package de.nacedev.einerzuviel.selftest;

import de.nacedev.einerzuviel.EinerZuViel;
import de.nacedev.einerzuviel.core.HorrorDirector;
import de.nacedev.einerzuviel.core.PlayerMind;
import de.nacedev.einerzuviel.event.Events;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;

/**
 * Spielt Alltag: zu Hause wirtschaften, schlafen, durch den Wald gehen, in der Hoehle graben. Die Regie laeuft
 * dabei von selbst. Gezaehlt wird, was sie daraus macht.
 */
final class Life {
    private final Run r;
    private final Site site;
    private final Site cave;
    private final Random random = new Random(11);
    private final Deque<BooleanSupplier> plan = new ArrayDeque<>();
    private int waiting;

    private PlayerMind.LogEntry seen;
    private int stage;
    private long since;
    private int events;
    private int nothing;
    private final Map<String, Integer> total = new TreeMap<>();
    private String lastEvent = "";
    private int repeats;
    private int all;
    private long lastAt = -1;
    private long shortest = Long.MAX_VALUE;
    private long longest;
    private Map<String, Integer> chest;

    Life(Run r) {
        this.r = r;
        this.site = r.site;
        this.cave = new Site(r.level, r.site.base.offset(4, 0, 120));
    }

    void build() {
        site.house();
        site.frame();
        site.armorStand();
        site.trees(site.front(18), 30);
        cave.rock(26, 22, 0);
        cave.fill(cave.at(-1, 0, -26), cave.at(1, 2, 14), Blocks.AIR.defaultBlockState());
        for (int i = 0; i < 5; i++) {
            Cow cow = EntityType.COW.create(r.level);
            Vec3 p = site.front(24 + i * 3);
            cow.moveTo(p.x + 8, p.y, p.z, i * 60f, 0);
            r.level.addFreshEntity(cow);
        }
        r.fake.player.getInventory().setItem(1, MapItem.create(r.level, r.fake.player.getBlockX(), r.fake.player.getBlockZ(), (byte) 1, true, false));
        r.fake.player.getInventory().setItem(2, new ItemStack(Items.COMPASS));
        r.fake.player.getInventory().setItem(3, new ItemStack(Items.TORCH, 64));
        chest = EventTests.contents(r);
    }

    void begin(int stage) {
        this.stage = stage;
        since = r.level.getGameTime();
        events = 0;
        nothing = 0;
        lastAt = -1;
    }

    // ------------------------------------------------------------------ Alltag

    private void walk(Vec3 to) {
        plan.add(() -> {
            r.fake.walk(0.21, to);
            return true;
        });
        plan.add(() -> r.fake.arrived());
    }

    private void pause(int ticks) {
        plan.add(() -> {
            waiting = ticks;
            return true;
        });
    }

    private void act(Runnable a) {
        plan.add(() -> {
            a.run();
            return true;
        });
    }

    private int between(int a, int b) {
        return a + random.nextInt(b - a + 1);
    }

    private void door(boolean open) {
        act(() -> {
            if (r.level.getBlockState(site.door()).getBlock() instanceof DoorBlock
                    && r.level.getBlockState(site.door()).getValue(DoorBlock.OPEN) != open) r.fake.use(site.door());
        });
        pause(4);
    }

    private void home(boolean night) {
        walk(site.front(1));
        door(true);
        walk(site.spot(4.5, 0, 6.5));
        door(false);
        for (int i = between(1, 3); i > 0; i--) {
            walk(site.spot(5.5, 0, 2.5));
            act(() -> r.fake.use(site.chest()));
            pause(between(30, 90));
            act(() -> r.fake.player.closeContainer());
            walk(site.spot(6.5, 0, 4.5));
            pause(between(20, 300));
            walk(site.spot(3.5, 0, 5.5));
            act(() -> r.fake.look(random.nextInt(360)));
            pause(between(20, 400));
        }
        if (night) {
            walk(site.spot(3.5, 0, 2.5));
            act(() -> r.fake.use(site.bed()));
            pause(3);
            act(() -> {
                if (!r.fake.player.isSleeping()) r.fake.use(site.bed());
            });
            plan.add(() -> !r.fake.player.isSleeping());
            pause(20);
        }
        walk(site.spot(4.5, 0, 6.5));
        door(true);
        walk(site.front(2));
        door(false);
    }

    private void outside() {
        for (int i = between(3, 8); i > 0; i--) {
            act(() -> r.fake.player.getInventory().selected = random.nextInt(4));
            walk(site.front(between(8, 28)).add(between(-26, 26), 0, 0));
            pause(between(5, 160));
            if (random.nextInt(4) == 0) act(() -> r.fake.look(r.fake.player.getYRot() + 150));
        }
        if (random.nextInt(3) == 0) {
            act(() -> {
                BlockPos ground = r.fake.player.blockPosition().relative(r.fake.player.getDirection(), 2).below();
                r.fake.player.getInventory().selected = 3;
                r.fake.place(new ItemStack(Items.TORCH, 40), ground);
            });
        }
    }

    private void underground() {
        // Erst auf die Mittellinie, dann zwischen den Baeumen durch
        walk(site.front(20));
        walk(cave.spot(0.5, 0, -30));
        act(() -> r.fake.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY));
        for (int i = between(3, 6); i > 0; i--) {
            int z = between(-14, 12);
            walk(cave.spot(0.5, 0, z + 0.5));
            for (int k = 0; k < 8; k++) {
                BlockPos p = cave.at(k % 2 == 0 ? 2 : -2, 1, z + k / 2 - 2);
                act(() -> r.fake.player.gameMode.destroyBlock(p));
                pause(12);
            }
            pause(between(20, 330));
        }
        walk(cave.spot(0.5, 0, -30));
        walk(site.front(20));
        // Der Berg waechst nach, sonst ist er irgendwann leer.
        act(() -> {
            for (BlockPos p : BlockPos.betweenClosed(cave.at(-2, 1, -26), cave.at(2, 1, 14))) {
                if (Math.abs(p.getX() - cave.base.getX()) == 2 && r.level.getBlockState(p).isAir()) {
                    r.level.setBlock(p, Blocks.STONE.defaultBlockState(), 2);
                }
            }
        });
    }

    void tick() {
        count();
        if (waiting > 0) {
            waiting--;
            return;
        }
        if (plan.isEmpty()) {
            boolean night = r.level.isNight();
            int dice = random.nextInt(10);
            if (night && dice < 4 || !night && dice < 3) home(night && random.nextInt(3) > 0);
            else if (dice < 7) outside();
            else underground();
        }
        for (int i = 0; i < 4 && !plan.isEmpty(); i++) {
            if (!plan.peek().getAsBoolean()) return;
            plan.poll();
            if (waiting > 0) return;
        }
    }

    // ------------------------------------------------------------------ Zaehlen

    private void count() {
        int from = seen == null ? 0 : r.mind.log.indexOf(seen) + 1;
        for (PlayerMind.LogEntry e : r.mind.log.subList(from, r.mind.log.size())) {
            seen = e;
            if (Events.byId(e.event()) == null) {
                if (e.event().equals("(nichts)")) nothing++;
                continue;
            }
            events++;
            all++;
            total.merge(e.event(), 1, Integer::sum);
            if (e.event().equals(lastEvent)) repeats++;
            lastEvent = e.event();
            if (lastAt >= 0) {
                // Der Aussetzer ist die Folge von "Es kommt naeher" und darf direkt folgen.
                if (!e.event().equals("aussetzer")) shortest = Math.min(shortest, e.time() - lastAt);
                longest = Math.max(longest, e.time() - lastAt);
            }
            lastAt = e.time();
        }
    }

    void report(double frequency) {
        double hours = (r.level.getGameTime() - since) / 72000.0;
        EinerZuViel.LOGGER.info("[Selbsttest] Alltag Phase {} bei Haeufigkeit {}: {} Ereignisse in {} h = {} pro Stunde, {} Mal absichtlich nichts, Anspannung {}",
                stage, frequency, events, String.format("%.1f", hours), String.format("%.1f", events / hours), nothing, Math.round(r.mind.tension.value()));
    }

    void verify(double frequency) {
        EinerZuViel.LOGGER.info("[Selbsttest] Alltag gesamt: {} Ereignisse, {} verschiedene, {} direkt wiederholt, Abstand {} bis {} s, Verteilung {}",
                all, total.size(), repeats, shortest / 20, longest / 20, total);
        EventTests.need(HorrorDirector.errors() == 0, "Szenen sind abgestuerzt");
        EventTests.need(all >= (frequency > 2 ? 25 : 12), "zu wenige Ereignisse: " + all);
        EventTests.need(repeats <= Math.max(1, all / 25), "zu viele direkte Wiederholungen: " + repeats);
        EventTests.need(EventTests.contents(r).equals(chest), "Truheninhalt veraendert: " + EventTests.contents(r));
        EventTests.need(EventTests.figure(r) == null, "Gestalt uebrig");
    }
}
