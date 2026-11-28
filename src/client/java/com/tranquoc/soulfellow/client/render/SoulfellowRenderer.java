package com.tranquoc.soulfellow.client.render;

import com.tranquoc.soulfellow.entity.DefaultSkin;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.resources.Identifier;

public class SoulfellowRenderer
        extends HumanoidMobRenderer<SoulfellowEntity, SoulfellowRenderState, HumanoidModel<SoulfellowRenderState>> {

    public SoulfellowRenderer(final EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER)), 0.5F);

        // Lớp vẽ giáp, làm giống AbstractZombieRenderer của game.
        // Vòng tay vẽ trước giáp, nên giáp ngực có tay áo sẽ che vòng.
        this.addLayer(new BondBraceletLayer(this));
        ArmorModelSet<HumanoidModel<SoulfellowRenderState>> armor =
                ArmorModelSet.bake(ModelLayers.PLAYER_ARMOR, context.getModelSet(), HumanoidModel::new);
        this.addLayer(new HumanoidArmorLayer<>(this, armor, armor, context.getEquipmentRenderer()));
    }

    @Override
    public SoulfellowRenderState createRenderState() {
        return new SoulfellowRenderState();
    }

    @Override
    public void extractRenderState(final SoulfellowEntity entity, final SoulfellowRenderState state, final float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.skin = entity.getSkin().texture();
        state.bondTier = entity.getBondTier();
        state.showBracelet = entity.isShowBracelet();
    }

    @Override
    public Identifier getTextureLocation(final SoulfellowRenderState state) {
        return state.skin != null ? state.skin : DefaultSkin.STEVE.texture();
    }
}