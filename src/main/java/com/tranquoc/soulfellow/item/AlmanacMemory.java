package com.tranquoc.soulfellow.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.entity.CompanionProfession;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * Ký ức trong sổ "Ký Ức Nhà Nông" của từng người chơi (lưu theo thế giới):
 * - Cây đã "nhớ ra": lần đầu có hạt / củ / cây non của cây đó trong túi (hoặc đã từng gieo).
 * - Mốc ký ức tiền kiếp của com Nông dân: nhớ ra 25 / 50 / 75 / 100% số cây → mảnh ký ức 1–4.
 *   Mỗi mảnh: com Nông dân nói một câu nhớ lại kiếp trước, tăng hảo cảm; tay nghề làm ruộng tăng theo số mảnh
 *   (cây quanh com lớn nhanh hơn, hái thêm sản lượng).
 * - Tên com đã nhận ra nét chữ trong sổ (người viết).
 */
public class AlmanacMemory extends SavedData {
    public static final int PIECES = 4;

    public record Data(Set<String> found, int pieces, Optional<String> writer) {
        public static final Codec<Data> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.listOf().xmap(l -> (Set<String>) new HashSet<>(l), s -> new ArrayList<>(s)).fieldOf("found").forGetter(Data::found),
                Codec.INT.fieldOf("pieces").forGetter(Data::pieces),
                Codec.STRING.optionalFieldOf("writer").forGetter(Data::writer)
        ).apply(i, Data::new));
    }

    public static final Codec<AlmanacMemory> CODEC = Codec.unboundedMap(UUIDUtil.STRING_CODEC, Data.CODEC)
            .xmap(AlmanacMemory::new, m -> m.byPlayer);

    public static final SavedDataType<AlmanacMemory> TYPE = new SavedDataType<>(
            Soulfellow.id("almanac_memory"), AlmanacMemory::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    private final Map<UUID, Data> byPlayer = new HashMap<>();

    public AlmanacMemory() {
    }

    private AlmanacMemory(Map<UUID, Data> map) {
        map.forEach((k, v) -> byPlayer.put(k, new Data(new HashSet<>(v.found()), v.pieces(), v.writer())));
    }

    public static AlmanacMemory get(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(TYPE);
    }

    public Data data(UUID player) {
        return byPlayer.computeIfAbsent(player, k -> new Data(new HashSet<>(), 0, Optional.empty()));
    }

    public static Data of(ServerPlayer player) {
        return get(player.level().getServer()).data(player.getUUID());
    }

    private void put(UUID player, Data data) {
        byPlayer.put(player, data);
        setDirty();
    }

    // ---------- Nhớ ra cây mới ----------

    private static Map<Item, List<CropAlmanac.Entry>> bySeed;
    private static List<CropAlmanac.Entry> bySeedFrom;

    private static Map<Item, List<CropAlmanac.Entry>> bySeed() {
        List<CropAlmanac.Entry> entries = CropAlmanac.entries();
        if (bySeed == null || bySeedFrom != entries) {
            Map<Item, List<CropAlmanac.Entry>> map = new HashMap<>();
            for (CropAlmanac.Entry e : entries) {
                map.computeIfAbsent(e.seed(), k -> new ArrayList<>()).add(e);
            }
            bySeed = map;
            bySeedFrom = entries;
        }
        return bySeed;
    }

    /** Mỗi giây: xem túi có hạt của cây chưa nhớ không. Có thì ghi vào sổ, báo, xét mốc ký ức. */
    public static void tick(ServerPlayer player) {
        AlmanacMemory memory = get(player.level().getServer());
        Data data = memory.data(player.getUUID());
        List<CropAlmanac.Entry> fresh = new ArrayList<>();
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.isEmpty()) continue;
            for (CropAlmanac.Entry e : bySeed().getOrDefault(stack.getItem(), List.of())) {
                if (!data.found().contains(e.id().toString())) {
                    fresh.add(e);
                }
            }
        }
        // Thế giới cũ: cây đã từng gieo cũng tính là đã nhớ.
        if (data.found().isEmpty()) {
            for (CropAlmanac.Entry e : CropAlmanac.entries()) {
                if (player.getStats().getValue(Stats.ITEM_USED.get(e.seed())) > 0) {
                    fresh.add(e);
                }
            }
        }
        if (fresh.isEmpty()) {
            return;
        }
        Set<String> found = new HashSet<>(data.found());
        List<CropAlmanac.Entry> added = new ArrayList<>();
        for (CropAlmanac.Entry e : fresh) {
            if (found.add(e.id().toString())) {
                added.add(e);
            }
        }
        if (added.size() > 3) {
            player.sendSystemMessage(Component.translatable("soulfellow.almanac.remembered.many", added.size()).withStyle(ChatFormatting.DARK_GREEN));
        } else {
            for (CropAlmanac.Entry e : added) {
                player.sendSystemMessage(Component.translatable("soulfellow.almanac.remembered", CropAlmanac.displayName(e))
                        .withStyle(ChatFormatting.DARK_GREEN));
            }
        }
        player.level().playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8F, 1.0F);
        int total = CropAlmanac.entries().size();
        int pieces = data.pieces();
        int reached = total == 0 ? 0 : Math.min(PIECES, found.size() * PIECES / total);
        memory.put(player.getUUID(), new Data(found, Math.max(pieces, reached), data.writer()));
        for (int piece = pieces + 1; piece <= reached; piece++) {
            recall(player, piece);
        }
        CropAlmanac.refresh(player);
    }

    /** Mở một mảnh ký ức tiền kiếp: com Nông dân (đang ở gần) nói, tăng hảo cảm. */
    private static void recall(ServerPlayer player, int piece) {
        List<SoulfellowEntity> farmers = farmersOf(player, 128);
        if (farmers.isEmpty()) {
            player.sendSystemMessage(Component.translatable("soulfellow.almanac.memory.no_farmer", piece, PIECES)
                    .withStyle(ChatFormatting.GOLD));
            return;
        }
        for (SoulfellowEntity farmer : farmers) {
            farmer.tellOwner(Component.translatable("soulfellow.almanac.memory." + piece));
            farmer.gainAffinity(com.tranquoc.soulfellow.entity.CompanionBond.Source.MILESTONE, 15.0F * piece);
        }
        player.sendSystemMessage(Component.translatable("soulfellow.almanac.memory.unlocked", piece, PIECES)
                .withStyle(ChatFormatting.GOLD));
        player.level().playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0F, 1.0F);
    }

    public static List<SoulfellowEntity> farmersOf(ServerPlayer player, double range) {
        return player.level().getEntitiesOfClass(SoulfellowEntity.class, player.getBoundingBox().inflate(range),
                e -> player.getUUID().equals(e.getOwnerUuid()) && e.getProfession() == CompanionProfession.FARMER);
    }

    /** Com nhận nghề Nông dân: nhận ra nét chữ trong sổ là của mình. */
    public static void setWriter(ServerPlayer player, String name) {
        AlmanacMemory memory = get(player.level().getServer());
        Data data = memory.data(player.getUUID());
        if (data.writer().isEmpty()) {
            memory.put(player.getUUID(), new Data(data.found(), data.pieces(), Optional.of(name)));
        }
    }

    // ---------- Tay nghề làm ruộng theo số mảnh ký ức ----------

    public static int pieces(SoulfellowEntity farmer) {
        return farmer.getOwnerPlayer() instanceof ServerPlayer owner ? of(owner).pieces() : 0;
    }

    /** Hái được thêm một lượt nông sản: 8% mỗi mảnh ký ức. */
    public static boolean bonusHarvest(SoulfellowEntity farmer) {
        int pieces = pieces(farmer);
        return pieces > 0 && farmer.getRandom().nextFloat() < 0.08F * pieces;
    }

    /** Mỗi 5 giây: cây trồng quanh com Nông dân lớn thêm (vẫn theo luật mùa vụ). 2% mỗi mảnh cho mỗi cây. */
    public static void tendCrops(SoulfellowEntity farmer, ServerLevel level) {
        int pieces = pieces(farmer);
        if (pieces <= 0) return;
        BlockPos center = farmer.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-6, -2, -6), center.offset(6, 2, 6))) {
            BlockState state = level.getBlockState(pos);
            Block block = state.getBlock();
            if (state.isRandomlyTicking() && CropAlmanac.isCrop(block) && farmer.getRandom().nextFloat() < 0.02F * pieces) {
                state.randomTick(level, pos.immutable(), level.getRandom());
            }
        }
    }
}
