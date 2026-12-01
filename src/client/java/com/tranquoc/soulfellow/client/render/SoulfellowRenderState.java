package com.tranquoc.soulfellow.client.render;

import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;

// Render state riêng, mang thêm skin và vòng tay của Companion.
public class SoulfellowRenderState extends HumanoidRenderState {
    public Identifier skin;
    public int bondTier;
    public boolean showBracelet = true;
    public float kneel;
    public boolean kneelHeadUp;
}