package com.tranquoc.soulfellow.client.render;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;

public class SoulfellowRenderer
        extends HumanoidMobRenderer<SoulfellowEntity, HumanoidRenderState, HumanoidModel<HumanoidRenderState>> {

    // Skin Steve có sẵn trong game. Ở bước Ngoại hình sẽ thay bằng skin ngẫu nhiên.
    private static final Identifier TEXTURE =
            Identifier.withDefaultNamespace("textures/entity/player/wide/steve.png");

    public SoulfellowRenderer(EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER)), 0.5F);
    }

    @Override
    public HumanoidRenderState createRenderState() {
        return new HumanoidRenderState();
    }

    @Override
    public Identifier getTextureLocation(HumanoidRenderState state) {
        return TEXTURE;
    }
}
