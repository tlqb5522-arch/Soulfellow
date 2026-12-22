package com.tranquoc.soulfellow.item;

import com.tranquoc.soulfellow.blueprint.Blueprint;
import com.tranquoc.soulfellow.blueprint.Blueprints;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.registry.ModComponents;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;

// Beta 2: Bản vẽ.
// - Bấm vào không khí: đổi sang mẫu kế tiếp (ngồi xuống: mẫu trước). Đổi mẫu thì bỏ góc đã đặt.
// - Bấm vào khối: đặt góc công trình ngay trước mặt khối vừa bấm, công trình quay theo hướng mình đang nhìn
//   (chạy ra phía trước và sang trái).
// - Bấm vào bạn đồng hành của mình: giao việc xây (Bản vẽ vẫn ở tay chủ).
public class BlueprintItem extends Item {
    public BlueprintItem(Properties properties) {
        super(properties);
    }

    // Hướng nhìn → cách xoay: phía trước của bản vẽ (trục +Z) quay về hướng chủ nhìn.
    public static int rotationFor(Direction facing) {
        return switch (facing) {
            case WEST -> Rotation.CLOCKWISE_90.ordinal();
            case NORTH -> Rotation.CLOCKWISE_180.ordinal();
            case EAST -> Rotation.COUNTERCLOCKWISE_90.ordinal();
            default -> Rotation.NONE.ordinal();
        };
    }

    public static Rotation rotation(ItemStack stack) {
        return Rotation.values()[Math.floorMod(stack.getOrDefault(ModComponents.BLUEPRINT_ROTATION, 0), 4)];
    }

    @Override
    public InteractionResult use(final Level level, final Player player, final InteractionHand hand) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        ItemStack stack = player.getItemInHand(hand);
        List<String> ids = Blueprints.ids();
        if (ids.isEmpty()) {
            player.sendOverlayMessage(Component.translatable("soulfellow.blueprint.empty_list"));
            return InteractionResult.SUCCESS;
        }
        int index = ids.indexOf(stack.get(ModComponents.BLUEPRINT_ID));
        index = index < 0 ? 0 : Math.floorMod(index + (player.isShiftKeyDown() ? -1 : 1), ids.size());
        String id = ids.get(index);
        stack.set(ModComponents.BLUEPRINT_ID, id);
        stack.remove(ModComponents.BLUEPRINT_ANCHOR);
        Blueprint bp = Blueprints.get(id);
        player.sendOverlayMessage(Component.translatable("soulfellow.blueprint.selected", Blueprints.displayName(id),
                bp.sizeX(), bp.sizeY(), bp.sizeZ(), bp.blockCount()));
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResult useOn(final UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (level.isClientSide() || player == null) {
            return InteractionResult.SUCCESS;
        }
        ItemStack stack = context.getItemInHand();
        String id = stack.get(ModComponents.BLUEPRINT_ID);
        if (Blueprints.get(id) == null) {
            List<String> ids = Blueprints.ids();
            if (ids.isEmpty()) {
                player.sendOverlayMessage(Component.translatable("soulfellow.blueprint.empty_list"));
                return InteractionResult.SUCCESS;
            }
            id = ids.get(0);
            stack.set(ModComponents.BLUEPRINT_ID, id);
        }
        BlockPos anchor = context.getClickedPos().relative(context.getClickedFace());
        Direction facing = player.getDirection();
        stack.set(ModComponents.BLUEPRINT_ANCHOR, anchor);
        stack.set(ModComponents.BLUEPRINT_ROTATION, rotationFor(facing));
        player.sendOverlayMessage(Component.translatable("soulfellow.blueprint.anchor", Blueprints.displayName(id),
                anchor.getX(), anchor.getY(), anchor.getZ(), Component.translatable("soulfellow.tools.dir." + facing.getName())));
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResult interactLivingEntity(final ItemStack stack, final Player player, final LivingEntity target,
                                                  final InteractionHand hand) {
        if (!(target instanceof SoulfellowEntity companion)) {
            return InteractionResult.PASS;
        }
        if (player.level().isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!companion.isOwnedBy(player)) {
            player.sendOverlayMessage(Component.translatable("soulfellow.entity.has_owner"));
            return InteractionResult.SUCCESS;
        }
        String id = stack.get(ModComponents.BLUEPRINT_ID);
        BlockPos anchor = stack.get(ModComponents.BLUEPRINT_ANCHOR);
        Blueprint bp = Blueprints.get(id);
        if (bp == null || anchor == null) {
            player.sendOverlayMessage(Component.translatable("soulfellow.blueprint.no_anchor"));
            return InteractionResult.SUCCESS;
        }
        companion.assignBuild(id, anchor, stack.getOrDefault(ModComponents.BLUEPRINT_ROTATION, 0));
        companion.tellOwner(Component.translatable("soulfellow.build.accepted", Blueprints.displayName(id), bp.blockCount()));
        return InteractionResult.SUCCESS;
    }
}
