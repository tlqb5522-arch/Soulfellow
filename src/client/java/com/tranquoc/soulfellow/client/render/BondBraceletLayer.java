package com.tranquoc.soulfellow.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.item.BraceletStyle;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.Identifier;

// Vẽ vòng tay ở cổ tay trái, cách làm giống huy hiệu cấp nghề của dân làng.
// Hai lớp: thân vòng theo kiểu gỗ/đá (entity/bracelet/band/<gỗ>_<đá>.png) và hạt vòng
// (bậc Gỗ: entity/bracelet/beads/<đá>.png; bậc 2–7: entity/bracelet/beads/tier_<bậc>.png).
public class BondBraceletLayer extends RenderLayer<SoulfellowRenderState, HumanoidModel<SoulfellowRenderState>> {

    private static final Map<String, Identifier> CACHE = new HashMap<>();

    public BondBraceletLayer(final RenderLayerParent<SoulfellowRenderState, HumanoidModel<SoulfellowRenderState>> renderer) {
        super(renderer);
    }

    private static Identifier texture(String path) {
        return CACHE.computeIfAbsent(path, p -> Soulfellow.id("textures/entity/bracelet/" + p + ".png"));
    }

    @Override
    public void submit(final PoseStack poseStack, final SubmitNodeCollector submitNodeCollector, final int lightCoords,
                       final SoulfellowRenderState state, final float yRot, final float xRot) {
        if (state.isInvisible || !state.showBracelet || state.bondTier < 1) {
            return;
        }
        int tier = Math.min(state.bondTier, 7);
        String style = state.braceletStyle;
        Identifier band = texture("band/" + BraceletStyle.key(style));
        Identifier beads = texture(tier <= 1 ? "beads/" + BraceletStyle.stone(style) : "beads/tier_" + tier);
        renderColoredCutoutModel(this.getParentModel(), band, poseStack, submitNodeCollector, lightCoords, state, -1, 1);
        renderColoredCutoutModel(this.getParentModel(), beads, poseStack, submitNodeCollector, lightCoords, state, -1, 1);
    }
}
