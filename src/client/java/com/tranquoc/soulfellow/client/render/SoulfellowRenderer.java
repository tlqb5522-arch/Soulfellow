package com.tranquoc.soulfellow.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.tranquoc.soulfellow.entity.CompanionRole;
import com.tranquoc.soulfellow.entity.DefaultSkin;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import java.util.Map;
import java.util.WeakHashMap;

public class SoulfellowRenderer
        extends HumanoidMobRenderer<SoulfellowEntity, SoulfellowRenderState, HumanoidModel<SoulfellowRenderState>> {

    public SoulfellowRenderer(final EntityRendererProvider.Context context) {
        super(context, new SoulfellowModel(context.bakeLayer(SoulfellowModelLayers.BODY)), 0.5F);

        // Thân và giáp dùng lớp mô hình riêng có khớp khuỷu, gối (SoulfellowModelLayers).
        // Lớp vẽ giáp, làm giống AbstractZombieRenderer của game.
        // Vòng tay vẽ trước giáp, nên giáp ngực có tay áo sẽ che vòng.
        this.addLayer(new BondBraceletLayer(this));
        this.addLayer(new SoulfellowCapeLayer(this, context));
        ArmorModelSet<HumanoidModel<SoulfellowRenderState>> armor =
                ArmorModelSet.bake(SoulfellowModelLayers.ARMOR, context.getModelSet(), SoulfellowModel::new);
        this.addLayer(new HumanoidArmorLayer<>(this, armor, armor, context.getEquipmentRenderer()));
    }

    // Trạng thái áo choàng của từng Companion (mất khi Companion bị gỡ khỏi thế giới).
    private static final Map<SoulfellowEntity, CapePhysics> CAPES = new WeakHashMap<>();

    @Override
    public SoulfellowRenderState createRenderState() {
        return new SoulfellowRenderState();
    }

    @Override
    public void extractRenderState(final SoulfellowEntity entity, final SoulfellowRenderState state, final float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.skin = entity.getSkin().texture();
        state.bondTier = entity.getBondTier();
        state.braceletStyle = entity.getBraceletStyle();
        state.showBracelet = entity.isShowBracelet();
        state.kneel = entity.getKneelAmount(partialTicks);
        state.kneelHeadUp = entity.isKneelHeadUp();
        state.capeTexture = CapeTextures.resolve(entity.getSyncedCape());
        state.showCape = state.capeTexture != null;
        if (state.showCape) {
            CAPES.computeIfAbsent(entity, e -> new CapePhysics()).update(entity, state, partialTicks);
        }
        // Nhiều com cùng chủ: ghi vai trò cạnh tên, ví dụ "Alex [Thợ mỏ]".
        if (state.nameTag != null) {
            state.nameTag = withTitle(state.nameTag, entity.getShownTitleKey());
        }
    }

    // Beta 1: ở nhà ghi nghề (Đầu bếp...), đi xa ghi vai trò (Thợ mỏ...).
    public static Component withTitle(Component name, String titleKey) {
        if (titleKey == null) {
            return name;
        }
        return Component.empty().append(name).append(Component.literal(" [")
                .append(Component.translatable(titleKey)).append("]").withStyle(ChatFormatting.GRAY));
    }

    public static Component withRole(Component name, CompanionRole role) {
        if (role == CompanionRole.NONE) {
            return name;
        }
        return Component.empty().append(name).append(Component.literal(" [")
                .append(Component.translatable(role.key())).append("]").withStyle(ChatFormatting.GRAY));
    }

    @Override
    public Identifier getTextureLocation(final SoulfellowRenderState state) {
        return state.skin != null ? state.skin : DefaultSkin.STEVE.texture();
    }

    // A8b: bơi dưới nước thì nằm ngang như người chơi bơi nhanh (xoay quanh giữa người, như DrownedRenderer).
    @Override
    protected void setupRotations(final SoulfellowRenderState state, final PoseStack poseStack, final float bodyRot, final float entityScale) {
        super.setupRotations(state, poseStack, bodyRot, entityScale);
        float swimAmount = state.swimAmount;
        if (swimAmount > 0.0F) {
            float targetRotationX = -90.0F; // nằm ngang cố định; đầu tự ngẩng theo HumanoidModel
            float rotationX = Mth.lerp(swimAmount, 0.0F, targetRotationX);
            poseStack.rotateAround(Axis.XP.rotationDegrees(rotationX), 0.0F, state.boundingBoxHeight / 2.0F / entityScale, 0.0F);
        }
    }

    // Tư thế tay giống người chơi (theo AvatarRenderer của game): giơ khiên, giương cung,
    // nạp nỏ, cầm đồ... Mob thường chỉ có tư thế tay không và giáo.
    @Override
    protected HumanoidModel.ArmPose getArmPose(final SoulfellowEntity mob, final HumanoidArm arm) {
        ItemStack mainHandItem = mob.getItemInHand(InteractionHand.MAIN_HAND);
        ItemStack offHandItem = mob.getItemInHand(InteractionHand.OFF_HAND);
        HumanoidModel.ArmPose mainHandPose = poseFor(mob, mainHandItem, InteractionHand.MAIN_HAND);
        HumanoidModel.ArmPose offHandPose = poseFor(mob, offHandItem, InteractionHand.OFF_HAND);
        if (mainHandPose.isTwoHanded()) {
            offHandPose = offHandItem.isEmpty() ? HumanoidModel.ArmPose.EMPTY : HumanoidModel.ArmPose.ITEM;
        }
        return mob.getMainArm() == arm ? mainHandPose : offHandPose;
    }

    private static HumanoidModel.ArmPose poseFor(final SoulfellowEntity mob, final ItemStack itemInHand, final InteractionHand hand) {
        if (itemInHand.isEmpty()) {
            return HumanoidModel.ArmPose.EMPTY;
        }
        if (!mob.isSwinging() && itemInHand.is(Items.CROSSBOW) && CrossbowItem.isCharged(itemInHand)) {
            return HumanoidModel.ArmPose.CROSSBOW_HOLD;
        }
        if (mob.isUsingItem() && mob.getUsedItemHand() == hand && mob.getUseItemRemainingTicks() > 0) {
            ItemUseAnimation anim = itemInHand.getUseAnimation();
            if (anim == ItemUseAnimation.BLOCK) return HumanoidModel.ArmPose.BLOCK;
            if (anim == ItemUseAnimation.BOW) return HumanoidModel.ArmPose.BOW_AND_ARROW;
            if (anim == ItemUseAnimation.TRIDENT) return HumanoidModel.ArmPose.THROW_TRIDENT;
            if (anim == ItemUseAnimation.CROSSBOW) return HumanoidModel.ArmPose.CROSSBOW_CHARGE;
            if (anim == ItemUseAnimation.SPYGLASS) return HumanoidModel.ArmPose.SPYGLASS;
            if (anim == ItemUseAnimation.TOOT_HORN) return HumanoidModel.ArmPose.TOOT_HORN;
            if (anim == ItemUseAnimation.BRUSH) return HumanoidModel.ArmPose.BRUSH;
            if (anim == ItemUseAnimation.SPEAR) return HumanoidModel.ArmPose.SPEAR;
        }
        return HumanoidMobRenderer.usesSpearPose(itemInHand, hand.asArm(mob.getMainArm()), mob)
                ? HumanoidModel.ArmPose.SPEAR
                : HumanoidModel.ArmPose.ITEM;
    }
}
