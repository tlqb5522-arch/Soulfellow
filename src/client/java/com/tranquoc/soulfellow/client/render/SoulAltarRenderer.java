package com.tranquoc.soulfellow.client.render;

import com.tranquoc.soulfellow.block.SoulAltarBlockEntity;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;

// Bàn tế: vòng lơ lửng xoay trên hồ linh hồn (mặt hồ ở 1.3 khối, viên hồn ở 1.47).
// Điều kiện còn thiếu không vẽ ở đây nữa mà báo bằng chữ đỏ trên thanh công cụ (SoulRitual).
public class SoulAltarRenderer extends SoulItemHolderRenderer<SoulAltarBlockEntity> {
    private static final float ITEM_HEIGHT = 1.75F;

    public SoulAltarRenderer(final BlockEntityRendererProvider.Context context) {
        super(context, ITEM_HEIGHT, 0.75F, true);
    }

    @Override
    public SoulAltarRenderState createRenderState() {
        return new SoulAltarRenderState();
    }
}
