package de.nacedev.einerzuviel.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import de.nacedev.einerzuviel.config.Config;
import de.nacedev.einerzuviel.presence.PresenceEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Zeichnet die Gestalt mit dem Skin des Spielers, der sie sieht. Anfangs ist sie fast schwarz, mit der Zeit
 * kommen die eigenen Farben durch. Sie wirft keinen Schatten.
 */
final class PresenceRenderer extends EntityRenderer<PresenceEntity> {
    private static final float SILHOUETTE = 0.04f;
    private static final float SCALE = 0.9375f;
    private static final float STRETCH = 1.05f;
    private static final double EYE = 1.62;

    private final PresenceModel wide;
    private final PresenceModel slim;

    PresenceRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        wide = new PresenceModel(ctx.bakeLayer(PresenceModel.WIDE));
        slim = new PresenceModel(ctx.bakeLayer(PresenceModel.SLIM));
        shadowRadius = 0f;
    }

    @Override
    public ResourceLocation getTextureLocation(PresenceEntity entity) {
        LocalPlayer p = Minecraft.getInstance().player;
        return p == null ? DefaultPlayerSkin.getDefaultSkin() : p.getSkinTextureLocation();
    }

    @Override
    public void render(PresenceEntity e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        LocalPlayer viewer = Minecraft.getInstance().player;
        float alpha = Mth.lerp(partial, e.alphaO, e.alpha);
        if (viewer == null || alpha <= 0.01f) return;

        boolean known = Config.SHOW_OWN_SKIN.get();
        float reveal = known ? e.reveal() : 0f;
        float shade = SILHOUETTE + (1f - SILHOUETTE) * (float) Math.pow(reveal, 1.25);

        float bodyYaw = Mth.rotLerp(partial, e.yRotO, e.getYRot());
        float headYaw = 0f;
        float headPitch = 0f;
        if (e.isStaring()) {
            Vec3 from = e.getPosition(partial).add(0, EYE, 0);
            Vec3 to = viewer.getEyePosition(partial).subtract(from);
            headYaw = Mth.wrapDegrees((float) Math.toDegrees(Mth.atan2(to.z, to.x)) - 90f - bodyYaw);
            headPitch = (float) -Math.toDegrees(Mth.atan2(to.y, to.horizontalDistance()));
        }

        PresenceModel model = "slim".equals(viewer.getModelName()) ? slim : wide;
        model.pose(e.walkO + (e.walk - e.walkO) * partial, Mth.lerp(partial, e.walkSpeedO, e.walkSpeed), headYaw, headPitch,
                e.tilt(), Mth.lerp(partial, e.crouchO, e.crouch), Mth.lerp(partial, e.reachO, e.reach), known && e.hasFace());

        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180f - bodyYaw));
        pose.scale(-SCALE, -SCALE * STRETCH, SCALE);
        pose.translate(0f, -1.501f, 0f);
        VertexConsumer buffer = buffers.getBuffer(RenderType.entityTranslucent(getTextureLocation(e)));
        model.render(pose, buffer, light, OverlayTexture.NO_OVERLAY, shade, shade, shade, alpha);
        pose.popPose();
    }
}
