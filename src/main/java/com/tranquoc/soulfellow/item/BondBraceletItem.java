package com.tranquoc.soulfellow.item;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.registry.CompanionRecord;
import com.tranquoc.soulfellow.registry.CompanionRegistry;
import com.tranquoc.soulfellow.registry.ModComponents;
import com.tranquoc.soulfellow.registry.ModEntities;
import com.tranquoc.soulfellow.registry.RecordState;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public class BondBraceletItem extends Item {

    // Prototype: mỗi người chơi 1 Companion. Mở thêm ở bậc Kim cương sẽ làm khi có nâng bậc.
    private static final int MAX_COMPANIONS_BEFORE_DIAMOND = 1;

    public BondBraceletItem(final Item.Properties properties) {
        super(properties);
    }

    public static int getTier(final ItemStack stack) {
        return stack.getOrDefault(ModComponents.BOND_TIER, ModComponents.MIN_TIER);
    }

    public static UUID getBoundCompanion(final ItemStack stack) {
        return stack.get(ModComponents.BOND_COMPANION);
    }

    // ---------- Right-click lên không trung ----------

    @Override
    public InteractionResult use(final Level level, final Player player, final InteractionHand hand) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return InteractionResult.SUCCESS;
        }
        ItemStack stack = player.getItemInHand(hand);
        CompanionRegistry registry = CompanionRegistry.get(serverLevel.getServer());
        UUID bound = getBoundCompanion(stack);

        if (bound == null) {
            summon(serverLevel, player, stack, registry);
            return InteractionResult.SUCCESS;
        }

        CompanionRecord record = registry.getRecord(bound);
        if (record == null || record.state() == RecordState.DEAD) {
            stack.remove(ModComponents.BOND_COMPANION);
            player.sendOverlayMessage(Component.literal("The bond has faded. Use the bracelet again to call a new companion."));
            return InteractionResult.SUCCESS;
        }

        if (!player.getUUID().equals(record.owner())) {
            player.sendOverlayMessage(Component.literal("This bracelet is bound to someone else's companion."));
            return InteractionResult.SUCCESS;
        }

        String where = switch (record.state()) {
            case LOADED -> "nearby";
            case QUARANTINED -> "frozen";
            default -> "far away";
        };
        BlockPos pos = record.lastPos();
        player.sendOverlayMessage(Component.literal(String.format(
                "Bond tier %d. Your companion is %s at %d, %d, %d (%s).",
                getTier(stack), where, pos.getX(), pos.getY(), pos.getZ(), record.dimension().identifier())));
        return InteractionResult.SUCCESS;
    }

    private static void summon(final ServerLevel level, final Player player, final ItemStack stack,
                               final CompanionRegistry registry) {
        if (registry.countActiveCompanions(player.getUUID()) >= MAX_COMPANIONS_BEFORE_DIAMOND) {
            player.sendOverlayMessage(Component.literal("You already have a companion. Another can join once a bond reaches Diamond tier."));
            return;
        }

        SoulfellowEntity companion = ModEntities.SOULFELLOW.create(level, EntitySpawnReason.MOB_SUMMONED);
        if (companion == null) {
            return;
        }

        // Xuất hiện cách người chơi 1,5 block theo hướng nhìn; vướng khối thì xuất hiện ngay chỗ người chơi.
        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0.0, look.z);
        Vec3 spot = flat.lengthSqr() > 1.0E-4 ? player.position().add(flat.normalize().scale(1.5)) : player.position();
        companion.setPos(spot.x, spot.y, spot.z);
        if (!level.noCollision(companion)) {
            companion.setPos(player.getX(), player.getY(), player.getZ());
        }
        float yaw = player.getYRot() + 180.0F;
        companion.setYRot(yaw);
        companion.setYHeadRot(yaw);
        companion.setYBodyRot(yaw);

        companion.rollRandomIdentity(); // 6b-2 sẽ thay bằng lựa chọn từ màn hình gọi
        companion.bindTo(player);
        level.addFreshEntity(companion);
        registry.onEntityLoaded(companion); // ghi sổ ngay để luật giới hạn tính đúng
        stack.set(ModComponents.BOND_COMPANION, companion.getCompanionId());
        player.sendOverlayMessage(Component.literal("Your companion has arrived."));
    }

    // ---------- Right-click lên Companion ----------

    @Override
    public InteractionResult interactLivingEntity(final ItemStack itemStack, final Player player,
                                                  final LivingEntity target, final InteractionHand hand) {
        if (!(target instanceof SoulfellowEntity companion)) {
            return InteractionResult.PASS;
        }
        if (!(player.level() instanceof ServerLevel serverLevel)) {
            return InteractionResult.SUCCESS;
        }
        ItemStack stack = player.getItemInHand(hand);
        UUID bound = getBoundCompanion(stack);

        if (companion.isQuarantined()) {
            player.sendOverlayMessage(Component.literal("This Soulfellow was saved by a newer mod version and is frozen."));
            return InteractionResult.SUCCESS;
        }

        if (companion.getOwnerUuid() == null) {
            if (bound != null) {
                player.sendOverlayMessage(Component.literal("This bracelet is already bound to another companion."));
                return InteractionResult.SUCCESS;
            }
            CompanionRegistry registry = CompanionRegistry.get(serverLevel.getServer());
            if (registry.countActiveCompanions(player.getUUID()) >= MAX_COMPANIONS_BEFORE_DIAMOND) {
                player.sendOverlayMessage(Component.literal("You already have a companion. Another can join once a bond reaches Diamond tier."));
                return InteractionResult.SUCCESS;
            }
            companion.bindTo(player);
            registry.touch(companion);
            stack.set(ModComponents.BOND_COMPANION, companion.getCompanionId());
            player.sendOverlayMessage(Component.literal("You befriended this Soulfellow. It will follow you."));
            return InteractionResult.SUCCESS;
        }

        if (!companion.isOwnedBy(player)) {
            player.sendOverlayMessage(Component.literal("This Soulfellow already has an owner."));
        } else if (companion.getCompanionId().equals(bound)) {
            player.sendSystemMessage(Component.literal("Bond tier " + getTier(stack) + " | " + companion.describeIdentity()));
        } else {
            player.sendOverlayMessage(Component.literal("This bracelet is not bound to this companion."));
        }
        return InteractionResult.SUCCESS;
    }
}