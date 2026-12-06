package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.knowledge.ItemKnowledge;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.phys.Vec3;

// Beta 1: đi xa cùng chủ, như người chơi (gọi mỗi giây / mỗi tick từ SoulfellowEntity).
// - Cổng Nether / End / Cổng dịch chuyển End: chủ vừa đi qua cổng (biến mất sang chiều không gian khác) mà com đang
//   Đi theo, ở gần chỗ chủ đứng cuối cùng (24 khối) thì com đi vào khối cổng gần đó; game tự đưa com sang (như mob).
// - Phương tiện nhiều chỗ (Thuyền, Bè tre, Lạc đà, Ghast vui vẻ...): chủ lên mà com Đi theo, ở gần (8 khối) thì com lên
//   ghế trống (game từ chối nếu hết chỗ, như Ngựa một chỗ); chủ xuống thì com xuống.
// - Rương loot (rương có sẵn trong công trình, chưa ai mở): thấy trong 12 khối thì báo chủ một lần; chủ mở rồi thì com
//   chỉ lấy đồ mình cần (Mũi tên khi có cung / nỏ, đồ ăn khi đồ ăn còn ít), còn lại để chủ.
public final class CompanionTravel {
    private static final double PORTAL_FOLLOW_RANGE = 24.0;
    private static final double RIDE_RANGE = 8.0;
    private static final int LOOT_RANGE = 12;
    private static final int FOOD_WANTED = 8;

    private final SoulfellowEntity companion;
    private Vec3 lastOwnerPos;
    private net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> lastOwnerDim;
    private BlockPos portalTarget;
    private final Set<BlockPos> lootSeen = new HashSet<>();

    public CompanionTravel(SoulfellowEntity companion) {
        this.companion = companion;
    }

    public BlockPos portalTarget() {
        return portalTarget;
    }

    // Mỗi tick: nhớ chỗ chủ đứng; chủ sang chiều khác thì đi vào cổng.
    public void tick(ServerLevel level) {
        if (companion.getOwnerUuid() == null || companion.isDowned() || companion.getCommand() != Command.FOLLOW) {
            portalTarget = null;
            return;
        }
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(companion.getOwnerUuid());
        if (owner == null) {
            portalTarget = null;
            return;
        }
        if (owner.level() == level) {
            lastOwnerPos = owner.position();
            lastOwnerDim = level.dimension();
            portalTarget = null;
            tickRide(owner);
            return;
        }
        // Chủ ở chiều khác: vừa qua cổng gần đây thì theo.
        if (lastOwnerPos == null || lastOwnerDim != level.dimension()
                || companion.position().distanceTo(lastOwnerPos) > PORTAL_FOLLOW_RANGE) {
            portalTarget = null;
            return;
        }
        if (portalTarget == null || companion.tickCount % 20 == 0) {
            portalTarget = findPortal(level, BlockPos.containing(lastOwnerPos));
        }
        if (portalTarget != null && companion.tickCount % 10 == 0) {
            companion.getNavigation().moveTo(portalTarget.getX() + 0.5, portalTarget.getY(), portalTarget.getZ() + 0.5, 1.2);
        }
    }

