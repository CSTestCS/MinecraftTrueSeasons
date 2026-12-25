package com.trueseasons.client.model;

import com.trueseasons.client.LeafKind;
import com.trueseasons.season.Noise;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.LeavesBlock;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Branches built from square beams that only ever run straight or at 45 degrees, and get thinner in steps.
 *
 * <p>Limbs cross from block to block at the middle of the shared face. Inside a block a limb either goes straight through,
 * or cuts the corner to one of the other faces, which is exactly 45 degrees. A path that alternates between going up and
 * going out therefore becomes one long slanting limb. Where several limbs leave a block they all fork from the point
 * where the block's own limb came in.
 *
 * <p>All lengths here are in pixels, sixteen to a block.
 */
final class BlockyBranches {
    private static final int VARIANTS = 12;
    private static final float[] WIDTH = {5, 4, 3, 2};
    private static final int SNOW_COLOR = 0xFFF6FAFF;
    private static final float SNOW_LIFT = 0.4F;

    private final TextureAtlasSprite barkSprite;
    private final BakedQuad.MaterialInfo bark;
    private final BakedQuad.MaterialInfo snow;
    private final BakedQuad.MaterialInfo bud;
    private final int budColor;
    private final Map<Integer, BlockStateModelPart> cache = new ConcurrentHashMap<>();

    BlockyBranches(TextureAtlasSprite bark, TextureAtlasSprite snow, TextureAtlasSprite bud, int budColor) {
        this.barkSprite = bark;
        this.bark = Quads.material(bark, -1, false);
        this.snow = Quads.material(snow, -1, false);
        this.bud = Quads.material(bud, -1, false);
        this.budColor = budColor;
    }

