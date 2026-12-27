package de.nacedev.einerzuviel.selftest;

import com.mojang.authlib.GameProfile;
import de.nacedev.einerzuviel.EinerZuViel;
import de.nacedev.einerzuviel.net.EffectMessage;
import de.nacedev.einerzuviel.net.WhisperMessage;
import de.nacedev.einerzuviel.registry.ModRegistry;
import de.nacedev.einerzuviel.util.Sight;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingAttackEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Ein kuenstlicher Spieler fuer die Tests. Auf dem Server ist er ein ganz normaler ServerPlayer. Was sonst ueber
 * das Netzwerk zu seinem Client ginge, wird hier mitgeschrieben und kann geprueft werden.
 */
final class Fake {
    /** @param tick Spielzeit, zu der das Paket kam, @param distance und angle vom Spieler aus gesehen */
    record Heard(long tick, SoundEvent sound, Vec3 pos, float volume, float pitch, double distance, double angle) {}

    record Felt(long tick, EffectMessage msg) {}

    record Whispered(long tick, WhisperMessage msg) {}

    final ServerPlayer player;
    final List<Heard> sounds = new ArrayList<>();
    final List<Felt> effects = new ArrayList<>();
    final List<Whispered> whispers = new ArrayList<>();
    final List<String> messages = new ArrayList<>();
    /** Wie oft eine Gestalt bei diesem Spieler erschienen ist, und wie viele er gerade sieht. */
    int figuresShown;
    final List<Integer> figuresNow = new ArrayList<>();
    int stopSounds;
    float damageTaken;

    private final EmbeddedChannel channel;
    private final Deque<Vec3> path = new ArrayDeque<>();
    private double speed = 0.2;
    private float lastHealth = 20f;
    private boolean gone;
    private static int count;

    static {
        // Die kuenstlichen Spieler gehen durch Waende. Ersticken sollen sie dabei nicht.
        MinecraftForge.EVENT_BUS.addListener((LivingAttackEvent e) -> {
            if (e.getSource().is(DamageTypes.IN_WALL)) e.setCanceled(true);
        });
    }

    private Fake(ServerPlayer player, EmbeddedChannel channel) {
        this.player = player;
        this.channel = channel;
    }

    static Fake join(ServerLevel level, String name, Vec3 pos, float yaw) {
        MinecraftServer server = level.getServer();
        server.getPlayerList().setViewDistance(10);
        server.getPlayerList().setSimulationDistance(10);
        // Jedes Mal eine neue Kennung, damit kein alter Spielstand geladen wird.
        ServerPlayer p = new ServerPlayer(server, level, new GameProfile(UUIDUtil.createOfflinePlayerUUID(name + count++), name));
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        EmbeddedChannel channel = new EmbeddedChannel(connection);
        Fake fake = new Fake(p, channel);
        server.getPlayerList().placeNewPlayer(connection, p);
        p.setGameMode(GameType.SURVIVAL);
        fake.put(pos, yaw);
        return fake;
    }

    void leave() {
        if (gone) return;
        gone = true;
        player.server.getPlayerList().remove(player);
    }

    // ------------------------------------------------------------------ Bewegen

    void put(Vec3 pos, float yaw) {
        player.stopRiding();
        player.absMoveTo(pos.x, pos.y, pos.z, yaw, 0f);
        player.setYHeadRot(yaw);
        player.setOnGround(true);
        player.serverLevel().getChunkSource().move(player);
    }

    void look(float yaw) {
        player.setYRot(yaw);
        player.setXRot(0f);
    }

    void lookAt(Vec3 target) {
        Vec3 d = target.subtract(player.getEyePosition());
        player.setYRot((float) Math.toDegrees(Mth.atan2(d.z, d.x)) - 90f);
        player.setXRot((float) -Math.toDegrees(Mth.atan2(d.y, d.horizontalDistance())));
    }

    /** Geht die Punkte der Reihe nach ab, Blick in Laufrichtung. */
    void walk(double blocksPerTick, Vec3... points) {
        speed = blocksPerTick;
        path.clear();
        path.addAll(List.of(points));
    }

    void stop() {
        path.clear();
    }

    boolean arrived() {
        return path.isEmpty();
    }

    // ------------------------------------------------------------------ Handeln, wie ueber den echten Client

