package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.registry.CompanionRecord;
import com.tranquoc.soulfellow.registry.CompanionRegistry;
import com.tranquoc.soulfellow.registry.RecordState;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

// Cổng Beta 1: bạn đồng hành qua cổng cùng chủ.
// Chủ rời một chiều không gian thì các chunk ở đó ngừng tick ngay, com bị "đóng băng" nên không tự đi vào cổng được.
// Vì vậy theo dõi chủ ở mỗi tick server: chủ vừa sang chiều khác QUA CỔNG (đứng cạnh khối Cổng Nether / Cổng End /
// Cổng dịch chuyển End ở tick cuối) thì mọi com đang Đi theo, không gục, ở gần chỗ đó (24 khối) cùng sang theo và
// xuất hiện cạnh chủ - như cùng bước vào cổng. Cổng thoát End: com về cạnh chủ (không về điểm sinh thế giới).
// Không theo khi: chủ chết rồi hồi sinh (com ở lại giữ đồ), chủ đổi chiều bằng lệnh, com Đứng yên / đang gục / ở xa.
public final class PortalFollow {
    public static final double FOLLOW_RANGE = 24.0;
    private static final int PORTAL_SCAN = 2;

    private record Seen(ResourceKey<Level> dimension, Vec3 pos, boolean nearPortal, boolean alive) {}

    private static final Map<UUID, Seen> LAST = new HashMap<>();

    private PortalFollow() {}

    // Gọi ở cuối mỗi tick server.
    public static void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ServerLevel level = (ServerLevel) player.level();
            Seen before = LAST.get(player.getUUID());
            if (before != null && before.dimension() != level.dimension() && before.nearPortal() && before.alive()) {
                bringCompanions(server, player, before);
            }
            LAST.put(player.getUUID(), new Seen(level.dimension(), player.position(),
                    nearPortal(level, player.blockPosition()), player.isAlive() && !player.isDeadOrDying()));
        }
        if (server.getTickCount() % 1200 == 0) {
            LAST.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        }
    }

    // Đứng trong / cạnh khối cổng.
    static boolean nearPortal(ServerLevel level, BlockPos at) {
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-PORTAL_SCAN, -PORTAL_SCAN, -PORTAL_SCAN),
                at.offset(PORTAL_SCAN, PORTAL_SCAN, PORTAL_SCAN))) {
            BlockState state = level.getBlockState(pos);
            if (state.is(Blocks.NETHER_PORTAL) || state.is(Blocks.END_PORTAL) || state.is(Blocks.END_GATEWAY)) {
                return true;
            }
        }
        return false;
    }

    // Com này có theo chủ qua cổng không (đứng ở `from` trong chiều cũ).
    public static boolean shouldFollow(SoulfellowEntity companion, Vec3 from) {
        return companion.isAlive() && !companion.isDowned() && companion.getCommand() == Command.FOLLOW
                && companion.position().distanceTo(from) <= FOLLOW_RANGE;
    }

    private static void bringCompanions(MinecraftServer server, ServerPlayer player, Seen before) {
        ServerLevel origin = server.getLevel(before.dimension());
        ServerLevel destination = (ServerLevel) player.level();
        if (origin == null) {
            return;
        }
        CompanionRegistry registry = CompanionRegistry.get(server);
        int index = 0;
        for (CompanionRecord record : registry.allRecords()) {
            if (!player.getUUID().equals(record.owner()) || record.state() != RecordState.LOADED) {
                continue;
            }
            SoulfellowEntity companion = registry.findLoaded(server, record.companionId());
            if (companion == null || companion.level() != origin || !shouldFollow(companion, before.pos())) {
                continue;
            }
            if (companion.isPassenger()) {
                companion.stopRiding(); // đang ngồi Đệm / ngồi xe: đứng dậy rồi đi theo
            }
            // Xuất hiện quanh chủ, mỗi com lệch một chút cho khỏi chồng lên nhau.
            double angle = Math.toRadians(player.getYRot() + 180.0 + index * 40.0);
            Vec3 spot = player.position().add(-Math.sin(angle) * 1.2, 0.0, Math.cos(angle) * 1.2);
            if (!destination.noCollision(companion, companion.getDimensions(companion.getPose()).makeBoundingBox(spot))) {
                spot = player.position();
            }
            companion.getNavigation().stop();
            var arrived = companion.teleport(new TeleportTransition(destination, spot, Vec3.ZERO,
                    player.getYRot(), 0.0F, TeleportTransition.PLACE_PORTAL_TICKET));
            com.tranquoc.soulfellow.Soulfellow.LOGGER.info(
                    "[Portal] Companion followed through portal: companion={}, from={}, to={}, ok={}",
                    record.companionId(), before.dimension().identifier(), destination.dimension().identifier(), arrived != null);
            index++;
        }
    }
}
