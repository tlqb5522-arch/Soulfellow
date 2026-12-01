package com.tranquoc.soulfellow.client.render;

import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;

// Trạng thái vẽ của Bàn tế / Bệ hiến tế: món đồ lơ lửng và thời gian để xoay, nhấp nhô.
public class SoulItemHolderRenderState extends BlockEntityRenderState {
    public final ItemStackRenderState item = new ItemStackRenderState();
    public float time;
}
