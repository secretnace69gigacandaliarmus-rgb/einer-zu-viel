package de.nacedev.einerzuviel.selftest;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.datafixers.util.Pair;
import de.nacedev.einerzuviel.EinerZuViel;
import de.nacedev.einerzuviel.client.ClientEffects;
import de.nacedev.einerzuviel.client.ClientSounds;
import de.nacedev.einerzuviel.client.SettingsScreen;
import de.nacedev.einerzuviel.config.Config;
import de.nacedev.einerzuviel.core.Ctx;
import de.nacedev.einerzuviel.core.HorrorDirector;
import de.nacedev.einerzuviel.core.MindStore;
import de.nacedev.einerzuviel.core.PlayerMind;
import de.nacedev.einerzuviel.core.Snapshot;
import de.nacedev.einerzuviel.core.logic.Dice;
import de.nacedev.einerzuviel.core.logic.PresenceState;
import de.nacedev.einerzuviel.event.Events;
import de.nacedev.einerzuviel.event.Scene;
import de.nacedev.einerzuviel.event.scene.RoomTemplate;
import de.nacedev.einerzuviel.memory.Routine;
import de.nacedev.einerzuviel.net.EffectMessage;
import de.nacedev.einerzuviel.net.WhisperMessage;
import de.nacedev.einerzuviel.presence.PresenceEntity;
import de.nacedev.einerzuviel.presence.Spots;
import de.nacedev.einerzuviel.registry.ModRegistry;
import de.nacedev.einerzuviel.util.WorldGuard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Test im echten Client: erzeugt eine normale Survival-Welt, loest die sichtbaren Ereignisse aus, macht
 * Bildschirmfotos und prueft Ton, Karte, Kompass, Nebel und Schwarzblende. Startet nur mit
 * ./gradlew runSelftestClient. Ergebnisse: run-selftest/ergebnis.txt und run-selftest/screenshots.
 */
@Mod.EventBusSubscriber(modid = EinerZuViel.MODID, value = Dist.CLIENT)
public final class ClientSelftest {
    private ClientSelftest() {}

    private static final boolean ON = Boolean.getBoolean("einerzuviel.selftest");
    static final Minecraft MC = Minecraft.getInstance();

    /** @param seconds Frist in echter Zeit */
    private record Step(String what, int seconds, boolean must, BooleanSupplier done) {}

    record Played(SoundInstance sound, long tick, Vec3 player) {}

    private static final List<Step> STEPS = new ArrayList<>();
    private static final List<String> RESULTS = new ArrayList<>();
    static final List<Played> SOUNDS = new ArrayList<>();
    private static int index;
    private static int age;
    private static long since;
    private static long frames;
    private static Runnable onFrame = () -> {};
    static Runnable onTick = () -> {};
    /** Laeuft in jedem Tick, auch zwischen den Schritten. */
    static Runnable always = () -> {};
    private static volatile int serverJobs;
    private static volatile String serverReason;
    static boolean walking;
    static boolean jumping;

    static Site site;
    private static Vec3 forest;
    private static Vec3 cave;
    static Vec3 hills;

