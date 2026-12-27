package de.nacedev.einerzuviel.selftest;

import de.nacedev.einerzuviel.EinerZuViel;
import de.nacedev.einerzuviel.config.Config;
import de.nacedev.einerzuviel.core.Ctx;
import de.nacedev.einerzuviel.core.logic.Dice;
import de.nacedev.einerzuviel.core.logic.PresenceState;
import de.nacedev.einerzuviel.event.scene.RoomTemplate;
import de.nacedev.einerzuviel.net.EffectMessage.Effect;
import de.nacedev.einerzuviel.net.WhisperMessage.Where;
import de.nacedev.einerzuviel.presence.PresenceEntity;
import de.nacedev.einerzuviel.presence.Spots;
import de.nacedev.einerzuviel.registry.ModRegistry;
import de.nacedev.einerzuviel.util.Sight;
import de.nacedev.einerzuviel.util.WorldGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FlowerPotBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Jedes einzelne Ereignis im echten Spiel: Tritt es ein, sieht und klingt es wie geplant, hoert es wieder auf? */
@GameTestHolder(EinerZuViel.MODID)
@PrefixGameTestTemplate(false)
public class EventTests {
    static final String EMPTY = "empty";
    static final int LONG = 4_000_000;

    // ------------------------------------------------------------------ Hilfen

    static PresenceEntity figure(Run r) {
        List<PresenceEntity> list = r.level.getEntitiesOfClass(PresenceEntity.class, new AABB(r.site.base).inflate(260, 120, 260), e -> !e.isRemoved());
        return list.isEmpty() ? null : list.get(0);
    }

    static Map<String, Integer> contents(Run r) {
        Map<String, Integer> m = new TreeMap<>();
        if (r.level.getBlockEntity(r.site.chest()) instanceof ChestBlockEntity box) {
            for (int i = 0; i < box.getContainerSize(); i++) add(m, box.getItem(i));
        }
        return m;
    }

    static Map<String, Integer> inventory(Run r) {
        Map<String, Integer> m = new TreeMap<>();
        r.fake.player.getInventory().items.forEach(s -> add(m, s));
        return m;
    }

    private static void add(Map<String, Integer> m, ItemStack s) {
        if (!s.isEmpty()) m.merge(s.getItem() + "", s.getCount(), Integer::sum);
    }

    static ItemEntity lying(Run r, Item item, Vec3 near, double radius) {
        List<ItemEntity> list = r.level.getEntitiesOfClass(ItemEntity.class, new AABB(near, near).inflate(radius), e -> e.isAlive() && e.getItem().is(item));
        return list.isEmpty() ? null : list.get(0);
    }

    /** Laeuft 114 Ticks, steht 76 Ticks, immer hin und her. */
    static void strollAndStop(Run r) {
        int[] t = {0};
        r.each(() -> {
            int phase = t[0]++;
            if (phase % 190 == 0) {
                double dir = phase / 190 % 2 == 0 ? 24 : -24;
                r.fake.walk(0.21, r.fake.player.position().add(0, 0, dir));
            }
        });
    }

    static void need(boolean ok, String what) {
        if (!ok) throw new IllegalStateException(what);
    }

    // ------------------------------------------------------------------ Geraeusche

    @GameTest(template = EMPTY, batch = "schritt", timeoutTicks = LONG)
    public static void schritt(GameTestHelper h) {
        Run r = new Run(h, "Ein Schritt zu viel");
        r.join(r.site.front(60), 0f, 1);
        strollAndStop(r);
        r.idle(120).then(() -> r.fake.forget()).launch("schritt").happens("schritt", 1500).ends("schritt", 4000)
                .then(() -> {
                    List<Fake.Heard> steps = r.fake.steps();
                    need(!steps.isEmpty(), "kein Schritt zu hoeren");
                    for (Fake.Heard s : steps) {
                        need(s.angle() > 50, "Schritt kam von vorn, Winkel " + s.angle());
                        need(s.distance() > 1.5 && s.distance() < 11, "Schritt in falscher Entfernung " + s.distance());
                    }
                }).go();
    }

    @GameTest(template = EMPTY, batch = "versatz", timeoutTicks = LONG)
    public static void versatz(GameTestHelper h) {
        Run r = new Run(h, "Versatz");
        r.join(r.site.front(60), 0f, 2);
        strollAndStop(r);
        r.launch("versatz").idle(5).check("Schritt-Echo ist an", () -> r.fake.felt(Effect.ECHO_STEPS, true))
                .ends("versatz", 1000).idle(3).check("Schritt-Echo ist aus", () -> r.fake.felt(Effect.ECHO_STEPS, false)).go();
    }

    @GameTest(template = EMPTY, batch = "nachhall", timeoutTicks = LONG)
    public static void nachhall(GameTestHelper h) {
        Run r = new Run(h, "Nachhall");
        r.join(r.site.front(16), 180f, 2).then(() -> {
            r.site.house();
            r.site.known(r);
            r.site.routine(r);
        }).idle(5).then(() -> r.fake.forget()).launch("nachhall").ends("nachhall", 1000).idle(2).then(() -> {
            long near = r.fake.steps().stream().filter(s -> s.pos().distanceTo(r.site.spot(4.5, 0, 4.5)) < 7).count();
            need(near >= 4, "zu wenige Schritte im Haus: " + near);
            need(r.fake.heard(SoundEvents.WOODEN_DOOR_OPEN), "Tuer nicht zu hoeren");
            need(r.fake.heard(SoundEvents.CHEST_OPEN) && r.fake.heard(SoundEvents.CHEST_CLOSE), "Truhe nicht zu hoeren");
            need(r.mind.presence.state() == PresenceState.IN_HOUSE, "Das Wesen ist nicht im Haus");
        }).launch("nachhall").idle(20).then(() -> r.fake.walk(0.5, r.site.front(0.5)))
                .until("bricht ab, wenn man naeher kommt", 80, () -> !r.running("nachhall")).go();
    }

    @GameTest(template = EMPTY, batch = "nachgemacht", timeoutTicks = LONG)
    public static void nachgemacht(GameTestHelper h) {
        Run r = new Run(h, "Nachgemacht");
        r.join(r.site.spot(5.5, 0, 3.5), 180f, 1).then(() -> {
            r.site.house();
            r.site.known(r);
        }).launch("nachgemacht").then(() -> r.fake.use(r.site.chest())).idle(20)
                .check("Truhe ist offen", () -> r.fake.player.containerMenu != r.fake.player.inventoryMenu)
                .then(() -> {
                    r.fake.player.closeContainer();
                    r.fake.put(r.site.front(7), 0f);
                }).idle(12).then(() -> r.fake.forget()).happens("nachgemacht", 500).ends("nachgemacht", 40).idle(2).then(() -> {
                    need(r.fake.all(SoundEvents.CHEST_OPEN).size() == 1 && r.fake.all(SoundEvents.CHEST_CLOSE).size() == 1, "Auf und Zu erwartet");
                    need(r.fake.all(SoundEvents.CHEST_OPEN).get(0).pos().distanceTo(Vec3.atCenterOf(r.site.chest())) < 1, "falscher Ort");
                }).go();
    }

