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

    private record Seen(ResourceKey<Level> dimension, Vec3 pos, boolean nearPortal, boolean alive, boolean waystone) {}

    // Waystones (BlayTheNinth) và mod trạm tương tự: chủ đứng cạnh trạm / Đĩa dịch chuyển, hoặc cầm Đá dịch chuyển,
    // Cuộn giấy dịch chuyển của mod đó, rồi tick sau đã ở xa (hoặc sang chiều khác) = vừa dịch chuyển: com đi theo.
    private static final double WAYSTONE_JUMP = 16.0;

    private static final Map<UUID, Seen> LAST = new HashMap<>();
    // Người chơi đang xem phần kết (đã đưa com về chỗ hồi sinh), tránh làm lại mỗi tick.
    private static final java.util.Set<UUID> CREDITS_HANDLED = new java.util.HashSet<>();
    private static final java.util.Set<UUID> CREDITS_SENT = new java.util.HashSet<>();

    private PortalFollow() {}

    // Gọi ở cuối mỗi tick server.
    public static void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ServerLevel level = (ServerLevel) player.level();
            // Qua cổng thoát End lần đầu: game rút người chơi khỏi End để chiếu phần kết, tới khi bấm qua mới đưa về
            // Overworld. Trong lúc đó chunk ở End không còn ai nên bị dỡ, com bị lưu xuống đĩa và không theo được nữa.
            // Vì vậy đưa com về trước, đúng chỗ người chơi sẽ hồi sinh (cách cổng thoát End của game tính cho người chơi).
            if (player.isRemoved() && !player.isDeadOrDying() && level.dimension() == Level.END) {
                if (CREDITS_HANDLED.add(player.getUUID())) {
                    com.tranquoc.soulfellow.Soulfellow.LOGGER.info("[Portal] Owner left the End for the credits: owner={}, pos={}, nearPortal={}",
                            player.getUUID(), player.blockPosition().toShortString(), nearPortal(level, player.blockPosition()));
                }
                if (CREDITS_HANDLED.contains(player.getUUID()) && nearPortal(level, player.blockPosition())
                        && !CREDITS_SENT.contains(player.getUUID()) && CREDITS_SENT.add(player.getUUID())) {
                    TeleportTransition home = player.findRespawnPositionAndUseSpawnBlock(false, TeleportTransition.DO_NOTHING);
                    if (home != null) {
                        sendCompanions(server, player, level, player.position(), home.newLevel(), home.position(), player.getYRot());
                    }
                }
                continue;
            }
            CREDITS_HANDLED.remove(player.getUUID());
            CREDITS_SENT.remove(player.getUUID());
            Seen before = LAST.get(player.getUUID());
            if (before != null && before.dimension() != level.dimension() && before.nearPortal() && before.alive()) {
                bringCompanions(server, player, before);
            } else if (before != null && before.waystone() && before.alive() && !player.isDeadOrDying()
                    && (before.dimension() != level.dimension() || before.pos().distanceTo(player.position()) > WAYSTONE_JUMP)) {
                com.tranquoc.soulfellow.Soulfellow.LOGGER.info("[Portal] Owner used a waystone: owner={}, from={}, to={}",
                        player.getUUID(), BlockPos.containing(before.pos()).toShortString(), player.blockPosition().toShortString());
                bringCompanions(server, player, before);
            }
            // "Còn sống" theo máu, không theo isAlive(): qua cổng thoát End lần đầu, game rút người chơi khỏi thế giới
            // để chiếu phần kết (isAlive() = false) rồi mới đưa về Overworld - đó vẫn là đi qua cổng, không phải chết.
            LAST.put(player.getUUID(), new Seen(level.dimension(), player.position(),
                    nearPortal(level, player.blockPosition()), !player.isDeadOrDying(), waystone(level, player)));
        }
        if (server.getTickCount() % 1200 == 0) {
            LAST.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
            CREDITS_HANDLED.removeIf(id -> server.getPlayerList().getPlayer(id) == null);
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

    private static final String[] WAYSTONE_WORDS = {"waystone", "sharestone", "warp_plate", "portstone", "warp_portal"};

    private static boolean waystoneId(net.minecraft.resources.Identifier id) {
        String path = id.getPath();
        for (String word : WAYSTONE_WORDS) {
            if (path.contains(word)) {
                return true;
            }
        }
        return false;
    }

    // Đứng cạnh trạm dịch chuyển, hoặc đang cầm đồ dịch chuyển của mod Waystones (Đá dịch chuyển, Cuộn giấy...).
    static boolean waystone(ServerLevel level, ServerPlayer player) {
        for (net.minecraft.world.InteractionHand hand : net.minecraft.world.InteractionHand.values()) {
            net.minecraft.world.item.ItemStack held = player.getItemInHand(hand);
            if (!held.isEmpty() && net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(held.getItem()).getNamespace().equals("waystones")) {
                return true;
            }
        }
        BlockPos at = player.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-PORTAL_SCAN, -PORTAL_SCAN, -PORTAL_SCAN),
                at.offset(PORTAL_SCAN, PORTAL_SCAN, PORTAL_SCAN))) {
            BlockState state = level.getBlockState(pos);
            if (!state.isAir() && waystoneId(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()))) {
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
        if (origin == null) {
            return;
        }
        sendCompanions(server, player, origin, before.pos(), (ServerLevel) player.level(), player.position(), player.getYRot());
    }

    // Đưa mọi com của chủ đang ở `origin`, gần `from`, sang `destination` quanh `arrival`.
    private static void sendCompanions(MinecraftServer server, ServerPlayer player, ServerLevel origin, Vec3 from,
                                       ServerLevel destination, Vec3 arrival, float yRot) {
        CompanionRegistry registry = CompanionRegistry.get(server);
        int index = 0;
        for (CompanionRecord record : registry.allRecords()) {
            if (!player.getUUID().equals(record.owner()) || record.state() != RecordState.LOADED) {
                continue;
            }
            SoulfellowEntity companion = registry.findLoaded(server, record.companionId());
            if (companion == null || companion.level() != origin || !shouldFollow(companion, from)) {
                continue;
            }
            if (companion.isPassenger()) {
                companion.stopRiding(); // đang ngồi Đệm / ngồi xe: đứng dậy rồi đi theo
            }
            // Xuất hiện quanh chủ, mỗi com lệch một chút cho khỏi chồng lên nhau.
            double angle = Math.toRadians(yRot + 180.0 + index * 40.0);
            Vec3 spot = arrival.add(-Math.sin(angle) * 1.2, 0.0, Math.cos(angle) * 1.2);
            if (!destination.noCollision(companion, companion.getDimensions(companion.getPose()).makeBoundingBox(spot))) {
                spot = arrival;
            }
            companion.getNavigation().stop();
            var arrived = companion.teleport(new TeleportTransition(destination, spot, Vec3.ZERO,
                    yRot, 0.0F, TeleportTransition.PLACE_PORTAL_TICKET));
            com.tranquoc.soulfellow.Soulfellow.LOGGER.info(
                    "[Portal] Companion followed through portal: companion={}, from={}, to={}, ok={}",
                    record.companionId(), origin.dimension().identifier(), destination.dimension().identifier(), arrived != null);
            index++;
        }
    }
}
