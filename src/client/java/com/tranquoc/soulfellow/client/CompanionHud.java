package com.tranquoc.soulfellow.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;

// A5d: thanh máu / đói / giáp của Companion trên màn hình chủ, vẽ bằng đúng biểu tượng của game.
// - Bên phải màn hình, giữa theo chiều dọc (tránh bản đồ mini ở góc trên và biểu tượng hiệu ứng).
// - Tối đa 3 Companion của mình ở gần (trong tầm client thấy), gần nhất lên trước.
// - Mỗi Companion: dòng tên (kèm trạng thái), giáp (nếu có), tim (cả tim vàng hấp thụ), bong bóng hơi
//   (A8b: như người chơi, chỉ hiện khi ở dưới nước hoặc hơi chưa đầy), đùi gà.
// - Phím bật/tắt (mặc định J, đổi được trong Điều khiển).
public final class CompanionHud {
    private static final Identifier ID = Soulfellow.id("companion_hud");

    private static final Identifier HEART_CONTAINER = Identifier.withDefaultNamespace("hud/heart/container");
    private static final Identifier HEART_FULL = Identifier.withDefaultNamespace("hud/heart/full");
    private static final Identifier HEART_HALF = Identifier.withDefaultNamespace("hud/heart/half");
    private static final Identifier ABSORB_FULL = Identifier.withDefaultNamespace("hud/heart/absorbing_full");
    private static final Identifier ABSORB_HALF = Identifier.withDefaultNamespace("hud/heart/absorbing_half");
    private static final Identifier FOOD_EMPTY = Identifier.withDefaultNamespace("hud/food_empty");
    private static final Identifier FOOD_HALF = Identifier.withDefaultNamespace("hud/food_half");
    private static final Identifier FOOD_FULL = Identifier.withDefaultNamespace("hud/food_full");
    private static final Identifier ARMOR_EMPTY = Identifier.withDefaultNamespace("hud/armor_empty");
    private static final Identifier ARMOR_HALF = Identifier.withDefaultNamespace("hud/armor_half");
    private static final Identifier ARMOR_FULL = Identifier.withDefaultNamespace("hud/armor_full");
    private static final Identifier AIR = Identifier.withDefaultNamespace("hud/air");
    private static final Identifier AIR_BURSTING = Identifier.withDefaultNamespace("hud/air_bursting");
    private static final Identifier AIR_EMPTY = Identifier.withDefaultNamespace("hud/air_empty");

    private static final int MAX_SHOWN = 3;
    private static final double RANGE = 64.0;
    private static final int ICON = 9;
    private static final int STEP = 8;          // khoảng cách biểu tượng như thanh của người chơi
    private static final int ROW_WIDTH = 10 * STEP + 1;
    private static final int LINE = 10;
    private static final int MARGIN = 4;
    private static final int GAP = 4;

    private static final int WHITE = 0xFFFFFFFF;
    private static final int YELLOW = 0xFFFFDD55;
    private static final int GRAY = 0xFFAAAAAA;
    private static final int AQUA = 0xFF55FFFF;
    private static final int RED = 0xFFFF5555;

    private static boolean visible = true;
    private static KeyMapping toggleKey;

    private CompanionHud() {
    }

