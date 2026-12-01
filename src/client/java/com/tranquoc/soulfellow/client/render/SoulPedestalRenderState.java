package com.tranquoc.soulfellow.client.render;

import com.tranquoc.soulfellow.block.SoulRitual;

// Bước 2: thêm phần chữ lơ lửng của Bệ hiến tế.
public class SoulPedestalRenderState extends SoulItemHolderRenderState {
    public SoulRitual.Role role;   // null: bệ không thuộc Bàn tế nào thì không hiện tên
    public boolean awake;          // blockstate LIT
    public String hint;            // null: không hiện gợi ý
    public boolean inTextRange;
}