    @GameTest(template = EMPTY, batch = "ruf", timeoutTicks = LONG)
    public static void ruf(GameTestHelper h) {
        Run r = new Run(h, "Falscher Ruf");
        r.join(r.site.front(60), 0f, 1).then(() -> {
            for (int i = 0; i < 4; i++) {
                Cow cow = EntityType.COW.create(r.level);
                Vec3 p = r.site.front(66 + i * 2);
                cow.moveTo(p.x, p.y, p.z, 0, 0);
                r.level.addFreshEntity(cow);
            }
        }).idle(3).launch("ruf").ends("ruf", 600).idle(2).then(() -> {
            List<Fake.Heard> wrong = r.fake.all(SoundEvents.COW_AMBIENT).stream().filter(s -> s.pitch() < 0.7f).toList();
            need(!wrong.isEmpty(), "kein falscher Kuh-Ruf");
            need(wrong.stream().allMatch(s -> s.distance() > 14 && s.distance() < 38), "falsche Entfernung");
            need(r.fake.stopSounds > 0, "Der Ruf wurde nicht abgeschnitten");
        }).go();
    }

    @GameTest(template = EMPTY, batch = "stille", timeoutTicks = LONG)
    public static void stille(GameTestHelper h) {
        Run r = new Run(h, "Stille");
        r.join(r.site.front(60), 0f, 1).launch("stille").idle(3)
                .check("Stille ist an", () -> r.fake.felt(Effect.SILENCE, true)).ends("stille", 1300).idle(2)
                .check("Stille ist aus", () -> r.fake.last(Effect.SILENCE).ticks() == 0).go();
    }

    @GameTest(template = EMPTY, batch = "klopfen", timeoutTicks = LONG)
    public static void klopfen(GameTestHelper h) {
        Run r = new Run(h, "Klopfen");
        r.join(r.site.spot(4.5, 0, 5.5), 180f, 2).then(() -> {
            r.site.house();
            r.site.known(r);
            r.level.setDayTime(14000);
        }).idle(5).launch("klopfen").until("dreimal klopfen", 80, () -> r.fake.whispers(ModRegistry.KNOCK.get()) == 3)
                .then(() -> {
                    r.fake.whispers.forEach(w -> need(w.msg().pos().distanceTo(Vec3.atCenterOf(r.site.door())) < 1.5, "nicht an der Tuer"));
                    r.fake.use(r.site.door());
                }).idle(2).check("Tuer ist offen", () -> r.level.getBlockState(r.site.door()).getValue(DoorBlock.OPEN))
                .until("klopft an anderer Stelle", 600, () -> r.fake.whispers(ModRegistry.KNOCK.get()) == 4)
                .then(() -> need(r.fake.whispers.get(3).msg().pos().distanceTo(Vec3.atCenterOf(r.site.door())) > 3.5, "wieder an der Tuer"))
                .ends("klopfen", 5).go();
    }

    @GameTest(template = EMPTY, batch = "dielen", timeoutTicks = LONG)
    public static void dielen(GameTestHelper h) {
        Run r = new Run(h, "Unter den Dielen");
        r.join(r.site.spot(4.5, 0, 5.5), 180f, 2).then(r.site::house).idle(110).launch("dielen")
                .until("zwei Geraeusche von unten", 400, () -> r.fake.whispers.size() >= 2)
                .then(() -> {
                    r.fake.whispers.forEach(w -> need(w.msg().pos().y < r.site.base.getY() - 3, "nicht unter dem Boden"));
                    r.fake.forget();
                    r.fake.put(r.site.front(3), 0f);
                }).ends("dielen", 320).idle(2)
                .check("danach still, hoechstens knarrt eine Diele", () -> r.fake.whispers.size() == r.fake.whispers(ModRegistry.CREAK.get())
                        && r.fake.whispers.size() <= 1).go();
    }

    @GameTest(template = EMPTY, batch = "stimme", timeoutTicks = LONG)
    public static void stimme(GameTestHelper h) {
        Run r = new Run(h, "Stimme im Stein");
        r.join(r.site.front(40), 0f, 2).then(() -> {
            r.site.rock(26, 22, 6);
            r.fake.put(r.site.spot(0.5, 6, -10), 0f);
        }).idle(20).each(() -> {
            if (r.fake.arrived()) r.fake.walk(0.15, r.site.spot(0.5, 6, r.fake.player.getZ() > r.site.base.getZ() ? -17 : 17));
        }).launch("stimme").ends("stimme", 1600).idle(2).then(() -> {
            need(r.fake.whispers(ModRegistry.VOICE.get()) >= 1, "keine Stimme");
            r.fake.whispers.forEach(w -> {
                BlockPos p = BlockPos.containing(w.msg().pos());
                need(WorldGuard.natural(r.level.getBlockState(p)), "Stimme nicht im Fels, sondern in " + r.level.getBlockState(p));
            });
        }).go();
    }

    @GameTest(template = EMPTY, batch = "atem", timeoutTicks = LONG)
    public static void atem(GameTestHelper h) {
        Run r = new Run(h, "Atem");
        r.join(r.site.front(60), 0f, 2).then(() -> r.level.setDayTime(18000)).idle(30).launch("atem")
                .happens("atem", 400).idle(3)
                .check("Atem direkt an einem Ohr", () -> r.fake.whispers(ModRegistry.BREATH.get()) == 1
                        && (r.fake.whispers.get(0).msg().where() == Where.LEFT_EAR || r.fake.whispers.get(0).msg().where() == Where.RIGHT_EAR))
                .then(() -> r.fake.walk(0.2, r.site.front(70))).ends("atem", 5).go();
    }

    // ------------------------------------------------------------------ Das Spiel luegt

    @GameTest(template = EMPTY, batch = "bett", timeoutTicks = LONG)
    public static void bett(GameTestHelper h) {
        Run r = new Run(h, "Bett belegt");
        r.join(r.site.spot(3.5, 0, 2.5), 90f, 2).then(() -> {
            r.site.house();
            r.level.setDayTime(14000);
        }).idle(5).launch("bett").then(() -> r.fake.use(r.site.bed())).idle(2)
                .check("Meldung kommt aus dem Originalspiel", () -> r.fake.messages.stream().anyMatch(m -> m.startsWith("block.minecraft.bed.occupied")))
                .check("schlaeft noch nicht", () -> !r.fake.player.isSleeping()).ends("bett", 3)
                .then(() -> r.fake.use(r.site.bed())).idle(1)
                .check("der zweite Versuch klappt", () -> r.fake.player.isSleeping())
                .check("Zuhause gelernt", () -> r.site.bed().equals(r.mind.home.center()))
                .check("Schlafzimmer gemerkt", () -> r.mind.arcs.roomTemplate != null)
                .then(() -> r.fake.player.stopSleepInBed(true, true)).idle(2).go();
    }