    // Gọi một lần trong onInitializeClient của mod.
    public static void register() {
        toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.soulfellow.toggle_hud", InputConstants.Type.KEYBOARD, InputConstants.KEY_J, KeyMapping.Category.MISC));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggleKey.consumeClick()) {
                visible = !visible;
            }
        });
        HudElementRegistry.addLast(ID, CompanionHud::extract);
    }

    private static void extract(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!visible || minecraft.player == null || minecraft.level == null) {
            return;
        }
        UUID me = minecraft.player.getUUID();
        List<SoulfellowEntity> companions = minecraft.level.getEntitiesOfClass(SoulfellowEntity.class,
                minecraft.player.getBoundingBox().inflate(RANGE), c -> c.isAlive() && c.isOwnedByClient(me));
        if (companions.isEmpty()) {
            return;
        }
        companions.sort(Comparator.comparingDouble(c -> c.distanceToSqr(minecraft.player)));
        List<SoulfellowEntity> shown = companions.subList(0, Math.min(MAX_SHOWN, companions.size()));

        int total = 0;
        for (SoulfellowEntity companion : shown) {
            total += height(companion) + GAP;
        }
        int y = Math.max(MARGIN, (graphics.guiHeight() - total) / 2);
        int right = graphics.guiWidth() - MARGIN;
        for (SoulfellowEntity companion : shown) {
            y = extractCompanion(graphics, minecraft.font, companion, right, y) + GAP;
        }
    }

    private static int heartSlots(SoulfellowEntity companion) {
        int maxHearts = Mth.ceil(companion.getMaxHealth() / 2.0F);
        int absorbHearts = Mth.ceil(companion.getSyncedAbsorption() / 2.0F);
        return maxHearts + absorbHearts;
    }

    private static int height(SoulfellowEntity companion) {
        int heartRows = Math.max(1, Mth.ceil(heartSlots(companion) / 10.0F));
        boolean survival = companion.getSyncedThirst() >= 0 || companion.getSyncedBodyTemp() != Integer.MIN_VALUE;
        return LINE + (companion.getArmorValue() > 0 ? LINE : 0) + heartRows * LINE + (showsAir(companion) ? LINE : 0) + LINE
                + (survival ? LINE : 0);
    }

    // A8b: như thanh hơi người chơi — hiện khi đầu ở dưới nước hoặc hơi chưa đầy.
    private static boolean showsAir(SoulfellowEntity companion) {
        return companion.isEyeInFluid(FluidTags.WATER) || companion.getAirSupply() < companion.getMaxAirSupply();
    }

    // Như Gui.getCurrentAirSupplyBubble của game.
    private static int bubbles(int air, int maxAir, int offset) {
        return Mth.ceil((float) ((air + offset) * 10) / maxAir);
    }

    private static int extractCompanion(GuiGraphicsExtractor graphics, Font font, SoulfellowEntity companion, int right, int y) {
        int left = right - ROW_WIDTH;

        // Dòng tên, căn phải; trạng thái đứng trước tên.
        Component name = com.tranquoc.soulfellow.client.render.SoulfellowRenderer.withTitle(companion.getDisplayName(),
                companion.getShownTitleKey());
        int nameX = right - font.width(name);
        graphics.text(font, name, nameX, y, WHITE);
        Component status = null;
        int statusColor = WHITE;
        if (companion.hasStatus(SoulfellowEntity.STATUS_DOWNED)) {
            status = Component.translatable("soulfellow.hud.downed", companion.getSyncedDownedSeconds());
            statusColor = RED;
        } else if (companion.hasStatus(SoulfellowEntity.STATUS_SHELTERED)) {
            status = Component.translatable("soulfellow.hud.hiding");
            statusColor = GRAY;
        } else if (companion.hasStatus(SoulfellowEntity.STATUS_EATING)) {
            status = Component.translatable("soulfellow.hud.eating");
            statusColor = YELLOW;
        } else if (companion.hasStatus(SoulfellowEntity.STATUS_STAYING)) {
            status = Component.translatable("soulfellow.hud.staying");
            statusColor = AQUA;
        }
        if (status != null) {
            graphics.text(font, status, nameX - font.width(status) - 3, y, statusColor);
        }
        y += LINE;

        // Giáp: như người chơi, chỉ hiện khi có.
        int armor = companion.getArmorValue();
        if (armor > 0) {
            for (int i = 0; i < 10; i++) {
                int x = left + i * STEP;
                Identifier sprite = i * 2 + 1 < armor ? ARMOR_FULL : i * 2 + 1 == armor ? ARMOR_HALF : ARMOR_EMPTY;
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, ICON, ICON);
            }
            y += LINE;
        }

        // Tim: tim thường rồi tim vàng (hấp thụ), 10 tim mỗi hàng.
        int maxHearts = Mth.ceil(companion.getMaxHealth() / 2.0F);
        int health = Mth.ceil(companion.getHealth());
        int absorb = Mth.ceil(companion.getSyncedAbsorption());
        int slots = heartSlots(companion);
        for (int i = 0; i < slots; i++) {
            int x = left + (i % 10) * STEP;
            int hy = y + (i / 10) * LINE;
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HEART_CONTAINER, x, hy, ICON, ICON);
            Identifier fill = null;
            if (i < maxHearts) {
                if (i * 2 + 1 < health) {
                    fill = HEART_FULL;
                } else if (i * 2 + 1 == health) {
                    fill = HEART_HALF;
                }
            } else {
                int j = i - maxHearts;
                if (j * 2 + 1 < absorb) {
                    fill = ABSORB_FULL;
                } else if (j * 2 + 1 == absorb) {
                    fill = ABSORB_HALF;
                }
            }
            if (fill != null) {
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, fill, x, hy, ICON, ICON);
            }
        }
        y += Math.max(1, Mth.ceil(slots / 10.0F)) * LINE;

        // Bong bóng hơi: phía trên đùi gà, đầy từ phải sang trái như người chơi; bong bóng sắp mất thì vỡ.
        if (showsAir(companion)) {
            int maxAir = companion.getMaxAirSupply();
            int air = Math.clamp(companion.getAirSupply(), 0, maxAir);
            boolean underwater = companion.isEyeInFluid(FluidTags.WATER);
            int full = bubbles(air, maxAir, -2);
            int popping = bubbles(air, maxAir, 0);
            for (int i = 1; i <= 10; i++) {
                int x = right - (i - 1) * STEP - ICON;
                Identifier sprite;
                if (i <= full) {
                    sprite = AIR;
                } else if (i == popping && underwater) {
                    sprite = AIR_BURSTING;
                } else {
                    sprite = AIR_EMPTY;
                }
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, ICON, ICON);
            }
            y += LINE;
        }

        // Đùi gà: như người chơi, đầy từ phải sang trái.
        int food = companion.getSyncedFood();
        for (int i = 0; i < 10; i++) {
            int x = right - i * STEP - ICON;
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, FOOD_EMPTY, x, y, ICON, ICON);
            if (i * 2 + 1 < food) {
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, FOOD_FULL, x, y, ICON, ICON);
            } else if (i * 2 + 1 == food) {
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, FOOD_HALF, x, y, ICON, ICON);
            }
        }
        y += LINE;

        // Giọt nước (khát) dưới đùi gà, nhiệt kế (thân nhiệt) bên trái hàng giọt nước.
        int thirst = companion.getSyncedThirst();
        int body = companion.getSyncedBodyTemp();
        if (thirst >= 0 || body != Integer.MIN_VALUE) {
            if (thirst >= 0) {
                for (int i = 0; i < 10; i++) {
                    int x = right - i * STEP - ICON;
                    graphics.blitSprite(RenderPipelines.GUI_TEXTURED, THIRST_EMPTY, x, y, ICON, ICON);
                    if (i * 2 + 1 < thirst) {
                        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, THIRST_FULL, x, y, ICON, ICON);
                    } else if (i * 2 + 1 == thirst) {
                        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, THIRST_HALF, x, y, ICON, ICON);
                    }
                }
            }
            if (body != Integer.MIN_VALUE) {
                int index = body <= -90 ? 0 : body <= -50 ? 1 : body < 50 ? 2 : body < 90 ? 3 : 4;
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, THERMO[index], right - 10 * STEP - ICON - 2, y, ICON, ICON);
            }
            y += LINE;
        }
        return y;
    }

    private static final Identifier THIRST_EMPTY = com.tranquoc.soulfellow.Soulfellow.id("hud/thirst_empty");
    private static final Identifier THIRST_HALF = com.tranquoc.soulfellow.Soulfellow.id("hud/thirst_half");
    private static final Identifier THIRST_FULL = com.tranquoc.soulfellow.Soulfellow.id("hud/thirst_full");
    private static final Identifier[] THERMO = {
            com.tranquoc.soulfellow.Soulfellow.id("hud/temperature_freezing"), com.tranquoc.soulfellow.Soulfellow.id("hud/temperature_cold"),
            com.tranquoc.soulfellow.Soulfellow.id("hud/temperature_neutral"), com.tranquoc.soulfellow.Soulfellow.id("hud/temperature_hot"),
            com.tranquoc.soulfellow.Soulfellow.id("hud/temperature_burning")};
}
