package com.tranquoc.soulfellow.client.render;

import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;

// Render state riêng, mang thêm texture skin của Companion.
public class SoulfellowRenderState extends HumanoidRenderState {
    public Identifier skin;
}