    @GameTest(template = EMPTY, batch = "einszwei", timeoutTicks = LONG)
    public static void einszwei(GameTestHelper h) {
        Run r = new Run(h, "Einer von zwei");
        r.join(r.site.spot(3.5, 0, 2.5), 90f, 3).then(() -> {
            r.site.house();
            r.level.setDayTime(14000);
        }).idle(5).launch("einszwei").then(() -> r.fake.use(r.site.bed())).happens("einszwei", 40).idle(2)
                .check("1 von 2", () -> r.fake.messages.stream().anyMatch(m -> m.equals("sleep.players_sleeping 1 2")))
                .until("Die Nacht vergeht trotzdem", 200, () -> !r.fake.player.isSleeping() && r.level.isDay()).go();
    }

    @GameTest(template = EMPTY, batch = "pfeil", timeoutTicks = LONG)
    public static void pfeil(GameTestHelper h) {
        Run r = new Run(h, "Der zweite Pfeil");
        MapItemSavedData[] map = {null};
        r.join(r.site.front(60), 0f, 3).then(() -> {
            ItemStack stack = MapItem.create(r.level, r.fake.player.getBlockX(), r.fake.player.getBlockZ(), (byte) 1, true, false);
            map[0] = MapItem.getSavedData(stack, r.level);
            // Karten liegen in einem festen Raster. Der Spieler soll nicht zufaellig auf dem Rand stehen.
            r.fake.put(new Vec3(map[0].centerX + 40, r.site.base.getY(), map[0].centerZ - 30), 0f);
            r.fake.player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        }).idle(3).launch("pfeil").happens("pfeil", 5).idle(20).then(() -> {
            var m = r.fake.last(Effect.MAP_ARROW);
            need(m != null && Math.abs(m.pos().x) < 63 && Math.abs(m.pos().z) < 63, "Pfeil liegt nicht auf der Karte");
            need(m.strength() >= 0 && m.strength() <= 15, "Drehung " + m.strength());
            Vec3 there = r.mind.presence.position();
            double dx = m.pos().x * 2 + map[0].centerX - there.x;
            double dz = m.pos().z * 2 + map[0].centerZ - there.z;
            need(Math.hypot(dx, dz) < 3, "Pfeil und Wesen sind " + Math.hypot(dx, dz) + " Bloecke auseinander");
        }).ends("pfeil", 600).idle(2).check("Pfeil ist weg", () -> r.fake.last(Effect.MAP_ARROW).ticks() == 0).go();
    }

