package com.tranquoc.soulfellow.item;

import com.tranquoc.soulfellow.entity.DefaultSkin;
import com.tranquoc.soulfellow.entity.Gender;
import com.tranquoc.soulfellow.entity.PronounPair;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.network.OpenSummonScreenPayload;
import com.tranquoc.soulfellow.network.SummonRequestPayload;
import com.tranquoc.soulfellow.registry.CompanionRecord;
import com.tranquoc.soulfellow.registry.CompanionRegistry;
import com.tranquoc.soulfellow.registry.ModComponents;
import com.tranquoc.soulfellow.registry.ModEntities;
import com.tranquoc.soulfellow.registry.RecordState;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringUtil;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public class BondBraceletItem extends Item {

    // Prototype: mỗi người chơi 1 Companion. Mở thêm ở bậc Kim cương sẽ làm khi có nâng bậc.
    private static final int MAX_COMPANIONS_BEFORE_DIAMOND = 1;
    public static final int MAX_NAME_LENGTH = 32;
    private static final Component LIMIT_MESSAGE =
            Component.literal("You already have a companion. Another can join once a bond reaches Diamond tier.");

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
            // Kiểm tra giới hạn trước khi mở màn hình, để không bắt người chơi chọn xong mới báo không được.
            if (registry.countActiveCompanions(player.getUUID()) >= MAX_COMPANIONS_BEFORE_DIAMOND) {
                player.sendOverlayMessage(LIMIT_MESSAGE);
            } else if (player instanceof ServerPlayer serverPlayer) {
                ServerPlayNetworking.send(serverPlayer, new OpenSummonScreenPayload(hand == InteractionHand.MAIN_HAND));
            }
            return InteractionResult.SUCCESS;
        }

        CompanionRecord record = registry.getRecord(bound);
        // A4b: linh hồn đang ở trong vòng — nhắc mang tới Bàn tế linh hồn để hồi sinh.
        if (record != null && record.state() == RecordState.SOUL && player.getUUID().equals(record.owner())) {
            String soulName = soulName(record);
            updateSoulAppearance(player, bound, soulName, true);
            BlockPos at = record.lastPos();
            player.sendOverlayMessage(Component.literal("Vòng đang chứa linh hồn của " + soulName
                    + ". Mất ở " + at.getX() + ", " + at.getY() + ", " + at.getZ() + " — hãy hồi sinh ở Bàn tế linh hồn."));
            return InteractionResult.SUCCESS;
        }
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

    // ---------- A4b: vòng chứa linh hồn ----------

    // Tên Companion lưu trong linh hồn (tên đặt riêng); không có thì gọi chung.
    private static String soulName(CompanionRecord record) {
        CompoundTag soul = record.soul();
        if (soul != null) {
            String raw = soul.getStringOr("CustomName", "");
            if (!raw.isEmpty()) {
                return raw.replaceAll("^\"|\"$", "");
            }
        }
        return "Soulfellow";
    }

    // Đổi vẻ ngoài mọi vòng tay gắn với Companion này trong túi người chơi:
    // chứa linh hồn thì phát sáng (ánh phù phép) và đổi tên; hồi sinh xong thì trả lại như cũ.
    public static void updateSoulAppearance(Player player, UUID companionId, String name, boolean holdingSoul) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!(stack.getItem() instanceof BondBraceletItem) || !companionId.equals(getBoundCompanion(stack))) {
                continue;
            }
            if (holdingSoul) {
                stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
                stack.set(DataComponents.ITEM_NAME, Component.literal("Vòng liên kết (chứa linh hồn của " + name + ")"));
            } else {
                stack.remove(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
                stack.remove(DataComponents.ITEM_NAME);
            }
        }
    }

    // ---------- Nhận lựa chọn từ màn hình Gọi Companion ----------

    // Chạy trên luồng server. Không tin dữ liệu client gửi: kiểm tra lại mọi thứ.
    public static void handleSummonRequest(final ServerPlayer player, final SummonRequestPayload payload) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        InteractionHand hand = payload.mainHand() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        ItemStack stack = player.getItemInHand(hand);
        if (!(stack.getItem() instanceof BondBraceletItem) || getBoundCompanion(stack) != null) {
            return; // vòng tay đã bị cất đi hoặc đã gắn trong lúc mở màn hình
        }

        Gender gender;
        if ("MALE".equals(payload.gender())) {
            gender = Gender.MALE;
        } else if ("FEMALE".equals(payload.gender())) {
            gender = Gender.FEMALE;
        } else {
            return; // giới tính là bắt buộc
        }

        String name = StringUtil.filterText(payload.name()).strip();
        if (name.length() > MAX_NAME_LENGTH) {
            name = name.substring(0, MAX_NAME_LENGTH);
        }

        CompanionRegistry registry = CompanionRegistry.get(level.getServer());
        summon(level, player, stack, registry, gender,
                PronounPair.fromName(payload.pronouns()), name, DefaultSkin.fromName(payload.skin()));
    }

    private static void summon(final ServerLevel level, final Player player, final ItemStack stack,
                               final CompanionRegistry registry, final Gender gender,
                               final PronounPair pronouns, final String name, final DefaultSkin skin) {
        if (registry.countActiveCompanions(player.getUUID()) >= MAX_COMPANIONS_BEFORE_DIAMOND) {
            player.sendOverlayMessage(LIMIT_MESSAGE);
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

        companion.setupIdentity(gender, pronouns, name, skin);
        companion.bindTo(player);
        companion.setBondTier(getTier(stack));
        level.addFreshEntity(companion);
        registry.onEntityLoaded(companion); // ghi sổ ngay để luật giới hạn tính đúng
        stack.set(ModComponents.BOND_COMPANION, companion.getCompanionId());
        player.sendOverlayMessage(Component.literal(companion.getDisplayName().getString() + " has arrived."));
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
                player.sendOverlayMessage(LIMIT_MESSAGE);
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
            if (player.isShiftKeyDown()) {
                // Tạm thời: tab Ngoại hình sẽ thay cho thao tác này.
                companion.setShowBracelet(!companion.isShowBracelet());
                player.sendOverlayMessage(Component.literal(companion.isShowBracelet() ? "Bracelet shown." : "Bracelet hidden."));
            } else {
                player.sendSystemMessage(Component.literal("Bond tier " + companion.getBondTier() + " | " + companion.describeIdentity()));
            }
        } else if (bound == null) {
            // Vòng tay chưa gắn (mất vòng cũ hoặc vừa được chuyển chủ): gắn với Companion của mình.
            stack.set(ModComponents.BOND_COMPANION, companion.getCompanionId());
            stack.set(ModComponents.BOND_TIER, Math.max(1, companion.getBondTier()));
            player.sendOverlayMessage(Component.literal("Bracelet linked to " + companion.getDisplayName().getString() + "."));
        } else {
            player.sendOverlayMessage(Component.literal("This bracelet is not bound to this companion."));
        }
        return InteractionResult.SUCCESS;
    }
}