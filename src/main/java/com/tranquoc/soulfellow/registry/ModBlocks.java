package com.tranquoc.soulfellow.registry;

import com.tranquoc.soulfellow.mc.McSounds;
import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.block.SoulAltarBlock;
import com.tranquoc.soulfellow.block.SoulAltarBlockEntity;
import com.tranquoc.soulfellow.block.SoulPedestalBlock;
import com.tranquoc.soulfellow.block.SoulPedestalBlockEntity;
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
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

// A4c1: Bàn tế linh hồn và Bệ hiến tế.
public final class ModBlocks {
    public static final ResourceKey<Block> SOUL_ALTAR_KEY = ResourceKey.create(Registries.BLOCK, Soulfellow.id("soul_altar"));
    public static final ResourceKey<Block> SOUL_PEDESTAL_KEY = ResourceKey.create(Registries.BLOCK, Soulfellow.id("soul_pedestal"));

    public static final Block SOUL_ALTAR = new SoulAltarBlock(McSounds.sound(BlockBehaviour.Properties.of()
            .setId(SOUL_ALTAR_KEY)
            .mapColor(MapColor.COLOR_BLACK)
            .strength(3.0F, 6.0F)
            .requiresCorrectToolForDrops(), McSounds.SetName.POLISHED_DEEPSLATE)
            .lightLevel(state -> 10)
            .noOcclusion());

    public static final Block SOUL_PEDESTAL = new SoulPedestalBlock(McSounds.sound(BlockBehaviour.Properties.of()
            .setId(SOUL_PEDESTAL_KEY)
            .mapColor(MapColor.COLOR_BLACK)
            .strength(2.0F, 6.0F)
            .requiresCorrectToolForDrops(), McSounds.SetName.POLISHED_DEEPSLATE)
            .lightLevel(state -> state.getValue(SoulPedestalBlock.LIT) ? 12 : 6)
            .noOcclusion());

    public static final BlockEntityType<SoulAltarBlockEntity> SOUL_ALTAR_ENTITY =
            FabricBlockEntityTypeBuilder.create(SoulAltarBlockEntity::new, SOUL_ALTAR).build();
    public static final BlockEntityType<SoulPedestalBlockEntity> SOUL_PEDESTAL_ENTITY =
            FabricBlockEntityTypeBuilder.create(SoulPedestalBlockEntity::new, SOUL_PEDESTAL).build();

    // Vạc thuốc: Vạc của game sau khi đổ Thuốc (không có vật phẩm riêng, phá ra Vạc).
    public static final ResourceKey<Block> POTION_CAULDRON_KEY = ResourceKey.create(Registries.BLOCK, Soulfellow.id("potion_cauldron"));
    public static final Block POTION_CAULDRON = new com.tranquoc.soulfellow.block.PotionCauldronBlock(
            BlockBehaviour.Properties.ofFullCopy(net.minecraft.world.level.block.Blocks.CAULDRON).setId(POTION_CAULDRON_KEY));
    public static final BlockEntityType<com.tranquoc.soulfellow.block.PotionCauldronBlockEntity> POTION_CAULDRON_ENTITY =
            FabricBlockEntityTypeBuilder.create(com.tranquoc.soulfellow.block.PotionCauldronBlockEntity::new, POTION_CAULDRON).build();

    private ModBlocks() {
    }

    public static void init() {
        register(SOUL_ALTAR_KEY, SOUL_ALTAR);
        register(SOUL_PEDESTAL_KEY, SOUL_PEDESTAL);
        Registry.register(BuiltInRegistries.BLOCK, POTION_CAULDRON_KEY, POTION_CAULDRON);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, POTION_CAULDRON_KEY.identifier(), POTION_CAULDRON_ENTITY);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, SOUL_ALTAR_KEY.identifier(), SOUL_ALTAR_ENTITY);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, SOUL_PEDESTAL_KEY.identifier(), SOUL_PEDESTAL_ENTITY);
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
            output.accept(SOUL_ALTAR);
            output.accept(SOUL_PEDESTAL);
        });
    }

    public static void register(ResourceKey<Block> key, Block block) {
        Registry.register(BuiltInRegistries.BLOCK, key, block);
        ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, key.identifier());
        Registry.register(BuiltInRegistries.ITEM, itemKey,
                new BlockItem(block, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
    }
}
