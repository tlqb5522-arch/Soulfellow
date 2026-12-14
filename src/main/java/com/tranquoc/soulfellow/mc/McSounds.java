package com.tranquoc.soulfellow.mc;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

// [Tương thích - bản 26.4] Âm thanh khối. 26.3: SoundType; 26.4: BlockSoundSet (registry), tiếng là Optional<Holder>.
public final class McSounds {
    public enum Kind { PLACE, BREAK, HIT }

    // Bộ âm thanh dùng cho khối của mod.
    public enum SetName { WOOD, POLISHED_DEEPSLATE }

    private McSounds() {
    }

    // Tiếng gõ khi đang đào, giống người chơi.
    public static void playHit(Level level, BlockPos pos, BlockState state) {
        BlockSoundSet set = state.getSounds(level);
        set.hitSound().ifPresent(sound -> level.playSound(null, pos, sound, SoundSource.BLOCKS,
                (set.volume() + 1.0F) / 8.0F, set.pitch() * 0.5F));
    }

    // Tiếng đặt khối, cùng công thức với BlockItem.
    public static void playPlace(Level level, BlockPos pos, BlockState state) {
        BlockSoundSet set = state.getSounds(level);
        set.placeSound().ifPresent(sound -> level.playSound(null, pos, sound, SoundSource.BLOCKS,
                (set.volume() + 1.0F) / 2.0F, set.pitch() * 0.8F));
    }

    // Phát tiếng đặt / vỡ / gõ của chính khối `state`, âm lượng và cao độ tự chọn.
    public static void play(Level level, BlockPos pos, BlockState state, Kind kind, SoundSource source, float volume, float pitch) {
        of(state.getSounds(level), kind).ifPresent(sound -> level.playSound(null, pos, sound, source, volume, pitch));
    }

    public static void woodPlace(Level level, BlockPos pos, SoundSource source, float volume, float pitch) {
        SoundEvents.WOOD.placeSound().ifPresent(sound -> level.playSound(null, pos, sound, source, volume, pitch));
    }

    public static void woodBreak(Level level, BlockPos pos, SoundSource source, float volume, float pitch) {
        SoundEvents.WOOD.breakSound().ifPresent(sound -> level.playSound(null, pos, sound, source, volume, pitch));
    }

    public static void woolBreak(Level level, double x, double y, double z, SoundSource source, float volume, float pitch) {
        SoundEvents.WOOL.breakSound().ifPresent(sound -> level.playSound(null, x, y, z, sound, source, volume, pitch));
    }

    public static void snowHit(Level level, BlockPos pos, SoundSource source, float volume, float pitch) {
        Blocks.SNOW_BLOCK.defaultBlockState().getSounds(level).hitSound()
                .ifPresent(sound -> level.playSound(null, pos, sound, source, volume, pitch));
    }

    // Khối dùng bộ âm thanh cỏ (cỏ, hoa, dương xỉ...).
    public static boolean isGrass(BlockState state) {
        return state.getSounds().filter(BlockSoundSets.GRASS::equals).isPresent();
    }

    // Gắn bộ âm thanh cho khối của mod (ModBlocks).
    public static BlockBehaviour.Properties sound(BlockBehaviour.Properties properties, SetName set) {
        return properties.sound(switch (set) {
            case WOOD -> BlockSoundSets.WOOD;
            case POLISHED_DEEPSLATE -> BlockSoundSets.POLISHED_DEEPSLATE;
        });
    }

    private static Optional<Holder<SoundEvent>> of(BlockSoundSet set, Kind kind) {
        return switch (kind) {
            case PLACE -> set.placeSound();
            case BREAK -> set.breakSound();
            case HIT -> set.hitSound();
        };
    }
}
