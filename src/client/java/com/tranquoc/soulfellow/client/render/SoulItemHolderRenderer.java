package com.tranquoc.soulfellow.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.tranquoc.soulfellow.block.SoulItemHolderBlockEntity;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

// A4c1: vẽ món đồ lơ lửng, xoay chậm và nhấp nhô trên Bàn tế / Bệ hiến tế (làm theo CampfireRenderer của 26.3).
public class SoulItemHolderRenderer<T extends SoulItemHolderBlockEntity> implements BlockEntityRenderer<T, SoulItemHolderRenderState> {
    private static final int FULL_BRIGHT = 15728880;
    private final ItemModelResolver itemModelResolver;
    private final float height;
    private final float scale;
    private final boolean glow;

    // height: độ cao tâm món đồ (block); scale: cỡ món đồ; glow: luôn sáng (vòng trên Bàn tế như được hồn soi sáng).
    public SoulItemHolderRenderer(final BlockEntityRendererProvider.Context context, final float height, final float scale, final boolean glow) {
        this.itemModelResolver = context.itemModelResolver();
        this.height = height;
        this.scale = scale;
        this.glow = glow;
    }

    @Override
    public SoulItemHolderRenderState createRenderState() {
        return new SoulItemHolderRenderState();
    }

    @Override
    public void extractRenderState(final T blockEntity, final SoulItemHolderRenderState state, final float partialTicks,
                                   final Vec3 cameraPosition, final ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        BlockEntityRenderer.super.extractRenderState(blockEntity, state, partialTicks, cameraPosition, breakProgress);
        int seed = (int) blockEntity.getBlockPos().asLong();
        this.itemModelResolver.updateForTopItem(state.item, blockEntity.getItem(), ItemDisplayContext.GROUND,
                blockEntity.getLevel(), null, seed);
        long gameTime = blockEntity.getLevel() != null ? blockEntity.getLevel().getGameTime() : 0L;
        state.time = gameTime + partialTicks;
    }

    @Override
    public void submit(final SoulItemHolderRenderState state, final PoseStack poseStack, final SubmitNodeCollector submitNodeCollector,
                       final CameraRenderState camera) {
        if (state.item.isEmpty()) {
            return;
        }
        poseStack.pushPose();
        float bob = Mth.sin(state.time / 12.0F) * 0.05F;
        poseStack.translate(0.5F, this.height + bob, 0.5F);
        poseStack.rotateDegrees(Axis.YP, state.time * 2.0F);
        poseStack.scale(this.scale, this.scale, this.scale);
        int light = this.glow ? FULL_BRIGHT : state.lightCoords;
        state.item.submit(poseStack, submitNodeCollector, light, OverlayTexture.NO_OVERLAY, 0);
        poseStack.popPose();
    }
}
