package com.tranquoc.soulfellow.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.block.SoulAltarBlockEntity;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

// Bàn tế: vòng lơ lửng (như cũ) + câu báo điều kiện còn thiếu (cần Lửa trại, ban đêm, Neo hồi sinh...),
// chỉ hiện khi Bàn tế đang giữ vòng có linh hồn và còn thiếu điều kiện. Cùng font và cách vẽ với tên Bệ hiến tế.
public class SoulAltarRenderer extends SoulItemHolderRenderer<SoulAltarBlockEntity> {
    private static final int FULL_BRIGHT = 15728880;
    private static final int WARNING_COLOR = 0xFFE0A04A;
    private static final int BACKGROUND = 0x55000000;
    private static final float LABEL_HEIGHT = 1.65F;
    private static final float TEXT_SCALE = 0.018F;
    private static final double TEXT_RANGE_SQR = 10.0 * 10.0;
    private static final FontDescription RITUAL_FONT = new FontDescription.Resource(Soulfellow.id("ritual"));
    private final Font font;

    public SoulAltarRenderer(final BlockEntityRendererProvider.Context context) {
        super(context, 1.05F, 0.75F, true);
        this.font = context.font();
    }

    @Override
    public SoulAltarRenderState createRenderState() {
        return new SoulAltarRenderState();
    }

    @Override
    public void extractRenderState(final SoulAltarBlockEntity blockEntity, final SoulItemHolderRenderState baseState, final float partialTicks,
                                   final Vec3 cameraPosition, final ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        super.extractRenderState(blockEntity, baseState, partialTicks, cameraPosition, breakProgress);
        SoulAltarRenderState state = (SoulAltarRenderState) baseState;
        String hint = blockEntity.getConditionHint();
        boolean near = Vec3.atCenterOf(blockEntity.getBlockPos()).distanceToSqr(cameraPosition) < TEXT_RANGE_SQR;
        state.condition = near && blockEntity.getSoulTier() > 0 && !hint.isEmpty() && !blockEntity.isRitualRunning() ? hint : null;
    }

    @Override
    public void submit(final SoulItemHolderRenderState baseState, final PoseStack poseStack, final SubmitNodeCollector submitNodeCollector,
                       final CameraRenderState camera) {
        super.submit(baseState, poseStack, submitNodeCollector, camera);
        SoulAltarRenderState state = (SoulAltarRenderState) baseState;
        if (state.condition == null) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(0.5F, LABEL_HEIGHT, 0.5F);
        poseStack.mulPose(new Matrix4f().rotation(camera.orientation));
        poseStack.scale(TEXT_SCALE, -TEXT_SCALE, TEXT_SCALE);
        FormattedCharSequence line = Component.literal(state.condition)
                .withStyle(style -> style.withFont(RITUAL_FONT)).getVisualOrderText();
        float x = -this.font.width(line) / 2.0F;
        submitNodeCollector.submitText(poseStack, x, 0.0F, line, true, Font.DisplayMode.NORMAL, FULL_BRIGHT, WARNING_COLOR, BACKGROUND, 0);
        poseStack.popPose();
    }
}
