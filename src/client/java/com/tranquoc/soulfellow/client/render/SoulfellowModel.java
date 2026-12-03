package com.tranquoc.soulfellow.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;

// Mô hình Companion: như người chơi, tay chân có khớp khuỷu và gối (SoulfellowModelLayers), thêm tư thế gục ngã (A4):
// quỳ một gối như người thật, đầu cúi gục; lúc gọi ra / được cứu thì đứng dậy từ từ.
// - Chân phải: đùi thẳng đứng, gối chạm đất, cẳng chân nằm ra sau.
// - Chân trái: bàn chân đặt trước, cẳng chân thẳng đứng, đùi chếch xuống tới gối.
// - Người đổ về trước như lúc ngồi (Shift), tay trái tì bàn tay lên gối trái (khuỷu chĩa ra sau),
//   tay phải buông thõng, khuỷu hơi cong; thân nhấp nhô theo nhịp thở.
// - Gục mà tay phải cầm kiếm: tay phải vươn ra trước nắm chuôi, mũi kiếm cắm xuống đất để chống; tay trái vẫn tì gối.
// Đơn vị: pixel mô hình (16 = 1 khối, đất ở y = 24), góc radian; xRot âm = đưa ra trước.
public class SoulfellowModel extends HumanoidModel<SoulfellowRenderState> {
    private static final float SEGMENT = 6.0F;        // đùi, cẳng chân, cánh tay, cẳng tay đều dài 6
    private static final float LIMB_HALF_THICK = 2.0F;
    // Người đổ về trước một góc LEAN quanh cổ; hông dịch ra sau và lên theo (thân dài 12).
    private static final float LEAN = 0.45F;
    private static final float HIP_BACK = 12.0F * Mth.sin(LEAN);
    private static final float HIP_UP = 12.0F * (1.0F - Mth.cos(LEAN));
    // Gối phải chạm đất: hông cao bằng đùi + nửa bề dày cẳng chân (8 pixel), đứng thì hông cao 12.
    private static final float HIP_HEIGHT = SEGMENT + LIMB_HALF_THICK;
    private static final float LOWER = 12.0F - HIP_HEIGHT + HIP_UP;
    // Vai dịch ra trước theo độ đổ của thân (vai cách cổ 2 pixel).
    private static final float SHOULDER_FORWARD = 2.0F * Mth.sin(LEAN);
    // Chân trái: đùi chếch xuống sao cho cẳng chân thẳng đứng chạm đất (sin = (hông - cẳng chân) / đùi).
    private static final float LEFT_THIGH = -(Mth.HALF_PI - (float) Math.asin((HIP_HEIGHT - SEGMENT) / SEGMENT));
    // Chân phải: cẳng chân gần nằm ngang ra sau, mũi chân hơi chạm đất.
    private static final float RIGHT_SHIN = 1.52F;
    // Tay trái: bàn tay tì lên gối trái, khuỷu chĩa ra sau; tay phải buông, khuỷu hơi cong.
    private static final float LEFT_UPPER_ARM = 0.7F;
    private static final float LEFT_FOREARM = -1.45F;
    private static final float RIGHT_UPPER_ARM = 0.05F;
    private static final float RIGHT_FOREARM = -0.35F;
    // Tay chống kiếm: vươn gần ngang ra trước, chuôi kiếm cao khoảng 15 pixel, trước người khoảng 10 pixel
    // (lưỡi kiếm cầm tay dài khoảng 15,5 pixel, nên mũi kiếm vừa cắm xuống đất khoảng 1 pixel).
    private static final float PLANT_UPPER_ARM = -1.3F;
    private static final float PLANT_FOREARM = -0.1F;
    private static final float PLANT_INWARD = 0.15F;
    // Góc lưỡi kiếm so với phương "ra trước" của tay khi cầm bình thường: tính từ ItemInHandLayer và
    // display thirdperson_righthand của item/handheld (rotation 0, -90, 55; translation 0, 4, 0.5; scale 0.85):
    // lưỡi chĩa ra trước, hơi chúc xuống 0,21 rad. Kiếm chưa thẳng đứng thì chỉnh: mũi chĩa ra trước thì tăng, ra sau thì giảm.
    private static final float SWORD_TILT = -0.21F;
    // Xoay thêm quanh chỗ nắm để mũi kiếm chĩa thẳng xuống đất.
    private static final float PLANT_TURN = SWORD_TILT + Mth.HALF_PI - (PLANT_UPPER_ARM + PLANT_FOREARM);
    // Chỗ bàn tay nắm chuôi kiếm (ô 2,5; 13,5 của hình kiếm) trong khung cẳng tay sau khi lùi lại khoảng vai → khuỷu,
    // tính theo cùng các phép đặt đồ ở trên: 7,76 pixel dọc tay, 0,41 pixel ra sau. Xoay quanh đúng chỗ này để tay vẫn nắm chuôi.
    private static final float GRIP_Y = 7.76F / 16.0F;
    private static final float GRIP_Z = 0.41F / 16.0F;

