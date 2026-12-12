package com.tranquoc.soulfellow.registry;

import com.tranquoc.soulfellow.Soulfellow;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

// Thành tựu của tab Soulfellow (data/soulfellow/advancement/companion/*.json).
// Thành tựu do hành động của com (gọi ra, cứu, nghi lễ...) dùng tiêu chí minecraft:impossible và được trao từ code ở đây;
// thành tựu theo vật phẩm (có Vòng liên kết, chế tạo Bàn tế) dùng tiêu chí inventory_changed sẵn của game.
public final class ModAdvancements {
    public static final String FIRST_COMPANION = "companion/first_companion";
    public static final String TALK = "companion/talk";
    public static final String GIFT = "companion/gift";
    public static final String RESCUE = "companion/rescue";
    public static final String INSTANT_REVIVE = "companion/instant_revive";
    public static final String RITUAL = "companion/ritual";
    public static final String RITUAL_MAX = "companion/ritual_max";
    public static final String BOND_IRON = "companion/bond_iron";
    public static final String BOND_DIAMOND = "companion/bond_diamond";
    public static final String BOND_NETHERITE = "companion/bond_netherite";

    private ModAdvancements() {
    }

    // Trao thành tựu (hoàn tất mọi tiêu chí còn thiếu). Đã có rồi hoặc không phải người chơi trên server thì bỏ qua.
    // Trả về true nếu lần này mới trao (vd. com đầu tiên → tặng Sổ tay lệnh).
    public static boolean award(Player player, String name) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return false;
        }
        AdvancementHolder holder = serverPlayer.level().getServer().getAdvancements().get(Soulfellow.id(name));
        if (holder == null) {
            return false;
        }
        AdvancementProgress progress = serverPlayer.getAdvancements().getOrStartProgress(holder);
        if (progress.isDone()) {
            return false;
        }
        List<String> remaining = new ArrayList<>();
        progress.getRemainingCriteria().forEach(remaining::add);
        for (String criterion : remaining) {
            serverPlayer.getAdvancements().award(holder, criterion);
        }
        return true;
    }

    // Người chơi đã có tiến trình này chưa (vd. đã nhận quyển sổ tay nào).
    public static boolean isDone(Player player, String name) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return false;
        }
        AdvancementHolder holder = serverPlayer.level().getServer().getAdvancements().get(Soulfellow.id(name));
        return holder != null && serverPlayer.getAdvancements().getOrStartProgress(holder).isDone();
    }

    // Trao cho chủ theo UUID nếu đang trực tuyến (vd. nghi lễ do người khác làm hộ).
    public static void award(MinecraftServer server, UUID playerId, String name) {
        if (playerId != null) {
            award(server.getPlayerList().getPlayer(playerId), name);
        }
    }
}
