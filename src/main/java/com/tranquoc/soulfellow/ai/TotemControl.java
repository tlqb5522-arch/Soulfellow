package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

// Beta 1: Vật tổ bất tử như người chơi. Game tự kích hoạt Vật tổ khi com đang cầm ở tay chính hoặc tay phụ lúc sắp chết
// (LivingEntity.checkTotemDeathProtection, trước khi com gục ngã), nên com chỉ cần cầm đúng lúc:
// - Nguy: máu từ 6 trở xuống (3 tim), đang trong dung nham, đang cháy mà máu từ 10 trở xuống, đang rơi mà đáp sẽ chết,
//   đang đánh trùm (Rồng Ender, Wither, Warden): đổi Vật tổ trong túi lên tay phụ (Khiên / Đuốc cất vào túi).
// - Hết nguy 3 giây: cầm lại Khiên. Vật tổ đã dùng thì tay phụ trống, autoEquip tự cầm Khiên.
// - Chủ tự để Vật tổ vào tay phụ thì để nguyên.
public final class TotemControl {
    private static final int SAFE_TICKS = 60;
    private static final float LOW_HEALTH = 6.0F;
    private static final float BURNING_HEALTH = 10.0F;

    private final SoulfellowEntity companion;
    private boolean heldByMe;
    private int safeTicks;

    public TotemControl(SoulfellowEntity companion) {
        this.companion = companion;
    }

    public void tick(ServerLevel level) {
        boolean holding = companion.getOffhandItem().is(Items.TOTEM_OF_UNDYING);
        if (!holding) {
            heldByMe = false; // đã dùng, hoặc chủ đổi đồ
        }
        if (inDanger(level)) {
            safeTicks = 0;
            if (!holding && !companion.getMainHandItem().is(Items.TOTEM_OF_UNDYING) && bagHasTotem()) {
                companion.offhandFromBag(s -> s.is(Items.TOTEM_OF_UNDYING));
                heldByMe = companion.getOffhandItem().is(Items.TOTEM_OF_UNDYING);
            }
            return;
        }
        if (holding && heldByMe && ++safeTicks >= SAFE_TICKS) {
            companion.offhandFromBag(s -> s.has(DataComponents.BLOCKS_ATTACKS));
            heldByMe = companion.getOffhandItem().is(Items.TOTEM_OF_UNDYING);
            safeTicks = 0;
        }
    }

    public boolean inDanger(ServerLevel level) {
        float health = companion.getHealth();
        if (health <= LOW_HEALTH || companion.isInLava() || (companion.isOnFire() && health <= BURNING_HEALTH)) {
            return true;
        }
        LivingEntity target = companion.getTarget();
        if (target instanceof EnderDragon || target instanceof WitherBoss || target instanceof Warden) {
            return true;
        }
        if (!companion.onGround() && !companion.isInWater() && companion.getDeltaMovement().y < -0.3) {
            FallSafety.Landing landing = FallSafety.predict(companion, level, companion.blockPosition(), companion.fallDistance, 256);
            return landing.harmful() || landing.damage() >= health;
        }
        return false;
    }

    private boolean bagHasTotem() {
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.is(Items.TOTEM_OF_UNDYING)) {
                return true;
            }
        }
        return false;
    }
}
