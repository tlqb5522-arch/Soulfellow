package com.tranquoc.soulfellow.registry;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public final class ModEntities {

    public static final ResourceKey<EntityType<?>> SOULFELLOW_KEY =
            ResourceKey.create(Registries.ENTITY_TYPE, Soulfellow.id("soulfellow"));

    public static final EntityType<SoulfellowEntity> SOULFELLOW = Registry.register(
            BuiltInRegistries.ENTITY_TYPE,
            SOULFELLOW_KEY,
            EntityType.Builder.of(SoulfellowEntity::new, MobCategory.MISC)
                    .sized(0.6F, 1.8F)          // kích thước như người chơi
                    .eyeHeight(1.62F)           // tầm mắt như người chơi
                    .vehicleAttachment(Avatar.DEFAULT_VEHICLE_ATTACHMENT) // ngồi xe / Đệm thấp xuống như người chơi
                    .clientTrackingRange(10)
                    .build(SOULFELLOW_KEY));

    private ModEntities() {}

    // Gọi một lần lúc mod khởi động.
    public static void init() {
        FabricDefaultAttributeRegistry.register(SOULFELLOW, SoulfellowEntity.createAttributes());
        Soulfellow.LOGGER.debug("Registered Soulfellow entity");
    }
}
