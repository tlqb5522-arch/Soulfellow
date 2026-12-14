package com.tranquoc.soulfellow.extras.mixin;

import com.tranquoc.soulfellow.season.Season;
import com.tranquoc.soulfellow.season.SeasonClimate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.WeatherData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Mùa: mưa nắng theo mùa (nhân thời gian chờ / kéo dài vừa bốc thăm), và tuyết / băng do mùa Đông tan dần khi ấm lên.
@Mixin(ServerLevel.class)
public abstract class ServerLevelSeasonMixin {
    @Unique
    private int soulfellow$rainBefore = -1;
    @Unique
    private int soulfellow$thunderBefore = -1;

    @Inject(method = "advanceWeatherCycle", at = @At("HEAD"))
    private void soulfellow$weatherBefore(CallbackInfo ci) {
        ServerLevel self = (ServerLevel) (Object) this;
        WeatherData data = self.getWeatherData();
        soulfellow$rainBefore = data.getRainTime();
        soulfellow$thunderBefore = data.getThunderTime();
    }

    @Inject(method = "advanceWeatherCycle", at = @At("TAIL"))
    private void soulfellow$seasonWeather(CallbackInfo ci) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (self.dimension() != Level.OVERWORLD || !SeasonClimate.weatherEnabled()
                || !self.getGameRules().get(GameRules.ADVANCE_WEATHER)) {
            return;
        }
        WeatherData data = self.getWeatherData();
        Season season = SeasonClimate.season();
        // Vanilla vừa bốc thăm thời gian mới (trước đó là 0): nhân theo mùa. /weather đặt thẳng nên không bị đụng.
        if (soulfellow$rainBefore == 0 && data.getRainTime() > 0) {
            double factor = data.isRaining() ? SeasonClimate.rainDuration(season) : SeasonClimate.rainDelay(season);
            data.setRainTime(SeasonClimate.scale(data.getRainTime(), factor));
        }
        if (soulfellow$thunderBefore == 0 && data.getThunderTime() > 0 && !data.isThundering()) {
            data.setThunderTime(SeasonClimate.scale(data.getThunderTime(), SeasonClimate.thunderDelay(season)));
        }
    }

    @Inject(method = "tickPrecipitation", at = @At("HEAD"))
    private void soulfellow$seasonMelt(BlockPos pos, CallbackInfo ci) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (self.dimension() != Level.OVERWORLD || SeasonClimate.season() == Season.WINTER) {
            return;
        }
        BlockPos top = self.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, pos);
        SeasonClimate.meltAt(self, top, top.below());
    }
}
