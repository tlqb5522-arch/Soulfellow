package com.tranquoc.soulfellow.registry;

import com.tranquoc.soulfellow.Soulfellow;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

// Âm thanh riêng của mod (file .ogg ở assets/soulfellow/sounds/, khai báo trong assets/soulfellow/sounds.json).
public final class ModSounds {
    public static final SoundEvent TORNADO = register("weather.tornado"); // gió lốc gầm
    public static final SoundEvent WIND = register("weather.wind");       // gió rít (bão cát, bão tuyết)
    public static final SoundEvent HAIL = register("weather.hail");       // mưa đá lộp độp
    public static final SoundEvent BREEZE = register("weather.breeze");   // gió thoảng
    public static final SoundEvent METEOR = register("weather.meteor");   // thiên thạch rơi (rít)
    public static final SoundEvent METEOR_IMPACT = register("weather.meteor_impact"); // thiên thạch nổ khi chạm đất
    // Bi đông bằng đồng: dùng lại tiếng của game, đổi độ cao cho ra tiếng bình kim loại (gói tài nguyên thay được).
    public static final SoundEvent CANTEEN_OPEN = register("item.canteen.open");   // nắp kêu lách cách
    public static final SoundEvent CANTEEN_SLOSH = register("item.canteen.slosh"); // nước óc ách trong bình
    public static final SoundEvent CANTEEN_DRINK = register("item.canteen.drink"); // một hớp, trầm và rỗng hơn uống chai
    public static final SoundEvent CANTEEN_FILL = register("item.canteen.fill");   // nước chảy vào bình kim loại

    private ModSounds() {}

    private static SoundEvent register(String name) {
        Identifier id = Soulfellow.id(name);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    public static void init() {
        // Nạp lớp để đăng ký.
    }
}
