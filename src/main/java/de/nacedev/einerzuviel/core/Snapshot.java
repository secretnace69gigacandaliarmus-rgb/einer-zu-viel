package de.nacedev.einerzuviel.core;

import de.nacedev.einerzuviel.core.logic.Place;
import de.nacedev.einerzuviel.core.logic.PresenceBrain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Die Lage eines Spielers, einmal pro Sekunde neu bestimmt: Wo ist er, ist er allein, fuehlt er sich sicher,
 * ist er in Gefahr?
 */
public record Snapshot(Place place, boolean night, int light, boolean indoors, boolean alone, boolean homeKnown,
                       double homeDistance, boolean safe, boolean danger, boolean moving, boolean resting) {

    public static final Snapshot EMPTY = new Snapshot(Place.OTHER, false, 15, false, true, false,
            Double.MAX_VALUE, false, true, false, true);

    public static Snapshot probe(ServerPlayer p, PlayerMind mind) {
        ServerLevel level = p.serverLevel();
        BlockPos eye = BlockPos.containing(p.getEyePosition());
        boolean sky = level.canSeeSky(eye);
        int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, eye.getX(), eye.getZ());
        boolean deep = !sky && surface - p.getBlockY() > 8;
        boolean home = mind.home.contains(p.position());

        Place place;
        if (home && !deep || home && p.getBlockY() >= mind.home.center().getY() - 3) place = Place.HOME;
        else if (p.isInWater()) place = Place.WATER;
        else if (deep) place = Place.CAVE;
        else {
            Holder<Biome> biome = level.getBiome(eye);
            boolean woods = biome.is(BiomeTags.IS_FOREST) || biome.is(BiomeTags.IS_TAIGA) || biome.is(BiomeTags.IS_JUNGLE);
            place = woods ? Place.FOREST : Place.OPEN;
        }

        int light = level.getMaxLocalRawBrightness(eye);
        boolean danger = inDanger(p, level);
        boolean indoors = !sky && surface > p.getBlockY() + 1;
        boolean alone = level.players().stream()
                .noneMatch(o -> o != p && !o.isSpectator() && o.distanceToSqr(p) < 64 * 64);
        boolean safe = place == Place.HOME && indoors && light >= 8 && !danger;
        return new Snapshot(place, level.isNight(), light, indoors, alone, mind.home.known(),
                mind.home.distance(p.position()), safe, danger, mind.trail.movingTicks() > 10, mind.tension.resting());
    }

    /** In echten Gefahren haelt sich die Mod heraus. Niemand soll ihretwegen sterben. */
    public static boolean inDanger(ServerPlayer p, ServerLevel level) {
        if (p.getHealth() <= 6f || p.isOnFire() || p.isInLava() || p.fallDistance > 3f || p.isFallFlying()
                || p.isPassenger() || p.isUnderWater() || p.getAirSupply() < p.getMaxAirSupply() / 2) {
            return true;
        }
        if (p.getLastHurtByMob() != null && p.tickCount - p.getLastHurtByMobTimestamp() < 160) return true;
        if (p.getLastHurtMob() != null && p.tickCount - p.getLastHurtMobTimestamp() < 100) return true;
        for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(14, 6, 14))) {
            if (m instanceof Enemy && m.getTarget() == p) return true;
        }
        return false;
    }

    public PresenceBrain.Situation toSituation(int stage) {
        return new PresenceBrain.Situation(stage, night, place, indoors, moving, alone, homeKnown, homeDistance, resting);
    }

    public boolean dark() {
        return light <= 7;
    }
}
