package de.nacedev.einerzuviel.client;

import de.nacedev.einerzuviel.EinerZuViel;
import de.nacedev.einerzuviel.config.Config;
import de.nacedev.einerzuviel.net.WhisperMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Das anpassungsfaehige Klangsystem. Es misst, wie laut die Umgebung gerade ist, und spielt eigene Geraeusche
 * knapp darueber. Es spielt nie zweimal hintereinander dieselbe Aufnahme, laesst bei Bedarf die Umgebung
 * verstummen und schickt die eigenen Schritte verzoegert zurueck.
 */
public final class ClientSounds {
    private ClientSounds() {}

    private record Echo(ResourceLocation sound, int due) {}

    private static final int HISTORY = 40;

    private static final Map<ResourceLocation, ResourceLocation> LAST_VARIANT = new HashMap<>();
    private static final List<WhisperSound> PLAYING = new ArrayList<>();
    private static final List<Echo> ECHOES = new ArrayList<>();
    private static final ArrayDeque<Vec3> PATH = new ArrayDeque<>();
    private static float noise;
    private static int time;
    private static boolean ownPlayback;

    // ------------------------------------------------------------------ Umgebung beobachten und filtern

    /** @return false, wenn dieses Geraeusch gerade nicht zu hoeren sein soll */
    static boolean admit(Minecraft mc, SoundInstance sound) {
        LocalPlayer player = mc.player;
        if (player == null || ownPlayback) return true;
        boolean ours = sound.getLocation().getNamespace().equals(EinerZuViel.MODID);
        double d = sound.isRelative() ? 0 : player.position().distanceTo(new Vec3(sound.getX(), sound.getY(), sound.getZ()));
        SoundSource source = sound.getSource();

        if (!ours && source != SoundSource.MUSIC && source != SoundSource.MASTER) {
            noise = Math.min(1f, noise + (float) Mth.clamp(0.14 - d * 0.006, 0.01, 0.14));
        }
        if (ClientEffects.echoing() && source == SoundSource.PLAYERS && d < 1.3 && sound.getLocation().getPath().contains(".step")) {
            ECHOES.add(new Echo(sound.getLocation(), time + ClientEffects.echoDelay()));
        }
        if (ours || !Config.SILENCE.get()) return true;
        if (ClientEffects.totallySilent()) return source == SoundSource.MASTER;
        if (ClientEffects.silent()) {
            // Monster bleiben immer hoerbar, sonst waere es unfair.
            return switch (source) {
                case AMBIENT, NEUTRAL, WEATHER, MUSIC, RECORDS -> false;
                case BLOCKS -> d < 7;
                default -> true;
            };
        }
        return true;
    }

    static void onSilence(boolean total) {
        if (Config.SILENCE.get()) Minecraft.getInstance().getMusicManager().stopPlaying();
    }

    static void tick(Minecraft mc) {
        time++;
        noise *= 0.97f;
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) return;
        if (level.isRaining() && level.canSeeSky(player.blockPosition())) noise = Math.max(noise, 0.35f);
        PATH.addLast(player.position());
        if (PATH.size() > HISTORY) PATH.removeFirst();
        PLAYING.removeIf(AbstractTickableSoundInstance::isStopped);