    // ------------------------------------------------------------------ Ablaufsteuerung

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (!ON || event.phase != TickEvent.Phase.END) return;
        if (STEPS.isEmpty()) {
            switch (System.getProperty("einerzuviel.rolle", "")) {
                case "gastgeber" -> TwoClients.host();
                case "gast" -> TwoClients.guest();
                default -> script();
            }
        }
        if (index >= STEPS.size()) return;
        always.run();
        Step s = STEPS.get(index);
        if (age++ == 0) since = System.currentTimeMillis();
        boolean done;
        try {
            onTick.run();
            done = s.done().getAsBoolean();
        } catch (Throwable t) {
            EinerZuViel.LOGGER.error("[Client-Test] {}", s.what(), t);
            result(false, s.what() + ": " + t);
            done = true;
        }
        if (!done && System.currentTimeMillis() - since > s.seconds() * 1000L) {
            if (s.must()) result(false, "nicht erfuellt nach " + s.seconds() + " s: " + s.what());
            done = true;
        }
        if (done) {
            index++;
            age = 0;
            if (index >= STEPS.size()) finish();
        }
    }

    @SubscribeEvent
    public static void onRender(TickEvent.RenderTickEvent event) {
        if (!ON || event.phase != TickEvent.Phase.END) return;
        frames++;
        onFrame.run();
    }

    /** Laufen und Springen fuer den Test. Die Mod selbst darf danach noch eingreifen (Aussetzer). */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onInput(MovementInputUpdateEvent event) {
        if (!ON) return;
        if (walking) {
            event.getInput().up = true;
            event.getInput().forwardImpulse = 1f;
        }
        if (jumping) event.getInput().jumping = true;
    }

    static void result(boolean ok, String text) {
        RESULTS.add((ok ? "OK      " : "FEHLER  ") + text);
        EinerZuViel.LOGGER.info("[Client-Test] {} {}", ok ? "OK" : "FEHLER", text);
    }

    static void note(String text) {
        RESULTS.add("INFO    " + text);
        EinerZuViel.LOGGER.info("[Client-Test] INFO {}", text);
    }

    private static void finish() {
        try {
            Files.write(Path.of("ergebnis.txt"), RESULTS, StandardCharsets.UTF_8);
        } catch (IOException e) {
            EinerZuViel.LOGGER.error("Ergebnis nicht geschrieben", e);
        }
        MC.stop();
    }

    static void step(String what, int seconds, BooleanSupplier done) {
        STEPS.add(new Step(what, seconds, true, done));
    }

    static void act(String what, Runnable r) {
        step(what, 60, () -> {
            r.run();
            return true;
        });
    }

    static void idle(int ticks) {
        STEPS.add(new Step("warten", 120, false, () -> age > ticks));
    }

    static void check(String what, BooleanSupplier ok) {
        act(what, () -> result(ok.getAsBoolean(), what));
    }

    /** Wartet auf zwei neue Bilder und speichert dann eines. */
    static void shot(String name) {
        long[] start = {0};
        step("Bild " + name, 30, () -> {
            if (age == 1) start[0] = frames;
            if (frames < start[0] + 3) return false;
            grab(name);
            return true;
        });
    }

    static void grab(String name) {
        Screenshot.grab(MC.gameDirectory, name + ".png", MC.getMainRenderTarget(), c -> {});
    }

    // ------------------------------------------------------------------ Server

    static MinecraftServer server() {
        return MC.getSingleplayerServer();
    }

    static ServerPlayer me() {
        return server().getPlayerList().getPlayers().get(0);
    }

    static PlayerMind mind() {
        return MindStore.get(server()).of(me().getUUID());
    }

    static void server(String what, int seconds, Runnable job) {
        step(what, seconds, () -> {
            if (age == 1) {
                serverJobs++;
                server().execute(() -> {
                    try {
                        job.run();
                    } catch (Throwable t) {
                        EinerZuViel.LOGGER.error("[Client-Test] {}", what, t);
                        MC.execute(() -> result(false, what + ": " + t));
                    } finally {
                        serverJobs--;
                    }
                });
                return false;
            }
            return serverJobs == 0;
        });
    }

    static void teleport(Supplier<Vec3> to, float yaw) {
        server("teleportieren", 60, () -> {
            Vec3 p = to.get();
            me().teleportTo(me().serverLevel(), p.x, p.y, p.z, yaw, 0f);
            me().setHealth(20f);
        });
        idle(10);
        STEPS.add(new Step("Chunks zeichnen", 45, false, () -> age > 40 && MC.levelRenderer.hasRenderedAllChunks()));
    }

    private static void stage(int imitation) {
        server("Phase einstellen", 10, () -> {
            PlayerMind m = mind();
            m.stopScenes();
            m.imitation = imitation;
            m.pausedUntil = Long.MAX_VALUE / 2;
        });
    }

    static void time(int ticks) {
        server("Tageszeit", 10, () -> server().overworld().setDayTime(ticks));
        idle(5);
    }

    /** Versucht ein Ereignis, dreht sich notfalls weiter, bis es passt. */
    private static void event(String id, int turns) {
        int[] tries = {0};
        step("Ereignis " + id + " starten", 90, () -> {
            if (age % 12 == 1 && serverJobs == 0) {
                serverJobs++;
                serverReason = "?";
                server().execute(() -> {
                    try {
                        PlayerMind m = mind();
                        m.stopScenes();
                        m.snapshot = Snapshot.probe(me(), m);
                        m.lastHappened = -100000;
                        serverReason = HorrorDirector.launch(Ctx.of(me(), m), Events.byId(id));
                    } finally {
                        serverJobs--;
                    }
                });
                return false;
            }
            if (age % 12 != 6) return false;
            if (serverReason == null) return true;
            if (++tries[0] > turns) {
                result(false, "Ereignis " + id + " geht hier nicht: " + serverReason);
                return true;
            }
            MC.player.setYRot(MC.player.getYRot() + 360f / Math.max(1, turns));
            return false;
        });
    }

    private static void waitFor(String id, int seconds) {
        step("Ereignis " + id + " tritt ein", seconds, () -> mind().seen(id).uses > 0);
    }

    private static void ends(String id, int seconds) {
        step("Ereignis " + id + " endet", seconds, () -> mind().scenes.stream().noneMatch(s -> s.event().id().equals(id)));
    }

    // ------------------------------------------------------------------ Client

    static PresenceEntity figure() {
        if (MC.level == null) return null;
        for (Entity e : MC.level.entitiesForRendering()) {
            if (e instanceof PresenceEntity p && !p.isRemoved()) return p;
        }
        return null;
    }

    static void look(Vec3 target) {
        Vec3 d = target.subtract(MC.player.getEyePosition());
        MC.player.setYRot((float) Math.toDegrees(Mth.atan2(d.z, d.x)) - 90f);
        MC.player.setXRot((float) -Math.toDegrees(Mth.atan2(d.y, d.horizontalDistance())));
    }

    private static void lookAtFigure() {
        PresenceEntity f = figure();
        if (f != null) look(f.position().add(0, 1.1, 0));
    }

    static void fov(int v) {
        act("Sichtfeld", () -> MC.options.fov().set(v));
    }

    private static void figureAppears(String id) {
        step("Gestalt erscheint (" + id + ")", 20, () -> figure() != null);
    }

    private static void figureGone(String id) {
        step("Gestalt ist weg (" + id + ")", 60, () -> figure() == null);
        check("Gestalt verschwindet wieder: " + id, () -> figure() == null);
    }

    // ------------------------------------------------------------------ Drehbuch

    private static void script() {
        step("Startbildschirm", 240, () -> MC.screen instanceof TitleScreen && MC.getOverlay() == null);
        idle(20);
        settings();
        createWorld();
        prepare();
        terrain();
        figures();
        lies();
        perception();
        soundSystem();
        clientSettings();
        underground();
        everydayLife();
    }

    private static void settings() {
        act("Einstellungen oeffnen", () -> MC.setScreen(new SettingsScreen(MC.screen)));
        idle(5);
        shot("01_einstellungen_oben");
        act("nach unten scrollen", () -> MC.screen.children().forEach(c -> {
            if (c instanceof AbstractSelectionList<?> list) list.setScrollAmount(10000);
        }));
        shot("02_einstellungen_unten");
        act("Einstellung mit der Tastatur aendern", () -> {
            // Schieberegler fuer die Haeufigkeit: Mausklick genau wie ein Spieler
            MC.screen.children().forEach(c -> {
                if (c instanceof AbstractSelectionList<?> list) list.setScrollAmount(0);
            });
        });
        idle(5);
        boolean[] before = {false};
        act("Nebel-Schalter anklicken", () -> {
            before[0] = Config.FOG.get();
            int x = MC.screen.width / 2 + 80;
            // Kopfzeile (25) plus halber Knopf unter dem oberen Rand der Liste
            MC.screen.mouseClicked(x, 32 + 4 + 25 + 10, 0);
        });
        idle(12);
        check("Schalter im Menue wirkt", () -> Config.FOG.get() != before[0]);
        check("und steht in der Datei", () -> clientFile().contains("nebel = " + !before[0]));
        act("zurueck", () -> {
            MC.screen.mouseClicked(MC.screen.width / 2 + 80, 32 + 4 + 25 + 10, 0);
        });
        idle(12);
        check("Schalter wieder zurueck", () -> Config.FOG.get() == before[0] && clientFile().contains("nebel = " + before[0]));
        act("Einstellungen schliessen", () -> MC.screen.onClose());
        idle(5);
    }

    private static String clientFile() {
        try {
            return Files.readString(Path.of("config/einerzuviel-client.toml"));
        } catch (IOException e) {
            return "";
        }
    }

    static void createWorld() {
        act("Neue Survival-Welt", () -> {
            GameRules rules = new GameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
            rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
            MC.createWorldOpenFlows().createFreshLevel("selbsttest", new LevelSettings("Selbsttest", GameType.SURVIVAL, false,
                    Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(20240601L, true, false),
                    WorldPresets::createNormalWorldDimensions);
        });
        step("Welt betreten", 400, () -> MC.player != null && MC.level != null && MC.screen == null && server() != null
                && !server().getPlayerList().getPlayers().isEmpty());
        act("Tonprotokoll", ClientSelftest::listen);
        STEPS.add(new Step("Chunks zeichnen", 90, false, () -> age > 60 && MC.levelRenderer.hasRenderedAllChunks()));
        shot("03_neue_welt");
        check("Normale Survival-Welt, Mod ist aktiv", () -> MC.gameMode.getPlayerMode() == GameType.SURVIVAL
                && mind().nextBeat > server().overworld().getGameTime() + 10000);
    }

    static void listen() {
        MC.getSoundManager().addListener((sound, events) ->
                SOUNDS.add(new Played(sound, MC.level == null ? 0 : MC.level.getGameTime(), MC.player == null ? Vec3.ZERO : MC.player.position())));
    }

    /**
     * Wald, Hoehle, Bauplatz und Aussicht in der echten Landschaft. Die Welt hat einen festen Startwert, deshalb
     * sind gute Plaetze bekannt. Passt einer nicht (mehr), wird neu gesucht.
     */
    static void prepare() {
        server("Orte suchen", 240, () -> {
            ServerLevel level = server().overworld();
            ServerPlayer p = me();
            p.getAbilities().invulnerable = true;
            p.onUpdateAbilities();
            BlockPos spawn = level.getSharedSpawnPos();
            forest = surface(level, 309, -324);
            if (!Spots.standable(level, BlockPos.containing(forest)) || trunks(level, BlockPos.containing(forest)) < 5) forest = woods(level, spawn);
            BlockPos ground = new BlockPos(181, 68, -292);
            surface(level, 184, -290);
            if (!dry(level, ground)) ground = flat(level, forest == null ? spawn : BlockPos.containing(forest));
            site = new Site(level, ground);
            // Eine lange Wiese vor dem Haus: Der Gruss braucht freie Sicht auf 22 bis 40 Bloecke.
            site.fill(ground.offset(-6, -1, -6), ground.offset(14, -1, 54), Blocks.GRASS_BLOCK.defaultBlockState());
            site.fill(ground.offset(-6, 0, -6), ground.offset(14, 18, 54), Blocks.AIR.defaultBlockState());
            site.house();
            site.frame();
            site.armorStand();
            PlayerMind m = mind();
            m.pausedUntil = Long.MAX_VALUE / 2;
            site.known(m);
            m.arcs.roomTemplate = RoomTemplate.capture(level, site.bed());
            m.routines.add(site.record(p));
            cave = new Vec3(172.5, 29, -293.5);
            surface(level, 172, -294);
            if (!Spots.standable(level, BlockPos.containing(cave)) || level.canSeeSky(BlockPos.containing(cave))) cave = hollow(level, ground);
            hills = surface(level, -342, 536);
            if (!Spots.standable(level, BlockPos.containing(hills))) hills = view(level, spawn);
            note("Wald " + forest + ", Haus " + ground + ", Hoehle " + cave + ", Aussicht " + hills);
        });
        teleport(() -> site.front(10), 180f);
        shot("04_haus");
    }

    static Vec3 surface(ServerLevel level, int x, int z) {
        level.getChunk(x >> 4, z >> 4);
        return new Vec3(x + 0.5, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z + 0.5);
    }

    private static Vec3 woods(ServerLevel level, BlockPos from) {
        Pair<BlockPos, Holder<Biome>> found = level.findClosestBiome3d(b -> b.is(BiomeTags.IS_FOREST), from, 3000, 32, 64);
        if (found == null) return null;
        // Ein Platz mit moeglichst vielen Staemmen in passender Entfernung
        Vec3 best = surface(level, found.getFirst().getX(), found.getFirst().getZ());
        int most = -1;
        RandomSource r = RandomSource.create(3);
        for (int i = 0; i < 60; i++) {
            Vec3 p = surface(level, found.getFirst().getX() + r.nextInt(161) - 80, found.getFirst().getZ() + r.nextInt(161) - 80);
            BlockPos b = BlockPos.containing(p);
            if (!Spots.standable(level, b) || !level.getBlockState(b.below()).is(Blocks.GRASS_BLOCK)) continue;
            int trunks = trunks(level, b);
            if (trunks > most) {
                most = trunks;
                best = p;
            }
        }
        return best;
    }

    private static int trunks(ServerLevel level, BlockPos b) {
        int trunks = 0;
        for (int x = -34; x <= 34; x += 2) {
            for (int z = -34; z <= 34; z += 2) {
                BlockPos top = BlockPos.containing(surface(level, b.getX() + x, b.getZ() + z)).below();
                if (x * x + z * z > 16 * 16 && level.getBlockState(top).is(BlockTags.LOGS)) trunks++;
            }
        }
        return trunks;
    }

    /** Baumloses Land mit Hoehenunterschieden. */
    private static Vec3 view(ServerLevel level, BlockPos from) {
        Pair<BlockPos, Holder<Biome>> found = level.findClosestBiome3d(b -> b.is(Biomes.PLAINS) || b.is(Biomes.MEADOW) || b.is(Biomes.SAVANNA)
                || b.is(Biomes.SNOWY_PLAINS) || b.is(Biomes.DESERT) || b.is(Biomes.WINDSWEPT_HILLS), from, 5000, 32, 64);
        if (found == null) return Vec3.atBottomCenterOf(from);
        Vec3 best = null;
        double spread = -1;
        for (int i = 0; i < 40; i++) {
            Vec3 p = surface(level, found.getFirst().getX() + RandomSource.create(level.random.nextLong()).nextInt(161) - 80, found.getFirst().getZ() + RandomSource.create(level.random.nextLong()).nextInt(161) - 80);
            if (!Spots.standable(level, BlockPos.containing(p))) continue;
            double highest = 0;
            for (int k = 0; k < 8; k++) {
                double a = k * Math.PI / 4;
                highest = Math.max(highest, surface(level, (int) (p.x + Math.cos(a) * 70), (int) (p.z + Math.sin(a) * 70)).y - p.y);
            }
            if (highest > spread) {
                spread = highest;
                best = p;
            }
        }
        return best == null ? surface(level, found.getFirst().getX(), found.getFirst().getZ()) : best;
    }

    private static BlockPos flat(ServerLevel level, BlockPos from) {
        BlockPos best = from;
        int bestSpread = Integer.MAX_VALUE;
        for (int dx = -128; dx <= 128; dx += 16) {
            for (int dz = -128; dz <= 128; dz += 16) {
                int min = Integer.MAX_VALUE;
                int max = Integer.MIN_VALUE;
                for (int x = -6; x <= 14; x += 5) {
                    for (int z = -6; z <= 34; z += 8) {
                        int h = (int) surface(level, from.getX() + dx + x, from.getZ() + dz + z).y;
                        min = Math.min(min, h);
                        max = Math.max(max, h);
                    }
                }
                BlockPos p = new BlockPos(from.getX() + dx, min, from.getZ() + dz);
                if (max - min < bestSpread && min > level.getSeaLevel() + 1 && dry(level, p)) {
                    bestSpread = max - min;
                    best = p;
                }
            }
        }
        return best;
    }

    /** Kein Wasser rundum und unter dem Haus genug natuerlicher Boden fuer das Nest. */
    private static boolean dry(ServerLevel level, BlockPos p) {
        for (int x = -10; x <= 20; x += 5) {
            for (int z = -10; z <= 60; z += 7) {
                BlockPos q = BlockPos.containing(surface(level, p.getX() + x, p.getZ() + z)).below();
                if (!level.getFluidState(q).isEmpty()) return false;
            }
        }
        for (int y = 3; y <= 14; y++) {
            if (!WorldGuard.natural(level.getBlockState(p.offset(3, -y, 2)))) return false;
        }
        return true;
    }

    private static Vec3 hollow(ServerLevel level, BlockPos near) {
        for (int ring = 0; ring < 14; ring++) {
            for (int i = 0; i < 60; i++) {
                int x = near.getX() + level.random.nextInt(ring * 32 + 33) - ring * 16 - 16;
                int z = near.getZ() + level.random.nextInt(ring * 32 + 33) - ring * 16 - 16;
                int top = (int) surface(level, x, z).y;
                for (int y = top - 14; y > -50; y--) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (Spots.standable(level, p) && level.getBlockState(p.above(2)).isAir()
                            && Spots.standable(level, p.north(3)) && Spots.standable(level, p.south(3))
                            && !level.canSeeSky(p)) return Vec3.atBottomCenterOf(p);
                }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ Wie oft klappt die Platzsuche in echter Landschaft?

    private static void terrain() {
        int[] hits = new int[4];
        int[] all = {0};
        for (int i = 0; i < 8; i++) {
            int n = i;
            teleport(() -> {
                double a = n * Math.PI / 4;
                BlockPos spawn = server().overworld().getSharedSpawnPos();
                return surface(server().overworld(), spawn.getX() + (int) (Math.cos(a) * 700), spawn.getZ() + (int) (Math.sin(a) * 700));
            }, 0f);
            server("Platzsuche messen", 30, () -> {
                ServerPlayer p = me();
                Dice dice = Ctx.dice(p.level().random);
                for (int k = 0; k < 6; k++) {
                    p.setYRot(k * 60f);
                    all[0]++;
                    if (Spots.tree(p, 16, 38, dice) != null) hits[0]++;
                    if (Spots.ridge(p, 45, 110, dice) != null || Spots.open(p, 42, 76, 8, 55, Spots.Visible.HEAD, dice) != null) hits[1]++;
                    if (Spots.open(p, 22, 40, 6, 42, Spots.Visible.WHOLE, dice) != null) hits[2]++;
                    if (Spots.open(p, 8, 16, 31, 42, Spots.Visible.HEAD, dice) != null) hits[3]++;
                }
            });
        }
        act("Quoten", () -> note(String.format("Platz gefunden in echter Landschaft (%d Versuche): Waldrand %d %%, Huegel %d %%, Gruss %d %%, Augenwinkel %d %%",
                all[0], hits[0] * 100 / all[0], hits[1] * 100 / all[0], hits[2] * 100 / all[0], hits[3] * 100 / all[0])));
    }

    // ------------------------------------------------------------------ Die Gestalt

    private static void figures() {
        // Am Waldrand, Phase 2: fast schwarz
        stage(20);
        time(9000);
        teleport(() -> forest, 0f);
        event("waldrand", 12);
        figureAppears("waldrand");
        shot("10_waldrand_normal");
        fov(30);
        act("hinsehen", ClientSelftest::lookAtFigure);
        shot("11_waldrand_nah_phase2");
        figureGone("waldrand");
        shot("12_waldrand_danach");
        fov(70);

        // Auf dem Huegel: dort, wo man weit sehen kann
        teleport(() -> hills, 0f);
        event("huegel", 12);
        figureAppears("huegel");
        fov(30);
        act("hinsehen", ClientSelftest::lookAtFigure);
        shot("13_huegel");
        act("weiter hinsehen", () -> onTick = ClientSelftest::lookAtFigure);
        figureGone("huegel");
        act("Blick loslassen", () -> onTick = () -> {});
        fov(70);

        // Der Gruss in Phase 3 und 4
        for (int imitation : new int[]{45, 90}) {
            int phase = imitation == 45 ? 3 : 4;
            stage(imitation);
            time(phase == 3 ? 11500 : 6000);
            teleport(() -> site.front(4), 0f);
            event("gruss", 8);
            figureAppears("gruss");
            fov(30);
            act("hinsehen", () -> onTick = ClientSelftest::lookAtFigure);
            idle(5);
            shot("2" + phase + "_gruss_phase" + phase);
            act("ducken", () -> MC.options.keyShift.setDown(true));
            idle(24);
            shot("2" + phase + "_gruss_phase" + phase + "_geduckt");
            check("Gestalt duckt sich mit (Phase " + phase + ")", () -> figure() != null && figure().isDucked());
            act("aufstehen", () -> MC.options.keyShift.setDown(false));
            idle(10);
            act("noch einmal ducken", () -> MC.options.keyShift.setDown(true));
            idle(8);
            act("aufstehen", () -> MC.options.keyShift.setDown(false));
            STEPS.add(new Step("auf die Antwort warten", 5, false, () -> mind().habits.greetings >= phase - 2));
            check("Gruss erkannt (Phase " + phase + ")", () -> mind().habits.greetings >= phase - 2);
            act("Blick loslassen", () -> onTick = () -> {});
            fov(70);
            stage(imitation);
            idle(12);
        }

        // Nahaufnahme: Umriss, halb erkannt, fast du
        for (int imitation : new int[]{25, 62, 95}) {
            stage(imitation);
            time(imitation == 25 ? 13000 : 6000);
            teleport(() -> site.front(6), 0f);
            server("Gestalt aus der Naehe", 10, () -> {
                PlayerMind m = mind();
                Vec3 there = site.front(9.5);
                PresenceEntity e = m.presence.appear(me(), m, there, Ctx.dice(me().level().random));
                onTick = e::keepAlive;
            });
            figureAppears("Nahaufnahme");
            act("hinsehen", ClientSelftest::lookAtFigure);
            shot("25_nah_" + imitation);
            if (imitation == 95) ownSkinSetting();
            act("loslassen", () -> onTick = () -> {});
            figureGone("Nahaufnahme");
        }

        // Am Fenster, nachts von innen
        stage(45);
        time(14500);
        teleport(() -> site.spot(4.5, 0, 4.5), 0f);
        act("zum Fenster sehen", () -> look(site.at(6, 1, 8).getCenter()));
        event("fenster", 1);
        figureAppears("fenster");
        act("hinsehen", ClientSelftest::lookAtFigure);
        shot("30_fenster");
        figureGone("fenster");
        shot("31_fenster_danach");

        // Die Probe: jemand geht deine Runde
        stage(90);
        teleport(() -> site.front(9), 180f);
        event("probe", 1);
        figureAppears("probe");
        fov(45);
        act("hinsehen", ClientSelftest::lookAtFigure);
        for (int i = 1; i <= 4; i++) {
            idle(24);
            act("hinsehen", ClientSelftest::lookAtFigure);
            shot("32_probe_" + i);
        }
        figureGone("probe");
        fov(70);

        // Der stille Schreck
        teleport(() -> site.front(20), 0f);
        time(18000);
        event("schreck", 1);
        idle(110);
        int[] seen = {0};
        act("auf Bild warten", () -> onFrame = () -> {
            if (figure() != null && seen[0] < 3) grab("33_schreck_" + ++seen[0]);
        });
        server("Truhe schliessen", 10, () -> List.copyOf(mind().scenes).forEach(s -> s.onAct(Routine.Act.CONTAINER_CLOSE, BlockPos.ZERO)));
        waitFor("schreck", 10);
        figureGone("schreck");
        act("Bildwache aus", () -> onFrame = () -> {});
        check("Schreck war zu sehen", () -> seen[0] > 0);
    }

    private static void ownSkinSetting() {
        double[] light = {0, 0};
        act("Helligkeit mit eigenem Skin", () -> {
            light[0] = brightness();
            Settings.set(Config.SHOW_OWN_SKIN, false);
        });
        shot("26_ohne_eigenen_skin");
        act("Helligkeit ohne eigenen Skin", () -> {
            light[1] = brightness();
            Settings.reset(Config.SHOW_OWN_SKIN);
            result(light[1] < light[0] * 0.5, String.format("Einstellung eigenerSkin wirkt: Helligkeit %.2f mit, %.2f ohne", light[0], light[1]));
        });
    }

    /** Mittlere Helligkeit knapp ueber der Bildmitte, von 0 bis 1. */
    private static double brightness() {
        try (NativeImage image = Screenshot.takeScreenshot(MC.getMainRenderTarget())) {
            double sum = 0;
            int n = 0;
            for (int x = image.getWidth() / 2 - 24; x <= image.getWidth() / 2 + 24; x += 4) {
                for (int y = image.getHeight() / 2 - 60; y <= image.getHeight() / 2 - 16; y += 4) {
                    int c = image.getPixelRGBA(x, y);
                    sum += (c & 255) + (c >> 8 & 255) + (c >> 16 & 255);
                    n++;
                }
            }
            return sum / n / 765;
        }
    }

    // ------------------------------------------------------------------ Karte, Kompass, Bett

    private static void lies() {
        stage(45);
        time(6000);
        teleport(() -> site.front(12), 0f);
        server("Karte geben", 10, () -> {
            ServerPlayer p = me();
            p.setItemInHand(InteractionHand.MAIN_HAND, MapItem.create(p.serverLevel(), p.getBlockX(), p.getBlockZ(), (byte) 0, true, false));
        });
        act("auf die Karte sehen", () -> MC.player.setXRot(65f));
        idle(80);
        event("pfeil", 1);
        waitFor("pfeil", 10);
        idle(30);
        check("Zwei Spielerpfeile auf der Karte", () -> arrows() == 2);
        shot("40_karte_zweiter_pfeil");
        ends("pfeil", 45);
        idle(4);
        check("Danach nur noch ein Pfeil", () -> arrows() == 1);

        server("Kompass geben", 10, () -> {
            ServerPlayer p = me();
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COMPASS));
        });
        act("geradeaus sehen", () -> {
            MC.player.setXRot(10f);
            MC.player.setYRot(0f);
        });
        idle(60);
        float[] normal = {0};
        act("Nadel merken", () -> normal[0] = needle());
        shot("41_kompass_normal");
        server("Das Wesen steht genau gegenueber vom Weltspawn", 10, () -> {
            ServerPlayer p = me();
            Vec3 away = p.position().subtract(Vec3.atCenterOf(p.serverLevel().getSharedSpawnPos())).multiply(1, 0, 1).normalize();
            mind().presence.force(PresenceState.FAR, p.position().add(away.scale(110)));
        });
        event("nadel", 1);
        waitFor("nadel", 10);
        idle(60);
        shot("42_kompass_falsch");
        check("Kompassnadel zeigt woandershin", () -> Math.abs(needle() - normal[0]) > 0.03f);
        ends("nadel", 40);
        idle(60);
        check("Kompassnadel ist wieder normal", () -> Math.abs(Mth.positiveModulo(needle() - normal[0] + 0.5f, 1f) - 0.5f) < 0.03f);
        server("Haende leeren", 10, () -> me().setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY));
    }

    private static int arrows() {
        MapItemSavedData map = MapItem.getSavedData(MC.player.getMainHandItem(), MC.level);
        int n = 0;
        if (map != null) for (MapDecoration d : map.getDecorations()) if (d.getType() == MapDecoration.Type.PLAYER) n++;
        return n;
    }

    @SuppressWarnings("deprecation")
    private static float needle() {
        ItemStack stack = MC.player.getMainHandItem();
        return ItemProperties.getProperty(Items.COMPASS, new ResourceLocation("angle")).call(stack, MC.level, MC.player, 0);
    }

    // ------------------------------------------------------------------ Nebel und Schwarzblende

    private static void perception() {
        teleport(() -> hills, 0f);
        time(12200);
        shot("50_ohne_nebel");
        act("Nebel im Zeitraffer", () -> ClientEffects.receive(new EffectMessage(EffectMessage.Effect.FOG, 900, 0.3f, Vec3.ZERO)));
        step("Nebel wird dichter", 60, () -> ClientEffects.fog() < 0.45f);
        shot("51_nebel");
        act("Nebel beenden", () -> ClientEffects.receive(new EffectMessage(EffectMessage.Effect.FOG, 0, 1f, Vec3.ZERO)));
        step("Nebel geht langsam zurueck", 90, () -> ClientEffects.fog() > 0.99f);
        check("Nebel ist weg", () -> ClientEffects.fog() > 0.99f);

        long[] clock = {0};
        Vec3[] at = {null};
        time(18000);
        teleport(() -> site.front(2), 0f);
        // Zweimal hin und her, damit eine Spur entsteht
        for (int i = 0; i < 5; i++) {
            float yaw = i % 2 == 0 ? 0f : 180f;
            act("losgehen", () -> {
                MC.player.setYRot(yaw);
                walking = true;
            });
            idle(90);
            act("stehen", () -> walking = false);
            idle(30);
        }
        act("Uhr merken", () -> {
            clock[0] = MC.level.getDayTime();
            at[0] = MC.player.position();
        });
        event("aussetzer", 1);
        idle(45);
        check("Bild ist schwarz und der Koerper gehorcht nicht", () -> ClientEffects.darkness(0f) > 0.99f && ClientEffects.frozen());
        shot("52_aussetzer");
        ends("aussetzer", 20);
        idle(10);
        check("Man sieht wieder", () -> ClientEffects.darkness(0f) == 0f && !ClientEffects.frozen());
        check("Es ist Zeit vergangen", () -> MC.level.getDayTime() - clock[0] >= 600);
        act("Strecke", () -> note("Aussetzer hat " + Math.round(MC.player.position().distanceTo(at[0])) + " Bloecke versetzt"));
        shot("53_nach_dem_aussetzer");

        act("Aussetzer ohne Zeitsprung", () -> {
            Settings.set(Config.BLACKOUT_SKIPS_TIME, false);
            clock[0] = MC.level.getDayTime();
        });
        event("aussetzer", 1);
        idle(30);
        ends("aussetzer", 20);
        idle(25);
        check("Einstellung aussetzerKostetZeit wirkt", () -> MC.level.getDayTime() == clock[0]);
        act("zurueck", () -> Settings.reset(Config.BLACKOUT_SKIPS_TIME));
    }

    // ------------------------------------------------------------------ Ton

    private static List<Played> played(SoundEvent sound) {
        return SOUNDS.stream().filter(p -> p.sound().getLocation().equals(sound.getLocation())).toList();
    }

    private static void playWorld(SoundEvent sound, SoundSource source, double distance) {
        Vec3 p = MC.player.position().add(distance, 0, 0);
        MC.getSoundManager().play(new SimpleSoundInstance(sound, source, 1f, 1f, SoundInstance.createUnseededRandom(), p.x, p.y, p.z));
    }

    private static void soundSystem() {
        time(6000);
        teleport(() -> site.front(2), 0f);
        for (var r : List.of(ModRegistry.WHISPER, ModRegistry.VOICE, ModRegistry.BREATH, ModRegistry.KNOCK, ModRegistry.SCRATCH,
                ModRegistry.CREAK, ModRegistry.RUSTLE, ModRegistry.PRESSURE, ModRegistry.BLACKOUT)) {
            String name = r.getId().getPath();
            act("Klang " + name, () -> {
                SOUNDS.clear();
                boolean head = name.equals("druck") || name.equals("aussetzer");
                ClientSounds.receive(new WhisperMessage(r.getId(), head ? WhisperMessage.Where.HEAD : WhisperMessage.Where.WORLD,
                        MC.player.position().add(4, 1, 0), 0.8f, 1f));
            });
            idle(4);
            check("Klang laeuft wirklich: " + name, () -> played(r.get()).size() == 1 && MC.getSoundManager().isActive(played(r.get()).get(0).sound()));
        }
        act("Klopfen zwoelfmal", () -> {
            SOUNDS.clear();
            for (int i = 0; i < 12; i++) {
                ClientSounds.receive(new WhisperMessage(ModRegistry.KNOCK.getId(), WhisperMessage.Where.WORLD, MC.player.position().add(3, 1, 0), 0.5f, 1f));
            }
        });
        check("Nie zweimal dieselbe Aufnahme hintereinander", () -> {
            List<Played> list = played(ModRegistry.KNOCK.get());
            for (int i = 1; i < list.size(); i++) {
                if (list.get(i).sound().getSound().getLocation().equals(list.get(i - 1).sound().getSound().getLocation())) return false;
            }
            return list.size() == 12;
        });
        idle(20);

        // Stille: Tiere, Regen und Musik weg, Monster und eigene Schritte bleiben
        act("Stille an", () -> {
            SOUNDS.clear();
            ClientEffects.receive(new EffectMessage(EffectMessage.Effect.SILENCE, 200, 1f, Vec3.ZERO));
            playWorld(SoundEvents.COW_AMBIENT, SoundSource.NEUTRAL, 5);
            playWorld(SoundEvents.WEATHER_RAIN, SoundSource.WEATHER, 5);
            playWorld(SoundEvents.STONE_BREAK, SoundSource.BLOCKS, 12);
            playWorld(SoundEvents.ZOMBIE_AMBIENT, SoundSource.HOSTILE, 5);
            playWorld(SoundEvents.CREEPER_PRIMED, SoundSource.HOSTILE, 5);
            playWorld(SoundEvents.GRASS_STEP, SoundSource.PLAYERS, 0);
            playWorld(SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 3);
        });
        idle(2);
        check("Stille: Kuh, Regen und ferne Bloecke sind nicht zu hoeren", () -> played(SoundEvents.COW_AMBIENT).isEmpty()
                && played(SoundEvents.WEATHER_RAIN).isEmpty() && played(SoundEvents.STONE_BREAK).isEmpty());
        check("Stille: Monster, eigene Schritte und eigene Truhe bleiben hoerbar", () -> played(SoundEvents.ZOMBIE_AMBIENT).size() == 1
                && played(SoundEvents.CREEPER_PRIMED).size() == 1 && played(SoundEvents.GRASS_STEP).size() == 1 && played(SoundEvents.CHEST_OPEN).size() == 1);
        act("Stille aus", () -> {
            ClientEffects.receive(new EffectMessage(EffectMessage.Effect.SILENCE, 0, 0f, Vec3.ZERO));
            playWorld(SoundEvents.COW_AMBIENT, SoundSource.NEUTRAL, 5);
        });
        idle(2);
        check("Danach ist die Kuh wieder da", () -> played(SoundEvents.COW_AMBIENT).size() == 1);

        // Versatz: eigene Schritte kommen verzoegert von hinten
        act("Versatz an und losgehen", () -> {
            SOUNDS.clear();
            MC.player.setYRot(0f);
            ClientEffects.receive(new EffectMessage(EffectMessage.Effect.ECHO_STEPS, 160, 10f, Vec3.ZERO));
            walking = true;
        });
        idle(90);
        act("stehen", () -> walking = false);
        idle(25);
        act("Versatz pruefen", () -> {
            List<Played> own = SOUNDS.stream().filter(p -> p.sound().getLocation().getPath().startsWith("block.")
                    && p.sound().getLocation().getPath().endsWith(".step") && p.sound().getSource() == SoundSource.PLAYERS).toList();
            long behind = own.stream().filter(p -> new Vec3(p.sound().getX(), p.sound().getY(), p.sound().getZ()).distanceTo(p.player()) > 1.2).count();
            result(behind >= 4 && own.size() - behind >= 4, "Versatz: " + (own.size() - behind) + " eigene Schritte, " + behind + " von hinten");
        });

        // Anpassung an die Lautstaerke der Umgebung
        float[] quiet = {0};
        idle(100);
        act("leise Umgebung", () -> {
            quiet[0] = ClientSounds.noise();
            for (int i = 0; i < 8; i++) playWorld(SoundEvents.STONE_BREAK, SoundSource.BLOCKS, 2);
        });
        idle(1);
        check("Tonsystem merkt, dass es lauter geworden ist", () -> ClientSounds.noise() > quiet[0] + 0.2f);
        act("Ton-Info", () -> note("Tonsystem: " + MC.getSoundManager().getDebugString()));
    }

    // ------------------------------------------------------------------ Einstellungen jedes Spielers

    private static float farPlane;

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onFog(ViewportEvent.RenderFog event) {
        if (ON && event.getMode() == FogRenderer.FogMode.FOG_TERRAIN) farPlane = event.getFarPlaneDistance();
    }

    private static void clientSettings() {
        float[] far = {0, 0};
        act("Sichtweite ohne Nebel", () -> {
            far[0] = farPlane;
            ClientEffects.receive(new EffectMessage(EffectMessage.Effect.FOG, 900, 0.3f, Vec3.ZERO));
        });
        step("Nebel wird dichter", 60, () -> ClientEffects.fog() < 0.5f);
        act("Nebel in den Einstellungen abschalten", () -> {
            far[1] = farPlane;
            Settings.set(Config.FOG, false);
        });
        idle(10);
        check("Einstellung nebel wirkt", () -> far[1] < far[0] * 0.6f && Math.abs(farPlane - far[0]) < 1f);
        act("Nebel wieder erlauben und beenden", () -> {
            note(String.format("Sichtweite %.0f, mit Nebel %.0f, abgeschaltet %.0f", far[0], far[1], farPlane));
            Settings.reset(Config.FOG);
            ClientEffects.receive(new EffectMessage(EffectMessage.Effect.FOG, 0, 1f, Vec3.ZERO));
        });
        check("Einstellung stille wirkt", () -> {
            SOUNDS.clear();
            Settings.set(Config.SILENCE, false);
            ClientEffects.receive(new EffectMessage(EffectMessage.Effect.SILENCE, 100, 1f, Vec3.ZERO));
            playWorld(SoundEvents.COW_AMBIENT, SoundSource.NEUTRAL, 5);
            Settings.reset(Config.SILENCE);
            playWorld(SoundEvents.SHEEP_AMBIENT, SoundSource.NEUTRAL, 5);
            ClientEffects.receive(new EffectMessage(EffectMessage.Effect.SILENCE, 0, 0f, Vec3.ZERO));
            return played(SoundEvents.COW_AMBIENT).size() == 1 && played(SoundEvents.SHEEP_AMBIENT).isEmpty();
        });
        check("Einstellung lautstaerke wirkt", () -> {
            SOUNDS.clear();
            for (double v : new double[]{1.0, 0.5, 0.0}) {
                Settings.set(Config.VOLUME, v);
                ClientSounds.receive(new WhisperMessage(ModRegistry.KNOCK.getId(), WhisperMessage.Where.WORLD, MC.player.position().add(3, 1, 0), 0.5f, 1f));
            }
            Settings.reset(Config.VOLUME);
            List<Played> list = played(ModRegistry.KNOCK.get());
            return list.size() == 2 && Math.abs(list.get(1).sound().getVolume() / list.get(0).sound().getVolume() - 0.5f) < 0.02f;
        });
    }

    // ------------------------------------------------------------------ Unter der Erde

    private static void underground() {
        server("Hoehle vorhanden?", 10, () -> {
            if (cave == null) MC.execute(() -> result(false, "keine Hoehle gefunden"));
        });
        stage(45);
        time(6000);
        act("Helligkeit hoch, damit man auf den Bildern etwas erkennt", () -> MC.options.gamma().set(1.0));
        teleport(() -> cave == null ? site.front(20) : cave, 0f);
        shot("60_hoehle");
        act("Hoehle erkunden", () -> {
            walking = true;
            onTick = () -> {
                if (MC.level.getGameTime() % 30 == 0) MC.player.setYRot(MC.player.getYRot() + 70);
                jumping = MC.player.horizontalCollision;
            };
        });
        idle(500);
        long[] start = {0};
        server("Zimmer vormerken", 10, () -> {
            PlayerMind m = mind();
            m.snapshot = Snapshot.probe(me(), m);
            m.lastHappened = -100000;
            String reason = HorrorDirector.launch(Ctx.of(me(), m), Events.byId("zimmer"));
            if (reason != null) throw new IllegalStateException(reason);
        });
        act("Uhr", () -> start[0] = System.currentTimeMillis());
        // Der Spieler laeuft dabei weiter durch die Hoehle, wie im richtigen Spiel.
        waitFor("zimmer", 300);
        act("stehen bleiben", () -> {
            onTick = () -> {};
            walking = false;
            jumping = false;
        });
        act("Zimmer", () -> {
            BlockPos room = mind().arcs.room;
            result(room != null, "Das Zimmer entsteht in einer echten Hoehle" + (room == null ? "" : " nach "
                    + (System.currentTimeMillis() - start[0]) / 1000 + " s, " + Math.round(Math.sqrt(room.distToCenterSqr(MC.player.position()))) + " Bloecke entfernt"));
        });
        server("Nachtsicht fuer das Bild", 10, () -> me().addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 1200, 0, false, false)));
        teleport(ClientSelftest::beforeTheDoor, 0f);
        act("zur Tuer sehen", () -> {
            if (mind().arcs.room != null) look(roomDoor().getCenter().add(0, 0.4, 0));
        });
        idle(10);
        shot("61_zimmer_tuer_in_der_hoehle");
        server("Nachtsicht aus", 10, () -> me().removeAllEffects());
        teleport(() -> mind().arcs.room == null ? site.front(20) : Vec3.atBottomCenterOf(mind().arcs.room.above()), 0f);
        for (int i = 0; i < 4; i++) {
            int n = i;
            act("umsehen", () -> {
                if (mind().arcs.room != null) {
                    MC.player.setYRot(n * 90f + 45f);
                    MC.player.setXRot(20f);
                }
            });
            shot("62_zimmer_innen_" + (i + 1));
        }

        act("Helligkeit normal", () -> MC.options.gamma().set(0.5));

        // Das Nest
        teleport(() -> site.front(30), 0f);
        server("Verlorenes", 10, () -> {
            mind().lost.add(new ItemStack(Items.IRON_SWORD));
            mind().habits.doors = 41;
            mind().habits.containers = 63;
            mind().habits.lookBehinds = 7;
            mind().habits.secondsStill = 1500;
            mind().habits.nights = 5;
        });
        event("nest", 1);
        waitFor("nest", 120);
        ItemStack[] book = {ItemStack.EMPTY};
        teleport(() -> mind().arcs.nest == null ? site.front(20) : Vec3.atBottomCenterOf(mind().arcs.nest), 0f);
        server("Buch holen", 10, () -> {
            if (mind().arcs.nest != null && server().overworld().getBlockEntity(mind().arcs.nest.offset(-1, 0, -1)) instanceof BarrelBlockEntity box) {
                book[0] = box.getItem(13).copy();
            }
        });
        for (int i = 0; i < 2; i++) {
            int n = i;
            act("umsehen", () -> {
                MC.player.setYRot(n * 180f);
                MC.player.setXRot(5f);
            });
            shot("63_nest_" + (i + 1));
        }
        for (int page = 0; page < 5; page++) {
            int n = page;
            act("Buch lesen", () -> {
                BookViewScreen screen = new BookViewScreen(new BookViewScreen.WrittenBookAccess(book[0]));
                MC.setScreen(screen);
                screen.setPage(n);
            });
            shot("64_buch_seite_" + (page + 1));
        }
        act("Buch zu", () -> MC.setScreen(null));
        check("Nest enthaelt das Buch", () -> book[0].is(Items.WRITTEN_BOOK));
    }

    private static BlockPos roomDoor() {
        BlockPos room = mind().arcs.room;
        BlockPos best = room;
        double far = -1;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            for (int i = 5; i <= 11; i++) {
                BlockPos p = room.relative(d, i);
                if (server().overworld().getBlockState(p).getBlock() instanceof net.minecraft.world.level.block.DoorBlock && i > far) {
                    far = i;
                    best = p;
                }
            }
        }
        return best;
    }

    private static Vec3 beforeTheDoor() {
        BlockPos room = mind().arcs.room;
        if (room == null) return site.front(20);
        BlockPos door = roomDoor();
        Vec3 out = door.getCenter().subtract(room.getCenter()).multiply(1, 0, 1).normalize();
        BlockPos p = door;
        for (int i = 1; i <= 4; i++) {
            BlockPos q = Spots.nearestFloor(server().overworld(), Mth.floor(door.getX() + 0.5 + out.x * i), p.getY(), Mth.floor(door.getZ() + 0.5 + out.z * i));
            if (q == null || Math.abs(q.getY() - p.getY()) > 1) break;
            p = q;
        }
        return Vec3.atBottomCenterOf(p);
    }

    // ------------------------------------------------------------------ Fuenf Minuten von selbst

    private static void everydayLife() {
        Map<String, Integer> happened = new TreeMap<>();
        Map<String, Integer> places = new TreeMap<>();
        Map<String, Integer> states = new TreeMap<>();
        int[] danger = {0};
        int[] stuck = {0};
        PlayerMind.LogEntry[] last = {null};
        double[] sum = {0, 0, 0};
        server("Alles auf Alltag", 20, () -> {
            MinecraftServer s = server();
            s.setDifficulty(Difficulty.NORMAL, true);
            s.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(true, s);
            s.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(true, s);
            me().getAbilities().invulnerable = false;
            me().onUpdateAbilities();
            s.overworld().setDayTime(6000);
            PlayerMind m = mind();
            m.stopScenes();
            m.pausedUntil = 0;
            m.nextBeat = 0;
            m.imitation = 40;
            m.tension.restore(0, false);
            m.log.clear();
            // Mehr als das Menue erlaubt, damit in zehn Minuten sicher etwas vorkommt
            Settings.set(Config.FREQUENCY, 10.0);
            Settings.set(Config.GRACE_MINUTES, 0);
            HorrorDirector.takeWorstMicros();
        });
        teleport(() -> hills, 0f);
        act("von selbst laufen", () -> onTick = () -> {
            if (MC.screen instanceof DeathScreen) {
                MC.player.respawn();
                MC.setScreen(null);
                return;
            }
            long t = MC.level.getGameTime();
            if (t % 60 == 0) MC.player.setYRot(MC.player.getYRot() + (t / 60 * 77 % 120) - 60);
            boolean walk = t % 400 < 300;
            stuck[0] = walk && MC.player.getDeltaMovement().horizontalDistanceSqr() < 0.0004 ? stuck[0] + 1 : 0;
            if (stuck[0] > 30) {
                stuck[0] = 0;
                MC.player.setYRot(MC.player.getYRot() + 130);
            }
            // Alle anderthalb Minuten ein anderer Ort, und nicht im Meer verschwinden
            Vec3[] tour = {hills, forest, site.front(4), cave == null ? forest : cave};
            if (t % 1800 == 0 || MC.player.isInWater() && t % 100 == 0) {
                Vec3 to = tour[(int) (t / 1800 % tour.length)];
                server().execute(() -> me().teleportTo(me().serverLevel(), to.x, to.y, to.z, 0f, 0f));
            }
            if (t % 20 == 0) {
                Snapshot now = mind().snapshot;
                places.merge(now.place() + (now.night() ? " nachts" : ""), 1, Integer::sum);
                states.merge(mind().presence.state().name(), 1, Integer::sum);
                if (now.danger()) danger[0]++;
            }
            walking = walk;
            jumping = walk && (MC.player.horizontalCollision || MC.player.isInWater());
            sum[0] += MC.getFps();
            sum[1] += server().getAverageTickTime();
            sum[2]++;
            List<PlayerMind.LogEntry> log = new ArrayList<>(mind().log);
            for (int i = log.indexOf(last[0]) + 1; i < log.size(); i++) {
                last[0] = log.get(i);
                if (Events.byId(last[0].event()) != null) happened.merge(last[0].event(), 1, Integer::sum);
            }
        });
        for (int i = 0; i < 5; i++) idle(2300);
        shot("70_alltag");
        act("anhalten", () -> {
            onTick = () -> {};
            walking = false;
            jumping = false;
            note("Alltag in der echten Welt (" + Math.round(sum[2] / 20) + " s, zehnfache Haeufigkeit): " + happened);
            note("Orte in Sekunden " + places + ", Wesen " + states + ", in Gefahr " + danger[0] + " s");
            note(String.format("Bilder pro Sekunde (Software-Grafik) %.1f, Server %.2f ms pro Tick, davon Regie %.0f us, laengster Regie-Tick %.0f us",
                    sum[0] / sum[2], sum[1] / sum[2], HorrorDirector.averageMicros(), HorrorDirector.takeWorstMicros()));
        });
        // Die Abstaende sind Zufall. Wie viele es sind, steht oben in der Notiz und wird im Server-Test ueber Stunden gemessen.
        check("Von selbst sind Ereignisse passiert", () -> !happened.isEmpty());
        check("Keine Szene ist abgestuerzt", () -> HorrorDirector.errors() == 0);
        server("aufraeumen", 20, () -> List.copyOf(mind().scenes).forEach(Scene::close));
        act("Befehl im echten Client", () -> MC.player.connection.sendCommand("einerzuviel status"));
        idle(20);
        shot("71_status");
        act("Welt verlassen", () -> {
            MC.level.disconnect();
            MC.clearLevel();
        });
        step("Welt gespeichert", 120, () -> MC.getSingleplayerServer() == null);
        check("Weltdaten der Mod sind gespeichert", () -> Files.exists(Path.of("saves/selbsttest/data/einerzuviel.dat")));
        check("Nach dem Verlassen ist alles zurueckgesetzt", () -> ClientEffects.fog() == 1f && ClientEffects.darkness(0f) == 0f);
    }
}
