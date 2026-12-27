package de.nacedev.einerzuviel.core;

import de.nacedev.einerzuviel.EinerZuViel;
import de.nacedev.einerzuviel.command.EzvCommand;
import de.nacedev.einerzuviel.core.logic.Progress;
import de.nacedev.einerzuviel.event.Scene;
import de.nacedev.einerzuviel.event.scene.RoomTemplate;
import de.nacedev.einerzuviel.memory.HomeMemory;
import de.nacedev.einerzuviel.memory.Routine;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.item.ItemExpireEvent;
import net.minecraftforge.event.entity.item.ItemTossEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.entity.player.PlayerSleepInBedEvent;
import net.minecraftforge.event.entity.player.PlayerWakeUpEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Uebersetzt Ereignisse aus dem Spiel in Beobachtungen fuer das Gedaechtnis und die laufenden Szenen. */
@Mod.EventBusSubscriber(modid = EinerZuViel.MODID)
public final class ServerEvents {
    private ServerEvents() {}

    /** Truhe, die der Spieler gerade offen hat. */
    private static final Map<UUID, BlockPos> OPEN = new HashMap<>();
    /** Fallengelassene Gegenstaende und ihre Besitzer. */
    private static final Map<UUID, UUID> DROPPED = new LinkedHashMap<>();
    private static final int MAX_DROPPED = 400;

    private static PlayerMind mind(ServerPlayer p) {
        return MindStore.get(p.server).of(p.getUUID());
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) HorrorDirector.tick(event.getServer());
    }

    @SubscribeEvent
    public static void onCommands(RegisterCommandsEvent event) {
        EzvCommand.register(event.getDispatcher());
    }

    // ------------------------------------------------------------------ Kommen und Gehen

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            PlayerMind mind = mind(p);
            mind.stopScenes();
            mind.trail.clear();
            mind.recorder.finish();
            OPEN.remove(p.getUUID());
            MindStore.get(p.server).setDirty();
        }
    }

    @SubscribeEvent
    public static void onDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            HorrorDirector.quiet(p, mind(p));
            mind(p).trail.clear();
        }
    }

    /** Nach dem Tod und beim Verlassen des Ends legt Minecraft einen neuen Spieler an. Alte Szenen haengen am alten. */
    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            HorrorDirector.quiet(p, mind(p));
            mind(p).trail.clear();
        }
    }

    @SubscribeEvent
    public static void onAttack(LivingAttackEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && p.level().getGameTime() < mind(p).protectedUntil) {
            event.setCanceled(true);
        }
    }

    // ------------------------------------------------------------------ Gewohnheiten

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onUse(PlayerInteractEvent.RightClickBlock event) {
        if (event.isCanceled() || event.getHand() != InteractionHand.MAIN_HAND) return;
        if (!(event.getEntity() instanceof ServerPlayer p) || p.isSecondaryUseActive()) return;
        BlockPos pos = event.getPos();
        BlockState state = p.level().getBlockState(pos);
        Block block = state.getBlock();
        if (block instanceof DoorBlock door && door.type().canOpenByHand()) {
            act(p, HomeMemory.Kind.DOOR, state.getValue(DoorBlock.OPEN) ? Routine.Act.DOOR_CLOSE : Routine.Act.DOOR_OPEN, lower(state, pos));
            mind(p).habits.doors++;
        } else if (block instanceof ChestBlock || block instanceof BarrelBlock) {
            OPEN.put(p.getUUID(), pos.immutable());
            act(p, HomeMemory.Kind.CONTAINER, Routine.Act.CONTAINER_OPEN, pos);
            mind(p).habits.containers++;
        } else if (block instanceof CraftingTableBlock || block instanceof AbstractFurnaceBlock) {
            act(p, HomeMemory.Kind.WORK, Routine.Act.WORK, pos);
        }
    }

    private static BlockPos lower(BlockState door, BlockPos pos) {
        return door.getValue(DoorBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER ? pos.below() : pos;
    }

    private static void act(ServerPlayer p, HomeMemory.Kind kind, Routine.Act act, BlockPos pos) {
        PlayerMind mind = mind(p);
        mind.home.use(kind, pos, p.level().getGameTime());
        mind.learn(Progress.PER_HOME_ACTION);
        mind.recorder.act(act, pos);
        for (Scene s : new ArrayList<>(mind.scenes)) s.onAct(act, pos);
    }

    @SubscribeEvent
    public static void onContainerClosed(PlayerContainerEvent.Close event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        BlockPos pos = OPEN.remove(p.getUUID());
        if (pos == null) return;
        PlayerMind mind = mind(p);
        mind.recorder.act(Routine.Act.CONTAINER_CLOSE, pos);
        for (Scene s : new ArrayList<>(mind.scenes)) s.onAct(Routine.Act.CONTAINER_CLOSE, pos);
    }

    @SubscribeEvent
    public static void onBed(PlayerSleepInBedEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        BlockPos pos = event.getOptionalPos().orElse(null);
        if (pos == null || event.getResultStatus() != null) return;
        PlayerMind mind = mind(p);
        if (!mind.optedOut) {
            for (Scene s : new ArrayList<>(mind.scenes)) {
                if (s.onBed(pos)) {
                    event.setResult(Player.BedSleepingProblem.OTHER_PROBLEM);
                    return;
                }
            }
        }
        mind.home.use(HomeMemory.Kind.BED, pos, p.level().getGameTime());
        mind.recorder.act(Routine.Act.BED, pos);
        if (pos.equals(mind.home.center())) {
            mind.arcs.roomTemplate = RoomTemplate.capture((ServerLevel) p.level(), pos);
        }
    }

    @SubscribeEvent
    public static void onWakeUp(PlayerWakeUpEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && !event.wakeImmediately()) mind(p).habits.nights++;
    }

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && event.getPlacedBlock().getBlock() instanceof TorchBlock) {
            mind(p).arcs.torchPlaced(event.getPos());
            mind(p).habits.torches++;
        }
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (event.getPlayer() instanceof ServerPlayer p) {
            PlayerMind mind = mind(p);
            for (Scene s : new ArrayList<>(mind.scenes)) s.onBlockBroken(event.getPos(), event.getState());
        }
    }

    // ------------------------------------------------------------------ Verlorenes

    private static void own(ItemEntity item, Player p) {
        DROPPED.put(item.getUUID(), p.getUUID());
        if (DROPPED.size() > MAX_DROPPED) DROPPED.remove(DROPPED.keySet().iterator().next());
    }

    @SubscribeEvent
    public static void onDeathDrops(LivingDropsEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) event.getDrops().forEach(i -> own(i, p));
    }

    @SubscribeEvent
    public static void onToss(ItemTossEvent event) {
        if (event.getPlayer() instanceof ServerPlayer p) own(event.getEntity(), p);
    }

    /** Ein Gegenstand verschwindet endgueltig. Das Wesen hebt ihn auf und bringt ihn vielleicht zurueck. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onExpire(ItemExpireEvent event) {
        Entity e = event.getEntity();
        UUID owner = DROPPED.remove(e.getUUID());
        if (owner == null || event.isCanceled() || !(e.level() instanceof ServerLevel level)) return;
        ItemStack stack = event.getEntity().getItem();
        boolean memorable = stack.isDamageableItem() || stack.isEnchanted() || stack.hasCustomHoverName() || stack.getRarity() != Rarity.COMMON;
        if (memorable || level.random.nextFloat() < 0.3f) {
            MindStore.get(level.getServer()).of(owner).addLost(stack);
        }
    }
}
