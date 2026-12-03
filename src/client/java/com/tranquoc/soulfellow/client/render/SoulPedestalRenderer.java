package com.tranquoc.soulfellow.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tranquoc.soulfellow.block.SoulAltarBlockEntity;
import com.tranquoc.soulfellow.block.SoulPedestalBlock;
import com.tranquoc.soulfellow.block.SoulPedestalBlockEntity;
import com.tranquoc.soulfellow.block.SoulRitual;
import com.tranquoc.soulfellow.Soulfellow;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

// Bước 2: Bệ hiến tế — món đồ lơ lửng (như cũ) + tên bệ theo hướng so với Bàn tế, quay về phía người xem như bảng tên.
// Tên màu xanh linh hồn; bệ thức tỉnh thì tên trắng sáng.
// Bàn tế giữ vòng chứa linh hồn mà bệ trống / sai đồ: hiện câu gợi ý lễ vật dưới tên.
public class SoulPedestalRenderer extends SoulItemHolderRenderer<SoulPedestalBlockEntity> {
    private static final int FULL_BRIGHT = 15728880;
    private static final int SOUL_BLUE = 0xFF1F9FB2;
    private static final int AWAKE_WHITE = 0xFFFFFFFF;
    private static final int HINT_COLOR = 0xFF6F98A0;
    private static final int BACKGROUND = 0x55000000;
    private static final float LABEL_HEIGHT = 1.55F;
    private static final float TEXT_SCALE = 0.018F;   // bằng bảng tên vanilla
    private static final double TEXT_RANGE_SQR = 16.0 * 16.0;
    private static final FontDescription RITUAL_FONT = new FontDescription.Resource(Soulfellow.id("ritual"));
    private final Font font;

    public SoulPedestalRenderer(final BlockEntityRendererProvider.Context context) {
        super(context, 1.15F, 0.6F, false);
        this.font = context.font();
    }

    @Override
    public SoulPedestalRenderState createRenderState() {
        return new SoulPedestalRenderState();
    }

    @Override
    public void extractRenderState(final SoulPedestalBlockEntity blockEntity, final SoulItemHolderRenderState baseState, final float partialTicks,
                                   final Vec3 cameraPosition, final ModelFeatureRenderer.@Nullable CrumblingOverlay breakProgress) {
        super.extractRenderState(blockEntity, baseState, partialTicks, cameraPosition, breakProgress);
        SoulPedestalRenderState state = (SoulPedestalRenderState) baseState;
        state.role = null;
        state.hint = null;
        BlockPos pos = blockEntity.getBlockPos();
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        boolean lookedAt = minecraft.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
                && hit.getBlockPos().equals(pos);
        state.inTextRange = lookedAt && Vec3.atCenterOf(pos).distanceToSqr(cameraPosition) < TEXT_RANGE_SQR;
        state.awake = blockEntity.getBlockState().hasProperty(SoulPedestalBlock.LIT)
                && blockEntity.getBlockState().getValue(SoulPedestalBlock.LIT);

        Level level = blockEntity.getLevel();
        if (level == null || !state.inTextRange) {
            return;
        }
        for (SoulRitual.Role role : SoulRitual.Role.values()) {
            BlockPos altarPos = role.altarPosFrom(pos);
            if (level.getBlockEntity(altarPos) instanceof SoulAltarBlockEntity altar) {
                state.role = role;
                int tier = altar.getSoulTier();
                if (tier > 0 && !state.awake) {
                    state.hint = SoulRitual.offering(tier, role).hint().getString();
                }
                return;
            }
        }
    }

    @Override
    public void submit(final SoulItemHolderRenderState baseState, final PoseStack poseStack, final SubmitNodeCollector submitNodeCollector,
                       final CameraRenderState camera) {
        super.submit(baseState, poseStack, submitNodeCollector, camera);
        SoulPedestalRenderState state = (SoulPedestalRenderState) baseState;
        if (state.role == null || !state.inTextRange) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(0.5F, LABEL_HEIGHT, 0.5F);
        poseStack.mulPose(new Matrix4f().rotation(camera.orientation));
        poseStack.scale(TEXT_SCALE, -TEXT_SCALE, TEXT_SCALE);
        submitLine(poseStack, submitNodeCollector, state.role.title.getString(), 0.0F, state.awake ? AWAKE_WHITE : SOUL_BLUE);
        if (state.hint != null) {
            submitLine(poseStack, submitNodeCollector, "“" + state.hint + "”", 10.0F, HINT_COLOR);
        }
        poseStack.popPose();
    }

    private void submitLine(final PoseStack poseStack, final SubmitNodeCollector collector, final String text, final float y, final int color) {
        FormattedCharSequence line = Component.literal(text).withStyle(style -> style.withFont(RITUAL_FONT)).getVisualOrderText();
        float x = -this.font.width(line) / 2.0F;
        collector.submitText(poseStack, x, y, line, true, Font.DisplayMode.NORMAL, FULL_BRIGHT, color, BACKGROUND, 0);
    }
}
