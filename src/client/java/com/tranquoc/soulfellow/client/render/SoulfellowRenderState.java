package com.tranquoc.soulfellow.client.render;

import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;

// Render state riêng, mang thêm skin và vòng tay của Companion.
public class SoulfellowRenderState extends HumanoidRenderState {
    public Identifier skin;
    public int bondTier;
    public String braceletStyle = com.tranquoc.soulfellow.item.BraceletStyle.DEFAULT;
    public boolean showBracelet = true;
    public float kneel;
    public boolean kneelHeadUp;
    // Áo choàng: bật / tắt và góc tương đối (radian) của từng đoạn, do CapePhysics tính.
    public boolean showCape;
    public net.minecraft.resources.Identifier capeTexture; // null: không vẽ áo
    public final float[] capeXRot = new float[SoulfellowModelLayers.CAPE_SEGMENTS];
    public final float[] capeZRot = new float[SoulfellowModelLayers.CAPE_SEGMENTS];
}