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

    private ModSounds() {}

    private static SoundEvent register(String name) {
        Identifier id = Soulfellow.id(name);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    public static void init() {
        // Nạp lớp để đăng ký.
    }
}
