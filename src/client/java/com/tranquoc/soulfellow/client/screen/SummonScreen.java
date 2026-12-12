package com.tranquoc.soulfellow.client.screen;

import com.tranquoc.soulfellow.entity.DefaultSkin;
import com.tranquoc.soulfellow.entity.Gender;
import com.tranquoc.soulfellow.entity.PronounPair;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.item.BondBraceletItem;
import com.tranquoc.soulfellow.network.SummonRequestPayload;
import com.tranquoc.soulfellow.registry.ModEntities;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.social.EntityPortraitWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;

// Màn hình Gọi Companion lần đầu. Mọi lựa chọn được server kiểm tra lại khi nhận.
public class SummonScreen extends Screen {

    private static final int PANEL_W = 300;
    private static final int PANEL_H = 200;
    private static final int RANDOM_NAME_COUNT = 40;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GRAY = 0xFFA0A0A0;

    private final boolean mainHand;
    private final RandomSource random = RandomSource.create();

    // Lựa chọn hiện tại, giữ qua các lần dựng lại giao diện (đổi cỡ cửa sổ).
    private Gender gender = null;
    private PronounPair pronouns = PronounPair.AUTO; // mặc định theo tính cách
    private String name = "";
    private DefaultSkin skin;

    private SoulfellowEntity preview;
    private Button maleButton;
    private Button femaleButton;
    private Button pronounButton;
    private Button confirmButton;
    private EditBox nameBox;

    public SummonScreen(boolean mainHand) {
        super(Component.translatable("soulfellow.summon.title"));
        this.mainHand = mainHand;
        this.skin = DefaultSkin.random(random);
    }

    @Override
    protected void init() {
        int left = (this.width - PANEL_W) / 2;
        int top = (this.height - PANEL_H) / 2;
        int cx = left + 120; // cột điều khiển bên phải

        // Hình xem trước: một Companion chỉ tồn tại ở client, không thêm vào thế giới.
        if (preview == null && this.minecraft.level != null) {
            preview = ModEntities.SOULFELLOW.create(this.minecraft.level, EntitySpawnReason.LOAD);
            if (preview != null) {
                // Entity xem trước không được thêm vào thế giới nên phải tự gán ID.
                // Dùng số âm để không trùng với entity thật nào.
                preview.setId(-4242);
            }
        }
        if (preview != null) {
            preview.setSkin(skin);
        }

        // Giới tính (bắt buộc)
        maleButton = this.addRenderableWidget(Button.builder(Component.translatable("soulfellow.summon.male"), b -> selectGender(Gender.MALE))
                .bounds(cx, top + 32, 55, 20).build());
        femaleButton = this.addRenderableWidget(Button.builder(Component.translatable("soulfellow.summon.female"), b -> selectGender(Gender.FEMALE))
                .bounds(cx + 58, top + 32, 55, 20).build());
        this.addRenderableWidget(Button.builder(Component.translatable("soulfellow.summon.random"),
                        b -> selectGender(random.nextBoolean() ? Gender.MALE : Gender.FEMALE))
                .bounds(cx + 116, top + 32, 54, 20).build());

        // Cặp xưng hô (chỉ dùng khi Companion nói tiếng Việt)
        pronounButton = this.addRenderableWidget(Button.builder(Component.empty(), b -> cyclePronouns())
                .bounds(cx, top + 58, 170, 20).build());

        // Tên
        nameBox = new EditBox(this.font, cx, top + 96, 112, 20, Component.translatable("soulfellow.summon.name"));
        nameBox.setMaxLength(BondBraceletItem.MAX_NAME_LENGTH);
        nameBox.setValue(name);
        nameBox.setHint(Component.literal("Soulfellow"));
        nameBox.setResponder(value -> this.name = value);
        this.addRenderableWidget(nameBox);
        this.addRenderableWidget(Button.builder(Component.translatable("soulfellow.summon.random"), b -> randomName())
                .bounds(cx + 116, top + 96, 54, 20).build());

        // Ngoại hình
        this.addRenderableWidget(Button.builder(Component.translatable("soulfellow.summon.reroll_skin"), b -> rerollSkin())
                .bounds(cx, top + 134, 170, 20).build());

        // Xác nhận / Hủy
        confirmButton = this.addRenderableWidget(Button.builder(Component.translatable("soulfellow.summon.confirm"), b -> confirm())
                .bounds(cx, top + 170, 83, 20).build());
        this.addRenderableWidget(Button.builder(Component.translatable("soulfellow.summon.cancel"), b -> this.onClose())
                .bounds(cx + 87, top + 170, 83, 20).build());

        updateLabels();
    }

