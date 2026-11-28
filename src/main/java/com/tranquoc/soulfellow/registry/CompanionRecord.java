package com.tranquoc.soulfellow.registry;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

// Một dòng trong sổ đăng ký.
public class CompanionRecord {

    public static final Codec<CompanionRecord> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(r -> r.companionId),
            UUIDUtil.CODEC.optionalFieldOf("owner").forGetter(r -> Optional.ofNullable(r.owner)),
            Codec.INT.fieldOf("generation").forGetter(r -> r.generation),
            Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(r -> r.dimension),
            BlockPos.CODEC.fieldOf("pos").forGetter(r -> r.lastPos),
            Codec.STRING.fieldOf("state").forGetter(r -> r.state.name()),
            Codec.INT.optionalFieldOf("data_version", 1).forGetter(r -> r.dataVersion),
            Codec.INT.optionalFieldOf("bond_tier", 0).forGetter(r -> r.bondTier)
    ).apply(instance, CompanionRecord::new));

    private final UUID companionId;
    private UUID owner;
    private int generation;
    private ResourceKey<Level> dimension;
    private BlockPos lastPos;
    private RecordState state;
    private int dataVersion;
    private int bondTier;

    private CompanionRecord(UUID companionId, Optional<UUID> owner, int generation,
                            ResourceKey<Level> dimension, BlockPos lastPos, String state, int dataVersion, int bondTier) {
        this.companionId = companionId;
        this.owner = owner.orElse(null);
        this.generation = generation;
        this.dimension = dimension;
        this.lastPos = lastPos;
        this.state = RecordState.fromName(state);
        this.dataVersion = dataVersion;
        this.bondTier = bondTier;
    }

    public static CompanionRecord createFrom(SoulfellowEntity entity, RecordState state) {
        return new CompanionRecord(entity.getCompanionId(), Optional.ofNullable(entity.getOwnerUuid()),
                entity.getGeneration(), entity.level().dimension(), entity.blockPosition(),
                state.name(), entity.getLoadedDataVersion(), entity.getBondTier());
    }

    public void updateFrom(SoulfellowEntity entity, RecordState newState) {
        this.owner = entity.getOwnerUuid();
        this.generation = Math.max(this.generation, entity.getGeneration());
        this.dimension = entity.level().dimension();
        this.lastPos = entity.blockPosition();
        this.state = newState;
        this.dataVersion = entity.getLoadedDataVersion();
        this.bondTier = entity.getBondTier();
    }

    public UUID companionId() { return companionId; }
    public UUID owner() { return owner; }
    public int generation() { return generation; }
    public ResourceKey<Level> dimension() { return dimension; }
    public BlockPos lastPos() { return lastPos; }
    public RecordState state() { return state; }
    public int bondTier() { return bondTier; }

    public void setState(RecordState state) { this.state = state; }
}