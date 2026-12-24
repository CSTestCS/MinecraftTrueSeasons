package com.trueseasons.client.world;

import com.trueseasons.Config;
import com.trueseasons.client.LeafKind;
import com.trueseasons.season.Climate;
import com.trueseasons.season.Noise;
import com.trueseasons.season.SeasonClock;
import com.trueseasons.season.SeasonState;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockQuadOutput;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeafLitterBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.client.event.AddSectionGeometryEvent;

/**
 * Snow, icicles, fallen leaves and meadow flowers, added to chunk meshes on top of whatever blocks are really there.
 * Purely visual: no block changes, and anything a player needs to see (redstone, rails, torches) is left uncovered.
 */
public final class GroundCover {
    private static final int CANOPY_SEARCH = 12;

    private GroundCover() {
    }

    public static void onAddSectionGeometry(AddSectionGeometryEvent event) {
        SeasonState season = SeasonClock.get();
        boolean snow = Config.SNOW_COVER.get() && season.snow > 0;
        boolean details = Config.GROUND_DETAILS.get() && (season.litter > 0 || season.flowers > 0);
        if (!snow && !details || !event.getLevel().dimensionType().hasSkyLight()) {
            return;
        }
        // Copied because the game moves this position when it reuses the section, possibly before the workers get to it.
        BlockPos origin = event.getSectionOrigin().immutable();
        if (origin.getY() + 24 < lowestSurface(event, origin)) {
            return;
        }
        event.addRenderer(context -> render(context, origin, season, snow, details));
    }

