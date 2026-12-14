package com.tranquoc.soulfellow.client;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.network.DrinkWaterPayload;
import com.tranquoc.soulfellow.network.ThirstSyncPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

// Nhiệt kế thân nhiệt ở khe giữa hàng tim và hàng đói. Thanh nước (giọt nước) ngay trên thanh đói, bên phải thanh công cụ. Đang hiện bong bóng hơi (dưới nước) thì đẩy lên
// thêm một hàng. Cưỡi thú có thanh máu (thanh đói bị ẩn) hoặc Sáng tạo / Khán giả thì không vẽ.
// Kèm uống tay không: hai tay trống, nhìn vào mặt nước, giữ chuột phải thì uống từng ngụm (server kiểm tra lại).
public final class ThirstHud {
    private static final Identifier ID = Soulfellow.id("thirst_hud");
    private static final Identifier EMPTY = Soulfellow.id("hud/thirst_empty");
    private static final Identifier HALF = Soulfellow.id("hud/thirst_half");
    private static final Identifier FULL = Soulfellow.id("hud/thirst_full");
    private static final int SIP_COOLDOWN = 16;

    private static final Identifier[] THERMO = {
            Soulfellow.id("hud/temperature_freezing"), Soulfellow.id("hud/temperature_cold"),
            Soulfellow.id("hud/temperature_neutral"), Soulfellow.id("hud/temperature_hot"),
            Soulfellow.id("hud/temperature_burning")};

    private static int level = -1; // -1: server chưa gửi / tắt khát nước
    private static int body = Integer.MIN_VALUE; // thân nhiệt; MIN_VALUE: tắt / chưa gửi
    private static int sipCooldown;
    private static int ticks;
    private static final RandomSource RANDOM = RandomSource.create();

    private ThirstHud() {}

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(ThirstSyncPayload.TYPE, (payload, context) -> level = payload.level());
        ClientPlayNetworking.registerGlobalReceiver(com.tranquoc.soulfellow.network.TemperatureSyncPayload.TYPE,
                (payload, context) -> body = payload.body());
        HudElementRegistry.addLast(ID, ThirstHud::extract);
        ClientTickEvents.END_CLIENT_TICK.register(ThirstHud::tick);
    }

    private static void tick(Minecraft client) {
        ticks++;
        if (sipCooldown > 0) {
            sipCooldown--;
        }
        LocalPlayer player = client.player;
        if (player == null) {
            level = -1;
            body = Integer.MIN_VALUE;
            return;
        }
        // Mở màn hình nào thì game nhả hết phím, nên keyUse không còn giữ: không cần xét màn hình.
        if (level < 0 || level >= 20 || sipCooldown > 0 || !client.options.keyUse.isDown()
                || !player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty()) {
            return;
        }
        HitResult hit = player.pick(3.0, 1.0F, true);
        if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK
                && player.level().getFluidState(block.getBlockPos()).is(FluidTags.WATER)) {
            ClientPlayNetworking.send(DrinkWaterPayload.INSTANCE);
            sipCooldown = SIP_COOLDOWN;
        }
    }

    private static void extract(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null || !mc.gameMode.canHurtPlayer()) {
            return;
        }
        if (body != Integer.MIN_VALUE) {
            // Nhiệt kế ở khe giữa hàng tim và hàng đói; rung khi quá lạnh / quá nóng.
            int index = body <= -90 ? 0 : body <= -50 ? 1 : body < 50 ? 2 : body < 90 ? 3 : 4;
            int tx = graphics.guiWidth() / 2 - 4;
            int ty = graphics.guiHeight() - 39;
            if ((index == 0 || index == 4) && ticks % 4 < 2) {
                tx += ticks % 8 < 4 ? 1 : -1;
            }
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, THERMO[index], tx, ty, 9, 9);
        }
        if (level < 0) {
            return;
        }
        if (player.getVehicle() instanceof LivingEntity vehicle && vehicle.showVehicleHealth()) {
            return; // thanh đói bị thay bằng máu thú cưỡi
        }
        int xRight = graphics.guiWidth() / 2 + 91;
        int y = graphics.guiHeight() - 49;
        if (player.isEyeInFluid(FluidTags.WATER) || player.getAirSupply() < player.getMaxAirSupply()) {
            y -= 10; // nhường hàng cho bong bóng hơi
        }
        boolean shake = level <= 6;
        RANDOM.setSeed(ticks * 312871L);
        for (int i = 0; i < 10; i++) {
            int x = xRight - i * 8 - 9;
            int yo = shake && ticks % (level * 3 + 1) == 0 ? y + RANDOM.nextInt(3) - 1 : y;
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, EMPTY, x, yo, 9, 9);
            if (i * 2 + 1 < level) {
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, FULL, x, yo, 9, 9);
            } else if (i * 2 + 1 == level) {
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HALF, x, yo, 9, 9);
            }
        }
    }
}
