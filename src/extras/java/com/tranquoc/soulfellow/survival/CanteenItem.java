package com.tranquoc.soulfellow.survival;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.registry.ModSounds;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Bi đông: đựng 8 ngụm nước trong một ô túi (thay cho cả chồng chai). Nâng cấp ({@link CanteenUpgrade}) thì mỗi bậc thêm 8 ngụm:
 * đồng 8, sắt, vàng, thạch anh tím, ngọc lục bảo, đá lưu ly, đá đỏ, kim cương, netherite 72.
 * - Múc ở sông hồ: đầy Nước bẩn (dễ Buồn nôn như Chai nước bẩn).
 * - Còn nước sạch thì bấm vào nước bẩn vẫn là uống; muốn đổ đi múc lại thì ngồi xổm mà bấm.
 * - Múc ở Vạc nước đang đun (lửa / bếp bên dưới): đầy Nước sạch, vạc mất một nấc.
 * - Đun Bi đông nước bẩn ở Lò nung, Lửa trại, Bếp: thành nước sạch, giữ số ngụm ({@link CanteenBoiling}).
 * - Mỗi ngụm +3 nước. Thanh độ bền là lượng nước còn lại (xanh: sạch, nâu: bẩn).
 * - Khiên ở tay phụ: đang khát thì uống, đủ nước hoặc cạn thì giơ khiên. Khiên ở tay chính: ngồi xổm mà bấm để uống.
 * Số ngụm còn lại lưu bằng độ hỏng (DAMAGE), nước bẩn đánh dấu trong CUSTOM_DATA; bi đông không bao giờ vỡ.
 */
