package com.tranquoc.soulfellow.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tranquoc.soulfellow.Soulfellow;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.EquipmentAssetManager;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;

// Vẽ áo choàng như CapeLayer của người chơi: mặc Elytra thì không vẽ, mặc giáp ngực thì áo đẩy ra ngoài giáp.
public class SoulfellowCapeLayer extends RenderLayer<SoulfellowRenderState, HumanoidModel<SoulfellowRenderState>> {
    // Tạm thời một áo cho mọi Companion (thử nghiệm); sau này chọn trong tab Ngoại hình.
    public static final Identifier TEXTURE = Soulfellow.id("textures/entity/cape/cape.png");

    private final SoulfellowCapeModel model;
    private final EquipmentAssetManager equipmentAssets;

    public SoulfellowCapeLayer(final RenderLayerParent<SoulfellowRenderState, HumanoidModel<SoulfellowRenderState>> renderer,
                               final EntityRendererProvider.Context context) {
        super(renderer);
        this.model = new SoulfellowCapeModel(context.bakeLayer(SoulfellowModelLayers.CAPE));
        this.equipmentAssets = context.getEquipmentAssets();
    }

    private boolean hasLayer(final ItemStack itemStack, final EquipmentClientInfo.LayerType layerType) {
        Equippable equippable = itemStack.get(DataComponents.EQUIPPABLE);
        if (equippable == null || equippable.assetId().isEmpty()) {
            return false;
        }
        EquipmentClientInfo info = this.equipmentAssets.get(equippable.assetId().get());
        return !info.getLayers(layerType).isEmpty();
    }

    @Override
    public void submit(final PoseStack poseStack, final SubmitNodeCollector submitNodeCollector, final int lightCoords,
                       final SoulfellowRenderState state, final float yRot, final float xRot) {
        if (state.isInvisible || !state.showCape || hasLayer(state.chestEquipment, EquipmentClientInfo.LayerType.WINGS)) {
            return;
        }
        poseStack.pushPose();
        if (hasLayer(state.chestEquipment, EquipmentClientInfo.LayerType.HUMANOID)) {
            poseStack.translate(0.0F, -0.053125F, 0.06875F); // như CapeLayer của game
        }
        submitNodeCollector.submitModel(this.model, state, poseStack, RenderTypes.entitySolid(TEXTURE),
                lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
        poseStack.popPose();
    }
}
