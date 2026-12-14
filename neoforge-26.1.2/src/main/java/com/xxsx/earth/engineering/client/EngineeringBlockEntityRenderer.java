package com.xxsx.earth.engineering.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.xxsx.earth.engineering.EarthEngineering;
import com.xxsx.earth.engineering.EngineeringBlockEntities;
import com.xxsx.earth.engineering.EngineeringBlockEntities.AbstractEngineeringMachineBE;
import com.xxsx.earth.engineering.EngineeringItems;
import com.xxsx.earth.engineering.EngineeringRecipeCatalog.MachineKind;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Live 3D BlockEntityRenderer for Earth: Engineering machines (v0.9.5):
 * - Uses verified existing block textures (steam_turbine_side_running.png & steam_boiler_side_pressurized.png)
 *   eliminating the missing-texture purple/black quad bug!
 * - Steam Turbine: RPM-proportional spinning copper coil rotor + electric halo
 * - Steam Boiler: pulsing pressurized glow + feedwater preview
 * - Ore Crusher: vibrating raw ore / crushed dust inside top hopper
 */
public final class EngineeringBlockEntityRenderer<T extends AbstractEngineeringMachineBE>
        implements BlockEntityRenderer<T, EngineeringBlockEntityRenderer.EngRenderState> {

    private static final Identifier TURBINE_GLOW_TEX = EarthEngineering.id("textures/block/steam_turbine_side_running.png");
    private static final Identifier BOILER_GLOW_TEX = EarthEngineering.id("textures/block/steam_boiler_side_pressurized.png");
    private static final int FULLBRIGHT = 0x00F000F0;
    private final ItemModelResolver itemModelResolver;

    public EngineeringBlockEntityRenderer(BlockEntityRendererProvider.Context context) {
        this.itemModelResolver = context.itemModelResolver();
    }

    @Override
    public EngRenderState createRenderState() { return new EngRenderState(); }

    @Override
    public AABB getRenderBoundingBox(T be) { return new AABB(be.getBlockPos()).inflate(0.5D); }

    @Override
    public void extractRenderState(T be, EngRenderState state, float partialTick, Vec3 cameraPos, @Nullable ModelFeatureRenderer.CrumblingOverlay crumblingOverlay) {
        BlockEntityRenderer.super.extractRenderState(be, state, partialTick, cameraPos, crumblingOverlay);
        state.kind = be.kind();
        state.running = be.statusCode() == EngineeringBlockEntities.STATUS_RUNNING
                || be.statusCode() == EngineeringBlockEntities.STATUS_PRESSURIZED;
        state.gauge = be.primaryGauge();
        state.secondary = be.secondaryGauge();
        ItemStack display = switch (be.kind()) {
            case STEAM_TURBINE -> new ItemStack(EngineeringItems.COPPER_COIL.get());
            case ORE_CRUSHER -> !be.getItem(EngineeringBlockEntities.SLOT_PRIMARY).isEmpty()
                    ? be.getItem(EngineeringBlockEntities.SLOT_PRIMARY)
                    : be.getItem(EngineeringBlockEntities.SLOT_OUT_0);
            case STEAM_BOILER -> be.getItem(EngineeringBlockEntities.SLOT_PRIMARY);
        };
        if (!display.isEmpty()) {
            itemModelResolver.updateForTopItem(state.displayItem, display, ItemDisplayContext.FIXED, be.getLevel(), null, (int) be.getBlockPos().asLong());
        } else {
            state.displayItem.clear();
        }
        long gt = be.getLevel() != null ? be.getLevel().getGameTime() : 0L;
        state.animTime = (gt % 24000L) + partialTick;
    }

    @Override
    public void submit(EngRenderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState cameraRenderState) {
        poseStack.pushPose();
        poseStack.translate(0.5F, 0.0F, 0.5F);
        if (!state.displayItem.isEmpty()) {
            poseStack.pushPose();
            if (state.kind == MachineKind.STEAM_TURBINE) {
                float speed = state.running ? Math.max(4.0F, Math.min(26.0F, state.secondary / 90.0F)) : 0.6F;
                poseStack.translate(0.0F, 1.10F, 0.0F);
                poseStack.mulPose(Axis.YP.rotationDegrees(state.animTime * speed));
                poseStack.scale(0.50F, 0.50F, 0.50F);
            } else if (state.kind == MachineKind.ORE_CRUSHER) {
                float shake = state.running ? Mth.sin(state.animTime * 1.4F) * 0.035F : 0.0F;
                poseStack.translate(shake, 0.96F, -shake);
                poseStack.mulPose(Axis.YP.rotationDegrees(state.animTime * (state.running ? 9.0F : 1.0F)));
                poseStack.scale(0.45F, 0.45F, 0.45F);
            } else {
                poseStack.translate(0.0F, 1.08F, 0.0F);
                poseStack.mulPose(Axis.YP.rotationDegrees(state.animTime * 2.0F));
                poseStack.scale(0.36F, 0.36F, 0.36F);
            }
            state.displayItem.submit(poseStack, collector, state.running ? FULLBRIGHT : state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            poseStack.popPose();
        }
        if (state.running) {
            Identifier glowTex = state.kind == MachineKind.STEAM_BOILER ? BOILER_GLOW_TEX : TURBINE_GLOW_TEX;
            int r = state.kind == MachineKind.STEAM_TURBINE ? 80 : 255;
            int g = state.kind == MachineKind.STEAM_TURBINE ? 225 : 150;
            int b = state.kind == MachineKind.STEAM_TURBINE ? 255 : 65;
            int alpha = (int) (85 + Mth.sin(state.animTime * 0.25F) * 25.0F);
            float y = state.kind == MachineKind.STEAM_TURBINE ? 1.01F : 0.88F;
            float rad = 0.24F;
            poseStack.pushPose();
            poseStack.translate(0.0F, y, 0.0F);
            collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(glowTex), (pose, vc) -> {
                vc.addVertex(pose, -rad, 0, -rad).setColor(r, g, b, alpha).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULLBRIGHT).setNormal(pose, 0, 1, 0);
                vc.addVertex(pose,  rad, 0, -rad).setColor(r, g, b, alpha).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULLBRIGHT).setNormal(pose, 0, 1, 0);
                vc.addVertex(pose,  rad, 0,  rad).setColor(r, g, b, alpha).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULLBRIGHT).setNormal(pose, 0, 1, 0);
                vc.addVertex(pose, -rad, 0,  rad).setColor(r, g, b, alpha).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULLBRIGHT).setNormal(pose, 0, 1, 0);
            });
            poseStack.popPose();
        }
        poseStack.popPose();
    }

    public static final class EngRenderState extends BlockEntityRenderState {
        public final ItemStackRenderState displayItem = new ItemStackRenderState();
        public MachineKind kind = MachineKind.STEAM_BOILER;
        public boolean running = false;
        public int gauge = 0;
        public int secondary = 0;
        public float animTime = 0.0F;
    }
}
