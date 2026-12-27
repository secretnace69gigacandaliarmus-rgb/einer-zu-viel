package de.nacedev.einerzuviel.event.scene;

import de.nacedev.einerzuviel.config.Config;
import de.nacedev.einerzuviel.core.Ctx;
import de.nacedev.einerzuviel.event.Scene;
import de.nacedev.einerzuviel.presence.PresenceEntity;
import de.nacedev.einerzuviel.presence.Spots;
import de.nacedev.einerzuviel.util.WorldGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.decoration.Painting;
import net.minecraft.world.entity.decoration.PaintingVariant;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** Kleine Veraenderungen in der Welt. Immer nur eine, nie in Sichtweite, und es geht nichts verloren. */
public final class TraceScenes {
    private TraceScenes() {}

    /** Gemeinsamer Ablauf: auf einen unbeobachteten Moment warten, eine Sache aendern, fertig. */
    private abstract static class Unseen extends Scene {
        private static final int PATIENCE = 9600;

        Unseen(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean start() {
            if (!WorldGuard.allowed(level)) return cannot("world_locked");
            return prepare();
        }

        protected boolean prepare() {
            return true;
        }

        @Override
        public boolean waiting() {
            return true;
        }

        @Override
        protected void tick() {
            if (age > PATIENCE) finish();
            else if (age % 10 == 1 && attempt()) {
                trigger();
                finish();
            }
        }

        /** @return true, sobald etwas veraendert wurde */
        protected abstract boolean attempt();

        protected final <T> List<T> mixed(List<T> list) {
            List<T> copy = new ArrayList<>(list);
            for (int i = copy.size() - 1; i > 0; i--) {
                int j = dice.between(0, i);
                T t = copy.get(i);
                copy.set(i, copy.get(j));
                copy.set(j, t);
            }
            return copy;
        }

        protected final AABB homeBox() {
            BlockPos c = mind.home.center();
            return c == null ? new AABB(player.blockPosition()) : new AABB(c).inflate(14, 8, 14);
        }
    }

    // ================================================================== Die Tuer

    public static final class DoorMoved extends Unseen {
        public DoorMoved(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean prepare() {
            return !mind.home.doors(level).isEmpty() || cannot("no_door");
        }

        @Override
        protected boolean attempt() {
            for (BlockPos p : mixed(mind.home.doors(level))) {
                BlockState s = level.getBlockState(p);
                if (!(s.getBlock() instanceof DoorBlock d) || !d.type().canOpenByHand()) continue;
                if (!s.getValue(DoorBlock.OPEN) && !harmless(p)) continue;
                if (!WorldGuard.unseen(level, p) || !WorldGuard.unseen(level, p.above())) continue;
                level.setBlock(p, s.cycle(DoorBlock.OPEN), Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE);
                return true;
            }
            return false;
        }

        /** Oeffnen nur am Tag und nur, wenn kein Tier und kein Dorfbewohner hinauslaufen kann. */
        private boolean harmless(BlockPos door) {
            return level.isDay() && level.getEntitiesOfClass(Mob.class, new AABB(door).inflate(12, 5, 12), Mob::isAlive).isEmpty();
        }
    }

    // ================================================================== Umgeraeumt

    public static final class ChestSwap extends Unseen {
        public ChestSwap(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean prepare() {
            if (!Config.CHANGE_CONTAINERS.get()) return cannot("chests_locked");
            return !mind.home.containers(level).isEmpty() || cannot("no_chest");
        }

        @Override
        protected boolean attempt() {
            for (BlockPos p : mixed(mind.home.containers(level))) {
                BlockEntity be = level.getBlockEntity(p);
                if (!(be instanceof BaseContainerBlockEntity box) || !untouched(p, box) || !WorldGuard.unseen(level, p)) continue;
                List<Integer> filled = new ArrayList<>();
                for (int i = 0; i < box.getContainerSize(); i++) {
                    if (!box.getItem(i).isEmpty()) filled.add(i);
                }
                if (filled.size() < 2) continue;
                List<Integer> order = mixed(filled);
                int a = order.get(0);
                for (int b : order.subList(1, order.size())) {
                    if (ItemStack.isSameItemSameTags(box.getItem(a), box.getItem(b))) continue;
                    ItemStack first = box.getItem(a);
                    box.setItem(a, box.getItem(b));
                    box.setItem(b, first);
                    box.setChanged();
                    return true;
                }
            }
            return false;
        }

        /** Nur normale Truhen und Faesser, geschlossen, nicht verriegelt, ohne ungeoeffnete Beute. */
        private boolean untouched(BlockPos p, BaseContainerBlockEntity box) {
            if (box instanceof ChestBlockEntity) {
                if (ChestBlockEntity.getOpenCount(level, p) > 0) return false;
            } else if (box instanceof BarrelBlockEntity) {
                if (box.getBlockState().getValue(BarrelBlock.OPEN)) return false;
            } else {
                return false;
            }
            CompoundTag tag = box.saveWithoutMetadata();
            return !tag.contains("LootTable") && !tag.contains("Lock");
        }
    }

