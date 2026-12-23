package com.trueseasons.client.model;

import com.trueseasons.client.LeafKind;
import com.trueseasons.season.Climate;
import com.trueseasons.season.Noise;
import com.trueseasons.season.SeasonClock;
import com.trueseasons.season.SeasonState;
import java.util.List;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.DelegateBlockStateModel;
import org.jspecify.annotations.Nullable;

/** Leaves that blossom, turn, and finally give way to the branches that were always holding them up. */
public final class SeasonalLeavesModel extends DelegateBlockStateModel {
    /** Limbs prefer to hang off something below or beside them, so that trees reach upwards. */
    private static final Direction[] TRUNKWARD = {
        Direction.DOWN, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.UP
    };

    private final LeafKind kind;
    private final @Nullable BranchLibrary branches;
    private final Material.Baked barkParticle;
    private final BlockStateModelPart plainLeaves;
    private final BlockStateModelPart blossom;

    SeasonalLeavesModel(BlockStateModel original, LeafKind kind, @Nullable TextureAtlasSprite bark, TextureAtlasSprite snow, TextureAtlasSprite bud,
        TextureAtlasSprite plainLeaves, TextureAtlasSprite blossom) {
        super(original);
        this.kind = kind;
        kind.setHasBranches(bark != null);
        int budColor = ARGB.opaque(kind.look == LeafKind.Look.SPRING_ONLY ? 0xF29CC4 : 0xA9C95A);
        this.branches = bark == null ? null : new BranchLibrary(bark, snow, bud, budColor);
        this.barkParticle = bark == null ? original.particleMaterial() : new Material.Baked(bark, false);
        this.plainLeaves = cube(Quads.material(plainLeaves, 0, true), -1, 0);
        this.blossom = cube(Quads.material(blossom, -1, true), ARGB.opaque(kind.blossom), 0.004F);
    }

    private static BlockStateModelPart cube(BakedQuad.MaterialInfo material, int color, float grow) {
        QuadCollection.Builder quads = new QuadCollection.Builder();
        for (Direction side : Direction.values()) {
            BakedQuad quad = Quads.face(material, color, side, 0, 0, 0, 1, 1, 1);
            if (grow > 0) {
                var offset = side.getUnitVec3f().mul(grow, Quads.v(0, 0, 0));
                quad = new BakedQuad(Quads.v(0, 0, 0).set(quad.position0()).add(offset), Quads.v(0, 0, 0).set(quad.position1()).add(offset),
                    Quads.v(0, 0, 0).set(quad.position2()).add(offset), Quads.v(0, 0, 0).set(quad.position3()).add(offset), quad.packedUV0(),
                    quad.packedUV1(), quad.packedUV2(), quad.packedUV3(), side, material, quad.bakedNormals(), quad.bakedColors());
            }
            quads.addCulledFace(side, quad);
        }
        return Quads.part(quads, material.sprite());
    }

    @Override
    public void collectParts(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, List<BlockStateModelPart> parts) {
        int climate = Climate.sample(level, pos);
        if (branches != null && kind.isBare(state, pos, climate)) {
            growBranches(level, pos, state, climate, parts);
            return;
        }
        if (kind.isSwapped(pos, climate)) {
            parts.add(plainLeaves);
        } else {
            super.collectParts(level, pos, state, random, parts);
        }
        if (kind.hasBlossom(pos, climate)) {
            parts.add(blossom);
        }
    }

    private void growBranches(BlockAndTintGetter level, BlockPos pos, BlockState state, int climate, List<BlockStateModelPart> parts) {
        SeasonState season = SeasonClock.get();
        int own = state.getValue(LeavesBlock.DISTANCE);
        boolean snowy = Climate.snow(season, climate) > 0.25F + Noise.unit(pos, 44) * 0.5F;
        boolean budding = season.buds > 0 && Noise.unit(pos, 45) < season.buds;
        Direction parent = parentOf(level, pos, own);
        if (parent != null) {
            parts.add(branches.limb(pos, parent, own, own, snowy));
        }
        boolean tip = true;
        BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
        for (Direction side : Direction.values()) {
            neighbor.setWithOffset(pos, side);
            BlockState other = level.getBlockState(neighbor);
            // Anything one step further out that chose us as its parent continues this limb.
            if (side != parent && other.getBlock() instanceof LeavesBlock && other.getValue(LeavesBlock.DISTANCE) == own + 1
                && parentOf(level, neighbor.immutable(), own + 1) == side.getOpposite() && LeafKind.isBare(level, neighbor, other)) {
                parts.add(branches.limb(pos, side, own + 1, own, snowy));
                tip = false;
            }
        }
        parts.add(branches.twigs(pos, own, tip, snowy, budding));
    }

    /** The neighbour one step closer to a log. Depends only on the world, so both ends of a limb agree on it. */
    private static @Nullable Direction parentOf(BlockAndTintGetter level, BlockPos pos, int distance) {
        BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
        int roll = Noise.hash(pos, 46) >>> 8;
        int turn = roll & 3;
        // Mostly look down first, but let some limbs reach sideways or tall crowns become rows of identical poles.
        int first = (roll >> 2 & 7) < 4 ? 0 : 1;
        for (int step = 0; step < 6; step++) {
            int i = step == 5 ? 5 : (step + first) % 5;
            Direction side = i == 0 || i == 5 ? TRUNKWARD[i] : TRUNKWARD[1 + (i - 1 + turn & 3)];
            BlockState state = level.getBlockState(neighbor.setWithOffset(pos, side));
            var found = LeavesBlock.getOptionalDistanceAt(state);
            if (found.isPresent() && found.getAsInt() == distance - 1) {
                return side;
            }
        }
        return null;
    }

    @Override
    public Material.Baked particleMaterial(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        int climate = Climate.sample(level, pos);
        if (kind.isBare(state, pos, climate)) {
            return barkParticle;
        }
        return kind.isSwapped(pos, climate) ? plainLeaves.particleMaterial() : super.particleMaterial(level, pos, state);
    }
}