    @GameTest(template = EMPTY, batch = "nadel", timeoutTicks = LONG)
    public static void nadel(GameTestHelper h) {
        Run r = new Run(h, "Die Nadel");
        r.join(r.site.front(60), 0f, 2).then(() -> {
            r.mind.presence.force(PresenceState.FAR, r.site.front(140));
            r.fake.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COMPASS));
        }).launch("nadel").happens("nadel", 5).idle(25)
                .check("Nadel zeigt auf das Wesen", () -> r.fake.last(Effect.COMPASS).ticks() > 0
                        && r.fake.last(Effect.COMPASS).pos().distanceTo(r.mind.presence.position()) < 6)
                .then(() -> r.fake.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY)).ends("nadel", 3).idle(2)
                .check("Nadel ist wieder normal", () -> r.fake.last(Effect.COMPASS).ticks() == 0).go();
    }

    // ------------------------------------------------------------------ Spuren

    @GameTest(template = EMPTY, batch = "tuer", timeoutTicks = LONG)
    public static void tuer(GameTestHelper h) {
        Run r = new Run(h, "Die Tuer");
        r.join(r.site.front(30), 180f, 1).then(() -> {
            r.site.house();
            r.site.known(r);
        }).idle(3).launch("tuer").idle(80).check("Solange man hinsieht, passiert nichts", () -> !r.happened("tuer"))
                .then(() -> r.fake.look(0f)).happens("tuer", 60).ends("tuer", 3)
                .check("Tuer steht offen", () -> r.level.getBlockState(r.site.door()).getValue(DoorBlock.OPEN)
                        && r.level.getBlockState(r.site.door().above()).getValue(DoorBlock.OPEN)).go();
    }

    @GameTest(template = EMPTY, batch = "tuer2", timeoutTicks = LONG)
    public static void tuerSicher(GameTestHelper h) {
        Run r = new Run(h, "Die Tuer bleibt zu, wenn etwas passieren koennte");
        Cow[] cow = {null};
        r.join(r.site.front(30), 0f, 1).then(() -> {
            r.site.house();
            r.site.known(r);
            cow[0] = EntityType.COW.create(r.level);
            Vec3 p = r.site.spot(4.5, 0, 5.5);
            cow[0].moveTo(p.x, p.y, p.z, 0, 0);
            r.level.addFreshEntity(cow[0]);
        }).idle(3).launch("tuer").idle(120).check("nicht mit Tier im Haus", () -> !r.happened("tuer"))
                .then(() -> {
                    cow[0].discard();
                    r.level.setDayTime(14000);
                }).idle(120).check("nicht nachts", () -> !r.happened("tuer"))
                .then(() -> r.level.setDayTime(2000)).happens("tuer", 60).ends("tuer", 3).go();
    }

    @GameTest(template = EMPTY, batch = "fackel2", timeoutTicks = LONG)
    public static void fackelSicher(GameTestHelper h) {
        Run r = new Run(h, "Am Haus faellt keine Fackel, wenn es dunkel wuerde");
        r.join(r.site.front(30), 0f, 2).then(() -> {
            r.site.house();
            r.site.known(r);
            r.mind.arcs.torchPlaced(r.site.at(4, 0, 4));
        }).launch("fackel").idle(120).check("einzige Fackel bleibt stehen", () -> r.level.getBlockState(r.site.at(4, 0, 4)).is(Blocks.TORCH))
                .then(() -> r.level.setBlock(r.site.at(6, 0, 6), Blocks.LANTERN.defaultBlockState(), 3)).happens("fackel", 60).ends("fackel", 3)
                .check("mit zweiter Lichtquelle faellt sie", () -> r.level.getBlockState(r.site.at(4, 0, 4)).isAir()).go();
    }

    @GameTest(template = EMPTY, batch = "truhe", timeoutTicks = LONG)
    public static void truhe(GameTestHelper h) {
        Run r = new Run(h, "Umgeraeumt");
        List<Map<String, Integer>> before = new ArrayList<>();
        List<String> order = new ArrayList<>();
        r.join(r.site.front(30), 0f, 2).then(() -> {
            r.site.house();
            r.site.known(r);
            before.add(contents(r));
            order.add(slots(r));
        }).launch("truhe").happens("truhe", 60).ends("truhe", 3).then(() -> {
            need(contents(r).equals(before.get(0)), "Inhalt hat sich veraendert: " + contents(r));
            need(!slots(r).equals(order.get(0)), "nichts vertauscht");
        }).go();
    }

    private static String slots(Run r) {
        StringBuilder b = new StringBuilder();
        if (r.level.getBlockEntity(r.site.chest()) instanceof ChestBlockEntity box) {
            for (int i = 0; i < box.getContainerSize(); i++) b.append(box.getItem(i)).append('|');
        }
        return b.toString();
    }

    @GameTest(template = EMPTY, batch = "verrueckt", timeoutTicks = LONG)
    public static void verrueckt(GameTestHelper h) {
        Run r = new Run(h, "Verrueckt");
        ItemFrame[] frame = {null};
        ArmorStand[] stand = {null};
        r.join(r.site.front(30), 0f, 1).then(() -> {
            r.site.house();
            r.site.known(r);
            frame[0] = r.site.frame();
            stand[0] = r.site.armorStand();
        }).idle(5).launch("verrueckt").happens("verrueckt", 60).ends("verrueckt", 3)
                .check("genau eine Sache ist anders", () -> (frame[0].getRotation() == 1) ^ (Math.abs(stand[0].getYRot() - 180f) > 5))
                .check("nichts fehlt", () -> frame[0].isAlive() && stand[0].isAlive() && frame[0].getItem().is(Items.CLOCK)).go();
    }

    @GameTest(template = EMPTY, batch = "fackel", timeoutTicks = LONG)
    public static void fackel(GameTestHelper h) {
        Run r = new Run(h, "Die Fackel");
        r.join(r.site.front(60), 0f, 2).then(() -> {
            BlockPos ground = BlockPos.containing(r.site.front(62)).below();
            r.fake.place(new ItemStack(Items.TORCH), ground);
        }).check("Fackel gemerkt", () -> r.mind.arcs.torches.size() == 1)
                .then(() -> r.fake.put(r.site.front(76), 180f)).launch("fackel").idle(60)
                .check("bleibt stehen, solange man hinsieht", () -> r.level.getBlockState(BlockPos.containing(r.site.front(62))).is(Blocks.TORCH))
                .then(() -> r.fake.look(0f)).happens("fackel", 60).ends("fackel", 3).idle(2)
                .check("Fackel liegt am Boden", () -> r.level.getBlockState(BlockPos.containing(r.site.front(62))).isAir()
                        && lying(r, Items.TORCH, r.site.front(62), 2) != null).go();
    }

    @GameTest(template = EMPTY, batch = "blumen", timeoutTicks = LONG)
    public static void blumen(GameTestHelper h) {
        Run r = new Run(h, "Die Blumenreihe");
        List<Double> distances = new ArrayList<>();
        int[] seen = {0};
        long[] day = {0};
        List<BlockPos> all = new ArrayList<>();
        r.join(r.site.front(40), 0f, 2).then(() -> {
            r.site.house();
            r.site.known(r);
        }).launch("blumen").ends("blumen", 3).then(() -> day[0] = r.level.getDayTime());
        for (int i = 0; i < 4; i++) {
            int n = i;
            r.until("Tag " + (i + 1) + ": eine Blume mehr", 400, () -> r.mind.arcs.flowers.placed.size() == n + 1).then(() -> {
                BlockPos p = r.mind.arcs.flowers.placed.get(n);
                all.add(p);
                distances.add(p.getCenter().distanceTo(r.site.door().getCenter()));
                need(n == 0 || distances.get(n) < distances.get(n - 1), "nicht naeher gekommen");
                r.level.setDayTime(day[0] += 24000);
            });
        }
        // Eine ausgerissene Blume wird durch zwei ersetzt.
        r.until("fuenfte Blume", 400, () -> r.mind.arcs.flowers.placed.size() == 5).then(() -> {
            r.level.removeBlock(all.get(1), false);
            r.level.setDayTime(day[0] += 24000);
        }).until("zwei neue fuer die ausgerissene", 400, () -> r.mind.arcs.flowers.placed.size() == 6).then(() -> r.hook(() -> {
            if (r.mind.arcs.flowers == null) return;
            r.mind.arcs.flowers.placed.forEach(p -> {
                if (!all.contains(p)) all.add(p);
            });
            if (seen[0]++ % 200 == 199) r.level.setDayTime(day[0] += 24000);
        })).until("Ende der Reihe", 5000, () -> r.mind.arcs.flowers == null).each(() -> {}).then(() -> {
            all.forEach(p -> need(r.level.getBlockState(p).isAir(), "Blume steht noch bei " + p));
            boolean pot = false;
            for (BlockPos p : BlockPos.betweenClosed(r.site.at(1, 0, 1), r.site.at(7, 2, 7))) {
                if (r.level.getBlockState(p).getBlock() instanceof FlowerPotBlock) pot = true;
            }
            need(pot, "keine Blume im Haus");
        }).go();
    }

    @GameTest(template = EMPTY, batch = "kuerbis", timeoutTicks = LONG)
    public static void kuerbis(GameTestHelper h) {
        Run r = new Run(h, "Der Kuerbis");
        r.join(r.site.front(60), 0f, 2).then(() -> {
            r.site.house();
            r.site.known(r);
        }).launch("kuerbis").happens("kuerbis", 400).ends("kuerbis", 3).then(() -> {
            BlockPos p = r.mind.arcs.pumpkin;
            BlockState s = r.level.getBlockState(p);
            need(s.is(Blocks.CARVED_PUMPKIN), "kein Kuerbis, sondern " + s);
            Direction f = s.getValue(CarvedPumpkinBlock.FACING);
            Vec3 way = r.site.bed().getCenter().subtract(p.getCenter());
            need(way.x * f.getStepX() + way.z * f.getStepZ() > 0, "schaut nicht zum Haus");
        }).go();
    }

    @GameTest(template = EMPTY, batch = "mitbringsel", timeoutTicks = LONG)
    public static void mitbringsel(GameTestHelper h) {
        Run r = new Run(h, "Mitbringsel");
        r.join(r.site.front(50), 0f, 3).then(() -> {
            r.site.house();
            r.site.known(r);
            ItemStack sword = new ItemStack(Items.IRON_SWORD);
            sword.setDamageValue(17);
            ItemEntity e = r.fake.player.drop(sword, true);
            e.lifespan = 30;
            r.fake.put(r.site.front(62), 0f);
        }).until("Gegenstand verschwindet und wird gemerkt", 200, () -> r.mind.lost.size() == 1)
                .launch("mitbringsel").happens("mitbringsel", 60).ends("mitbringsel", 3).idle(3).then(() -> {
                    ItemEntity e = lying(r, Items.IRON_SWORD, r.site.door().getCenter(), 3);
                    need(e != null, "liegt nicht vor der Tuer");
                    need(e.getItem().getDamageValue() == 17 && e.getItem().getCount() == 1, "nicht derselbe Gegenstand");
                    need(r.mind.lost.isEmpty(), "wuerde doppelt zurueckkommen");
                }).go();
    }

    @GameTest(template = EMPTY, batch = "stollen", timeoutTicks = LONG)
    public static void stollen(GameTestHelper h) {
        Run r = new Run(h, "Gegenstollen");
        int[] t = {0};
        int[] mined = {0};
        int[] stone = {0};
        r.join(r.site.front(50), 0f, 2).then(() -> {
            r.site.rock(24, 20, 6);
            r.fake.put(r.site.spot(0.5, 6, 17.5), 0f);
            stone[0] = count(r, 24, 20, Blocks.STONE);
        }).idle(20).launch("stollen").each(() -> {
            // Alle zwoelf Ticks ein Block, dann einen Schritt weiter
            if (mined[0] >= 12 || t[0]++ % 12 != 0) return;
            int n = mined[0]++;
            r.fake.player.gameMode.destroyBlock(r.site.at(0, 7 - n % 2, 19 + n / 2));
            if (n % 2 == 1) r.fake.walk(0.2, r.site.spot(0.5, 6, 18.5 + n / 2));
        }).happens("stollen", 200).ends("stollen", 1200).idle(2).then(() -> {
            List<Fake.Heard> answers = r.fake.all(SoundEvents.STONE_BREAK).stream().filter(s -> s.pitch() < 0.86f).toList();
            need(answers.size() >= 5, "zu wenige Antworten: " + answers.size());
            need(answers.get(answers.size() - 1).distance() < answers.get(0).distance(), "kommt nicht naeher");
            int gone = stone[0] - count(r, 24, 20, Blocks.STONE) - mined[0];
            int torches = count(r, 24, 20, Blocks.TORCH);
            need(gone == 12 && torches == 1, "Gang: " + gone + " Bloecke, " + torches + " Fackeln");
        }).go();
    }

    static int count(Run r, int radius, int height, Block block) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(r.site.at(-radius, 0, -radius), r.site.at(radius, height, radius))) {
            if (r.level.getBlockState(p).is(block)) n++;
        }
        return n;
    }

    @GameTest(template = EMPTY, batch = "zimmer", timeoutTicks = LONG)
    public static void zimmer(GameTestHelper h) {
        Run r = new Run(h, "Das Zimmer");
        Site house = new Site(r.level, r.site.base.offset(100, 0, 0));
        int[] ore = {0};
        r.join(r.site.front(60), 0f, 3).then(() -> {
            house.house();
            r.mind.arcs.roomTemplate = RoomTemplate.capture(r.level, house.bed());
            need(r.mind.arcs.roomTemplate != null, "Schlafzimmer nicht erkannt");
            r.site.rock(38, 28, 12);
            // Adern wie in der echten Welt: rund 1,5 Prozent Erz in kleinen Klumpen
            java.util.Random random = new java.util.Random(5);
            for (int i = 0; i < 420; i++) {
                BlockPos vein = r.site.at(random.nextInt(75) - 37, random.nextInt(27), random.nextInt(75) - 37);
                for (int k = 0; k < 7; k++) {
                    BlockPos p = vein.offset(random.nextInt(2), random.nextInt(2), random.nextInt(2));
                    if (r.level.getBlockState(p).is(Blocks.STONE)) r.level.setBlock(p, Blocks.COAL_ORE.defaultBlockState(), 18);
                }
            }
            ore[0] = count(r, 38, 28, Blocks.COAL_ORE);
            r.fake.put(r.site.spot(0.5, 12, -30), 0f);
        }).idle(20).then(() -> r.fake.walk(0.22, r.site.spot(0.5, 12, 30))).until("Gang entlanggehen", 400, () -> r.fake.arrived())
                .idle(210).launch("zimmer").happens("zimmer", 2400).ends("zimmer", 3).then(() -> {
                    BlockPos room = r.mind.arcs.room;
                    need(r.level.getBlockState(room).is(Blocks.RED_BED), "kein Bett in der Mitte: " + r.level.getBlockState(room));
                    need(count(r, 38, 28, Blocks.COAL_ORE) == ore[0], "Erz ist verschwunden");
                    need(reachable(r, BlockPos.containing(r.fake.player.position()), room), "Das Zimmer ist nicht erreichbar");
                    need(!Sight.blockInView(r.level, room), "Der Spieler konnte zusehen");
                    int signs = 0;
                    int doors = 0;
                    for (BlockPos p : BlockPos.betweenClosed(room.offset(-12, -1, -12), room.offset(12, 4, 12))) {
                        if (r.level.getBlockEntity(p) instanceof SignBlockEntity s && !s.getFrontText().getMessage(0, false).getString().isEmpty()) signs++;
                        if (r.level.getBlockState(p).getBlock() instanceof DoorBlock) doors++;
                    }
                    need(signs == 1, "Schilder: " + signs);
                    need(doors >= 2, "keine Tuer");
                }).go();
    }

    /** Kommt man zu Fuss von a nach b? Tueren gelten als offen. */
    static boolean reachable(Run r, BlockPos a, BlockPos b) {
        ArrayDeque<BlockPos> queue = new ArrayDeque<>(List.of(a));
        Set<BlockPos> seen = new HashSet<>(queue);
        while (!queue.isEmpty()) {
            BlockPos p = queue.poll();
            if (p.closerThan(b, 1.6)) return true;
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                if (!n.closerThan(a, 90) || seen.contains(n) || !walkable(r, n) || !walkable(r, n.above())) continue;
                seen.add(n);
                queue.add(n);
            }
        }
        return false;
    }

    private static boolean walkable(Run r, BlockPos p) {
        BlockState s = r.level.getBlockState(p);
        return s.getBlock() instanceof DoorBlock || s.getCollisionShape(r.level, p).isEmpty();
    }

    @GameTest(template = EMPTY, batch = "nest", timeoutTicks = LONG)
    public static void nest(GameTestHelper h) {
        Run r = new Run(h, "Das Nest");
        Site top = new Site(r.level, r.site.base.offset(-4, 15, -4));
        r.join(r.site.front(40), 0f, 3).then(() -> {
            r.site.fill(r.site.at(-14, 0, -14), r.site.at(14, 14, 14), Blocks.STONE.defaultBlockState());
            top.house();
            top.known(r);
            top.routine(r);
            r.mind.lost.add(new ItemStack(Items.IRON_SWORD));
            r.mind.habits.doors = 41;
            r.mind.habits.lookBehinds = 7;
        }).launch("nest").happens("nest", 2000).ends("nest", 3).then(() -> {
            BlockPos nest = r.mind.arcs.nest;
            need(r.level.getBlockEntity(nest.offset(-1, 0, -1)) instanceof BarrelBlockEntity, "kein Fass");
            BarrelBlockEntity box = (BarrelBlockEntity) r.level.getBlockEntity(nest.offset(-1, 0, -1));
            ItemStack book = box.getItem(13);
            need(book.is(Items.WRITTEN_BOOK) && "Testspieler".equals(book.getTag().getString("author")), "kein Buch vom Spieler");
            need(book.getTag().getList("pages", 8).size() >= 5 && book.getTag().getList("pages", 8).getString(1).contains("41"), "Zahlen fehlen im Buch");
            need(box.countItem(Items.IRON_SWORD) == 1 && r.mind.lost.isEmpty(), "Verlorenes fehlt oder ist doppelt");
            List<String> last = new ArrayList<>();
            for (Direction d : Direction.Plane.HORIZONTAL) {
                if (r.level.getBlockEntity(nest.relative(d).above()) instanceof SignBlockEntity s) {
                    last.add(s.getFrontText().getMessage(3, false).getString());
                }
            }
            need(last.size() >= 2, "Schilder: " + last);
            need(last.contains("Testspieler"), "Der Name wurde nie richtig: " + last);
        }).go();
    }

    // ------------------------------------------------------------------ Gestalt

    @GameTest(template = EMPTY, batch = "waldrand", timeoutTicks = LONG)
    public static void waldrand(GameTestHelper h) {
        Run r = new Run(h, "Am Waldrand");
        double[] lastDistance = {0};
        boolean[] hidden = {false};
        r.join(r.site.front(40), 0f, 2).then(() -> r.site.trees(r.site.front(40), 25)).idle(5).launch("waldrand").idle(3)
                .check("genau eine Gestalt", () -> r.fake.figuresShown == 1 && figure(r) != null)
                .then(() -> need(figure(r).reveal() < 0.35f && !figure(r).hasFace(), "in Phase 2 darf man kaum etwas erkennen"))
                .idle(20).each(() -> {
                    PresenceEntity f = figure(r);
                    if (f == null) return;
                    r.fake.lookAt(f.position().add(0, 1.55, 0));
                    lastDistance[0] = f.position().distanceTo(r.fake.player.position());
                    hidden[0] = !Sight.clear(r.level, r.fake.player.getEyePosition(), f.position().add(0, 1.55, 0), r.fake.player);
                }).happens("waldrand", 20).ends("waldrand", 90)
                .check("war am Ende vom Stamm verdeckt", () -> hidden[0]).idle(3)
                .check("Der Client hat die Gestalt entfernt", () -> r.fake.figuresNow.isEmpty() && r.fake.figuresShown == 1).go();
    }

    @GameTest(template = EMPTY, batch = "augenwinkel", timeoutTicks = LONG)
    public static void augenwinkel(GameTestHelper h) {
        Run r = new Run(h, "Augenwinkel");
        double[] closest = {180};
        r.join(r.site.front(60), 0f, 3).launch("augenwinkel").idle(6).then(() -> {
            double a = Sight.angleTo(r.fake.player, figure(r).position().add(0, 1.55, 0));
            need(a > 27 && a < 48, "steht nicht im Augenwinkel, sondern bei " + a + " Grad");
        }).then(() -> {
            float target = PresenceEntity.yawTo(r.fake.player.position(), figure(r).position());
            r.hook(() -> {
                PresenceEntity f = figure(r);
                if (f == null) return;
                closest[0] = Math.min(closest[0], Sight.angleTo(r.fake.player, f.position().add(0, 1.55, 0)));
                r.fake.look(net.minecraft.util.Mth.approachDegrees(r.fake.player.getYRot(), target, 5f));
            });
        }).ends("augenwinkel", 20).check("war weg, bevor man sie scharf sah", () -> closest[0] > 16).idle(3)
                .check("Client raeumt auf", () -> r.fake.figuresNow.isEmpty()).go();
    }

    @GameTest(template = EMPTY, batch = "huegel", timeoutTicks = LONG)
    public static void huegel(GameTestHelper h) {
        Run r = new Run(h, "Auf dem Huegel");
        double[] distance = {0, 0};
        r.join(r.site.front(60), 0f, 2).launch("huegel").idle(4).then(() -> {
            distance[0] = figure(r).position().distanceTo(r.fake.player.position());
            need(distance[0] > 40, "zu nah: " + distance[0]);
        }).each(() -> {
            PresenceEntity f = figure(r);
            if (f == null) return;
            r.fake.lookAt(f.position().add(0, 1.55, 0));
            distance[1] = f.position().distanceTo(r.fake.player.position());
        }).happens("huegel", 10).ends("huegel", 1500)
                .check("ist weggegangen", () -> distance[1] > distance[0] + 5).idle(20)
                .check("Client raeumt auf", () -> r.fake.figuresNow.isEmpty()).go();
    }

    @GameTest(template = EMPTY, batch = "gruss", timeoutTicks = LONG)
    public static void gruss(GameTestHelper h) {
        Run r = new Run(h, "Der Gruss");
        int[] t = {0};
        int[] answered = {0};
        r.join(r.site.front(60), 0f, 3).launch("gruss").idle(4).each(() -> {
            PresenceEntity f = figure(r);
            if (f == null) return;
            r.fake.lookAt(f.position().add(0, 1.55, 0));
            int phase = t[0]++;
            r.fake.player.setShiftKeyDown(phase > 20 && phase < 70 && phase / 8 % 2 == 0);
            if (f.isDucked()) answered[0]++;
        }).happens("gruss", 10).until("Gruss erkannt", 200, () -> r.mind.habits.greetings == 1)
                .until("Die Gestalt duckt sich zurueck", 120, () -> answered[0] >= 8)
                .then(() -> need(r.mind.nextBeat > r.level.getGameTime() + 6000, "Nach dem Gruss gibt es keine Ruhe"))
                .idle(60).each(() -> r.fake.look(180f)).ends("gruss", 700).go();
    }

    @GameTest(template = EMPTY, batch = "fenster", timeoutTicks = LONG)
    public static void fenster(GameTestHelper h) {
        Run r = new Run(h, "Am Fenster");
        boolean[] clear = {true};
        r.join(r.site.spot(4.5, 0, 4.5), 0f, 3).then(() -> {
            r.site.house();
            r.level.setDayTime(14000);
        }).idle(5).launch("fenster").idle(3).then(() -> {
            PresenceEntity f = figure(r);
            need(f != null, "niemand da");
            need(!r.site.at(4, 0, 4).closerThan(f.blockPosition(), 4), "steht im Haus");
        }).each(() -> {
            PresenceEntity f = figure(r);
            if (f == null) return;
            r.fake.lookAt(f.position().add(0, 1.55, 0));
            clear[0] = Sight.clear(r.level, r.fake.player.getEyePosition(), f.position().add(0, 1.55, 0), r.fake.player);
        }).happens("fenster", 20).ends("fenster", 60).check("ist zur Seite oder nach unten verschwunden", () -> !clear[0]).idle(3)
                .check("Client raeumt auf", () -> r.fake.figuresNow.isEmpty()).then(() -> {
                    // Von jeder Stelle im Haus und an jedem Fenster muss sie verschwinden koennen, auch neben der Tuer.
                    Dice dice = Ctx.of(r.fake.player, r.mind).dice();
                    Set<BlockPos> panes = new HashSet<>();
                    for (Vec3 p : List.of(r.site.spot(4.5, 0, 4.5), r.site.spot(2.5, 0, 6.5), r.site.spot(6.5, 0, 6.5), r.site.spot(4.5, 0, 2.5), r.site.spot(6.5, 0, 4.5))) {
                        r.fake.put(p, 0f);
                        for (int i = 0; i < 40; i++) {
                            Spots.Window w = Spots.window(r.fake.player, dice);
                            if (w == null) continue;
                            panes.add(w.glass());
                            Vec3 to = Spots.escape(r.fake.player, w);
                            need(to != null, "kein Versteck am Fenster " + w.glass() + " von " + p);
                            need(!Sight.clear(r.level, r.fake.player.getEyePosition(), to.add(0, 1.55, 0), r.fake.player), "noch zu sehen am Fenster " + w.glass() + " von " + p);
                        }
                    }
                    need(panes.size() >= 6, "nur " + panes.size() + " Fenster geprueft");
                }).go();
    }

    @GameTest(template = EMPTY, batch = "probe", timeoutTicks = LONG)
    public static void probe(GameTestHelper h) {
        Run r = new Run(h, "Die Probe");
        boolean[] doorMoved = {false};
        boolean[] outside = {false};
        double[] walked = {0};
        Vec3[] last = {null};
        r.join(r.site.front(12), 180f, 4).then(() -> {
            r.site.house();
            r.site.known(r);
            r.site.routine(r);
            r.level.setDayTime(14000);
        }).idle(5).launch("probe").idle(3).then(() -> need(figure(r).hasFace(), "in Phase 4 traegt sie dein Gesicht")).each(() -> {
            PresenceEntity f = figure(r);
            if (r.level.getBlockState(r.site.door()).getValue(DoorBlock.OPEN)) doorMoved[0] = true;
            if (f == null) return;
            if (last[0] != null) walked[0] += f.position().distanceTo(last[0]);
            last[0] = f.position();
            if (!new AABB(r.site.at(0, -1, 0), r.site.at(9, 4, 9)).contains(f.position())) outside[0] = true;
        }).ends("probe", 1000).then(() -> {
            need(walked[0] > 8, "ist kaum gegangen: " + walked[0]);
            need(!outside[0], "hat das Haus verlassen");
            need(doorMoved[0], "die echte Tuer hat sich nicht bewegt");
            need(!r.level.getBlockState(r.site.door()).getValue(DoorBlock.OPEN), "die Tuer steht danach anders als vorher");
        }).launch("probe").idle(20).then(() -> r.fake.walk(0.5, r.site.front(1)))
                .until("bricht ab, wenn man naeher kommt", 60, () -> !r.running("probe")).idle(12).go();
    }

    @GameTest(template = EMPTY, batch = "schreck", timeoutTicks = LONG)
    public static void schreck(GameTestHelper h) {
        Run r = new Run(h, "Der stille Schreck");
        BlockPos[] chest = {null};
        int[] visible = {0};
        r.join(r.site.front(60), 0f, 4).then(() -> {
            r.level.setDayTime(18000);
            chest[0] = BlockPos.containing(r.site.front(61)).east(1);
            r.level.setBlock(chest[0], Blocks.CHEST.defaultBlockState(), 3);
        }).idle(30).launch("schreck").idle(120).check("passiert nicht einfach so", () -> !r.happened("schreck"))
                .then(() -> r.fake.use(chest[0])).idle(10).then(() -> {
                    r.hook(() -> {
                        if (figure(r) != null) visible[0]++;
                    });
                    r.fake.player.closeContainer();
                }).happens("schreck", 3).then(() -> {
                    double d = figure(r).position().distanceTo(r.fake.player.position());
                    need(d > 1.8 && d < 3.7, "Abstand " + d);
                }).idle(2).check("voellige Stille", () -> r.fake.last(Effect.SILENCE).strength() > 1.5f).ends("schreck", 12)
                .check("nur ein Augenblick", () -> visible[0] >= 4 && visible[0] <= 9).idle(3)
                .check("Client raeumt auf", () -> r.fake.figuresNow.isEmpty()).go();
    }

    // ------------------------------------------------------------------ Umgebung

    @GameTest(template = EMPTY, batch = "schauen", timeoutTicks = LONG)
    public static void schauen(GameTestHelper h) {
        Run r = new Run(h, "Alle schauen");
        List<Cow> cows = new ArrayList<>();
        List<Vec3> before = new ArrayList<>();
        r.join(r.site.front(60), 0f, 1).then(() -> {
            for (int i = 0; i < 5; i++) {
                Cow cow = EntityType.COW.create(r.level);
                Vec3 p = r.site.front(66).add(i * 3 - 6, 0, i % 2 * 3);
                cow.moveTo(p.x, p.y, p.z, i * 70f, 0);
                r.level.addFreshEntity(cow);
                cows.add(cow);
            }
            r.mind.presence.force(PresenceState.WATCHES, r.site.front(60).add(30, 0, 5));
        }).idle(20).launch("schauen").idle(20).then(() -> cows.forEach(c -> before.add(c.position()))).idle(70).then(() -> {
            Vec3 there = r.mind.presence.position();
            int right = 0;
            for (int i = 0; i < cows.size(); i++) {
                Cow c = cows.get(i);
                float want = PresenceEntity.yawTo(c.position(), there);
                if (Math.abs(net.minecraft.util.Mth.wrapDegrees(c.getYHeadRot() - want)) < 25) right++;
                need(c.position().distanceTo(before.get(i)) < 0.6, "Kuh laeuft weiter");
            }
            need(right >= 4, "nur " + right + " von 5 schauen hin");
        }).ends("schauen", 200).go();
    }

    @GameTest(template = EMPTY, batch = "nebel", timeoutTicks = LONG)
    public static void nebel(GameTestHelper h) {
        Run r = new Run(h, "Der Nebel");
        r.join(r.site.front(60), 0f, 2).launch("nebel").idle(3).then(() -> {
            var fog = r.fake.last(Effect.FOG);
            need(fog != null && fog.ticks() >= 3600 && fog.strength() > 0.3f && fog.strength() < 0.55f, "falsche Werte " + fog);
            need(!r.mind.busy(), "blockiert andere Ereignisse");
        }).ends("nebel", 6200).go();
    }

    // ------------------------------------------------------------------ Bedrohung

    /** Laeuft lange genug, damit es eine Spur gibt, und startet dann die Verfolgung. */
    private static Run chase(GameTestHelper h, String name) {
        Run r = new Run(h, "Es kommt naeher: " + name);
        r.join(r.site.front(60), 0f, 3).then(() -> {
            r.level.setDayTime(18000);
            r.fake.player.getInventory().setItem(0, new ItemStack(Items.IRON_SWORD));
            r.fake.player.getInventory().setItem(4, new ItemStack(Items.BREAD, 5));
            r.fake.walk(0.12, r.site.front(135));
        }).until("Spur anlegen", 800, () -> r.fake.arrived());
        return r;
    }

    @GameTest(template = EMPTY, batch = "kommt1", timeoutTicks = LONG)
    public static void kommtOhneGegenwehr(GameTestHelper h) {
        Run r = chase(h, "ohne Gegenwehr");
        Vec3[] at = {null};
        List<Map<String, Integer>> before = new ArrayList<>();
        r.then(() -> {
            before.add(inventory(r));
            r.fake.walk(0.08, r.site.front(190));
        }).launch("kommt").until("Fluestern warnt vorher", 900, () -> r.fake.whispers(ModRegistry.WHISPER.get()) > 0)
                .check("noch nicht erwischt", () -> !r.happened("aussetzer"))
                .until("Aussetzer", 400, () -> r.happened("aussetzer"))
                .then(() -> {
                    at[0] = r.fake.player.position();
                    r.fake.stop();
                    r.fake.player.hurt(r.level.damageSources().generic(), 6f);
                    need(r.fake.steps().size() >= 6, "Schritte: " + r.fake.steps().size());
                }).check("waehrend des Aussetzers unverwundbar", () -> r.fake.player.getHealth() == 20f)
                .idle(20).then(() -> need(r.fake.player.position().distanceTo(at[0]) > 1.5, "nicht versetzt"))
                .ends("aussetzer", 140).then(() -> {
                    need(inventory(r).equals(before.get(0)), "Inventar veraendert: " + inventory(r));
                    need(r.mind.habits.blackouts == 1, "nicht gezaehlt");
                    need(r.mind.presence.state() == PresenceState.RESTS, "ruht danach nicht");
                }).go();
    }

    @GameTest(template = EMPTY, batch = "kommt2", timeoutTicks = LONG)
    public static void kommtHinsehen(GameTestHelper h) {
        Run r = chase(h, "hinsehen");
        double[] nearest = {99};
        r.launch("kommt").idle(120).each(() -> {
            if (r.mind.presence.position() == null) return;
            r.fake.lookAt(r.mind.presence.position().add(0, 1.2, 0));
            nearest[0] = Math.min(nearest[0], r.mind.presence.position().distanceTo(r.fake.player.position()));
        }).idle(3).then(() -> r.fake.forget()).ends("kommt", 1100)
                .check("steht still, solange man hinsieht", () -> r.fake.steps().isEmpty())
                .check("kein Aussetzer", () -> !r.happened("aussetzer")).go();
    }

    @GameTest(template = EMPTY, batch = "kommt3", timeoutTicks = LONG)
    public static void kommtLicht(GameTestHelper h) {
        Run r = chase(h, "Licht");
        r.launch("kommt").idle(80).then(() -> r.fake.place(new ItemStack(Items.TORCH), r.fake.player.blockPosition().below().east()))
                .ends("kommt", 140).check("kein Aussetzer", () -> !r.happened("aussetzer")).go();
    }

    @GameTest(template = EMPTY, batch = "kommt4", timeoutTicks = LONG)
    public static void kommtZuhause(GameTestHelper h) {
        Run r = new Run(h, "Es kommt naeher: zu Hause");
        r.join(r.site.front(30), 180f, 3).then(() -> {
            r.site.house();
            r.site.known(r);
            // ohne Fackel, damit wirklich die Tuer zaehlt und nicht das Licht
            r.level.setBlock(r.site.at(4, 0, 4), Blocks.AIR.defaultBlockState(), 3);
            r.level.setDayTime(18000);
        }).idle(40).launch("kommt").then(() -> r.fake.put(r.site.spot(4.5, 0, 5.5), 180f)).ends("kommt", 120)
                .check("kein Aussetzer", () -> !r.happened("aussetzer")).go();
    }

    @GameTest(template = EMPTY, batch = "kommt5", timeoutTicks = LONG)
    public static void kommtDucken(GameTestHelper h) {
        Run r = chase(h, "ducken und stillhalten");
        r.launch("kommt").idle(60).each(() -> r.fake.player.setShiftKeyDown(true)).ends("kommt", 400)
                .each(() -> r.fake.player.setShiftKeyDown(false))
                .check("ein Atemzug", () -> r.fake.whispers(ModRegistry.BREATH.get()) == 1)
                .check("kein Aussetzer", () -> !r.happened("aussetzer")).go();
    }

    @GameTest(template = EMPTY, batch = "kommt6", timeoutTicks = LONG)
    public static void kommtRennen(GameTestHelper h) {
        Run r = chase(h, "wegrennen");
        r.launch("kommt").then(() -> r.fake.walk(0.28, r.site.front(135 + 300))).ends("kommt", 1100)
                .check("kein Aussetzer", () -> !r.happened("aussetzer")).go();
    }

    @GameTest(template = EMPTY, batch = "kommt7", timeoutTicks = LONG)
    public static void aussetzerAbgeschaltet(GameTestHelper h) {
        Run r = chase(h, "Aussetzer abgeschaltet");
        r.then(() -> Settings.set(Config.BLACKOUTS, false)).launch("kommt").ends("kommt", 1100)
                .check("kein Aussetzer", () -> !r.happened("aussetzer")).go();
    }

    @GameTest(template = EMPTY, batch = "aussetzer", timeoutTicks = LONG)
    public static void aussetzer(GameTestHelper h) {
        Run r = new Run(h, "Der Aussetzer ohne Spur");
        // Ohne sicheren Ort bleibt der Spieler einfach stehen.
        Vec3[] at = {null};
        r.join(r.site.front(60), 0f, 3).then(() -> {
            r.mind.trail.clear();
            at[0] = r.fake.player.position();
        }).launch("aussetzer").idle(3).check("Schwarzblende", () -> r.fake.felt(Effect.BLACKOUT, true)).ends("aussetzer", 140)
                .check("steht noch am selben Ort", () -> r.fake.player.position().distanceTo(at[0]) < 0.5)
                .idle(80).then(() -> {
                    // Gegenprobe: Nach dem Aussetzer ist man wieder ganz normal verwundbar.
                    r.fake.player.hurt(r.level.damageSources().generic(), 1f);
                    need(r.fake.player.getHealth() < 20f, "noch immer unverwundbar");
                    r.fake.player.setHealth(20f);
                }).go();
    }
}