public class CanteenItem extends Item {
    public static final int SIPS = 8; // Bi đông bậc đầu (đồng)
    public static final int SIP_WATER = 3;
    private static final TagKey<net.minecraft.world.level.block.Block> FD_HEAT =
            TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("farmersdelight", "heat_sources"));

    public CanteenItem(Properties properties, int capacity) {
        // Độ bền tối đa = sức chứa + 1: Bi đông cạn có độ hỏng bằng sức chứa, phải thấp hơn mức tối đa
        // (26.4 không cho đọc vật phẩm có độ hỏng bằng mức tối đa: công thức, lưu thế giới).
        super(properties.durability(capacity + 1));
    }

    // Bi đông này đựng được bao nhiêu ngụm.
    public static int capacity(ItemStack stack) {
        return stack.getMaxDamage() - 1;
    }

    public static int sips(ItemStack stack) {
        return capacity(stack) - stack.getDamageValue();
    }

    public static void setSips(ItemStack stack, int sips) {
        stack.setDamageValue(capacity(stack) - sips);
    }

    public static boolean dirty(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.copyTag().getBooleanOr("dirty", false);
    }

    public static void fill(ItemStack stack, boolean dirty) {
        stack.setDamageValue(0);
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("dirty", dirty);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    // Còn nước sạch thì không để nước bẩn đổ đè lên (uống dở mà lỡ bấm vào sông hồ là mất cả bi đông nước sạch).
    public static boolean keepsClean(ItemStack stack) {
        return Thirst.dirtyWaterEnabled() && sips(stack) > 0 && !dirty(stack);
    }

    private static boolean heated(Level level, BlockPos pos) {
        BlockState below = level.getBlockState(pos.below());
        return below.is(FD_HEAT) || below.is(BlockTags.CAMPFIRES) || below.is(BlockTags.FIRE)
                || below.is(Blocks.MAGMA_BLOCK) || below.is(Blocks.LAVA);
    }

    // Múc ở Vạc nước: có lửa bên dưới là nước đun sôi (sạch).
    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        BlockState state = level.getBlockState(pos);
        ItemStack stack = context.getItemInHand();
        if (!state.is(Blocks.WATER_CAULDRON) || sips(stack) >= capacity(stack) && !dirty(stack)) {
            return InteractionResult.PASS;
        }
        if (!heated(level, pos) && keepsClean(stack) && (context.getPlayer() == null || !context.getPlayer().isSecondaryUseActive())) {
            return InteractionResult.PASS; // vạc nước nguội là nước bẩn: để use() lo, tức là uống
        }
        if (!level.isClientSide()) {
            boolean clean = heated(level, pos) || !Thirst.dirtyWaterEnabled();
            fill(stack, !clean);
            LayeredCauldronBlock.lowerFillLevel(state, level, pos);
            level.playSound(null, pos, ModSounds.CANTEEN_FILL, SoundSource.PLAYERS, 1.0F, 1.0F);
            if (context.getPlayer() != null) {
                context.getPlayer().sendOverlayMessage(Component.translatable(clean ? "soulfellow.canteen.filled_clean" : "soulfellow.canteen.filled_dirty"));
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        // Nhìn vào mặt nước sông hồ: múc đầy (nước bẩn).
        BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
        boolean atWater = hit.getType() == HitResult.Type.BLOCK && level.getFluidState(hit.getBlockPos()).is(FluidTags.WATER);
        boolean keep = keepsClean(stack) && !player.isSecondaryUseActive();
        if (atWater && !keep && (sips(stack) < capacity(stack) || dirty(stack) && !Thirst.dirtyWaterEnabled())) {
            if (!level.isClientSide()) {
                fill(stack, Thirst.dirtyWaterEnabled());
                level.playSound(null, player.getX(), player.getY(), player.getZ(), ModSounds.CANTEEN_FILL, SoundSource.PLAYERS, 1.0F, 1.0F);
                player.sendOverlayMessage(Component.translatable(Thirst.dirtyWaterEnabled()
                        ? "soulfellow.canteen.filled_dirty" : "soulfellow.canteen.filled_clean"));
            }
            return InteractionResult.SUCCESS;
        }
        if (sips(stack) <= 0 || Thirst.applies(player) && Thirst.of(player).level() >= ThirstData.MAX) {
            if (atWater && keep && sips(stack) < capacity(stack) && !level.isClientSide()) {
                player.sendOverlayMessage(Component.translatable("soulfellow.canteen.keeps_clean"));
            } else if (sips(stack) <= 0 && hand == InteractionHand.MAIN_HAND && !level.isClientSide()) {
                player.sendOverlayMessage(Component.translatable("soulfellow.canteen.is_empty"));
            }
            return InteractionResult.FAIL;
        }
        player.startUsingItem(hand);
        return InteractionResult.CONSUME;
    }

    // Khiên ở tay chính thì luôn giành cú bấm, Bi đông ở tay phụ không bao giờ tới lượt: ngồi xổm mà bấm thì nhường cho Bi đông
    // (chỉ khi đang khát và còn nước; không thì vẫn giơ khiên).
    public static InteractionResult shieldYields(Player player, Level level, InteractionHand hand) {
        ItemStack canteen = player.getOffhandItem();
        return hand == InteractionHand.MAIN_HAND && player.isSecondaryUseActive()
                && player.getMainHandItem().has(DataComponents.BLOCKS_ATTACKS)
                && canteen.getItem() instanceof CanteenItem && sips(canteen) > 0
                && Thirst.applies(player) && Thirst.of(player).level() < ThirstData.MAX
                ? InteractionResult.FAIL : InteractionResult.PASS;
    }

    @Override
    public ItemUseAnimation getUseAnimation(ItemStack stack) {
        return ItemUseAnimation.DRINK;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return 24;
    }

    // Tiếng uống bằng bình kim loại: mở nắp, nước óc ách trong bình, rồi từng hớp trầm và rỗng hơn uống chai. Nhịp hớp như uống
    // thuốc hay sữa của game. Chạy ở cả hai phía: người uống nghe từ máy mình, người đứng gần nghe từ máy chủ.
    @Override
    public void onUseTick(Level level, LivingEntity entity, ItemStack stack, int ticksRemaining) {
        int used = getUseDuration(stack, entity) - ticksRemaining;
        float pitch = 0.95F + entity.getRandom().nextFloat() * 0.1F;
        if (used == 0) {
            entity.playSound(ModSounds.CANTEEN_OPEN, 0.5F, pitch);
        } else if (used == 4) {
            entity.playSound(ModSounds.CANTEEN_SLOSH, 0.5F, pitch);
        } else if (used > 5 && ticksRemaining > 0 && ticksRemaining % 4 == 0) {
            entity.playSound(ModSounds.CANTEEN_DRINK, 0.5F, pitch);
        }
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (sips(stack) <= 0) {
            return stack;
        }
        if (level.isClientSide()) {
            // Tính trước ở máy chơi, như ăn uống của game: đợi máy chủ báo thì đang giữ chuột, máy chơi kịp bắt đầu một ngụm nữa
            // mà máy chủ không nhận, kẹt ở động tác uống tới lúc thả chuột.
            if (entity instanceof Player player) {
                if (Thirst.applies(player)) {
                    Thirst.of(player).drink(SIP_WATER);
                }
                stack.setDamageValue(stack.getDamageValue() + 1);
            }
            return stack;
        }
        boolean dirty = dirty(stack);
        if (entity instanceof ServerPlayer player) {
            if (Thirst.applies(player)) {
                Thirst.of(player).drink(SIP_WATER);
            }
            if (!dirty) {
                Temperature.onSip(Temperature.of(player));
            }
        } else if (entity instanceof SoulfellowEntity companion) {
            if (Thirst.enabled()) {
                CompanionSurvival.thirst(companion).drink(SIP_WATER);
            }
            if (!dirty) {
                Temperature.onSip(CompanionSurvival.temperature(companion));
            }
        }
        if (dirty && entity.getRandom().nextFloat() < com.tranquoc.soulfellow.extras.ExtrasConfig.get().survival.dirtyBottleNauseaChance) {
            entity.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 300));
        }
        stack.setDamageValue(stack.getDamageValue() + 1);
        level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), ModSounds.CANTEEN_DRINK, entity.getSoundSource(), 0.6F, 1.0F);
        return stack;
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return true;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.round(13.0F * sips(stack) / capacity(stack));
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return dirty(stack) ? 0x8A6A3A : 0x3F9BE4;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> lines, TooltipFlag flag) {
        int sips = sips(stack);
        if (sips <= 0) {
            lines.accept(Component.translatable("soulfellow.canteen.empty").withStyle(ChatFormatting.GRAY));
        } else {
            lines.accept(Component.translatable(dirty(stack) ? "soulfellow.canteen.dirty" : "soulfellow.canteen.clean", sips, capacity(stack))
                    .withStyle(dirty(stack) ? ChatFormatting.GOLD : ChatFormatting.AQUA));
        }
        if (sips > 0 && dirty(stack)) {
            lines.accept(Component.translatable("soulfellow.canteen.boil_hint").withStyle(ChatFormatting.DARK_GRAY));
        }
        if (keepsClean(stack)) {
            lines.accept(Component.translatable("soulfellow.canteen.keeps_clean").withStyle(ChatFormatting.DARK_GRAY));
        }
        lines.accept(Component.translatable("soulfellow.canteen.hint").withStyle(ChatFormatting.DARK_GRAY));
    }
}