    void use(BlockPos pos) {
        player.gameMode.useItemOn(player, player.serverLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }

    void place(ItemStack stack, BlockPos on) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        player.gameMode.useItemOn(player, player.serverLevel(), stack, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(on).add(0, 0.5, 0), Direction.UP, on, false));
    }

    // ------------------------------------------------------------------ Tick

    void tick() {
        if (gone) return;
        Vec3 pos = player.position();
        if (!path.isEmpty()) {
            Vec3 way = path.peek().subtract(pos);
            double d = way.horizontalDistance();
            if (d <= speed) {
                pos = path.poll();
            } else {
                player.setYRot((float) Math.toDegrees(Mth.atan2(way.z, way.x)) - 90f);
                pos = pos.add(way.normalize().scale(speed));
            }
        }
        // Wie ServerGamePacketListenerImpl.tick: erst der Spieler-Tick, danach gilt die gemeldete Position.
        player.absMoveTo(pos.x, pos.y, pos.z, player.getYRot(), player.getXRot());
        player.doTick();
        if (!player.isSleeping()) {
            player.absMoveTo(pos.x, pos.y, pos.z, player.getYRot(), player.getXRot());
            player.setOnGround(true);
            player.resetFallDistance();
            player.serverLevel().getChunkSource().move(player);
        }
        if (player.getHealth() < lastHealth) damageTaken += lastHealth - player.getHealth();
        lastHealth = player.getHealth();
        for (Object o = channel.readOutbound(); o != null; o = channel.readOutbound()) {
            if (o instanceof Packet<?> packet) receive(packet);
        }
    }

    private void receive(Packet<?> packet) {
        long now = player.level().getGameTime();
        if (packet instanceof ClientboundBundlePacket bundle) {
            bundle.subPackets().forEach(this::receive);
        } else if (packet instanceof ClientboundSoundPacket s) {
            Vec3 at = new Vec3(s.getX(), s.getY(), s.getZ());
            sounds.add(new Heard(now, s.getSound().value(), at, s.getVolume(), s.getPitch(),
                    at.distanceTo(player.position()), Sight.angleTo(player, at)));
        } else if (packet instanceof ClientboundStopSoundPacket) {
            stopSounds++;
        } else if (packet instanceof ClientboundSystemChatPacket c) {
            messages.add(key(c.content()));
        } else if (packet instanceof ClientboundAddEntityPacket a && a.getType() == ModRegistry.PRESENCE.get()) {
            figuresShown++;
            figuresNow.add(a.getId());
        } else if (packet instanceof ClientboundRemoveEntitiesPacket r) {
            r.getEntityIds().forEach(id -> figuresNow.remove(Integer.valueOf(id)));
        } else if (packet instanceof ClientboundCustomPayloadPacket p && p.getIdentifier().equals(EinerZuViel.id("main"))) {
            FriendlyByteBuf buf = p.getData();
            int type = buf.readUnsignedByte();
            if (type == 0) effects.add(new Felt(now, new EffectMessage(buf)));
            else whispers.add(new Whispered(now, new WhisperMessage(buf)));
        }
    }

    private static String key(Component c) {
        if (c.getContents() instanceof TranslatableContents t) {
            StringBuilder b = new StringBuilder(t.getKey());
            for (Object arg : t.getArgs()) b.append(' ').append(arg instanceof Component x ? x.getString() : String.valueOf(arg));
            return b.toString();
        }
        return c.getString();
    }

    void forget() {
        sounds.clear();
        effects.clear();
        whispers.clear();
        messages.clear();
        figuresShown = 0;
        stopSounds = 0;
    }

    // ------------------------------------------------------------------ Fragen

    boolean heard(SoundEvent sound) {
        return !all(sound).isEmpty();
    }

    List<Heard> all(SoundEvent sound) {
        return sounds.stream().filter(s -> s.sound().getLocation().equals(sound.getLocation())).toList();
    }

    List<Heard> steps() {
        return sounds.stream().filter(s -> s.sound().getLocation().getPath().endsWith(".step")).toList();
    }

    long whispers(SoundEvent sound) {
        return whispers.stream().filter(w -> w.msg().sound().equals(sound.getLocation())).count();
    }

    boolean felt(EffectMessage.Effect effect, boolean on) {
        return effects.stream().anyMatch(e -> e.msg().effect() == effect && e.msg().ticks() > 0 == on);
    }

    EffectMessage last(EffectMessage.Effect effect) {
        for (int i = effects.size() - 1; i >= 0; i--) {
            if (effects.get(i).msg().effect() == effect) return effects.get(i).msg();
        }
        return null;
    }
}
