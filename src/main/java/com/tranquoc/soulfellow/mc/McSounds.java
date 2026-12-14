package com.tranquoc.soulfellow.mc;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

// [Tương thích - bản 26.3] Âm thanh khối. 26.3: SoundType; 26.4: BlockSoundSet.
public final class McSounds {
    public enum Kind { PLACE, BREAK, HIT }

    // Bộ âm thanh dùng cho khối của mod.
    public enum SetName { WOOD, POLISHED_DEEPSLATE }

    private McSounds() {
    }

    // Tiếng gõ khi đang đào, giống người chơi.
    public static void playHit(Level level, BlockPos pos, BlockState state) {
        SoundType sound = state.getSoundType();
        level.playSound(null, pos, sound.getHitSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0F) / 8.0F,
                sound.getPitch() * 0.5F);
    }

    // Tiếng đặt khối, cùng công thức với BlockItem.
    public static void playPlace(Level level, BlockPos pos, BlockState state) {
        SoundType sound = state.getSoundType();
        level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0F) / 2.0F,
                sound.getPitch() * 0.8F);
    }

    // Phát tiếng đặt / vỡ / gõ của chính khối `state`, âm lượng và cao độ tự chọn.
    public static void play(Level level, BlockPos pos, BlockState state, Kind kind, SoundSource source, float volume, float pitch) {
        level.playSound(null, pos, of(state.getSoundType(), kind), source, volume, pitch);
    }

    public static void woodPlace(Level level, BlockPos pos, SoundSource source, float volume, float pitch) {
        level.playSound(null, pos, SoundEvents.WOOD_PLACE, source, volume, pitch);
    }

    public static void woodBreak(Level level, BlockPos pos, SoundSource source, float volume, float pitch) {
        level.playSound(null, pos, SoundEvents.WOOD_BREAK, source, volume, pitch);
    }

    public static void woolBreak(Level level, double x, double y, double z, SoundSource source, float volume, float pitch) {
        level.playSound(null, x, y, z, SoundEvents.WOOL_BREAK, source, volume, pitch);
    }

    public static void snowHit(Level level, BlockPos pos, SoundSource source, float volume, float pitch) {
        level.playSound(null, pos, SoundEvents.SNOW_HIT, source, volume, pitch);
    }

    // Khối dùng bộ âm thanh cỏ (cỏ, hoa, dương xỉ...).
    public static boolean isGrass(BlockState state) {
        return state.getSoundType() == SoundType.GRASS;
    }

    // Gắn bộ âm thanh cho khối của mod (ModBlocks).
    public static BlockBehaviour.Properties sound(BlockBehaviour.Properties properties, SetName set) {
        return properties.sound(switch (set) {
            case WOOD -> SoundType.WOOD;
            case POLISHED_DEEPSLATE -> SoundType.POLISHED_DEEPSLATE;
        });
    }

    private static SoundEvent of(SoundType sound, Kind kind) {
        return switch (kind) {
            case PLACE -> sound.getPlaceSound();
            case BREAK -> sound.getBreakSound();
            case HIT -> sound.getHitSound();
        };
    }
}
