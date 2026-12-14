package com.tranquoc.soulfellow.mc;

import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

// [Tương thích - bản 26.4] Lớp cha của bạn đồng hành: gói các hàm ghi đè có chữ ký khác nhau giữa hai bản.
// 26.3: applyItemBlocking trả float; 26.4: Optional<Float>.
public abstract class McPathfinderMob extends PathfinderMob {
    protected McPathfinderMob(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    @Override
    public Optional<Float> applyItemBlocking(ServerLevel level, DamageSource source, float damage) {
        ItemStack shield = this.getItemBlockingWith();
        int damageBefore = shield != null ? shield.getDamageValue() : 0;
        Optional<Float> result = super.applyItemBlocking(level, source, damage);
        afterItemBlocking(shield, damageBefore, result.orElse(0.0F));
        return result;
    }

    // Sau khi đỡ đòn bằng khiên: `blocked` = lượng sát thương đã chặn (0 nếu không đỡ).
    protected void afterItemBlocking(@Nullable ItemStack shield, int damageBefore, float blocked) {
    }
}