    private void selectGender(Gender chosen) {
        this.gender = chosen;
        updateLabels();
    }

    private void cyclePronouns() {
        PronounPair[] all = PronounPair.values();
        this.pronouns = all[(pronouns.ordinal() + 1) % all.length];
        updateLabels();
    }

    private void randomName() {
        int i = random.nextInt(RANDOM_NAME_COUNT);
        nameBox.setValue(Component.translatable("soulfellow.random_name." + i).getString());
    }

    private void rerollSkin() {
        DefaultSkin next = skin;
        while (next == skin) {
            next = DefaultSkin.random(random);
        }
        skin = next;
        if (preview != null) {
            preview.setSkin(skin);
        }
    }

    private void updateLabels() {
        maleButton.setMessage(genderLabel(Gender.MALE, "soulfellow.summon.male"));
        femaleButton.setMessage(genderLabel(Gender.FEMALE, "soulfellow.summon.female"));
        pronounButton.setMessage(Component.translatable("soulfellow.summon.pronouns", pronounLabel()));
        confirmButton.active = gender != null;
    }

    // Nút giới tính đang chọn hiện dạng "> Nam <".
    private Component genderLabel(Gender value, String key) {
        Component label = Component.translatable(key);
        return gender == value ? Component.translatable("soulfellow.summon.selected", label) : label;
    }

    private Component pronounLabel() {
        String key = switch (pronouns) {
            case AUTO -> "auto";
            case MINH_BAN -> "minh_ban";
            case TOI_BAN -> "toi_ban";
            case TAO_MAY -> "tao_may";
            case TO_CAU -> "to_cau";
            case EM_ANH_CHI -> "em_anh_chi";
            case ANH_CHI_EM -> gender == Gender.FEMALE ? "anh_chi_em.female" : gender == Gender.MALE ? "anh_chi_em.male" : "anh_chi_em.any";
        };
        return Component.translatable("soulfellow.summon.pronoun." + key);
    }

    private void confirm() {
        if (gender == null) {
            return;
        }
        ClientPlayNetworking.send(new SummonRequestPayload(mainHand, gender.name(), pronouns.name(), name, skin.name()));
        this.onClose();
    }

    @Override
    public void extractRenderState(final GuiGraphicsExtractor graphics) {
        int left = (this.width - PANEL_W) / 2;
        int top = (this.height - PANEL_H) / 2;
        int cx = left + 120;

        // Khung nền
        graphics.fill(left, top, left + PANEL_W, top + PANEL_H, 0xE0101010);

        // Tiêu đề và nhãn
        graphics.text(this.font, this.title, left + (PANEL_W - this.font.width(this.title)) / 2, top + 8, WHITE, true);
        graphics.text(this.font, Component.translatable("soulfellow.summon.gender_required"), cx, top + 22, GRAY, false);
        graphics.text(this.font, Component.translatable("soulfellow.summon.name"), cx, top + 86, GRAY, false);
        graphics.text(this.font, Component.translatable("soulfellow.summon.appearance", skin.displayName()), cx, top + 124, GRAY, false);

        // Nút, ô nhập
        super.extractRenderState(graphics);

        // Xem trước 3D, xoay theo chuột như trong túi đồ
        if (preview != null) {
            // 26.4: hàm chuyển sang EntityPortraitWidget và tự lấy vị trí chuột.
            EntityPortraitWidget.extractEntityInInventoryFollowsMouse(graphics,
                    left + 10, top + 25, left + 110, top + 190, 60.0F, 0.0625F, preview);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean isInGameUi() {
        return true;
    }
}