package com.tranquoc.soulfellow.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tranquoc.soulfellow.Soulfellow;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.Identifier;

// Vẽ vòng tay ở cổ tay trái, cách làm giống huy hiệu cấp nghề của dân làng.
public class BondBraceletLayer extends RenderLayer<SoulfellowRenderState, HumanoidModel<SoulfellowRenderState>> {

    private static final Identifier[] TEXTURES = new Identifier[7];

    static {
        for (int i = 0; i < TEXTURES.length; i++) {
            TEXTURES[i] = Soulfellow.id("textures/entity/bracelet/tier_" + (i + 1) + ".png");
        }
    }

    public BondBraceletLayer(final RenderLayerParent<SoulfellowRenderState, HumanoidModel<SoulfellowRenderState>> renderer) {
        super(renderer);
    }

    @Override
    public void submit(final PoseStack poseStack, final SubmitNodeCollector submitNodeCollector, final int lightCoords,
                       final SoulfellowRenderState state, final float yRot, final float xRot) {
        if (state.isInvisible || !state.showBracelet || state.bondTier < 1) {
            return;
        }
        int tier = Math.min(state.bondTier, TEXTURES.length);
        renderColoredCutoutModel(this.getParentModel(), TEXTURES[tier - 1], poseStack, submitNodeCollector,
                lightCoords, state, -1, 1);
    }
}