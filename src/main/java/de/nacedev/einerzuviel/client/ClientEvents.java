package de.nacedev.einerzuviel.client;

import com.mojang.blaze3d.vertex.PoseStack;
import de.nacedev.einerzuviel.EinerZuViel;
import de.nacedev.einerzuviel.config.Config;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.player.Input;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Verbindet die Effekte mit dem laufenden Spiel. */
@Mod.EventBusSubscriber(modid = EinerZuViel.MODID, value = Dist.CLIENT)
public final class ClientEvents {
    private ClientEvents() {}

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        SettingsScreen.writeNext();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        ClientEffects.tick(mc);
        ClientSounds.tick(mc);
    }

    @SubscribeEvent
    public static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientEffects.reset();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onSound(PlaySoundEvent event) {
        if (event.getSound() != null && !ClientSounds.admit(Minecraft.getInstance(), event.getSound())) {
            event.setSound(null);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onFog(ViewportEvent.RenderFog event) {
        float f = ClientEffects.fog();
        if (f > 0.995f || !Config.FOG.get() || event.getType() != FogType.NONE || event.getMode() != FogRenderer.FogMode.FOG_TERRAIN) return;
        float far = event.getFarPlaneDistance() * f;
        event.setFarPlaneDistance(far);
        event.setNearPlaneDistance(Math.min(event.getNearPlaneDistance(), far * (0.12f + 0.75f * f * f)));
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onInput(MovementInputUpdateEvent event) {
        if (!ClientEffects.frozen()) return;
        Input in = event.getInput();
        in.forwardImpulse = 0f;
        in.leftImpulse = 0f;
        in.up = in.down = in.left = in.right = false;
        in.jumping = false;
        in.shiftKeyDown = false;
    }

    // ------------------------------------------------------------------ Schwarzblende

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onGui(RenderGuiEvent.Post event) {
        cover(event.getGuiGraphics(), event.getPartialTick());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onScreen(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof PauseScreen)) cover(event.getGuiGraphics(), event.getPartialTick());
    }

    private static void cover(GuiGraphics g, float partial) {
        int alpha = Math.round(ClientEffects.darkness(partial) * 255f);
        if (alpha <= 3) return;
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(0, 0, 900);
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), alpha << 24);
        pose.popPose();
    }
}
