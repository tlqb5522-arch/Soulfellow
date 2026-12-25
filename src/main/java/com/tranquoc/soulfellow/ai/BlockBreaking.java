package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.CompanionProgression;
import com.tranquoc.soulfellow.mc.McSounds;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

// Phá / đặt khối như người chơi, dùng chung cho việc làm (CompanionWorkGoal) và chòi trú đêm (CompanionShelterGoal).
// Luật phá khối theo Thiết kế:
//   - gamerule mobGriefing tắt thì com không phá khối nào;
//   - phá "như chủ": hỏi sự kiện PlayerBlockBreakEvents.BEFORE của Fabric với chủ là người phá, nên mod khoanh đất
//     (claim) chặn chủ ở đâu thì cũng chặn com ở đó; vùng bảo vệ quanh điểm hồi sinh, viền thế giới cũng vậy.
// Đặt khối: chủ có quyền đặt ở đó (bảo vệ điểm hồi sinh, chế độ Phiêu lưu) và không vướng ai đang đứng.
public final class BlockBreaking {
    public static final double REACH = 4.5;   // tầm với khối như người chơi (tính từ mắt)

    private BlockBreaking() {}

    public static boolean mayBreak(SoulfellowEntity companion, ServerLevel level, BlockPos pos, BlockState state) {
        // Beta 1: bị Mệt mỏi nặng (Guardian Cổ ở Đền đại dương) thì như người chơi: không đào, chỉ đánh.
        net.minecraft.world.effect.MobEffectInstance fatigue = companion.getEffect(net.minecraft.world.effect.MobEffects.MINING_FATIGUE);
        if (fatigue != null && fatigue.getAmplifier() >= 2) {
            return false;
        }
        if (!level.getGameRules().get(GameRules.MOB_GRIEFING)) {
            companion.warnNoGriefing(); // báo chủ mỗi ngày một lần, để chủ không tưởng com hỏng
            return false;
        }
        Player owner = companion.getOwnerPlayer();
        if (!(owner instanceof ServerPlayer player) || !player.mayBuild() || !level.mayInteract(player, pos)) {
            return false;
        }
        if (!com.tranquoc.soulfellow.config.SoulfellowConfig.get().work.playerBreakEvents) {
            return true;
        }
        BlockEntity blockEntity = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
        return PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level, player, pos, state, blockEntity);
    }

    public static boolean mayPlace(SoulfellowEntity companion, ServerLevel level, BlockPos pos, BlockState toPlace) {
        return mayPlace(companion, level, pos, toPlace, false);
    }

    // Beta 1: allowWater: đặt đè lên nước được (bắc cầu qua nước: khối thay chỗ nước, như người chơi đặt khối xuống mặt nước).
    public static boolean mayPlace(SoulfellowEntity companion, ServerLevel level, BlockPos pos, BlockState toPlace,
                                   boolean allowWater) {
        Player owner = companion.getOwnerPlayer();
        if (!(owner instanceof ServerPlayer player) || !player.mayBuild() || !level.mayInteract(player, pos)) {
            return false;
        }
        BlockState here = level.getBlockState(pos);
        if (isPlant(level, pos, here) && !mayBreak(companion, level, pos, here)) {
            return false; // cây cỏ phải đập đi trước, như người chơi
        }
        boolean free = freeToPlace(level, pos) || (allowWater && level.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER)
                && here.canBeReplaced());
        return free && level.isUnobstructed(toPlace, pos, CollisionContext.empty()) && toPlace.canSurvive(level, pos);
    }

    // Ô đặt khối được: trống, khối "thay được" của game (tuyết mỏng, dây leo...), hoặc cây cỏ (đập đi trước rồi đặt).
    // Không có nước.
    public static boolean freeToPlace(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return level.getFluidState(pos).isEmpty() && (state.isAir() || state.canBeReplaced() || isPlant(level, pos, state));
    }

    // Cây cỏ vỡ ngay bằng tay, không chắn đường: Cỏ, Cỏ cao, Dương xỉ, Bụi cây khô, Hoa, Nấm...
    // (vỡ ngay, không va chạm, tiếng cỏ hoặc khối "thay được"). Không tính Chồi cây, cây trồng, lửa.
    public static boolean isPlant(Level level, BlockPos pos, BlockState state) {
        if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()
                || state.getDestroySpeed(level, pos) != 0.0F || !state.getCollisionShape(level, pos).isEmpty()
                || state.is(BlockTags.FIRE) || state.getBlock().asItem().getDefaultInstance().is(ItemTags.SAPLINGS)) {
            return false; // cây trồng (Lúa mì...) có tiếng riêng, không "thay được" nên không bị tính
        }
        return state.canBeReplaced() || McSounds.isGrass(state);
    }

    // Trước khi đặt: có cây cỏ thì đập đi như người chơi (Bụi cây khô ra Que, Cỏ ra Hạt giống lúa mì, Hoa rơi ra),
    // không đặt đè cho mất đồ.
    public static void clearForPlace(SoulfellowEntity companion, ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (isPlant(level, pos, state) && mayBreak(companion, level, pos, state)) {
            breakBlock(companion, level, pos, state);
        }
    }

    // Đặt khối (đã lấy đồ khỏi túi trước), có tiếng, vung tay, sự kiện game như người chơi đặt.
    public static void place(SoulfellowEntity companion, ServerLevel level, BlockPos pos, BlockState state) {
        clearForPlace(companion, level, pos);
        level.setBlock(pos, state, 3);
        level.gameEvent(GameEvent.BLOCK_PLACE, pos, GameEvent.Context.of(companion, state));
        McSounds.playPlace(level, pos, state);
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
    }

    // Lượng tiến độ mỗi tick, như Player.getDestroySpeed / BlockBehaviour.getDestroyProgress (không tính phù phép).
    public static float destroyDelta(Level level, BlockPos pos, BlockState state, ItemStack tool, boolean onGround) {
        float hardness = state.getDestroySpeed(level, pos);
        if (hardness < 0.0F) {
            return 0.0F;
        }
        if (hardness == 0.0F) {
            return 1.0F;
        }
        boolean correct = !state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state);
        float delta = tool.getDestroySpeed(state) / hardness / (correct ? 30.0F : 100.0F);
        return onGround ? delta : delta / 5.0F;
    }

    // Một nhịp đập: nhìn, vung tay, tiếng gõ, vết nứt. Trả về tiến độ mới; đủ 1 thì gọi breakBlock.
    public static float hit(SoulfellowEntity companion, ServerLevel level, BlockPos pos, BlockState state, float progress,
                            int ticks) {
        companion.getLookControl().setLookAt(Vec3.atCenterOf(pos));
        if (progress == 0.0F) {
            equipFor(companion, state); // mọi chỗ đào (làm việc, chòi, bậc thang, xuống sâu...) đều cầm đúng công cụ
        }
        if (ticks % 6 == 1) {
            companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        }
        if (ticks % 4 == 1) {
            McSounds.playHit(level, pos, state);
        }
        float next = progress + destroyDelta(level, pos, state, companion.getMainHandItem(), companion.onGround())
                * com.tranquoc.soulfellow.compat.TrimlightCompat.miningFactor(companion);
        int stage = Math.min(9, (int) (next * 10.0F));
        if (stage != Math.min(9, (int) (progress * 10.0F)) || progress == 0.0F) {
            level.destroyBlockProgress(companion.getId(), pos, stage);
        }
        return next;
    }

    public static void clearCrack(SoulfellowEntity companion, ServerLevel level, BlockPos pos) {
        if (pos != null) {
            level.destroyBlockProgress(companion.getId(), pos, -1);
        }
    }

    // Phá khối: rơi đồ nếu đúng công cụ, công cụ mòn, khối có kinh nghiệm (quặng) thì rơi kinh nghiệm như người chơi đào.
    public static void breakBlock(SoulfellowEntity companion, ServerLevel level, BlockPos pos, BlockState state) {
        clearCrack(companion, level, pos);
        equipKnifeFor(companion, state);
        ItemStack tool = companion.getMainHandItem();
        boolean correct = !state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state);
        BlockEntity blockEntity = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
        ItemStack toolCopy = tool.copy();
        if (level.destroyBlock(pos, false, companion)) {
            if (correct) {
                if (!state.is(net.minecraft.world.level.block.Blocks.STONE)
                        && state.getBlock().asItem().getDefaultInstance().is(com.tranquoc.soulfellow.entity.CompanionPickup.PICKY_STONES)) {
                    companion.keepPickyStones(); // đá kén chọn buộc phải đào: nhặt về dùng lót / lấp hố
                }
                Block.dropResources(state, level, pos, blockEntity, companion, toolCopy);
                com.tranquoc.soulfellow.compat.TrimlightCompat.afterHarvest(companion, level, pos, state, blockEntity, toolCopy);
            }
            if (!tool.isEmpty()) {
                tool.getItem().mineBlock(tool, level, state, pos, companion); // mòn công cụ như người chơi
            }
            // Có Swift Vein: quặng thì phá cả mạch như người chơi ngồi xổm đào.
            com.tranquoc.soulfellow.compat.SwiftVeinCompat.afterBreak(companion, level, pos, state);
            // Có Swift Timber: khúc gỗ của cây tự nhiên thì cả cây đổ, lá rụng luôn.
            com.tranquoc.soulfellow.compat.SwiftTimberCompat.afterBreak(companion, level, pos, state);
            if (com.tranquoc.soulfellow.talk.CompanionTalk.isDiamond(state)) {
                companion.getTalk().event(companion, com.tranquoc.soulfellow.talk.Topic.DIAMOND);
            }
        }
    }

    // Tầm với như người chơi; trang trí giáp Thợ nặn (Trimlight) với xa thêm.
    private static boolean withinReach(SoulfellowEntity companion, BlockPos pos) {
        double distance = companion.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos));
        if (distance <= REACH * REACH) {
            return true;
        }
        double reach = REACH + com.tranquoc.soulfellow.compat.TrimlightCompat.extraReach(companion);
        return distance <= reach * reach;
    }

    // Với tới được và nhìn thấy (không đập xuyên tường).
    public static boolean canHit(SoulfellowEntity companion, Level level, BlockPos pos) {
        if (companion == null || level == null || pos == null) {
            return false;
        }
        Vec3 eye = companion.getEyePosition();
        if (!withinReach(companion, pos)) {
            return false;
        }
        return visible(companion, level, eye, pos);
    }

    // Nhìn thấy khối như người chơi: thấy được một phần mặt nào là thấy. Thử tia tới tâm khối, rồi tới tâm từng mặt
    // lộ ra (khối bên cạnh không chắn), vì tia tới tâm hay bị góc khối bên cạnh che dù mặt khối vẫn lộ.
    public static boolean visible(SoulfellowEntity companion, Level level, Vec3 eye, BlockPos pos) {
        if (companion == null || level == null || eye == null || pos == null) {
            return false;
        }
        Vec3 center = Vec3.atCenterOf(pos);
        if (rayReaches(companion, level, eye, center, pos)) {
            return true;
        }
        for (Direction dir : Direction.values()) {
            BlockPos n = pos.relative(dir);
            if (!level.getBlockState(n).getCollisionShape(level, n).isEmpty()) {
                continue; // mặt này bị khối bên cạnh che kín
            }
            Vec3 face = center.add(dir.getStepX() * 0.49, dir.getStepY() * 0.49, dir.getStepZ() * 0.49);
            if (rayReaches(companion, level, eye, face, pos)) {
                return true;
            }
        }
        return false;
    }

    private static boolean rayReaches(SoulfellowEntity companion, Level level, Vec3 eye, Vec3 to, BlockPos pos) {
        BlockHitResult hit = level.clip(new ClipContext(eye, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, companion));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }

    // Với tới để đặt khối ở pos (chỉ tính khoảng cách, như người chơi đặt vào mặt khối bên cạnh).
    public static boolean canReachToPlace(SoulfellowEntity companion, BlockPos pos) {
        return withinReach(companion, pos);
    }

    // ---------- Cầm đồ ----------

    // Cầm công cụ đập nhanh nhất mà vẫn rơi đồ; không có công cụ hợp thì cất vũ khí, dùng tay không.
    // Cầm đúng công cụ như người chơi: món đào khối này nhanh nhất (Rìu cho gỗ, Cuốc chim cho đá / quặng, Xẻng cho đất,
    // Kéo / Cuốc đất cho lá...). Không có món nào nhanh hơn tay thì dùng tay, không phí độ bền công cụ khác.
    // Kiếm chỉ dùng cho Mạng nhện (khi không có Kéo). Khối vỡ ngay (cỏ, hoa, cây trồng) thì không cần đổi.
    public static void equipFor(SoulfellowEntity companion, BlockState state) {
        if (state.getBlock().defaultDestroyTime() <= 0.0F) {
            return;
        }
        SimpleContainer bag = companion.getBag();
        ItemStack held = companion.getMainHandItem();
        float bestSpeed = usableSpeed(held, state);
        // Beta 2: dùng đồ cũ cho tới khi vỡ: trong các món đào được khối này, chọn món yếu nhất mà không phải đồ gỗ
        // (đồ gỗ thừa để đốt); chỉ có đồ gỗ thì dùng đồ gỗ.
        boolean anyNonWood = false;
        for (int i = -1; i < bag.getContainerSize(); i++) {
            ItemStack s = i < 0 ? held : bag.getItem(i);
            if (usableSpeed(s, state) > 0.0F && !s.isEmpty() && !CompanionProgression.WOOD_TOOL.test(s)) {
                anyNonWood = true;
                break;
            }
        }
        float heldRank = toolRank(held, state, anyNonWood);
        float bestRank = heldRank;
        int bestSlot = -1;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            float rank = toolRank(bag.getItem(i), state, anyNonWood);
            if (rank > bestRank) {
                bestRank = rank;
                bestSlot = i;
            }
        }
        if (bestSlot >= 0) {
            swap(companion, bestSlot);
            return;
        }
        // Món đang cầm không hợp (vd. Kiếm khi chặt lá) mà có thể mòn: cất vào túi, đào bằng tay.
        if (bestSpeed < 1.0F && !held.isEmpty() && held.isDamageableItem()) {
            for (int i = 0; i < bag.getContainerSize(); i++) {
                if (bag.getItem(i).isEmpty()) {
                    swap(companion, i);
                    return;
                }
            }
        }
    }

    // Farmer's Delight: phát cỏ / gặt Lúa mì, Lúa bằng Dao như người chơi để có Rơm. Không có Dao thì đào như thường.
    private static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> STRAW_HARVESTERS = itemTag("farmersdelight", "straw_harvesters");
    private static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> KNIVES = itemTag("farmersdelight", "tools/knives");
    private static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> C_KNIFE = itemTag("c", "tools/knife");
    private static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> C_KNIVES = itemTag("c", "tools/knives");
    private static final net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> MINEABLE_KNIFE = net.minecraft.tags.TagKey.create(
            net.minecraft.core.registries.Registries.BLOCK, net.minecraft.resources.Identifier.fromNamespaceAndPath("farmersdelight", "mineable/knife"));
    private static final java.util.Set<String> STRAW_PLANTS = java.util.Set.of(
            "minecraft:short_grass", "minecraft:tall_grass", "minecraft:fern", "minecraft:large_fern", "minecraft:bush",
            "minecraft:sandy_shrub", "minecraft:wheat", "farmersdelight:rice_panicles");

    private static net.minecraft.tags.TagKey<net.minecraft.world.item.Item> itemTag(String namespace, String path) {
        return net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,
                net.minecraft.resources.Identifier.fromNamespaceAndPath(namespace, path));
    }

    public static boolean isKnife(ItemStack stack) {
        return !stack.isEmpty() && (stack.is(STRAW_HARVESTERS) || stack.is(KNIVES) || stack.is(C_KNIFE) || stack.is(C_KNIVES));
    }

    // Cỏ, dương xỉ, cây bụi, Lúa mì, bông Lúa, và khối FD đào bằng Dao (kiện Rơm...).
    public static boolean isKnifeBlock(BlockState state) {
        return state.is(MINEABLE_KNIFE)
                || STRAW_PLANTS.contains(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
    }

    private static void equipKnifeFor(SoulfellowEntity companion, BlockState state) {
        if (!isKnifeBlock(state) || isKnife(companion.getMainHandItem())) {
            return;
        }
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (isKnife(bag.getItem(i))) {
                swap(companion, i);
                return;
            }
        }
    }

    // Điểm chọn công cụ (cao hơn là chọn): không đào được 0, tay không 1; đồ gỗ khi đã có đồ tốt hơn 1,5;
    // còn lại món càng chậm (càng yếu) điểm càng cao, để dùng hết đồ đá, đồ đồng trước rồi mới tới đồ tốt.
    private static float toolRank(ItemStack stack, BlockState state, boolean anyNonWood) {
        float speed = usableSpeed(stack, state);
        if (stack.isEmpty()) {
            return 1.0F;
        }
        if (speed <= 0.0F) {
            return 0.0F;
        }
        if (anyNonWood && CompanionProgression.WOOD_TOOL.test(stack)) {
            return 1.5F;
        }
        return 2.0F + 100.0F / speed;
    }

    private static float usableSpeed(ItemStack stack, BlockState state) {
        if (stack.isEmpty()) {
            return 1.0F;
        }
        if (!stack.has(DataComponents.TOOL)) {
            return 0.0F;
        }
        if (stack.is(net.minecraft.tags.ItemTags.SWORDS) && !state.is(net.minecraft.world.level.block.Blocks.COBWEB)) {
            return 0.0F; // không chặt lá, cây cỏ bằng Kiếm (Kiếm mòn gấp đôi khi phá khối)
        }
        if (state.requiresCorrectToolForDrops() && !stack.isCorrectToolForDrops(state)) {
            return 0.0F;
        }
        float speed = stack.getDestroySpeed(state);
        return speed > 1.0F ? speed : 0.0F;
    }

    // Xong việc: cầm lại vũ khí đánh mạnh nhất theo thời gian (kiếm đồng trở lên, không thì Rìu đá).
    public static void equipBestWeapon(SoulfellowEntity companion) {
        SimpleContainer bag = companion.getBag();
        // Beta 2: Pháp sư / Thầy tu cầm lại vũ khí phép (RPG Series).
        if (companion.getCombatClass().caster() && com.tranquoc.soulfellow.compat.SpellCompat.available()) {
            if (com.tranquoc.soulfellow.compat.SpellCompat.isSpellWeapon(companion.getMainHandItem())) {
                return;
            }
            for (int i = 0; i < bag.getContainerSize(); i++) {
                ItemStack s = bag.getItem(i);
                if (com.tranquoc.soulfellow.compat.SpellCompat.hasHarmful(companion, s)
                        || com.tranquoc.soulfellow.compat.SpellCompat.hasHelpful(companion, s)) {
                    swap(companion, i);
                    return;
                }
            }
        }
        double best = WeaponSwitcher.dpsScore(companion.getMainHandItem());
        int bestSlot = -1;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            double score = WeaponSwitcher.dpsScore(bag.getItem(i));
            if (score > best) {
                best = score;
                bestSlot = i;
            }
        }
        if (bestSlot >= 0) {
            swap(companion, bestSlot);
        }
    }

    public static void swap(SoulfellowEntity companion, int slot) {
        SimpleContainer bag = companion.getBag();
        ItemStack fromBag = bag.getItem(slot);
        ItemStack held = companion.getMainHandItem();
        if (companion.isUsingItem() && companion.getUsedItemHand() == InteractionHand.MAIN_HAND) {
            companion.stopUsingItem();
        }
        companion.setItemSlot(EquipmentSlot.MAINHAND, fromBag);
        bag.setItem(slot, held);
        bag.setChanged();
    }
}
