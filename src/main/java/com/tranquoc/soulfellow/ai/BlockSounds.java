package com.tranquoc.soulfellow.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockState;

// 26.4: âm thanh khối nằm trong registry BlockSoundSet (thay SoundType). Gom các kiểu phát dùng chung.
public final class BlockSounds {
    private BlockSounds() {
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

    // Khối dùng bộ âm thanh cỏ (cỏ, hoa, dương xỉ...).
    public static boolean isGrass(BlockState state) {
        return state.getSounds().filter(BlockSoundSets.GRASS::equals).isPresent();
    }

    // Phát một tiếng trong bộ âm thanh có sẵn (ví dụ SoundEvents.WOOD.placeSound()).
    public static void play(Level level, BlockPos pos, java.util.Optional<Holder<SoundEvent>> sound, SoundSource source,
            float volume, float pitch) {
        sound.ifPresent(s -> level.playSound(null, pos, s, source, volume, pitch));
    }
}
