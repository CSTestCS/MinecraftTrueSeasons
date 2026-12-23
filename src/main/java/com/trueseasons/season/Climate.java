package com.trueseasons.season;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.biome.Biome;

/**
 * How strongly a place feels the seasons. Jungles, deserts and savannas barely change; temperate and cold biomes get the
 * full year.
 *
 * <p>The answer is packed into a colour and served by a {@link ColorResolver}, so Minecraft's own biome tint cache makes
 * it cheap, smooth across biome borders and safe to read while building chunks.
 */
public final class Climate {
    public static final ColorResolver RESOLVER = (biome, x, z) -> {
        float temperature = biome.getBaseTemperature();
        int seasonality = Math.round(seasonality(biome) * 255);
        int warmth = Math.round(Math.clamp((temperature + 1) / 3.5F, 0F, 1F) * 255);
        return ARGB.color(seasonality, warmth, 0);
    };

    private Climate() {
    }

    public static float seasonality(Biome biome) {
        return biome.hasPrecipitation() ? Math.clamp((0.93F - biome.getBaseTemperature()) / 0.12F, 0F, 1F) : 0;
    }

    public static int sample(BlockAndTintGetter level, BlockPos pos) {
        return level == BlockAndTintGetter.EMPTY ? 0 : level.getBlockTint(pos, RESOLVER);
    }

    public static float seasonality(int sample) {
        return ARGB.red(sample) / 255F;
    }

    public static float temperature(int sample) {
        return ARGB.green(sample) / 255F * 3.5F - 1;
    }

    /** Snow arrives sooner and lies deeper where it is already cold. */
    public static float snow(SeasonState state, int sample) {
        float boost = 1.45F - 0.55F * Math.clamp(temperature(sample), 0F, 1F);
        return Math.clamp(state.snow * seasonality(sample) * boost, 0F, 1F);
    }
}
