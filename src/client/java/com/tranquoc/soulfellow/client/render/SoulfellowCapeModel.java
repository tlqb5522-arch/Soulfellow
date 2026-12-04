package com.tranquoc.soulfellow.client.render;

import net.minecraft.client.model.geom.ModelPart;

// Mô hình áo choàng: cùng khung xương với mô hình Companion (nên quỳ, đổ người, bơi đều khớp với thân),
// chỉ có các đoạn áo treo sau lưng. Góc từng đoạn lấy từ CapePhysics qua render state.
public class SoulfellowCapeModel extends SoulfellowModel {
    private final ModelPart[] segments = new ModelPart[SoulfellowModelLayers.CAPE_SEGMENTS];

    public SoulfellowCapeModel(ModelPart root) {
        super(root);
        ModelPart part = this.body;
        for (int i = 0; i < segments.length; i++) {
            part = part.getChild(SoulfellowModelLayers.CAPE_PART + i);
            segments[i] = part;
        }
    }

    @Override
    public void setupAnim(SoulfellowRenderState state) {
        super.setupAnim(state);
        for (int i = 0; i < segments.length; i++) {
            segments[i].xRot += state.capeXRot[i];
            segments[i].zRot += state.capeZRot[i];
        }
    }
}