    // ================================================================== Verrueckt

    public static final class Shifted extends Unseen {
        public Shifted(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean prepare() {
            return candidates().stream().anyMatch(this::changeable) || cannot("no_decoration");
        }

        private List<Entity> candidates() {
            return level.getEntitiesOfClass(Entity.class, homeBox(),
                    e -> e instanceof ItemFrame || e instanceof ArmorStand || e instanceof Painting);
        }

        private boolean changeable(Entity e) {
            if (e instanceof ItemFrame f) return !f.getItem().isEmpty();
            return !(e instanceof Painting p) || otherVariant(p) != null;
        }

        @Override
        protected boolean attempt() {
            for (Entity e : mixed(candidates())) {
                if (!changeable(e) || !WorldGuard.unseen(level, e.blockPosition())) continue;
                if (e instanceof ItemFrame f) {
                    f.setRotation(f.getRotation() + 1);
                } else if (e instanceof Painting p) {
                    p.setVariant(otherVariant(p));
                } else if (e instanceof ArmorStand a) {
                    BlockPos bed = mind.home.center();
                    if (bed == null) continue;
                    a.moveTo(a.getX(), a.getY(), a.getZ(), PresenceEntity.yawTo(a.position(), Vec3.atCenterOf(bed)), 0f);
                }
                return true;
            }
            return false;
        }

        @Nullable
        private Holder<PaintingVariant> otherVariant(Painting p) {
            PaintingVariant now = p.getVariant().value();
            List<Holder<PaintingVariant>> same = new ArrayList<>();
            BuiltInRegistries.PAINTING_VARIANT.holders().forEach(h -> {
                PaintingVariant v = h.value();
                if (v != now && v.getWidth() == now.getWidth() && v.getHeight() == now.getHeight()) same.add(h);
            });
            return same.isEmpty() ? null : same.get(dice.between(0, same.size() - 1));
        }
    }

    // ================================================================== Die Fackel

    /** Eine Fackel ist abgefallen. Sie liegt noch da. */
    public static final class FallenTorch extends Unseen {
        public FallenTorch(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean prepare() {
            return !mind.arcs.torches.isEmpty() || cannot("no_torch");
        }

        @Override
        protected boolean attempt() {
            for (BlockPos p : mixed(mind.arcs.torches)) {
                double d = Math.sqrt(p.distToCenterSqr(player.position()));
                if (d < 7 || d > 72 || !WorldGuard.loaded(level, p)) continue;
                if (mind.home.distance(Vec3.atCenterOf(p)) < 26 && !staysLit(p)) continue;
                BlockState s = level.getBlockState(p);
                if (!(s.getBlock() instanceof TorchBlock)) {
                    mind.arcs.torches.remove(p);
                    continue;
                }
                if (!WorldGuard.unseen(level, p)) continue;
                ItemStack drop = new ItemStack(s.getBlock().asItem());
                level.setBlock(p, s.getFluidState().createLegacyBlock(), Block.UPDATE_ALL);
                lay(p, drop);
                mind.arcs.torches.remove(p);
                mind.presence.moveTo(Vec3.atCenterOf(p));
                return true;
            }
            return false;
        }

        /** Am Haus faellt nur eine Fackel, wenn eine andere Lichtquelle nah genug ist. Sonst koennten Monster entstehen. */
        private boolean staysLit(BlockPos torch) {
            for (BlockPos p : BlockPos.betweenClosed(torch.offset(-6, -2, -6), torch.offset(6, 3, 6))) {
                if (!p.equals(torch) && p.distManhattan(torch) <= 7 && level.getBlockState(p).getLightEmission(level, p) >= 12) return true;
            }
            return false;
        }

        private void lay(BlockPos p, ItemStack stack) {
            ItemEntity item = new ItemEntity(level, p.getX() + 0.5, p.getY() + 0.1, p.getZ() + 0.5, stack, 0, 0, 0);
            item.setUnlimitedLifetime();
            level.addFreshEntity(item);
        }
    }