    /**
     * Which neighbour a leaf block's limb grows from. Every other block prefers to hang from the one below, and the ones in
     * between go inwards, so limbs rise from the trunk at 45 degrees. Sideways, a whole tree favours the same axis: that
     * gives a few main limbs with side branches, rather than each block finding its own way in.
     *
     * <p>Each step leads to a smaller leaf distance, or to the same distance lower down, so this always ends at a log.
     */
    static @Nullable Direction parentOf(BlockAndTintGetter level, BlockPos pos, int distance) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int below = distanceAt(level, cursor.setWithOffset(pos, Direction.DOWN));
        boolean rises = (pos.getX() + pos.getY() + pos.getZ() & 1) == 0 && Noise.unit(pos, 47) > 0.12F;
        if (rises && below <= distance) {
            return Direction.DOWN;
        }
        boolean alongX = LeafKind.treeNoise(pos) < 0.5F;
        for (int i = 0; i < 4; i++) {
            Direction.Axis axis = i < 2 == alongX ? Direction.Axis.X : Direction.Axis.Z;
            Direction side = Direction.fromAxisAndDirection(axis, (i & 1) == 0 ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE);
            if (distanceAt(level, cursor.setWithOffset(pos, side)) == distance - 1) {
                return side;
            }
        }
        if (below == distance - 1) {
            return Direction.DOWN;
        }
        return distanceAt(level, cursor.setWithOffset(pos, Direction.UP)) == distance - 1 ? Direction.UP : null;
    }

    private static int distanceAt(BlockAndTintGetter level, BlockPos pos) {
        OptionalInt distance = LeavesBlock.getOptionalDistanceAt(level.getBlockState(pos));
        return distance.orElse(Integer.MAX_VALUE);
    }

    /**
     * @param parent the side this block's limb comes in from, or null if it is not attached to anything
     * @param children a bit for every side where another block's limb continues
     * @param distance leaf distance, which sets the thickness
     */
    BlockStateModelPart grow(BlockPos pos, @Nullable Direction parent, int children, int distance, boolean snowy, boolean budding) {
        int variant = (Noise.hash(pos, 48) >>> 8) % VARIANTS;
        int size = Math.min(distance, WIDTH.length) - 1;
        int key = ((((parent == null ? 6 : parent.ordinal()) * 64 + children) * WIDTH.length + size) * VARIANTS + variant) * 4 + (snowy ? 2 : 0)
            + (budding ? 1 : 0);
        return cache.computeIfAbsent(key, k -> new Builder(variant, snowy, budding).build(parent, children, size));
    }

    private static Vector3f middleOf(Direction side) {
        return new Vector3f(8).add(side.getUnitVec3f().mul(8, new Vector3f()));
    }

    private static Vector3f along(Vector3f from, Direction way, float length) {
        return way.getUnitVec3f().mul(length, new Vector3f()).add(from);
    }

    private final class Builder {
        private final QuadCollection.Builder quads = new QuadCollection.Builder();
        private final int variant;
        private final boolean snowy;
        private final boolean budding;
        private int beams;

        Builder(int variant, boolean snowy, boolean budding) {
            this.variant = variant;
            this.snowy = snowy;
            this.budding = budding;
        }

        BlockStateModelPart build(@Nullable Direction parent, int children, int size) {
            Direction ahead = parent == null ? Direction.UP : parent.getOpposite();
            Vector3f root = parent == null ? new Vector3f(8) : middleOf(parent);
            float room = parent == null ? 7 : 15;
            float thick = WIDTH[size];
            float thin = WIDTH[Math.min(size + 1, WIDTH.length - 1)];

            // The limb that carries on in the same direction keeps its thickness; the others are side branches.
            Direction leader = null;
            for (int i = 0; i < 6 && (children & 1 << ahead.ordinal()) == 0; i++) {
                Direction side = Direction.values()[(i + variant) % 6];
                if ((children & 1 << side.ordinal()) != 0) {
                    leader = side;
                    break;
                }
            }
            if ((children & 1 << ahead.ordinal()) != 0) {
                leader = ahead;
            }
            for (Direction side : Direction.values()) {
                if ((children & 1 << side.ordinal()) != 0) {
                    beam(root, middleOf(side), side == leader ? thick : thin, parent, side);
                }
            }

            List<Direction> free = freeSides(ahead, children);
            float twig = thick > 3 ? 2 : 1;
            if (children == 0) {
                // The end of a limb: one step thinner halfway, with a pair of twigs on alternating sides.
                float length = Math.min(room, 10 + variant % 4);
                float step = length * 0.5F;
                beam(root, along(root, ahead, step), thick, parent, null);
                beam(along(root, ahead, step), along(root, ahead, length), Math.max(1, thick - 1), null, null);
                bud(along(root, ahead, length));
                for (int i = 0; i < 2; i++) {
                    float start = length * (0.2F + i * 0.3F);
                    twig(along(root, ahead, start), ahead, free.get(i % free.size()), twig, 5 - i + (variant + i) % 2, room - start);
                }
            } else if (leader == ahead) {
                if (variant % 2 == 0 && !free.isEmpty()) {
                    float start = room * 0.2F + variant % 3;
                    twig(along(root, ahead, start), ahead, free.getFirst(), twig, 4 + variant % 3, room - start);
                }
            } else if (parent == null) {
                beam(root, along(root, ahead, 5), thin, null, null);
                bud(along(root, ahead, 5));
            } else {
                // The limb turned off to the side: a shoot carries on from the middle of the slant.
                Vector3f fork = along(along(root, ahead, 4), leader, 4);
                float length = 6 + variant % 4;
                beam(fork, along(fork, ahead, length), twig, null, null);
                bud(along(fork, ahead, length));
            }
            return Quads.evenlyLit(quads, barkSprite);
        }

        /** Sides square to the limb where nothing grows yet, upwards first and downwards last. */
        private List<Direction> freeSides(Direction ahead, int children) {
            List<Direction> free = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                Direction side = Direction.from2DDataValue(i + variant & 3);
                if (side.getAxis() != ahead.getAxis() && (children & 1 << side.ordinal()) == 0) {
                    free.add(side);
                }
            }
            if (ahead.getAxis().isHorizontal()) {
                if ((children & 1 << Direction.UP.ordinal()) == 0) {
                    free.addFirst(Direction.UP);
                }
                if (free.isEmpty() || children == 0) {
                    free.add(Direction.DOWN);
                }
            }
            return free;
        }

        /** Leaves its limb at 45 degrees, then bends to run beside it. */
        private void twig(Vector3f from, Direction ahead, Direction side, float width, float reach, float room) {
            float out = Math.min(reach, room);
            if (out < 1) {
                return;
            }
            Vector3f bend = along(along(from, ahead, out), side, out);
            beam(from, bend, width, null, null);
            float rest = Math.min(2 + variant % 3, room - out);
            Vector3f end = rest >= 1 ? along(bend, ahead, rest) : bend;
            if (rest >= 1) {
                beam(bend, end, 1, null, null);
            }
            bud(end);
        }

        private void bud(Vector3f at) {
            if (budding) {
                for (Direction side : Direction.values()) {
                    quads.addUnculledFace(Quads.face(bud, budColor, side, inside(at.x - 0.9F), inside(at.y - 0.9F), inside(at.z - 0.9F), inside(at.x + 0.9F),
                        inside(at.y + 0.9F), inside(at.z + 0.9F)));
                }
            }
        }

        private static float inside(float pixels) {
            return Math.clamp(pixels / 16, 0F, 1F);
        }

        /**
         * A square beam between two points, which must line up straight or at 45 degrees.
         *
         * @param fromSide side of the block to cut the start off flush with, or null for a square end
         */
        private void beam(Vector3f from, Vector3f to, float width, @Nullable Direction fromSide, @Nullable Direction toSide) {
            Vector3f way = new Vector3f(to).sub(from);
            float length = way.length();
            if (length < 0.1F) {
                return;
            }
            way.div(length);
            // One pair of faces stays square to the grid; for a slanted beam that is the axis it does not move along.
            Vector3f across = Math.abs(way.x) < 0.01F ? new Vector3f(1, 0, 0) : Math.abs(way.z) < 0.01F ? new Vector3f(0, 0, 1) : new Vector3f(0, 1, 0);
            Vector3f up = new Vector3f(way).cross(across).normalize();
            // Beams that fork from one point would otherwise share a surface and flicker.
            float half = width / 2 - beams * 0.02F;
            beams++;
            Vector3f[] start = new Vector3f[4];
            Vector3f[] end = new Vector3f[4];
            for (int i = 0; i < 4; i++) {
                Vector3f corner = new Vector3f(across).mul(i == 0 || i == 3 ? half : -half).add(new Vector3f(up).mul(i < 2 ? half : -half));
                start[i] = cut(new Vector3f(from).add(corner), way, fromSide, -half * 0.4F).div(16);
                end[i] = cut(new Vector3f(to).add(corner), way, toSide, toSide == null ? half * 0.4F : 0).div(16);
            }
            float u = (variant * 5 + beams * 3) % Math.max(1, 16 - (int) Math.ceil(width));
            float v = (variant * 3 + beams * 4) % Math.max(1, 16 - (int) Math.min(15, Math.ceil(length)));
            float capV = Math.min(v, 16 - width);
            for (int i = 0; i < 4; i++) {
                int next = i + 1 & 3;
                Vector3f normal = new Vector3f(start[i]).add(start[next]).sub(start[i + 2 & 3]).sub(start[i + 3 & 3]);
                normal.sub(new Vector3f(way).mul(normal.dot(way))).normalize();
                quads.addUnculledFace(BranchLibrary.outward(bark, -1, normal, new Vector3f(start[i]), new Vector3f(start[next]), new Vector3f(end[next]),
                    new Vector3f(end[i]), u, v, width, length));
                if (snowy && normal.y > 0.5F) {
                    blanket(normal, start[i], start[next], end[next], end[i], width, length);
                }
            }
            // Cut flush, the end faces the way the side of the block does. Lighting goes wrong if told otherwise.
            Vector3f endNormal = toSide == null ? way : toSide.getUnitVec3f().get(new Vector3f());
            quads.addUnculledFace(BranchLibrary.outward(bark, -1, endNormal, new Vector3f(end[0]), new Vector3f(end[1]), new Vector3f(end[2]), new Vector3f(end[3]),
                u, capV, width, width));
            if (fromSide == null) {
                quads.addUnculledFace(BranchLibrary.outward(bark, -1, new Vector3f(way).negate(), new Vector3f(start[0]), new Vector3f(start[1]),
                    new Vector3f(start[2]), new Vector3f(start[3]), u, capV, width, width));
            }
        }

        private static Vector3f cut(Vector3f corner, Vector3f way, @Nullable Direction side, float extend) {
            if (side == null) {
                return corner.add(new Vector3f(way).mul(extend));
            }
            int axis = side.getAxis().ordinal();
            float plane = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 16 : 0;
            return corner.add(new Vector3f(way).mul((plane - corner.get(axis)) / way.get(axis)));
        }

        /** The thick style of snow, lying on one face of a beam. */
        private void blanket(Vector3f normal, Vector3f a, Vector3f b, Vector3f c, Vector3f d, float width, float length) {
            Vector3f lift = new Vector3f(normal).mul(SNOW_LIFT / 16);
            Vector3f[] low = {a, b, c, d};
            Vector3f[] high = new Vector3f[4];
            for (int i = 0; i < 4; i++) {
                high[i] = new Vector3f(low[i]).add(lift);
            }
            quads.addUnculledFace(BranchLibrary.outward(snow, SNOW_COLOR, normal, new Vector3f(high[0]), new Vector3f(high[1]), new Vector3f(high[2]),
                new Vector3f(high[3]), 0, 0, width, length));
            Vector3f sideways = new Vector3f(a).sub(b).normalize();
            quads.addUnculledFace(BranchLibrary.outward(snow, SNOW_COLOR, sideways, new Vector3f(high[0]), new Vector3f(low[0]), new Vector3f(low[3]),
                new Vector3f(high[3]), 0, 0, 1, length));
            quads.addUnculledFace(BranchLibrary.outward(snow, SNOW_COLOR, new Vector3f(sideways).negate(), new Vector3f(high[1]), new Vector3f(low[1]),
                new Vector3f(low[2]), new Vector3f(high[2]), 0, 0, 1, length));
        }
    }
}
