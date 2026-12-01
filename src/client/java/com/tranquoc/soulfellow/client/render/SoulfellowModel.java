package com.tranquoc.soulfellow.client.render;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;

// Mô hình Companion: như người chơi, thêm tư thế gục ngã (A4):
// quỳ một chân như tượng quỳ ngoài đời, đầu cúi gục; lúc gọi ra / được cứu thì đứng dậy từ từ.
public class SoulfellowModel extends HumanoidModel<SoulfellowRenderState> {
    // Hạ cả người xuống 4 pixel; hai chân xiên để bàn chân / đầu gối chạm đất (chân dài 12 pixel, hông cao 8).
    private static final float LOWER = 4.0F;
    private static final float LEG_ANGLE = 0.84F;   // acos(8 / 12)

    public SoulfellowModel(ModelPart root) {
        super(root);
    }

    @Override
    public void setupAnim(SoulfellowRenderState state) {
        super.setupAnim(state);
        float k = state.kneel; // 1 = quỳ hẳn, 0 = đứng; ở giữa là đang đứng dậy
        if (k <= 0.0F) {
            return;
        }
        // Hạ thấp toàn thân (mũ là con của đầu nên đi theo).
        float down = LOWER * k;
        this.head.y += down;
        this.body.y += down;
        this.rightArm.y += down;
        this.leftArm.y += down;
        this.rightLeg.y += down;
        this.leftLeg.y += down;

        // Chân phải quỳ: đầu gối chạm đất, cẳng chân ra sau. Chân trái chống: đầu gối nhô ra trước.
        blend(this.rightLeg, k, LEG_ANGLE, 0.0F, 0.0F);
        blend(this.leftLeg, k, -LEG_ANGLE, 0.0F, 0.0F);
        // Gục ngã: đầu cúi gục, hơi nghiêng. Mới gọi ra: đầu ngẩng nhìn lên.
        if (state.kneelHeadUp) {
            blend(this.head, k, -0.35F, 0.0F, 0.0F);
        } else {
            blend(this.head, k, 0.75F, 0.0F, 0.08F);
        }
        // Tay trái tì lên đầu gối trái, tay phải buông thõng.
        blend(this.leftArm, k, -0.55F, 0.0F, -0.05F);
        blend(this.rightArm, k, 0.1F, 0.0F, 0.08F);
    }

    // Trộn tư thế đang có (đi, đứng...) với tư thế quỳ theo tỉ lệ k.
    private static void blend(ModelPart part, float k, float xRot, float yRot, float zRot) {
        part.xRot += (xRot - part.xRot) * k;
        part.yRot += (yRot - part.yRot) * k;
        part.zRot += (zRot - part.zRot) * k;
    }
}
