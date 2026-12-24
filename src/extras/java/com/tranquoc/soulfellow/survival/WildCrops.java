package com.tranquoc.soulfellow.survival;

import com.tranquoc.soulfellow.extras.ExtrasConfig;
import com.tranquoc.soulfellow.item.CropAlmanac;
import java.util.List;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

// Cây dại (khối có "wild" trong tên: Bắp cải dại, Cà chua dại của Farmer's Delight, cây dại của Cultural, Garden...) chỉ rơi
// thứ để đem trồng: hạt giống giữ nguyên, củ / hạt ăn được (Khoai tây, Cà rốt, Hành...) chỉ còn 1, còn rau quả, rơm... thì bỏ.
// Đầu game muốn có rau quả thì phải trồng. Không có gì trồng được trong đồ rơi thì để nguyên (không làm mất cây).
// Cắt bằng Kéo lấy nguyên khối cây dại vẫn được. Tắt: survival.wildCropsSeedOnly trong config/soulfellow-extras.json.
public final class WildCrops {
	private static final TagKey<Item> C_SEEDS = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "seeds"));

	private WildCrops() {}

	public static void register() {
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			if (!ExtrasConfig.get().survival.wildCropsSeedOnly || drops.isEmpty()) {
				return;
			}
			BlockState state = context.getOptional(LootContextParams.BLOCK_STATE);
			if (state == null || !isWild(state.getBlock())) {
				return;
			}
			apply(state.getBlock(), drops);
		});
	}

	public static boolean isWild(Block block) {
		String path = BuiltInRegistries.BLOCK.getKey(block).getPath();
		return path.contains("wild") && !(block instanceof SaplingBlock) && !block.defaultBlockState().is(BlockTags.LEAVES)
				&& !block.defaultBlockState().is(BlockTags.LOGS);
	}

	static void apply(Block wild, List<ItemStack> drops) {
		if (drops.stream().noneMatch(stack -> plantable(stack) || stack.is(wild.asItem()))) {
			return;
		}
		drops.removeIf(stack -> !plantable(stack) && !stack.is(wild.asItem()));
		for (ItemStack stack : drops) {
			if (stack.has(DataComponents.FOOD) && stack.getCount() > 1) {
				stack.setCount(1);
			}
		}
	}

	static boolean plantable(ItemStack stack) {
		if (stack.is(C_SEEDS)) {
			return true;
		}
		return stack.getItem() instanceof BlockItem blockItem && !isWild(blockItem.getBlock())
				&& (CropAlmanac.isCrop(blockItem.getBlock()) || CropAlmanac.NOTED.contains(BuiltInRegistries.BLOCK.getKey(blockItem.getBlock()).toString()));
	}
}
