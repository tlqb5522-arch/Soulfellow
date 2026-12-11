package com.tranquoc.soulfellow.registry;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.block.SoulAltarBlock;
import com.tranquoc.soulfellow.block.SoulAltarBlockEntity;
import com.tranquoc.soulfellow.block.SoulPedestalBlock;
import com.tranquoc.soulfellow.block.SoulPedestalBlockEntity;
import com.tranquoc.soulfellow.block.SeasonalAlmanacBlock;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

// A4c1: Bàn tế linh hồn và Bệ hiến tế.
public final class ModBlocks {
    public static final ResourceKey<Block> SOUL_ALTAR_KEY = ResourceKey.create(Registries.BLOCK, Soulfellow.id("soul_altar"));
    public static final ResourceKey<Block> SOUL_PEDESTAL_KEY = ResourceKey.create(Registries.BLOCK, Soulfellow.id("soul_pedestal"));
    public static final ResourceKey<Block> SEASONAL_ALMANAC_KEY = ResourceKey.create(Registries.BLOCK, Soulfellow.id("seasonal_almanac"));

    public static final Block SOUL_ALTAR = new SoulAltarBlock(BlockBehaviour.Properties.of()
            .setId(SOUL_ALTAR_KEY)
            .mapColor(MapColor.COLOR_BLACK)
            .strength(3.0F, 6.0F)
            .requiresCorrectToolForDrops()
            .sound(BlockSoundSets.POLISHED_DEEPSLATE)
            .lightLevel(state -> 10)
            .noOcclusion());

    public static final Block SEASONAL_ALMANAC = new SeasonalAlmanacBlock(BlockBehaviour.Properties.of()
            .setId(SEASONAL_ALMANAC_KEY)
            .mapColor(MapColor.WOOD)
            .strength(1.0F)
            .noOcclusion()
            .sound(BlockSoundSets.WOOD));

    public static final Block SOUL_PEDESTAL = new SoulPedestalBlock(BlockBehaviour.Properties.of()
            .setId(SOUL_PEDESTAL_KEY)
            .mapColor(MapColor.COLOR_BLACK)
            .strength(2.0F, 6.0F)
            .requiresCorrectToolForDrops()
            .sound(BlockSoundSets.POLISHED_DEEPSLATE)
            .lightLevel(state -> state.getValue(SoulPedestalBlock.LIT) ? 12 : 6)
            .noOcclusion());

    public static final BlockEntityType<SoulAltarBlockEntity> SOUL_ALTAR_ENTITY =
            FabricBlockEntityTypeBuilder.create(SoulAltarBlockEntity::new, SOUL_ALTAR).build();
    public static final BlockEntityType<SoulPedestalBlockEntity> SOUL_PEDESTAL_ENTITY =
            FabricBlockEntityTypeBuilder.create(SoulPedestalBlockEntity::new, SOUL_PEDESTAL).build();

    private ModBlocks() {
    }

    public static void init() {
        register(SOUL_ALTAR_KEY, SOUL_ALTAR);
        register(SOUL_PEDESTAL_KEY, SOUL_PEDESTAL);
        register(SEASONAL_ALMANAC_KEY, SEASONAL_ALMANAC);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, SOUL_ALTAR_KEY.identifier(), SOUL_ALTAR_ENTITY);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, SOUL_PEDESTAL_KEY.identifier(), SOUL_PEDESTAL_ENTITY);
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
            output.accept(SOUL_ALTAR);
            output.accept(SOUL_PEDESTAL);
            output.accept(SEASONAL_ALMANAC);
        });
    }

    private static void register(ResourceKey<Block> key, Block block) {
        Registry.register(BuiltInRegistries.BLOCK, key, block);
        ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, key.identifier());
        Registry.register(BuiltInRegistries.ITEM, itemKey,
                new BlockItem(block, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
    }
}