        for (Iterator<Echo> it = ECHOES.iterator(); it.hasNext(); ) {
            Echo e = it.next();
            if (time < e.due()) continue;
            it.remove();
            playEcho(mc, level, player, e);
        }
    }

    /** Der eigene Schritt, etwas spaeter und dort, wo man vor gut einer Sekunde war. */
    private static void playEcho(Minecraft mc, ClientLevel level, LocalPlayer player, Echo e) {
        Vec3 pos = PATH.isEmpty() ? player.position() : PATH.peekFirst();
        int skip = Math.max(0, PATH.size() - 1 - ClientEffects.echoDelay() - 9);
        for (Vec3 p : PATH) {
            if (skip-- <= 0) {
                pos = p;
                break;
            }
        }
        SoundEvent sound = BuiltInRegistries.SOUND_EVENT.get(e.sound());
        if (sound == null) return;
        BlockPos below = BlockPos.containing(pos.x, pos.y - 0.2, pos.z);
        BlockState ground = level.getBlockState(below);
        SoundType type = ground.getSoundType(level, below, player);
        ownPlayback = true;
        mc.getSoundManager().play(new SimpleSoundInstance(sound, SoundSource.PLAYERS, type.getVolume() * 0.19f, type.getPitch() * 0.97f,
                SoundInstance.createUnseededRandom(), pos.x, pos.y, pos.z));
        ownPlayback = false;
    }

    // ------------------------------------------------------------------ Eigene Geraeusche

    public static void receive(WhisperMessage msg) {
        Minecraft mc = Minecraft.getInstance();
        SoundEvent event = BuiltInRegistries.SOUND_EVENT.get(msg.sound());
        if (event == null || mc.player == null) return;
        float volume = msg.volume() * (0.65f + 0.8f * noise) * Config.VOLUME.get().floatValue();
        if (volume <= 0.001f) return;
        WhisperSound sound = new WhisperSound(event, msg.where(), msg.pos(), Math.min(1f, volume), msg.pitch());
        PLAYING.add(sound);
        mc.getSoundManager().play(sound);
    }

    static void clear() {
        PLAYING.forEach(WhisperSound::fadeOut);
        ECHOES.clear();
    }

    /** Zum Testen: wie laut die Umgebung gerade eingeschaetzt wird. */
    public static float noise() {
        return noise;
    }

    /** Ein Geraeusch dieser Mod, in der Welt oder direkt am Ohr. */
    private static final class WhisperSound extends AbstractTickableSoundInstance {
        private final boolean ear;
        private boolean fading;

        WhisperSound(SoundEvent event, WhisperMessage.Where where, Vec3 pos, float volume, float pitch) {
            super(event, SoundSource.AMBIENT, SoundInstance.createUnseededRandom());
            this.volume = volume;
            this.pitch = pitch;
            this.looping = false;
            this.delay = 0;
            this.ear = where == WhisperMessage.Where.LEFT_EAR || where == WhisperMessage.Where.RIGHT_EAR;
            if (where == WhisperMessage.Where.WORLD) {
                this.relative = false;
                this.attenuation = SoundInstance.Attenuation.LINEAR;
                this.x = pos.x;
                this.y = pos.y;
                this.z = pos.z;
            } else {
                // relativ zum Kopf: x nach rechts, z nach hinten
                this.relative = true;
                this.attenuation = SoundInstance.Attenuation.NONE;
                this.x = where == WhisperMessage.Where.LEFT_EAR ? -1.0 : where == WhisperMessage.Where.RIGHT_EAR ? 1.0 : 0.0;
                this.y = 0.0;
                this.z = ear ? 0.45 : 0.0;
            }
        }

        void fadeOut() {
            fading = true;
        }

        /** Waehlt eine andere Aufnahme als beim letzten Mal, sofern es mehrere gibt. */
        @Override
        public WeighedSoundEvents resolve(SoundManager manager) {
            WeighedSoundEvents events = super.resolve(manager);
            if (events != null) {
                ResourceLocation previous = LAST_VARIANT.get(location);
                for (int i = 0; i < 6 && this.sound.getLocation().equals(previous); i++) {
                    Sound other = events.getSound(this.random);
                    if (other != null) this.sound = other;
                }
                LAST_VARIANT.put(location, this.sound.getLocation());
            }
            return events;
        }

        @Override
        public void tick() {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player == null) {
                stop();
                return;
            }
            // Der Atem am Ohr bricht ab, sobald man sich bewegt.
            if (ear && player.getDeltaMovement().horizontalDistanceSqr() > 0.0009) fading = true;
            if (fading) {
                volume *= 0.55f;
                if (volume < 0.02f) stop();
            }
        }
    }
}
