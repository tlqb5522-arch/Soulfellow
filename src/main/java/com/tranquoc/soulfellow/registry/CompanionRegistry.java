package com.tranquoc.soulfellow.registry;

import com.mojang.serialization.Codec;
import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.config.SoulfellowConfig;
import com.tranquoc.soulfellow.entity.CompanionBond;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

// Sổ đăng ký mọi Companion trong thế giới. Lưu ở data/soulfellow/companions.dat.
public class CompanionRegistry extends SavedData {


    public static final Codec<CompanionRegistry> CODEC = CompanionRecord.CODEC.listOf()
            .xmap(CompanionRegistry::new, CompanionRegistry::recordList);

    public static final SavedDataType<CompanionRegistry> TYPE = new SavedDataType<>(
            Soulfellow.id("companions"),
            CompanionRegistry::new,
            CODEC,
            DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    private final Map<UUID, CompanionRecord> records = new LinkedHashMap<>();

    // Bản nào của mỗi Companion đang có mặt trong thế giới. KHÔNG lưu xuống file.
    private final Map<UUID, UUID> liveEntities = new HashMap<>();

    public CompanionRegistry() {
    }

    private CompanionRegistry(List<CompanionRecord> list) {
        for (CompanionRecord record : list) {
            records.put(record.companionId(), record);
        }
    }

    private List<CompanionRecord> recordList() {
        return new ArrayList<>(records.values());
    }

    public static CompanionRegistry get(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(TYPE);
    }

    // Gọi ở tick đầu tiên của Companion. Trả về false nếu bản này phải bị xóa.
    public boolean onEntityLoaded(SoulfellowEntity entity) {
        UUID id = entity.getCompanionId();
        RecordState state = entity.isQuarantined() ? RecordState.QUARANTINED : RecordState.LOADED;
        CompanionRecord record = records.get(id);

        if (record == null) {
            records.put(id, CompanionRecord.createFrom(entity, state));
            liveEntities.put(id, entity.getUUID());
            this.setDirty();
            Soulfellow.LOGGER.debug("[Registry] Registered new companion {}", id);
            return true;
        }

        if (entity.getGeneration() < record.generation()) {
            Soulfellow.LOGGER.warn("[Registry] Removed stale copy of {} (generation {} < {})",
                    id, entity.getGeneration(), record.generation());
            return false;
        }

        UUID live = liveEntities.get(id);
        if (live != null && !live.equals(entity.getUUID())) {
            Soulfellow.LOGGER.warn("[Registry] Removed duplicate copy of {}", id);
            return false;
        }

        liveEntities.put(id, entity.getUUID());
        if (record.dimension() != entity.level().dimension()) {
            // Cổng Beta 1: com xuất hiện ở chiều không gian khác với lần cuối sổ ghi nhận.
            Soulfellow.LOGGER.info("[Portal] Companion now in another dimension: companion={}, from={} {}, to={} {}",
                    id, record.dimension().identifier(), record.lastPos().toShortString(),
                    entity.level().dimension().identifier(), entity.blockPosition().toShortString());
        }
        record.updateFrom(entity, state);
        this.setDirty();
        return true;
    }

    // Gọi khi Companion rời khỏi thế giới (unload chunk, chết, bị xóa).
    public void onEntityUnloaded(SoulfellowEntity entity) {
        UUID id = entity.getCompanionId();
        UUID live = liveEntities.get(id);
        if (live == null || !live.equals(entity.getUUID())) {
            return; // bản cũ / bản trùng đã bị xóa, không đụng vào sổ
        }
        liveEntities.remove(id);
        // Chỉ ghi log khi đổi chiều không gian hoặc chết; dỡ chunk, thoát game ghi ở mức debug.
        net.minecraft.world.entity.Entity.RemovalReason reason = entity.getRemovalReason();
        boolean notable = reason == net.minecraft.world.entity.Entity.RemovalReason.CHANGED_DIMENSION
                || reason == net.minecraft.world.entity.Entity.RemovalReason.KILLED;
        if (notable) {
            Soulfellow.LOGGER.info("[Portal] Companion left level: companion={}, level={}, pos={}, reason={}, health={}",
                    id, entity.level().dimension().identifier(), entity.blockPosition().toShortString(),
                    reason, entity.getHealth());
        } else {
            Soulfellow.LOGGER.debug("[Portal] Companion left level: companion={}, reason={}", id, reason);
        }
        CompanionRecord record = records.get(id);
        if (record != null) {
            RecordState state = entity.isAlive() ? RecordState.UNLOADED : RecordState.DEAD;
            if (entity.isQuarantined()) {
                state = RecordState.QUARANTINED;
            }
            record.updateFrom(entity, state);
            this.setDirty();
        }
    }

    // A4b: hết giờ chờ cứu — linh hồn về vòng tay. Lưu dữ liệu Companion (không đồ), chỗ chết, trạng thái SOUL.
    // Bỏ khỏi danh sách đang có mặt trước, để lúc thực thể bị xóa không ghi đè trạng thái.
    public void storeSoul(SoulfellowEntity entity, CompoundTag soul) {
        UUID id = entity.getCompanionId();
        liveEntities.remove(id);
        CompanionRecord record = records.get(id);
        if (record == null) {
            record = CompanionRecord.createFrom(entity, RecordState.SOUL);
            records.put(id, record);
        }
        record.updateFrom(entity, RecordState.SOUL);
        record.setSoul(soul);
        this.setDirty();
        Soulfellow.LOGGER.debug("[Registry] Soul of {} returned to the bracelet", id);
    }

    // A4c2: nghi lễ xong — linh hồn chuyển từ SOUL sang RESTING, giữ nguyên dữ liệu linh hồn.
    // Trả về false (không đổi gì) nếu Companion không còn ở trạng thái SOUL.
    public boolean beginRest(UUID companionId, long restUntil) {
        CompanionRecord record = records.get(companionId);
        if (record == null || record.state() != RecordState.SOUL) {
            return false;
        }
        record.setState(RecordState.RESTING);
        record.setRestUntil(restUntil);
        this.setDirty();
        Soulfellow.LOGGER.debug("[Registry] Soul of {} is resting until overworld clock {}", companionId, restUntil);
        return true;
    }

    // Cập nhật vị trí / chủ định kỳ khi Companion đang có mặt.
    public void touch(SoulfellowEntity entity) {
        CompanionRecord record = records.get(entity.getCompanionId());
        if (record != null && entity.getUUID().equals(liveEntities.get(entity.getCompanionId()))) {
            record.updateFrom(entity, entity.isQuarantined() ? RecordState.QUARANTINED : RecordState.LOADED);
            this.setDirty();
        }
    }

    // Số Companion còn sống (chưa DEAD) của một người chơi. Linh hồn đang ở vòng tay (SOUL) vẫn tính.
    public int countActiveCompanions(UUID owner) {
        int count = 0;
        for (CompanionRecord record : records.values()) {
            if (owner.equals(record.owner()) && record.state() != RecordState.DEAD) {
                count++;
            }
        }
        return count;
    }

    // Số chỗ Companion của một người chơi: 1 chỗ, mỗi Companion đạt bậc Kim cương mở thêm 1 (tối đa 10).
    public int companionSlots(UUID owner) {
        int slots = 1;
        for (CompanionRecord record : records.values()) {
            if (owner.equals(record.owner()) && record.state() != RecordState.DEAD
                    && record.bondTier() >= CompanionBond.DIAMOND_TIER) {
                slots++;
            }
        }
        return Math.min(SoulfellowConfig.get().bond.maxCompanions, slots);
    }

    // Còn chỗ cho thêm một Companion không.
    public boolean hasFreeSlot(UUID owner) {
        return countActiveCompanions(owner) < companionSlots(owner);
    }

    // Tìm Companion đang có mặt trong thế giới (ở bất kỳ dimension nào). Không có thì trả về null.
    public SoulfellowEntity findLoaded(MinecraftServer server, UUID companionId) {
        UUID entityUuid = liveEntities.get(companionId);
        if (entityUuid == null) {
            return null;
        }
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(entityUuid) instanceof SoulfellowEntity companion) {
                return companion;
            }
        }
        return null;
    }

    // Xóa mọi bản ghi DEAD. Trả về số bản ghi đã xóa.
    public int removeDead() {
        int before = records.size();
        records.values().removeIf(record -> record.state() == RecordState.DEAD);
        int removed = before - records.size();
        if (removed > 0) {
            this.setDirty();
        }
        return removed;
    }

    public CompanionRecord getRecord(UUID companionId) {
        return records.get(companionId);
    }

    public List<CompanionRecord> allRecords() {
        return recordList();
    }
}