    private final ModelPart rightForearm;
    private final ModelPart leftForearm;
    private final ModelPart rightShin;
    private final ModelPart leftShin;

    public SoulfellowModel(ModelPart root) {
        super(root);
        this.rightForearm = this.rightArm.getChild(SoulfellowModelLayers.RIGHT_FOREARM);
        this.leftForearm = this.leftArm.getChild(SoulfellowModelLayers.LEFT_FOREARM);
        this.rightShin = this.rightLeg.getChild(SoulfellowModelLayers.RIGHT_SHIN);
        this.leftShin = this.leftLeg.getChild(SoulfellowModelLayers.LEFT_SHIN);
    }

    @Override
    public void setupAnim(SoulfellowRenderState state) {
        super.setupAnim(state); // resetPose: khuỷu, gối về thẳng trước khi đặt tư thế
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

        // Chân phải quỳ: đùi thẳng xuống, gối chạm đất, cẳng chân nằm ra sau.
        blend(this.rightLeg, k, 0.0F, 0.0F, 0.04F);
        this.rightShin.xRot = RIGHT_SHIN * k;
        // Chân trái chống: đùi chếch về trước, cẳng chân thẳng đứng, hơi mở ra ngoài.
        blend(this.leftLeg, k, LEFT_THIGH, -0.12F, -0.06F);
        this.leftShin.xRot = -LEFT_THIGH * k;

        // Đầu: gục thẳng xuống theo thân (bỏ hướng nhìn, không vẹo sang bên). Mới gọi ra: ngẩng nhìn lên.
        if (state.kneelHeadUp) {
            blend(this.head, k, -0.2F, 0.0F, 0.0F);
        } else {
            blend(this.head, k, LEAN + 0.55F + breath, 0.0F, 0.0F);
        }
        // Tay trái tì lên gối trái; tay phải buông thõng. Gục mà cầm kiếm: tay cầm kiếm chống kiếm xuống đất.
        HumanoidArm swordArm = plantedSwordArm(state);
        blend(this.leftArm, k, LEFT_UPPER_ARM + breath, 0.1F, 0.15F);
        this.leftForearm.xRot = LEFT_FOREARM * k;
        if (swordArm == HumanoidArm.RIGHT) {
            blend(this.rightArm, k, PLANT_UPPER_ARM, 0.0F, -PLANT_INWARD);
            this.rightForearm.xRot = PLANT_FOREARM * k;
        } else {
            blend(this.rightArm, k, RIGHT_UPPER_ARM + breath, 0.0F, 0.1F);
            this.rightForearm.xRot = RIGHT_FOREARM * k;
        }
    }

    // Tay phải cầm kiếm lúc gục thì chống kiếm; null nếu không, hoặc đang quỳ lúc mới gọi ra.
    // Chỉ tay phải: game đặt kiếm ở tay trái theo cách lật khác, góc tính ở trên không đúng cho tay trái.
    private static HumanoidArm plantedSwordArm(HumanoidRenderState state) {
        if (!(state instanceof SoulfellowRenderState s) || s.kneel <= 0.0F || s.kneelHeadUp) {
            return null;
        }
        return s.rightHandItemStack.is(ItemTags.SWORDS) ? HumanoidArm.RIGHT : null;
    }

    // Đồ cầm tay đi theo cẳng tay: thêm phép biến đổi của khuỷu, rồi lùi lại khoảng vai → khuỷu
    // để phần dịch "từ vai tới bàn tay" của ItemInHandLayer rơi đúng vào bàn tay.
    @Override
    public void translateToHand(final HumanoidRenderState state, final HumanoidArm arm, final PoseStack poseStack) {
        super.translateToHand(state, arm, poseStack);
        ModelPart forearm = arm == HumanoidArm.LEFT ? this.leftForearm : this.rightForearm;
        forearm.translateAndRotate(poseStack);
        poseStack.translate(0.0F, -forearm.y / 16.0F, 0.0F);
        // Kiếm chống đất: xoay quanh chỗ nắm cho mũi kiếm chĩa thẳng xuống.
        if (plantedSwordArm(state) == arm && state instanceof SoulfellowRenderState s) {
            poseStack.translate(0.0F, GRIP_Y, GRIP_Z);
            poseStack.rotate(Axis.XP, PLANT_TURN * s.kneel);
            poseStack.translate(0.0F, -GRIP_Y, -GRIP_Z);
        }
    }

    // Trộn tư thế đang có (đi, đứng...) với tư thế quỳ theo tỉ lệ k.
    private static void blend(ModelPart part, float k, float xRot, float yRot, float zRot) {
        part.xRot += (xRot - part.xRot) * k;
        part.yRot += (yRot - part.yRot) * k;
        part.zRot += (zRot - part.zRot) * k;
    }
}
