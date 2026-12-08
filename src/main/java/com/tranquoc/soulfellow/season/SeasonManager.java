package com.tranquoc.soulfellow.season;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * World calendar for Soulfellow.
 *
 * Uses the Overworld clock so the same calendar can be read by the server
 * farming logic and the client HUD/tooltip.
 */
public final class SeasonManager {
    public static final long TICKS_PER_DAY = 24_000L;
    public static final int DAYS_PER_SEASON = 24;
    public static final int DAYS_PER_YEAR = DAYS_PER_SEASON * 4;

    private SeasonManager() {}

    public static long worldDay(Level level) {
        return Math.floorDiv(level.getOverworldClockTime(), TICKS_PER_DAY);
    }

    public static long worldDay(ServerLevel level) {
        return worldDay((Level) level);
    }

    public static int dayOfYear(long worldDay) {
        return (int) Math.floorMod(worldDay, DAYS_PER_YEAR);
    }

    public static Season seasonForDay(long worldDay) {
        return Season.values()[dayOfYear(worldDay) / DAYS_PER_SEASON];
    }

    public static Season currentSeason(Level level) {
        return seasonForDay(worldDay(level));
    }

    public static Season currentSeason(ServerLevel level) {
        return currentSeason((Level) level);
    }

    /** 1-based day within the current season. */
    public static int dayOfSeason(Level level) {
        return dayOfYear(worldDay(level)) % DAYS_PER_SEASON + 1;
    }

    public static int dayOfSeason(ServerLevel level) {
        return dayOfSeason((Level) level);
    }

    public static long year(Level level) {
        return Math.floorDiv(worldDay(level), DAYS_PER_YEAR) + 1L;
    }

    public static long year(ServerLevel level) {
        return year((Level) level);
    }
}
