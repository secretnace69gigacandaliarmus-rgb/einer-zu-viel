package de.nacedev.einerzuviel.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import de.nacedev.einerzuviel.EinerZuViel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;

import java.util.EnumSet;
import java.util.Set;

/**
 * Ein Spielermodell, das nicht ganz stimmt: Arme etwas zu lang, Hals etwas zu lang, kein Atmen im Stand.
 * Statt eines Gesichts zeigt der Kopf vorn seine eigene Rueckseite, bis das Wesen das Gesicht gelernt hat.
 */
final class PresenceModel {
    static final ModelLayerLocation WIDE = new ModelLayerLocation(EinerZuViel.id("gestalt"), "main");
    static final ModelLayerLocation SLIM = new ModelLayerLocation(EinerZuViel.id("gestalt_schmal"), "main");

    private static final Set<Direction> FRONT = EnumSet.of(Direction.NORTH);
    private static final Set<Direction> REST = EnumSet.complementOf(EnumSet.of(Direction.NORTH));

    private final ModelPart root;
    private final ModelPart head;
    private final ModelPart face;
    private final ModelPart blank;
    private final ModelPart hatFace;
    private final ModelPart hatBlank;
    private final ModelPart neck;
    private final ModelPart body;
    private final ModelPart jacket;
    private final ModelPart rightArm;
    private final ModelPart leftArm;
    private final ModelPart rightSleeve;
    private final ModelPart leftSleeve;
    private final ModelPart rightLeg;
    private final ModelPart leftLeg;
    private final ModelPart rightPants;
    private final ModelPart leftPants;

    PresenceModel(ModelPart root) {
        this.root = root;
        head = root.getChild("head");
        face = head.getChild("face");
        blank = head.getChild("blank");
        hatFace = head.getChild("hat_face");
        hatBlank = head.getChild("hat_blank");
        neck = root.getChild("neck");
        body = root.getChild("body");
        jacket = root.getChild("jacket");
        rightArm = root.getChild("right_arm");
        leftArm = root.getChild("left_arm");
        rightSleeve = root.getChild("right_sleeve");
        leftSleeve = root.getChild("left_sleeve");
        rightLeg = root.getChild("right_leg");
        leftLeg = root.getChild("left_leg");
        rightPants = root.getChild("right_pants");
        leftPants = root.getChild("left_pants");
        root.getChild("hat").visible = false;
        root.getChild("ear").visible = false;
        root.getChild("cloak").visible = false;
        for (String s : new String[]{"hat_sides", "hat_face", "hat_blank"}) {
            ModelPart p = head.getChild(s);
            p.xScale = p.yScale = p.zScale = 1.125f;
        }
    }

    static LayerDefinition layer(boolean slim) {
        MeshDefinition mesh = PlayerModel.createMesh(CubeDeformation.NONE, slim);
        PartDefinition head = mesh.getRoot().addOrReplaceChild("head", CubeListBuilder.create(), PartPose.ZERO);
        PartPose hat = PartPose.offset(0f, 0.5f, 0f);
        // Der Textur-Versatz von 16 Pixeln legt die Rueckseite des Kopfes auf die Vorderseite.
        head.addOrReplaceChild("sides", CubeListBuilder.create().texOffs(0, 0).addBox(-4f, -8f, -4f, 8f, 8f, 8f, REST), PartPose.ZERO);
        head.addOrReplaceChild("face", CubeListBuilder.create().texOffs(0, 0).addBox(-4f, -8f, -4f, 8f, 8f, 8f, FRONT), PartPose.ZERO);
        head.addOrReplaceChild("blank", CubeListBuilder.create().texOffs(16, 0).addBox(-4f, -8f, -4f, 8f, 8f, 8f, FRONT), PartPose.ZERO);
        head.addOrReplaceChild("hat_sides", CubeListBuilder.create().texOffs(32, 0).addBox(-4f, -8f, -4f, 8f, 8f, 8f, REST), hat);
        head.addOrReplaceChild("hat_face", CubeListBuilder.create().texOffs(32, 0).addBox(-4f, -8f, -4f, 8f, 8f, 8f, FRONT), hat);
        head.addOrReplaceChild("hat_blank", CubeListBuilder.create().texOffs(48, 0).addBox(-4f, -8f, -4f, 8f, 8f, 8f, FRONT), hat);
        // Ein kurzes Stueck Hals, das ein Spielermodell nicht hat. Die Farbe kommt aus der Kinnreihe des Skins.
        mesh.getRoot().addOrReplaceChild("neck", CubeListBuilder.create().texOffs(7, 11).addBox(-2f, -1.6f, -1.5f, 4f, 2f, 3f), PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64);
    }

    /**
     * @param walk   Laufphase, @param speed Staerke der Laufbewegung (0 = steht voellig still)
     * @param headYaw Drehung des Kopfes gegen den Koerper in Grad. Absichtlich ohne die Grenze eines Menschen.
     */
    void pose(float walk, float speed, float headYaw, float headPitch, float tilt, float crouch, float reach, boolean showFace) {
        face.visible = showFace;
        hatFace.visible = showFace;
        blank.visible = !showFace;
        hatBlank.visible = !showFace;

        head.yRot = headYaw * Mth.DEG_TO_RAD;
        head.xRot = headPitch * Mth.DEG_TO_RAD;
        head.zRot = tilt * Mth.DEG_TO_RAD;
        head.y = -0.9f + 4.2f * crouch;
        neck.y = 3.4f * crouch;

        body.xRot = 0.5f * crouch;
        body.y = 3.2f * crouch;

        float swing = Mth.cos(walk * 0.6662f) * 1.4f * speed;
        rightLeg.xRot = swing;
        leftLeg.xRot = -swing;
        rightLeg.z = leftLeg.z = 4f * crouch;
        rightLeg.y = leftLeg.y = 12f + 0.2f * crouch;

        rightArm.xRot = -swing * 0.72f + 0.4f * crouch;
        leftArm.xRot = swing * 0.72f + 0.4f * crouch;
        rightArm.zRot = 0.03f;
        leftArm.zRot = -0.03f;
        rightArm.y = leftArm.y = 2.4f + 3.2f * crouch;
        rightArm.xRot = Mth.lerp(reach, rightArm.xRot, -1.35f);
        rightArm.yScale = leftArm.yScale = 1.17f;

        copy(body, jacket);
        copy(rightArm, rightSleeve);
        copy(leftArm, leftSleeve);
        copy(rightLeg, rightPants);
        copy(leftLeg, leftPants);
    }

    private static void copy(ModelPart from, ModelPart to) {
        to.copyFrom(from);
    }

    void render(PoseStack pose, VertexConsumer buffer, int light, int overlay, float r, float g, float b, float alpha) {
        root.render(pose, buffer, light, overlay, r, g, b, alpha);
    }
}
