package com.trueseasons.client.fx;

import com.trueseasons.season.Season;
import com.trueseasons.season.SeasonState;
import net.minecraft.util.Mth;

/** One wind for the whole world, so that leaves, snow and sound all move together. */
public final class Wind {
    public static double x;
    public static double z;
    /** 0 for still air, about 1 at the height of a gust. */
    public static float gust;

    private Wind() {
    }

    static void tick(long time, SeasonState season, float rain, float thunder) {
        float strength = 0.25F * season.weight(Season.SPRING) + 0.12F * season.weight(Season.SUMMER) + 0.55F * season.weight(Season.AUTUMN)
            + 0.4F * season.weight(Season.WINTER) + rain * 0.35F + thunder * 0.6F;
        // Sines with unrelated periods: gusts swell and die away without an obvious rhythm.
        float swell = Mth.sin(time * 0.0113F) + Mth.sin(time * 0.0271F + 2) * 0.7F + Mth.sin(time * 0.0047F + 5) * 0.8F;
        gust = Math.clamp(swell * 0.4F, 0F, 1F) * Math.min(1, strength * 1.6F);
        float angle = time * 0.00021F + Mth.sin(time * 0.0019F) * 0.6F;
        double speed = 0.02 * strength + 0.16 * gust;
        x = Math.cos(angle) * speed;
        z = Math.sin(angle) * speed;
    }
}
