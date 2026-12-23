package com.trueseasons.client;

import com.trueseasons.Config;
import com.trueseasons.season.Climate;
import com.trueseasons.season.Noise;
import com.trueseasons.season.SeasonClock;
import com.trueseasons.season.SeasonState;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

public final class SeasonColors {
    private static final int SUMMER_LEAF = 0xFF5BA03A;

    private SeasonColors() {
    }

    /** Wraps the existing colour of every leaf block, including those of other mods. */
    static void wrapLeaves(RegisterColorHandlersEvent.BlockTintSources event) {
        for (Block block : BuiltInRegistries.BLOCK) {
            if (block instanceof LeavesBlock) {
                LeafKind kind = LeafKind.of(block.defaultBlockState());
                List<BlockTintSource> sources = new ArrayList<>(event.getBlockColors().getTintSources(block.defaultBlockState()));
                // Pre-coloured leaves have a tint index in their model but no colour; ours is only for the days they are swapped.
                boolean preColored = sources.isEmpty() || kind.look != LeafKind.Look.TINTED;
                if (sources.isEmpty()) {
                    sources.add(state -> SUMMER_LEAF);
                }
                sources.set(0, new LeafTint(kind, sources.getFirst(), preColored));
                event.register(List.copyOf(sources), block);
            }
        }
    }

    public static int grass(int base, BlockPos pos, int climate) {
        float seasonality = Climate.seasonality(climate);
        if (seasonality <= 0 || !Config.SEASONAL_COLORS.get()) {
            return base;
        }
        SeasonState season = SeasonClock.get();
        float patch = Noise.smooth(pos.getX(), pos.getZ(), 11, 21) - 0.5F;
        // Biomes that are painted in permanent autumn, such as the dappled forest, get to be green for half the year.
        float russet = Math.clamp((ARGB.red(base) - ARGB.green(base) - 20) / 40F, 0F, 1F);
        int color = mix(base, 0xFF79B04A, russet * Math.clamp(season.fresh + season.lush, 0F, 1F) * 0.9F * seasonality);
        color = mix(color, 0xFF9BEA42, season.fresh * (0.50F + patch * 0.25F) * seasonality);
        color = mix(color, 0xFF4C9A2C, season.lush * (0.30F - patch * 0.2F) * seasonality);
        color = mix(color, 0xFFC2B04E, season.golden * (0.40F + patch * 0.6F) * seasonality);
        color = mix(color, 0xFFBFA264, season.dormant * (0.80F + patch * 0.35F) * seasonality);
        return mix(color, 0xFFC9CEC4, Climate.snow(season, climate) * 0.35F);
    }

    /** Dead leaves lying on the ground: brightest as they come down, dark and sodden by spring. */
    public static int dryFoliage(int base, int climate) {
        SeasonState season = SeasonClock.get();
        float seasonality = Config.SEASONAL_COLORS.get() ? Climate.seasonality(climate) : 0;
        int color = mix(base, 0xFFC4762C, season.leafFall * 0.55F * seasonality);
        return mix(color, 0xFF6B5138, season.cold * 0.4F * seasonality);
    }

    public static int water(int base, int climate) {
        SeasonState season = SeasonClock.get();
        float seasonality = Config.SEASONAL_COLORS.get() ? Climate.seasonality(climate) : 0;
        int color = mix(base, 0xFF2F86D8, season.lush * 0.15F * seasonality);
        color = mix(color, 0xFF55705E, season.leafFall * 0.22F * seasonality);
        return mix(color, 0xFF4C6E96, season.cold * 0.38F * seasonality);
    }

    public static int leaves(LeafKind kind, int base, BlockPos pos, int climate) {
        float seasonality = Climate.seasonality(climate);
        if (seasonality <= 0 || !Config.SEASONAL_COLORS.get()) {
            return base;
        }
        SeasonState season = SeasonClock.get();
        if (kind.isEvergreen()) {
            int color = mix(base, 0xFF8CC63F, season.fresh * 0.12F * seasonality);
            color = mix(color, 0xFF6E8B7C, season.cold * 0.22F * seasonality);
            return mix(color, 0xFFE4ECEE, Climate.snow(season, climate) * 0.18F);
        }
        int color = mix(base, 0xFFB4F25A, season.fresh * 0.68F * seasonality);
        color = mix(color, 0xFF3F8A28, season.lush * 0.25F * seasonality);
        if (season.autumn > 0) {
            float tree = LeafKind.treeNoise(pos);
            float leaf = Noise.unit(pos, 31);
            // Trees start at different times; within a tree the outer blocks flicker between neighbouring shades.
            float turn = Math.clamp(season.autumn * 1.9F - tree * 0.7F - leaf * 0.2F, 0F, 1F) * seasonality;
            float shade = Math.clamp(season.autumn * 0.75F + (tree - 0.5F) * 0.7F + (leaf - 0.5F) * 0.35F, 0F, 1F) * 2;
            int target = shade < 1 ? mix(kind.palette[0], kind.palette[1], shade) : mix(kind.palette[1], kind.palette[2], shade - 1);
            color = mix(color, ARGB.opaque(target), turn);
        }
        return mix(color, 0xFF9A6A42, season.cold * 0.55F * seasonality);
    }

    public static int mix(int from, int to, float amount) {
        return ARGB.srgbLerp(Math.clamp(amount, 0F, 1F), ARGB.opaque(from), ARGB.opaque(to));
    }

    private record LeafTint(LeafKind kind, BlockTintSource base, boolean preColored) implements BlockTintSource {
        @Override
        public int color(BlockState state) {
            return preColored ? -1 : base.color(state);
        }

        @Override
        public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
            int climate = Climate.sample(level, pos);
            return preColored && !kind.isSwapped(pos, climate) ? -1 : leaves(kind, base.colorInWorld(state, level, pos), pos, climate);
        }

        @Override
        public int colorAsTerrainParticle(BlockState state, BlockAndTintGetter level, BlockPos pos) {
            return kind.isBare(state, pos, Climate.sample(level, pos)) ? -1 : colorInWorld(state, level, pos);
        }

        @Override
        public Set<Property<?>> relevantProperties() {
            return base.relevantProperties();
        }
    }
}