    // ================================================================== Der Kuerbis

    /** Ein geschnitzter Kuerbis schaut zum Haus. Vielleicht war er schon immer da. */
    public static final class PumpkinFace extends Unseen {
        private static final int RADIUS = 40;
        private int column;
        private final List<BlockPos> pumpkins = new ArrayList<>();
        private final List<BlockPos> meadow = new ArrayList<>();

        public PumpkinFace(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean prepare() {
            return mind.home.known() || cannot("no_home");
        }

        @Override
        protected void tick() {
            int width = RADIUS * 2 + 1;
            if (column < width) {
                scanColumn(column++);
                return;
            }
            super.tick();
        }

        /** Sucht die Umgebung des Hauses Reihe fuer Reihe ab, eine pro Tick. */
        private void scanColumn(int dx) {
            BlockPos home = mind.home.center();
            for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                int x = home.getX() + dx - RADIUS;
                int z = home.getZ() + dz;
                double d = Math.hypot(dx - RADIUS, dz);
                if (d < 12 || d > RADIUS || !level.hasChunk(x >> 4, z >> 4)) continue;
                BlockPos top = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
                BlockState s = level.getBlockState(top);
                if (s.is(Blocks.PUMPKIN) && !harvest(top)) pumpkins.add(top);
                else if (d > 17 && d < 34 && s.is(Blocks.GRASS_BLOCK) && level.getBlockState(top.above()).isAir()
                        && dice.chance(0.04f)) meadow.add(top.above());
            }
        }

        /** Kuerbisse an einer Ranke gehoeren zum Feld des Spielers. */
        private boolean harvest(BlockPos p) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockState s = level.getBlockState(p.relative(d));
                if (s.is(Blocks.ATTACHED_PUMPKIN_STEM) || s.is(Blocks.PUMPKIN_STEM)) return true;
            }
            return false;
        }

        @Override
        protected boolean attempt() {
            List<BlockPos> list = pumpkins.isEmpty() ? meadow : pumpkins;
            for (BlockPos p : mixed(list)) {
                BlockState now = level.getBlockState(p);
                if (!now.is(Blocks.PUMPKIN) && !now.isAir() || !WorldGuard.unseen(level, p)) continue;
                Vec3 way = Vec3.atCenterOf(mind.home.center()).subtract(Vec3.atCenterOf(p));
                Direction toHome = Direction.getNearest(way.x, 0, way.z);
                level.setBlock(p, Blocks.CARVED_PUMPKIN.defaultBlockState().setValue(CarvedPumpkinBlock.FACING, toHome), Block.UPDATE_ALL);
                mind.arcs.pumpkin = p;
                return true;
            }
            return false;
        }
    }

    // ================================================================== Mitbringsel

    /** Etwas, das der Spieler verloren hat, liegt vor seiner Tuer. */
    public static final class Gift extends Unseen {
        public Gift(Ctx ctx) {
            super(ctx);
        }

        @Override
        protected boolean prepare() {
            if (mind.lost.isEmpty()) return cannot("nothing_lost");
            return mind.home.known() || cannot("no_home");
        }

        @Override
        protected boolean attempt() {
            if (mind.lost.isEmpty()) return false;
            BlockPos spot = doorstep();
            if (spot == null || !WorldGuard.unseen(level, spot)) return false;
            ItemStack stack = mind.lost.remove(dice.between(0, mind.lost.size() - 1));
            ItemEntity item = new ItemEntity(level, spot.getX() + 0.5, spot.getY() + 0.05, spot.getZ() + 0.5, stack, 0, 0, 0);
            item.setUnlimitedLifetime();
            level.addFreshEntity(item);
            return true;
        }

        @Nullable
        private BlockPos doorstep() {
            for (BlockPos door : mind.home.doors(level)) {
                Direction f = level.getBlockState(door).getValue(DoorBlock.FACING);
                for (Direction side : new Direction[]{f.getOpposite(), f}) {
                    BlockPos out = door.relative(side);
                    if (level.canSeeSky(out.above()) && Spots.standable(level, out)) return out;
                }
            }
            BlockPos bed = mind.home.center();
            if (bed == null || !WorldGuard.loaded(level, bed)) return null;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos p = bed.relative(d);
                if (Spots.standable(level, p) && !level.getBlockState(p).is(BlockTags.BEDS)) return p;
            }
            return null;
        }
    }
}
