package com.tranquoc.soulfellow.client.render;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

// Mô hình Companion: như người chơi, thêm tư thế gục ngã (A4):
// quỳ một chân như tượng quỳ ngoài đời, đầu cúi gục; lúc gọi ra / được cứu thì đứng dậy từ từ.
// Bản 2: người đổ về trước như lúc ngồi (Shift) của game, đầu cúi thẳng (không vẹo),
// tay trái tì lên đầu gối, tay phải buông chạm đất, thân nhấp nhô theo nhịp thở.
// Đơn vị: pixel mô hình (16 = 1 khối), góc radian; xRot âm = đưa ra trước.
public class SoulfellowModel extends HumanoidModel<SoulfellowRenderState> {
    // Hạ thân trên xuống; người đổ về trước một góc LEAN quanh cổ.
    private static final float LOWER = 5.0F;
    private static final float LEAN = 0.45F;
    // Hông dịch ra sau và lên theo độ đổ của thân (thân dài 12 pixel).
    private static final float HIP_BACK = 12.0F * Mth.sin(LEAN);
    private static final float HIP_UP = 12.0F * (1.0F - Mth.cos(LEAN));
    // Chân dài 12 pixel; hông cách đất (12 - LOWER + HIP_UP) -> góc xiên để bàn chân / đầu gối chạm đất.
    private static final float LEG_ANGLE = (float) Math.acos((12.0F - LOWER + HIP_UP) / 12.0F);
    // Vai dịch ra trước theo độ đổ của thân (vai cách cổ 2 pixel).
    private static final float SHOULDER_FORWARD = 2.0F * Mth.sin(LEAN);

    public SoulfellowModel(ModelPart root) {
        super(root);
    }

    @Override
    public void setupAnim(SoulfellowRenderState state) {
        super.setupAnim(state);
        // A8b: đang bơi (nằm ngang) thì đầu nhìn thẳng theo thân, không quay ngang (như người chơi bơi).
        if (state.swimAmount > 0.0F) {
            this.head.yRot = Mth.lerp(state.swimAmount, this.head.yRot, 0.0F);
            this.head.zRot = Mth.lerp(state.swimAmount, this.head.zRot, 0.0F);
        }
        float k = state.kneel; // 1 = quỳ hẳn, 0 = đứng; ở giữa là đang đứng dậy
        if (k <= 0.0F) {
            return;
        }
        // Thở chậm: thân và đầu nhấp nhô rất nhẹ.
        float breath = Mth.sin(state.ageInTicks * 0.08F) * 0.035F * k;

        // Hạ thấp thân trên (mũ là con của đầu nên đi theo).
        float down = LOWER * k;
        this.head.y += down;
        this.body.y += down;
        this.rightArm.y += down;
        this.leftArm.y += down;
        this.rightArm.z -= SHOULDER_FORWARD * k;
        this.leftArm.z -= SHOULDER_FORWARD * k;

        // Thân đổ về trước như lúc ngồi (Shift).
        blend(this.body, k, LEAN + breath, 0.0F, 0.0F);

        // Hông theo đáy thân: lùi ra sau, nhích lên.
        this.rightLeg.y += down - HIP_UP * k;
        this.leftLeg.y += down - HIP_UP * k;
        this.rightLeg.z += HIP_BACK * k;
        this.leftLeg.z += HIP_BACK * k;

        // Chân phải quỳ: đầu gối chạm đất, cẳng chân duỗi ra sau. Chân trái chống: bàn chân đặt trước, hơi mở ra.
        blend(this.rightLeg, k, LEG_ANGLE, 0.0F, 0.04F);
        blend(this.leftLeg, k, -LEG_ANGLE, -0.12F, -0.06F);

        // Đầu: gục thẳng xuống theo thân (bỏ hướng nhìn, không vẹo sang bên). Mới gọi ra: ngẩng nhìn lên.
        if (state.kneelHeadUp) {
            blend(this.head, k, -0.2F, 0.0F, 0.0F);
        } else {
            blend(this.head, k, LEAN + 0.55F + breath, 0.0F, 0.0F);
        }
        // Tay trái tì lên đầu gối trái; tay phải buông thõng, mu bàn tay chạm đất.
        blend(this.leftArm, k, -0.85F + breath, 0.1F, -0.12F);
        blend(this.rightArm, k, -0.15F + breath, 0.0F, 0.1F);
    }

    // Trộn tư thế đang có (đi, đứng...) với tư thế quỳ theo tỉ lệ k.
    private static void blend(ModelPart part, float k, float xRot, float yRot, float zRot) {
        part.xRot += (xRot - part.xRot) * k;
        part.yRot += (yRot - part.yRot) * k;
        part.zRot += (zRot - part.zRot) * k;
    }
}