    private static BlockPos findPortal(ServerLevel level, BlockPos around) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(around.offset(-4, -3, -4), around.offset(4, 3, 4))) {
            var state = level.getBlockState(pos);
            if (!state.is(Blocks.NETHER_PORTAL) && !state.is(Blocks.END_PORTAL) && !state.is(Blocks.END_GATEWAY)) {
                continue;
            }
            double d = pos.distSqr(around);
            if (d < bestDist) {
                bestDist = d;
                best = pos.immutable();
            }
        }
        return best;
    }

    private void tickRide(Player owner) {
        if (companion.getClutch().pendingKind() == CompanionClutch.Kind.BOAT) {
            return; // đang chống rơi bằng thuyền
        }
        Entity vehicle = owner.getVehicle();
        Entity mine = companion.getVehicle();
        if (mine != null && mine != vehicle && !(mine instanceof net.minecraft.world.entity.decoration.Cushion)
                && owner.getVehicle() == null && mine.getPassengers().contains(companion) && isTravelVehicle(mine)) {
            companion.stopRiding(); // chủ xuống thì xuống theo
            return;
        }
        if (vehicle == null || mine != null || companion.getTarget() != null || !isTravelVehicle(vehicle)) {
            return;
        }
        double dist = companion.distanceTo(vehicle);
        if (dist > RIDE_RANGE) {
            return;
        }
        if (dist > 2.0) {
            if (companion.tickCount % 10 == 0) {
                companion.getNavigation().moveTo(vehicle, 1.2);
            }
            return;
        }
        companion.startRiding(vehicle); // hết ghế thì game từ chối
    }

    private static boolean isTravelVehicle(Entity vehicle) {
        return !(vehicle instanceof net.minecraft.world.entity.decoration.Cushion) && !(vehicle instanceof SoulfellowEntity);
    }

    // ---------- Rương loot (mỗi giây) ----------

    public void tickLoot(ServerLevel level) {
        if (companion.isAtHome() || companion.getTarget() != null || companion.isDowned()) {
            return;
        }
        Player owner = companion.getOwnerPlayer();
        if (owner == null || companion.distanceTo(owner) > 16.0) {
            return;
        }
        BlockPos center = companion.blockPosition();
        for (int cx = (center.getX() - LOOT_RANGE) >> 4; cx <= (center.getX() + LOOT_RANGE) >> 4; cx++) {
            for (int cz = (center.getZ() - LOOT_RANGE) >> 4; cz <= (center.getZ() + LOOT_RANGE) >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) {
                    continue;
                }
                for (BlockEntity be : level.getChunk(cx, cz).getBlockEntities().values()) {
                    if (!(be instanceof RandomizableContainerBlockEntity chest)
                            || be.getBlockPos().distSqr(center) > LOOT_RANGE * LOOT_RANGE) {
                        continue;
                    }
                    BlockPos pos = be.getBlockPos().immutable();
                    if (chest.getLootTable() != null) {
                        if (lootSeen.add(pos) && lootSeen.size() < 256 && BlockBreaking.visible(companion, level,
                                companion.getEyePosition(), pos)) {
                            companion.getLookControl().setLookAt(Vec3.atCenterOf(pos));
                            companion.tellOwner(Component.translatable("soulfellow.loot.found", pos.getX(), pos.getY(), pos.getZ()));
                        }
                    } else if (lootSeen.contains(pos) && companion.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) <= 20.0
                            && owner.distanceToSqr(Vec3.atCenterOf(pos)) > 25.0) {
                        takeNeeded(level, pos, chest);
                        lootSeen.remove(pos); // lấy một lần
                    }
                }
            }
        }
    }

    // Chủ đã mở và đi rồi: com lấy Mũi tên (nếu dùng cung / nỏ) và đồ ăn (nếu còn ít), để lại mọi thứ khác.
    private void takeNeeded(ServerLevel level, BlockPos pos, Container chest) {
        boolean archer = companion.getMainHandItem().getItem() instanceof ProjectileWeaponItem
                || CompanionCrafting.findStack(companion.getBag(), s -> s.getItem() instanceof ProjectileWeaponItem) != null;
        int food = CompanionCrafting.count(companion.getBag(), s -> ItemKnowledge.role(s) == ItemKnowledge.Role.FOOD);
        boolean took = false;
        for (int i = 0; i < chest.getContainerSize(); i++) {
            ItemStack stack = chest.getItem(i);
            boolean wantArrow = archer && stack.is(Items.ARROW);
            boolean wantFood = food < FOOD_WANTED && ItemKnowledge.role(stack) == ItemKnowledge.Role.FOOD
                    && stack.has(DataComponents.FOOD);
            if (!wantArrow && !wantFood) {
                continue;
            }
            int amount = wantFood ? Math.min(stack.getCount(), FOOD_WANTED - food) : stack.getCount();
            CompanionCrafting.give(companion, stack.split(amount));
            if (wantFood) {
                food += amount;
            }
            took = true;
        }
        if (took) {
            chest.setChanged();
            level.playSound(null, pos, SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 0.5F, 1.0F);
            level.playSound(null, pos, SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, 0.5F, 1.0F);
        }
    }
}
