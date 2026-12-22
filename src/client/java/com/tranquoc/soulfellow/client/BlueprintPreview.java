package com.tranquoc.soulfellow.client;

import com.tranquoc.soulfellow.blueprint.Blueprint;
import com.tranquoc.soulfellow.blueprint.Blueprints;
import com.tranquoc.soulfellow.item.BlueprintItem;
import com.tranquoc.soulfellow.registry.ModComponents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

// Beta 2: khung xem trước khi cầm Bản vẽ. Viền hạt bụi quanh chỗ công trình sẽ chiếm:
// - đã đặt góc: viền xanh lá ở chỗ đã đặt (đứng trong 64 khối);
// - chưa đặt: viền xanh lam theo khối đang nhìn, quay theo hướng đang nhìn (bấm là đặt đúng chỗ đó).
// Góc đặt (anchor) có thêm cột hạt vàng.
public final class BlueprintPreview {
    private static final int INTERVAL = 6;
    private static final int MAX_PARTICLES = 700;
    private static final int PLACED = 0x55FF55;
    private static final int AIMING = 0x66CCFF;
    private static final int CORNER = 0xFFD84A;
    private static int timer;

    private BlueprintPreview() {
    }

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (++timer >= INTERVAL) {
                timer = 0;
                tick(client);
            }
        });
    }

    private static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.isPaused()) {
            return;
        }
        ItemStack stack = mc.player.getMainHandItem();
        if (!(stack.getItem() instanceof BlueprintItem)) {
            stack = mc.player.getOffhandItem();
            if (!(stack.getItem() instanceof BlueprintItem)) {
                return;
            }
        }
        Blueprint bp = Blueprints.get(stack.get(ModComponents.BLUEPRINT_ID));
        if (bp == null) {
            return;
        }
        BlockPos anchor = stack.get(ModComponents.BLUEPRINT_ANCHOR);
        Rotation rotation;
        int color;
        if (anchor != null) {
            if (!anchor.closerThan(mc.player.blockPosition(), 64.0)) {
                return;
            }
            rotation = BlueprintItem.rotation(stack);
            color = PLACED;
        } else {
            HitResult hit = mc.hitResult;
            if (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK) {
                return;
            }
            anchor = block.getBlockPos().relative(block.getDirection());
            rotation = Rotation.values()[BlueprintItem.rotationFor(mc.player.getDirection())];
            color = AIMING;
        }
        BlockPos a = bp.worldPos(anchor, rotation, BlockPos.ZERO);
        BlockPos b = bp.worldPos(anchor, rotation, new BlockPos(bp.sizeX() - 1, bp.sizeY() - 1, bp.sizeZ() - 1));
        double x0 = Math.min(a.getX(), b.getX()), y0 = Math.min(a.getY(), b.getY()), z0 = Math.min(a.getZ(), b.getZ());
        double x1 = Math.max(a.getX(), b.getX()) + 1, y1 = Math.max(a.getY(), b.getY()) + 1, z1 = Math.max(a.getZ(), b.getZ()) + 1;
        double perimeter = 4 * ((x1 - x0) + (y1 - y0) + (z1 - z0));
        double step = Math.max(0.5, perimeter / MAX_PARTICLES);
        DustParticleOptions dust = new DustParticleOptions(color, 1.0F);
        for (double y : new double[] {y0, y1}) {
            for (double z : new double[] {z0, z1}) {
                line(mc, dust, x0, y, z, x1, y, z, step);
            }
            for (double x : new double[] {x0, x1}) {
                line(mc, dust, x, y, z0, x, y, z1, step);
            }
        }
        for (double x : new double[] {x0, x1}) {
            for (double z : new double[] {z0, z1}) {
                line(mc, dust, x, y0, z, x, y1, z, step);
            }
        }
        DustParticleOptions corner = new DustParticleOptions(CORNER, 1.2F);
        line(mc, corner, anchor.getX() + 0.5, anchor.getY(), anchor.getZ() + 0.5,
                anchor.getX() + 0.5, anchor.getY() + 1.5, anchor.getZ() + 0.5, 0.25);
    }

    private static void line(Minecraft mc, DustParticleOptions dust, double ax, double ay, double az,
                             double bx, double by, double bz, double step) {
        double len = Math.sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay) + (bz - az) * (bz - az));
        int n = Math.max(1, (int) Math.ceil(len / step));
        for (int i = 0; i <= n; i++) {
            double t = (double) i / n;
            mc.level.addParticle(dust, ax + (bx - ax) * t, ay + (by - ay) * t, az + (bz - az) * t, 0.0, 0.0, 0.0);
        }
    }
}
