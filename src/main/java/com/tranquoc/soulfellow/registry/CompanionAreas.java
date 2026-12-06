package com.tranquoc.soulfellow.registry;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.command.ChatCommands;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jspecify.annotations.Nullable;

// Beta 1: khu vực chủ đặt tên ("khu vực này là Mỏ sắt"). Lưu theo chủ: mọi com của chủ đều biết.
// Lưu ở data/soulfellow/areas.dat.
public class CompanionAreas extends SavedData {

    public record Area(String name, GlobalPos center, Optional<BlockPos> sign) {
        public static final Codec<Area> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("name").forGetter(Area::name),
                GlobalPos.CODEC.fieldOf("center").forGetter(Area::center),
                BlockPos.CODEC.optionalFieldOf("sign").forGetter(Area::sign)
        ).apply(i, Area::new));

        public Area withName(String newName) {
            return new Area(newName, center, sign);
        }

        public Area withSign(@Nullable BlockPos pos) {
            return new Area(name, center, Optional.ofNullable(pos));
        }
    }

    public static final Codec<CompanionAreas> CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Area.CODEC.listOf())
            .xmap(CompanionAreas::new, a -> a.byOwner);

    public static final SavedDataType<CompanionAreas> TYPE = new SavedDataType<>(
            Soulfellow.id("areas"),
            CompanionAreas::new,
            CODEC,
            DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    private final Map<UUID, List<Area>> byOwner = new HashMap<>();

    public CompanionAreas() {
    }

    private CompanionAreas(Map<UUID, List<Area>> map) {
        map.forEach((owner, list) -> byOwner.put(owner, new ArrayList<>(list)));
    }

    public static CompanionAreas get(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(TYPE);
    }

    public List<Area> list(UUID owner) {
        return List.copyOf(byOwner.getOrDefault(owner, List.of()));
    }

    // Khu cùng thế giới gần chỗ này nhất, trong bán kính.
    public @Nullable Area near(UUID owner, GlobalPos pos, int radius) {
        Area best = null;
        double bestDist = (double) radius * radius;
        for (Area area : byOwner.getOrDefault(owner, List.of())) {
            if (area.center().dimension() != pos.dimension()) {
                continue;
            }
            double d = area.center().pos().distSqr(pos.pos());
            if (d <= bestDist) {
                bestDist = d;
                best = area;
            }
        }
        return best;
    }

    // Tìm theo tên, không phân biệt dấu / hoa thường: trùng hẳn trước, rồi chứa nhau.
    public @Nullable Area find(UUID owner, String name) {
        String wanted = ChatCommands.normalize(name);
        if (wanted.isEmpty()) {
            return null;
        }
        List<Area> list = byOwner.getOrDefault(owner, List.of());
        for (Area area : list) {
            if (ChatCommands.normalize(area.name()).equals(wanted)) {
                return area;
            }
        }
        for (Area area : list) {
            String have = ChatCommands.normalize(area.name());
            if (have.contains(wanted) || wanted.contains(have)) {
                return area;
            }
        }
        return null;
    }

    // Thêm khu mới, hoặc thay khu cũ cùng tâm.
    public void put(UUID owner, Area area) {
        List<Area> list = byOwner.computeIfAbsent(owner, k -> new ArrayList<>());
        list.removeIf(a -> a.center().equals(area.center()));
        list.add(area);
        this.setDirty();
    }

    public boolean remove(UUID owner, Area area) {
        List<Area> list = byOwner.get(owner);
        boolean removed = list != null && list.removeIf(a -> a.center().equals(area.center()));
        if (removed) {
            this.setDirty();
        }
        return removed;
    }
}
