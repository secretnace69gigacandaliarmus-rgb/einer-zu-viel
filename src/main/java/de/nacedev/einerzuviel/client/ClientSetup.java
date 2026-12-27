package de.nacedev.einerzuviel.client;

import de.nacedev.einerzuviel.EinerZuViel;
import de.nacedev.einerzuviel.registry.ModRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.CompassItemPropertyFunction;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CompassItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/** Einmalige Anmeldungen beim Start des Clients. */
@Mod.EventBusSubscriber(modid = EinerZuViel.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {
    private ClientSetup() {}

    @SubscribeEvent
    public static void onLayers(EntityRenderersEvent.RegisterLayerDefinitions event) {
        event.registerLayerDefinition(PresenceModel.WIDE, () -> PresenceModel.layer(false));
        event.registerLayerDefinition(PresenceModel.SLIM, () -> PresenceModel.layer(true));
    }

    @SubscribeEvent
    public static void onRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModRegistry.PRESENCE.get(), PresenceRenderer::new);
    }

    /** Der Kompass verhaelt sich wie immer, ausser die Nadel soll gerade woanders hinzeigen. */
    @SubscribeEvent
    public static void onSetup(FMLClientSetupEvent event) {
        ModLoadingContext.get().registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((mc, last) -> new SettingsScreen(last)));
        event.enqueueWork(() -> ItemProperties.register(Items.COMPASS, new ResourceLocation("angle"),
                new CompassItemPropertyFunction((level, stack, entity) -> {
                    if (CompassItem.isLodestoneCompass(stack)) return CompassItem.getLodestonePosition(stack.getOrCreateTag());
                    Vec3 lure = ClientEffects.compassTarget();
                    if (lure != null && entity == Minecraft.getInstance().player) {
                        return GlobalPos.of(level.dimension(), BlockPos.containing(lure));
                    }
                    return CompassItem.getSpawnPosition(level);
                })));
    }
}