    /** Deep sections cannot see the sky, so skip scanning them. */
    private static int lowestSurface(AddSectionGeometryEvent event, BlockPos origin) {
        var chunk = event.getLevel().getChunk(SectionPos.blockToSectionCoord(origin.getX()), SectionPos.blockToSectionCoord(origin.getZ()));
        int lowest = Integer.MAX_VALUE;
        for (int x = 0; x < 16; x += 3) {
            for (int z = 0; z < 16; z += 3) {
                lowest = Math.min(lowest, chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z));
            }
        }
        return lowest;
    }

    private static void render(AddSectionGeometryEvent.SectionRenderingContext context, BlockPos origin, SeasonState season, boolean snow, boolean details) {
        Decorations models = Decorations.get();
        if (models == null) {
            return;
        }
        boolean layered = Config.SNOW_STYLE.get() == Config.SnowStyle.LAYER;
        BlockAndTintGetter region = context.getRegion();
        Painter painter = new Painter(context.getBlockRenderer(), region,
            (x, y, z, quad, instance) -> context.getOrCreateChunkBuffer(quad.materialInfo().layer()).addQuad(x, y, z, quad, instance));
        BlockPos.MutableBlockPos above = new BlockPos.MutableBlockPos();
        for (BlockPos pos : BlockPos.betweenClosed(origin, origin.offset(15, 15, 15))) {
            BlockState state = region.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }
            above.setWithOffset(pos, Direction.UP);
            BlockState aboveState = region.getBlockState(above);
            boolean covered = false;
            if (snow && !layered) {
                int level = dustingLevel(region, pos, state, aboveState, season);
                if (level >= 0) {
                    renderDusting(painter, models, pos, state, level, season);
                    covered = level > 1;
                }
            }
            if (isOpen(aboveState) && isGround(region, pos, state)) {
                int climate = Climate.sample(region, above);
                if (Climate.seasonality(climate) > 0) {
                    if (snow && layered && isSnowy(region, pos, state, season, climate)) {
                        covered = true;
                        renderSnow(painter, models, pos, season, climate);
                    }
                    if (details && !(aboveState.getBlock() instanceof LeafLitterBlock)) {
                        if (!covered && season.litter > 0) {
                            renderLitter(painter, models, pos, state, season, climate);
                        }
                        if (season.flowers > 0 && aboveState.isAir() && state.is(Blocks.GRASS_BLOCK)) {
                            renderFlowers(painter, models, pos, season, climate);
                        }
                    }
                }
            }
            if (snow && season.snow > 0.4F) {
                renderIcicles(painter, models, pos, state, season);
            }
        }
    }

    private static boolean isOpen(BlockState above) {
        return above.isAir() || above.getBlock() instanceof VegetationBlock && above.getFluidState().isEmpty();
    }

    private static boolean isGround(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        if (state.getLightEmission(level, pos) > 0 || state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.POWDER_SNOW)) {
            return false;
        }
        LeafKind leaves = LeafKind.of(state);
        return leaves != null ? !LeafKind.isBare(level, pos, state) : state.isFaceSturdy(EmptyBlockGetter.INSTANCE, pos, Direction.UP);
    }

    private static boolean isSnowy(BlockAndTintGetter level, BlockPos pos, BlockState state, SeasonState season, int climate) {
        float amount = Climate.snow(season, climate);
        if (amount <= 0) {
            return false;
        }
        // Drifts first: broad patches that join up as winter deepens, with ragged edges.
        float cover = Noise.smooth(pos.getX(), pos.getZ(), 7, 61) * 0.75F + Noise.unit(pos, 62) * 0.2F;
        if (cover > amount * 1.08F) {
            return false;
        }
        return isExposed(level, pos);
    }

    private static boolean isExposed(BlockAndTintGetter level, BlockPos pos) {
        BlockPos above = pos.above();
        int sky = level.getBrightness(LightLayer.SKY, above);
        // Bare crowns let snow through; evergreen shade, porches and torchlight keep the ground clear.
        return sky >= 10 && level.getBrightness(LightLayer.BLOCK, above) < 11 - (int) (Noise.unit(pos, 63) * 2);
    }

    /** For footsteps and particles: would the block at {@code pos} be drawn with snow on top? */
    public static boolean isSnowCovered(BlockAndTintGetter level, BlockPos pos) {
        SeasonState season = SeasonClock.get();
        BlockState state = level.getBlockState(pos);
        if (!Config.SNOW_COVER.get() || season.snow <= 0 || state.isAir()) {
            return false;
        }
        if (Config.SNOW_STYLE.get() == Config.SnowStyle.DUSTING) {
            return dustingLevel(level, pos, state, level.getBlockState(pos.above()), season) > 0;
        }
        return isOpen(level.getBlockState(pos.above())) && isGround(level, pos, state)
            && isSnowy(level, pos, state, season, Climate.sample(level, pos));
    }

    /** For footsteps and particles: are there fallen leaves on the block at {@code pos}? */
    public static boolean isLitterCovered(BlockAndTintGetter level, BlockPos pos) {
        SeasonState season = SeasonClock.get();
        BlockState state = level.getBlockState(pos);
        return Config.GROUND_DETAILS.get() && season.litter > 0 && !state.isAir() && isOpen(level.getBlockState(pos.above())) && isGround(level, pos, state)
            && LeafKind.of(state) == null && canopyAbove(level, pos) != null
            && Noise.unit(pos, 64) < season.litter * Climate.seasonality(Climate.sample(level, pos));
    }

    private static void renderSnow(Painter painter, Decorations models, BlockPos pos, SeasonState season, int climate) {
        BlockAndTintGetter level = painter.level;
        int openSides = 0;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos next = pos.relative(side);
            BlockState nextState = level.getBlockState(next);
            BlockState nextAbove = level.getBlockState(next.above());
            boolean hidden = nextAbove.isSolidRender() || nextAbove.is(Blocks.SNOW)
                || !nextState.isAir() && isOpen(nextAbove) && isGround(level, next, nextState) && isSnowy(level, next, nextState, season, climate);
            if (!hidden) {
                openSides |= 1 << side.get2DDataValue();
            }
        }
        painter.onTop(pos, models.snow(Climate.snow(season, climate) > 0.7F, openSides));
    }

    /**
     * Heavier and lighter patches, a few blocks across, that thicken as snow builds up. Unlike the thick layer this fits any
     * model, so it only leaves out what glows, is under water, or is snow already.
     *
     * @return which level of {@link SnowMasks} to use, or -1 for none
     */
    private static int dustingLevel(BlockAndTintGetter level, BlockPos pos, BlockState state, BlockState above, SeasonState season) {
        if (LeafKind.isBare(level, pos, state)) {
            // Light still dims inside a crown as if it had leaves, so be generous.
            float amount = snowiness(level, pos, season);
            return amount <= 0 || level.getBrightness(LightLayer.SKY, pos) < 6 ? -1 : maskLevel(pos, amount);
        }
        if (!above.getFluidState().isEmpty() || !state.getFluidState().isEmpty() || state.is(Blocks.REDSTONE_WIRE)
            || state.is(Blocks.SNOW) || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.POWDER_SNOW)
            || state.getBlock() instanceof VegetationBlock && !state.is(Blocks.LILY_PAD)
            || above.is(Blocks.SNOW) || above.isFaceSturdy(EmptyBlockGetter.INSTANCE, pos, Direction.DOWN)
            || LeafKind.of(above) != null && !LeafKind.isBare(level, pos.above(), above)) {
            return -1;
        }
        float amount = snowiness(level, pos, season);
        if (amount <= 0 || state.getLightEmission(level, pos) > 0 || !isExposed(level, pos)) {
            return -1;
        }
        return maskLevel(pos, amount);
    }

    private static int maskLevel(BlockPos pos, float amount) {
        float depth = amount * 0.95F + (Noise.smooth(pos.getX(), pos.getZ(), 4.5F, 67) - 0.5F) * 0.7F + (Noise.unit(pos, 68) - 0.5F) * 0.14F;
        return depth < 0 ? -1 : Math.min((int) (depth * SnowMasks.LEVELS), SnowMasks.LEVELS - 1);
    }

    private static float snowiness(BlockAndTintGetter level, BlockPos pos, SeasonState season) {
        return Climate.snow(season, Climate.sample(level, pos)) * SnowDepth.get();
    }

    private static void renderDusting(Painter painter, Decorations models, BlockPos pos, BlockState state, int level, SeasonState season) {
        int opacity = Math.round((0.2F + 0.45F * snowiness(painter.level, pos, season)) * SnowDusting.OPACITY_STEPS);
        // A copy, because models may hold on to the position they are given.
        BlockStateModel dusting = models.dusting.on(painter.level, pos.immutable(), state, level, opacity);
        if (dusting != null) {
            painter.over(pos, state, dusting);
        }
    }

    private static void renderLitter(Painter painter, Decorations models, BlockPos pos, BlockState state, SeasonState season, int climate) {
        float chance = season.litter * Climate.seasonality(climate);
        float roll = Noise.unit(pos, 64);
        if (roll >= chance || LeafKind.of(state) != null) {
            return;
        }
        LeafKind tree = canopyAbove(painter.level, pos);
        if (tree == null) {
            // A few leaves always blow out into the open.
            if (roll > chance * 0.05F || !state.is(Blocks.GRASS_BLOCK)) {
                return;
            }
            tree = LeafKind.of(Blocks.OAK_LEAVES.defaultBlockState());
        }
        int shade = (int) (Noise.unit(pos, 65) * 2.999F);
        int color = tree.palette[Math.max(shade, season.day > 262 ? 2 : 0)];
        int density = roll < chance * 0.05F ? 0 : roll > chance * 0.55F ? 1 : 2;
        painter.onTop(pos, models.litter(density, Noise.hash(pos, 66) >>> 8 & 3, color));
    }

    private static @org.jspecify.annotations.Nullable LeafKind canopyAbove(BlockAndTintGetter level, BlockPos pos) {
        BlockPos.MutableBlockPos cursor = pos.mutable().move(0, 1, 0);
        for (int i = 0; i < CANOPY_SEARCH; i++) {
            BlockState state = level.getBlockState(cursor.move(0, 1, 0));
            LeafKind kind = LeafKind.of(state);
            if (kind != null) {
                return kind.isEvergreen() ? null : kind;
            }
            if (state.isSolidRender()) {
                return null;
            }
        }
        return null;
    }

    private static void renderFlowers(Painter painter, Decorations models, BlockPos pos, SeasonState season, int climate) {
        // Flowers grow in drifts of one or two kinds rather than being sprinkled evenly.
        float drift = Noise.smooth(pos.getX(), pos.getZ(), 9, 71);
        if (drift < 0.45F || Noise.unit(pos, 72) > season.flowers * Climate.seasonality(climate) * (drift - 0.4F) * 0.6F
            || painter.level.getBrightness(LightLayer.SKY, pos.above()) < 11) {
            return;
        }
        float bloom = Math.clamp(season.day / 24F, 0F, Decorations.FLOWERS - 1.01F);
        int kind = Math.min(Decorations.FLOWERS - 1, (int) bloom + (Noise.smooth(pos.getX(), pos.getZ(), 14, 73) < bloom % 1 ? 1 : 0));
        painter.onTop(pos, models.flower(kind, (Noise.hash(pos, 74) >>> 8) % Decorations.FLOWER_SPOTS));
    }

    private static void renderIcicles(Painter painter, Decorations models, BlockPos pos, BlockState state, SeasonState season) {
        if (!state.isSolidRender() || Noise.unit(pos, 81) > (season.snow - 0.3F) * 0.75F) {
            return;
        }
        BlockAndTintGetter level = painter.level;
        BlockPos below = pos.below();
        if (!level.getBlockState(below).isAir() || level.getBrightness(LightLayer.BLOCK, below) > 11) {
            return;
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos beside = pos.relative(side);
            if (level.getBlockState(beside).isAir() && level.getBrightness(LightLayer.SKY, beside) >= 14 && level.getBlockState(beside.below()).isAir()
                && Climate.snow(season, Climate.sample(level, pos)) > 0.4F) {
                painter.draw(pos, below, models.icicles(side), 0);
                return;
            }
        }
    }

    private record Painter(ModelBlockRenderer renderer, BlockAndTintGetter level, BlockQuadOutput output) {
        void onTop(BlockPos pos, BlockStateModel model) {
            draw(pos, pos.above(), model, 1);
        }

        /** Drawn in the same place as the block, and lit just like it. */
        void over(BlockPos pos, BlockState state, BlockStateModel model) {
            renderer.tesselateBlock(output, SectionPos.sectionRelative(pos.getX()), SectionPos.sectionRelative(pos.getY()),
                SectionPos.sectionRelative(pos.getZ()), level, pos, state, model, 0);
        }

        /** @param lightFrom the open block whose light and shade the model should pick up */
        void draw(BlockPos pos, BlockPos lightFrom, BlockStateModel model, int lift) {
            renderer.tesselateBlock(output, SectionPos.sectionRelative(pos.getX()), SectionPos.sectionRelative(pos.getY()) + lift,
                SectionPos.sectionRelative(pos.getZ()), level, lightFrom, Blocks.SNOW.defaultBlockState(), model, 0);
        }
    }
}
