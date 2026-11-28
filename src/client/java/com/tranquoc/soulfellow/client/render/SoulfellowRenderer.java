package com.tranquoc.soulfellow.client.render;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;

public class SoulfellowRenderer
        extends HumanoidMobRenderer<SoulfellowEntity, HumanoidRenderState, HumanoidModel<HumanoidRenderState>> {

    // Skin Steve có sẵn trong game. Phần Ngoại hình sẽ thay bằng skin ngẫu nhiên.
    private static final Identifier TEXTURE =
            Identifier.withDefaultNamespace("textures/entity/player/wide/steve.png");

    public SoulfellowRenderer(final EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER)), 0.5F);

        // Lớp vẽ giáp, làm giống AbstractZombieRenderer của game.
        // Soulfellow không có dạng trẻ con nên dùng cùng một bộ giáp cho cả hai tham số.
        ArmorModelSet<HumanoidModel<HumanoidRenderState>> armor =
                ArmorModelSet.bake(ModelLayers.PLAYER_ARMOR, context.getModelSet(), HumanoidModel::new);
        this.addLayer(new HumanoidArmorLayer<>(this, armor, armor, context.getEquipmentRenderer()));
    }

    @Override
    public HumanoidRenderState createRenderState() {
        return new HumanoidRenderState();
    }

    @Override
    public Identifier getTextureLocation(final HumanoidRenderState state) {
        return TEXTURE;
    }
}