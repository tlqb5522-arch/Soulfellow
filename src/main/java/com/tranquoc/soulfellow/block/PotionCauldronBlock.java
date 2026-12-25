package com.tranquoc.soulfellow.block;

import com.tranquoc.soulfellow.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.cauldron.CauldronInteractions;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

// Vạc thuốc (cơ chế Bedrock, làm cho Java): đổ Thuốc vào Vạc rỗng, mỗi chai một nấc, tối đa 3 nấc cùng loại.
//   - Cầm Mũi tên nhấn vào: 1 nấc tẩm được 16, 2 nấc 32, 3 nấc 64 Mũi tên (một lần nhúng, tốn vừa đủ số nấc).
//   - Cầm Chai thủy tinh nhấn vào: múc lại một chai Thuốc.
//   - Thuốc khác loại thì không trộn (Bedrock làm mất cả vạc; ở đây chỉ báo, không mất gì).
// Loại thuốc nằm trong PotionCauldronBlockEntity. Hết thuốc thì về Vạc rỗng của game.
public class PotionCauldronBlock extends LayeredCauldronBlock implements EntityBlock {
    public PotionCauldronBlock(BlockBehaviour.Properties properties) {
        super(Biome.Precipitation.NONE, CauldronInteractions.EMPTY, properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PotionCauldronBlockEntity(pos, state);
    }

    // ---------- Luật dùng chung (người chơi và Thợ thuộc da) ----------

    public static int arrowsFor(int levels) {
        return levels <= 0 ? 0 : levels == 1 ? 16 : levels == 2 ? 32 : 64;
    }

    public static int levelsFor(int arrows) {
        return arrows <= 16 ? 1 : arrows <= 32 ? 2 : 3;
    }

    // Thuốc đổ vào vạc được: chai Thuốc thường có hiệu ứng (không phải nước, thuốc nền, thuốc ném / lưu lại).
    public static boolean canPour(ItemStack stack) {
        PotionContents contents = stack.is(Items.POTION) ? stack.get(DataComponents.POTION_CONTENTS) : null;
        return contents != null && contents.hasEffects();
    }

    public static PotionContents contents(LevelReader level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof PotionCauldronBlockEntity cauldron ? cauldron.getContents() : PotionContents.EMPTY;
    }

    public static int levelOf(BlockState state) {
        return state.is(ModBlocks.POTION_CAULDRON) ? state.getValue(LEVEL) : 0;
    }

    // Đổ một chai vào Vạc rỗng hoặc Vạc thuốc cùng loại. Không đổ được thì false.
    public static boolean pour(Level level, BlockPos pos, PotionContents potion) {
        BlockState state = level.getBlockState(pos);
        if (state.is(Blocks.CAULDRON)) {
            level.setBlockAndUpdate(pos, ModBlocks.POTION_CAULDRON.defaultBlockState());
            if (level.getBlockEntity(pos) instanceof PotionCauldronBlockEntity cauldron) {
                cauldron.setContents(potion);
            }
        } else if (levelOf(state) > 0 && levelOf(state) < MAX_FILL_LEVEL && contents(level, pos).equals(potion)) {
            level.setBlockAndUpdate(pos, state.setValue(LEVEL, state.getValue(LEVEL) + 1));
        } else {
            return false;
        }
        level.playSound(null, pos, SoundEvents.BOTTLE_EMPTY, SoundSource.BLOCKS, 1.0F, 1.0F);
        return true;
    }

    // Nhúng tối đa `count` Mũi tên; trả về Mũi tên tẩm thuốc (số lượng = số Mũi tên đã dùng), rỗng nếu không nhúng được.
    public static ItemStack dip(Level level, BlockPos pos, int count) {
        BlockState state = level.getBlockState(pos);
        int have = levelOf(state);
        PotionContents potion = contents(level, pos);
        int dipped = Math.min(count, arrowsFor(have));
        if (dipped <= 0 || !potion.hasEffects()) {
            return ItemStack.EMPTY;
        }
        ItemStack result = new ItemStack(Items.TIPPED_ARROW, dipped);
        result.set(DataComponents.POTION_CONTENTS, potion);
        lower(level, pos, state, levelsFor(dipped));
        level.playSound(null, pos, SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS, 0.3F, 1.4F);
        return result;
    }

    private static void lower(Level level, BlockPos pos, BlockState state, int levels) {
        int left = state.getValue(LEVEL) - levels;
        level.setBlockAndUpdate(pos, left <= 0 ? Blocks.CAULDRON.defaultBlockState() : state.setValue(LEVEL, left));
    }

    // ---------- Người chơi ----------

    // Vạc rỗng của game + chai Thuốc có hiệu ứng (UseBlockCallback; game chỉ nhận chai nước).
    public static InteractionResult onUseEmptyCauldron(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
        ItemStack stack = player.getItemInHand(hand);
        BlockPos pos = hit.getBlockPos();
        if (player.isSpectator() || player.isSecondaryUseActive() || !canPour(stack) || !level.getBlockState(pos).is(Blocks.CAULDRON)
                || !level.mayInteract(player, pos) || !player.getAbilities().mayBuild) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            pour(level, pos, stack.get(DataComponents.POTION_CONTENTS));
            player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, new ItemStack(Items.GLASS_BOTTLE)));
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                          InteractionHand hand, BlockHitResult hit) {
        if (canPour(stack)) {
            if (level.isClientSide()) {
                return InteractionResult.SUCCESS;
            }
            if (pour(level, pos, stack.get(DataComponents.POTION_CONTENTS))) {
                player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, new ItemStack(Items.GLASS_BOTTLE)));
            } else {
                player.sendOverlayMessage(Component.translatable(state.getValue(LEVEL) == MAX_FILL_LEVEL
                        ? "soulfellow.potion_cauldron.full" : "soulfellow.potion_cauldron.other"));
            }
            return InteractionResult.SUCCESS;
        }
        if (stack.is(Items.GLASS_BOTTLE)) {
            if (!level.isClientSide()) {
                ItemStack potion = new ItemStack(Items.POTION);
                potion.set(DataComponents.POTION_CONTENTS, contents(level, pos));
                player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, potion));
                lower(level, pos, state, 1);
                level.playSound(null, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1.0F, 1.0F);
            }
            return InteractionResult.SUCCESS;
        }
        if (stack.is(Items.ARROW)) {
            if (!level.isClientSide()) {
                ItemStack tipped = dip(level, pos, stack.getCount());
                if (!tipped.isEmpty()) {
                    stack.consume(tipped.getCount(), player);
                    if (stack.isEmpty()) {
                        player.setItemInHand(hand, tipped);
                    } else if (!player.getInventory().add(tipped)) {
                        popResource(level, pos.above(), tipped);
                    }
                }
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) {
        return new ItemStack(Items.CAULDRON);
    }

    // Hơi thuốc bốc lên theo màu thuốc.
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(5) == 0) {
            level.addParticle(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, contents(level, pos).getColor()),
                    pos.getX() + 0.25 + random.nextDouble() * 0.5, pos.getY() + getContentHeight(state),
                    pos.getZ() + 0.25 + random.nextDouble() * 0.5, 0.0, 0.0, 0.0);
        }
    }
}
