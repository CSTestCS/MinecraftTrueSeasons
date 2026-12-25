package com.trueseasons.client.world;

import com.mojang.blaze3d.platform.Transparency;
import com.trueseasons.client.LeafKind;
import com.trueseasons.client.model.Quads;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * A see-through layer of snow, cut to the shape of whatever it lies on. It copies the faces the block is really drawn with,
 * so it fits stairs, fences, anvils and bare branches as well as full blocks, and the masks from {@link SnowMasks} line up with the
 * texture underneath. Every upper face gets snow
 * unless the block above covers all of it, and the sides below it get a fringe that thins out downwards.
 */
public final class SnowDusting {
    static final int OPACITY_STEPS = 16;
    private static final float LIFT = 0.004F;
    private static final float PIXEL = 1 / 16F;
    private static final int FRINGE = 5;
    /** Some mods build new faces for every block; do not collect those forever. */
    private static final int CACHE_LIMIT = 32768;
    private static final BlockStateModelPart NOTHING = Quads.NOTHING;

    /** Compares faces by identity: they belong to models that stay loaded, and comparing their contents is slow. */
    private record Key(BakedQuad face, int look) {
        @Override
        public boolean equals(Object other) {
            return other instanceof Key key && key.face == face && key.look == look;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(face) * 31 + look;
        }
    }

    private final Map<BlockState, BlockStateModel> models;
    private final Function<Identifier, @Nullable TextureAtlasSprite> sprites;
    private final @Nullable TextureAtlasSprite plain;
    private final Map<Key, BlockStateModelPart> cache = new ConcurrentHashMap<>();

    /** @param sprites returns null for sprites that do not exist */
    public SnowDusting(Map<BlockState, BlockStateModel> models, Function<Identifier, @Nullable TextureAtlasSprite> sprites) {
        this.models = models;
        this.sprites = sprites;
        this.plain = sprites.apply(SnowMasks.maskOf(Identifier.withDefaultNamespace("block/white_concrete")));
    }

    /**
     * @param amount which level of the masks to use
     * @param opacity in steps, up to {@link #OPACITY_STEPS}
     * @return a model to be drawn in the same place as the block, or null if there is nothing for snow to lie on
     */
    @Nullable BlockStateModel on(BlockAndTintGetter level, BlockPos pos, BlockState state, int amount, int opacity) {
        BlockStateModel model = models.get(state);
        if (model == null) {
            return null;
        }
        List<BlockStateModelPart> parts = new ArrayList<>();
        // The same seed as the block itself, for blocks that are turned at random.
        model.collectParts(level, pos, state, RandomSource.createThreadLocalInstance(state.getSeed(pos)), parts);
        if (LeafKind.isBare(level, pos, state)) {
            return onBranches(parts, amount, opacity);
        }
        List<BakedQuad> tops = new ArrayList<>();
        for (BlockStateModelPart part : parts) {
            for (Direction side : Direction.values()) {
                findTops(part.getQuads(side), tops);
            }
            findTops(part.getQuads(null), tops);
        }
        List<Area> lid = tops.isEmpty() ? List.of() : undersideOf(level, pos.above());
        if (!lid.isEmpty()) {
            tops.removeIf(top -> lowest(top) > 0.99F && Area.of(top).isWithin(lid));
        }
        if (tops.isEmpty()) {
            return null;
        }
        if (cache.size() > CACHE_LIMIT) {
            cache.clear();
        }
        int look = amount * (OPACITY_STEPS + 1) + opacity;
        List<BlockStateModelPart> snow = new ArrayList<>();
        for (BakedQuad top : tops) {
            add(snow, cache.computeIfAbsent(new Key(top, look), key -> cover(key.face, amount, opacity, false)));
        }
        List<BakedQuad> sides = new ArrayList<>();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos beside = pos.relative(side);
            BlockState neighbor = level.getBlockState(beside);
            boolean insideCrown = LeafKind.of(state) != null && LeafKind.of(neighbor) != null && !LeafKind.isBare(level, beside, neighbor);
            if (!insideCrown && Block.shouldRenderFace(level, pos, state, neighbor, side)) {
                for (BlockStateModelPart part : parts) {
                    findSides(part.getQuads(side), tops, sides);
                }
            }
        }
        for (BlockStateModelPart part : parts) {
            findSides(part.getQuads(null), tops, sides);
        }
        for (BakedQuad side : sides) {
            // Where the block above comes right up to this edge, there is no snow that could hang over it.
            if (!lid.isEmpty() && highest(side) > 0.99F && Area.behind(side).isWithin(lid)) {
                continue;
            }
            add(snow, cache.computeIfAbsent(new Key(side, look), key -> fringe(key.face, amount, opacity)));
        }
        return snow.isEmpty() ? null : new Pile(snow);
    }

    /** Branches have no fringe; whatever faces the sky at all gets its share. */
    private @Nullable BlockStateModel onBranches(List<BlockStateModelPart> parts, int amount, int opacity) {
        if (cache.size() > CACHE_LIMIT) {
            cache.clear();
        }
        int look = amount * (OPACITY_STEPS + 1) + opacity;
        List<BlockStateModelPart> snow = new ArrayList<>();
        for (BlockStateModelPart part : parts) {
            for (BakedQuad quad : part.getQuads(null)) {
                if (normal(quad).y > 0.3F) {
                    boolean evenly = !part.useAmbientOcclusion();
                    add(snow, cache.computeIfAbsent(new Key(quad, look), key -> cover(key.face, amount, opacity, evenly)));
                }
            }
        }
        return snow.isEmpty() ? null : new Pile(snow);
    }

    /** The parts of the block at {@code pos} that rest directly on the block below it. */
    private List<Area> undersideOf(BlockAndTintGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        BlockStateModel model = state.isAir() || LeafKind.of(state) != null ? null : models.get(state);
        if (model == null) {
            return List.of();
        }
        List<BlockStateModelPart> parts = new ArrayList<>();
        model.collectParts(level, pos, state, RandomSource.createThreadLocalInstance(state.getSeed(pos)), parts);
        List<Area> found = new ArrayList<>();
        for (BlockStateModelPart part : parts) {
            for (BakedQuad quad : part.getQuads(Direction.DOWN)) {
                addUnderside(quad, found);
            }
            for (BakedQuad quad : part.getQuads(null)) {
                addUnderside(quad, found);
            }
        }
        return found;
    }

    private static void addUnderside(BakedQuad quad, List<Area> found) {
        if (highest(quad) < 0.01F && lowest(quad) > -0.01F && normal(quad).y < -0.9F) {
            found.add(Area.of(quad));
        }
    }

    /** A rectangle seen from above. */
    private record Area(float minX, float minZ, float maxX, float maxZ) {
        private static final float SLACK = 0.005F;

        static Area of(BakedQuad quad) {
            Vector3f min = new Vector3f(quad.position0());
            Vector3f max = new Vector3f(quad.position0());
            for (int i = 1; i < 4; i++) {
                min.min(quad.position(i));
                max.max(quad.position(i));
            }
            return new Area(min.x, min.z, max.x, max.z);
        }

        /** The narrow strip of the top just behind the upper edge of an upright face. */
        static Area behind(BakedQuad side) {
            Vector3f inwards = normal(side).mul(-PIXEL / 2);
            Area edge = of(side);
            return new Area(edge.minX + Math.min(0, inwards.x), edge.minZ + Math.min(0, inwards.z), edge.maxX + Math.max(0, inwards.x),
                edge.maxZ + Math.max(0, inwards.z));
        }

        /** Is every bit of this covered by the others together? */
        boolean isWithin(List<Area> covers) {
            return isWithin(covers, 0);
        }

        private boolean isWithin(List<Area> covers, int next) {
            if (maxX - minX < SLACK || maxZ - minZ < SLACK) {
                return true;
            }
            if (next == covers.size()) {
                return false;
            }
            Area cover = covers.get(next);
            float x0 = Math.max(minX, cover.minX);
            float x1 = Math.min(maxX, cover.maxX);
            float z0 = Math.max(minZ, cover.minZ);
            float z1 = Math.min(maxZ, cover.maxZ);
            if (x0 >= x1 || z0 >= z1) {
                return isWithin(covers, next + 1);
            }
            // Whatever sticks out on each side has to be covered by the rest.
            return new Area(minX, minZ, x0, maxZ).isWithin(covers, next + 1) && new Area(x1, minZ, maxX, maxZ).isWithin(covers, next + 1)
                && new Area(x0, minZ, x1, z0).isWithin(covers, next + 1) && new Area(x0, z1, x1, maxZ).isWithin(covers, next + 1);
        }
    }

    private static void add(List<BlockStateModelPart> snow, BlockStateModelPart part) {
        if (part != NOTHING) {
            snow.add(part);
        }
    }

    private static void findTops(List<BakedQuad> quads, List<BakedQuad> found) {
        for (BakedQuad quad : quads) {
            if (normal(quad).y > 0.7F && !hasTwin(quad, found)) {
                found.add(quad);
            }
        }
    }

    /** Upright faces whose upper edge meets a face with snow on it. */
    private static void findSides(List<BakedQuad> quads, List<BakedQuad> tops, List<BakedQuad> found) {
        for (BakedQuad quad : quads) {
            if (Math.abs(normal(quad).y) < 0.01F && isUprightRectangle(quad) && meets(quad, tops) && !hasTwin(quad, found)) {
                found.add(quad);
            }
        }
    }

    /** Several faces in the same place are layers of one surface and need snow only once. */
    private static boolean hasTwin(BakedQuad quad, List<BakedQuad> others) {
        for (BakedQuad other : others) {
            boolean same = true;
            for (int i = 0; i < 4 && same; i++) {
                boolean matched = false;
                for (int j = 0; j < 4; j++) {
                    matched |= quad.position(i).distanceSquared(other.position(j)) < 1.0E-5F;
                }
                same = matched;
            }
            if (same) {
                return true;
            }
        }
        return false;
    }

    private static boolean meets(BakedQuad side, List<BakedQuad> tops) {
        float y = highest(side);
        float x = (side.position0().x() + side.position2().x()) / 2;
        float z = (side.position0().z() + side.position2().z()) / 2;
        for (BakedQuad top : tops) {
            float minX = 2;
            float maxX = -2;
            float minZ = 2;
            float maxZ = -2;
            for (int i = 0; i < 4; i++) {
                Vector3fc corner = top.position(i);
                minX = Math.min(minX, corner.x());
                maxX = Math.max(maxX, corner.x());
                minZ = Math.min(minZ, corner.z());
                maxZ = Math.max(maxZ, corner.z());
            }
            if (Math.abs(highest(top) - y) < 0.01F && x > minX - 0.01F && x < maxX + 0.01F && z > minZ - 0.01F && z < maxZ + 0.01F) {
                return true;
            }
        }
        return false;
    }

    private static float highest(BakedQuad quad) {
        return Math.max(Math.max(quad.position0().y(), quad.position1().y()), Math.max(quad.position2().y(), quad.position3().y()));
    }

    private static float lowest(BakedQuad quad) {
        return Math.min(Math.min(quad.position0().y(), quad.position1().y()), Math.min(quad.position2().y(), quad.position3().y()));
    }

    private static Vector3f normal(BakedQuad quad) {
        Vector3f across = new Vector3f(quad.position2()).sub(quad.position0());
        return across.cross(new Vector3f(quad.position3()).sub(quad.position1())).normalize();
    }

    /** Two corners straight above the other two. */
    private static boolean isUprightRectangle(BakedQuad quad) {
        for (int i = 0; i < 4; i++) {
            Vector3fc corner = quad.position(i);
            Vector3fc below = quad.position(partner(quad, i));
            if (Math.abs(corner.x() - below.x()) > 1.0E-3F || Math.abs(corner.z() - below.z()) > 1.0E-3F || Math.abs(corner.y() - below.y()) < 1.0E-3F
                || Math.abs(corner.y() - quad.position(partner(quad, i) ^ 2).y()) > 1.0E-3F) {
                return false;
            }
        }
        return true;
    }

    /** The corner at the other end of the same upright edge. */
    private static int partner(BakedQuad quad, int corner) {
        int next = corner + 1 & 3;
        int previous = corner + 3 & 3;
        Vector3fc at = quad.position(corner);
        return Math.abs(quad.position(next).y() - at.y()) > Math.abs(quad.position(previous).y() - at.y()) ? next : previous;
    }

    /** @return null if snow would hang in the air, because the texture is mostly holes */
    private @Nullable TextureAtlasSprite maskFor(TextureAtlasSprite under) {
        TextureAtlasSprite mask = sprites.apply(SnowMasks.maskOf(under.contents().name()));
        return mask != null ? mask : under.transparency() == Transparency.NONE ? plain : null;
    }

    private BlockStateModelPart cover(BakedQuad top, int amount, int opacity, boolean evenly) {
        TextureAtlasSprite mask = maskFor(top.materialInfo().sprite());
        if (mask == null) {
            return NOTHING;
        }
        Vector3f lift = normal(top).mul(LIFT);
        Vector3f[] at = new Vector3f[4];
        float[] u = new float[4];
        float[] v = new float[4];
        for (int i = 0; i < 4; i++) {
            at[i] = new Vector3f(top.position(i)).add(lift);
            u[i] = u(top, i);
            v[i] = v(top, i);
        }
        QuadCollection.Builder quads = new QuadCollection.Builder();
        quads.addUnculledFace(snow(mask, Direction.UP, at, u, v, amount, opacity));
        return evenly ? Quads.evenlyLit(quads, mask) : Quads.part(quads, mask);
    }

    /** One strip per pixel downwards, each with less snow than the one above. The dark pixels make the ragged edge. */
    private BlockStateModelPart fringe(BakedQuad side, int amount, int opacity) {
        TextureAtlasSprite mask = maskFor(side.materialInfo().sprite());
        if (mask == null) {
            return NOTHING;
        }
        Vector3f lift = normal(side).mul(LIFT);
        Direction facing = Direction.getApproximateNearest(lift.x, 0, lift.z);
        QuadCollection.Builder quads = new QuadCollection.Builder();
        float top = highest(side);
        for (int row = 0; row < FRINGE; row++) {
            int thinner = Math.min(SnowMasks.LEVELS - 1, (int) Math.floor(amount + 1 - row * 1.5F));
            Vector3f[] at = new Vector3f[4];
            float[] u = new float[4];
            float[] v = new float[4];
            boolean fits = thinner >= 0;
            for (int i = 0; i < 4 && fits; i++) {
                int other = partner(side, i);
                boolean upper = side.position(i).y() > side.position(other).y();
                int from = upper ? i : other;
                int to = upper ? other : i;
                float height = top - side.position(to).y();
                float share = Math.min(1, (row + (upper ? 0 : 1)) * PIXEL / height);
                fits = row * PIXEL < height - 1.0E-3F;
                at[i] = new Vector3f(side.position(from)).lerp(side.position(to), share).add(lift);
                u[i] = u(side, from) + (u(side, to) - u(side, from)) * share;
                v[i] = v(side, from) + (v(side, to) - v(side, from)) * share;
            }
            if (!fits) {
                break;
            }
            quads.addUnculledFace(snow(mask, facing, at, u, v, thinner, opacity));
        }
        return Quads.part(quads, mask);
    }

    /** @param u and v within the original texture, from 0 to 1 */
    private static BakedQuad snow(TextureAtlasSprite mask, Direction facing, Vector3f[] at, float[] u, float[] v, int amount, int opacity) {
        BakedQuad.MaterialInfo material = BakedQuad.MaterialInfo.of(new Material.Baked(mask, false), Transparency.TRANSLUCENT, -1, null, 0, true);
        float[] row = new float[4];
        for (int i = 0; i < 4; i++) {
            row[i] = (v[i] + amount) / SnowMasks.LEVELS * 16;
        }
        return Quads.quad(material, ARGB.white(opacity / (float) OPACITY_STEPS), facing, at[0], at[1], at[2], at[3],
            u[0] * 16, row[0], u[1] * 16, row[1], u[2] * 16, row[2], u[3] * 16, row[3]);
    }

    private static float u(BakedQuad quad, int corner) {
        TextureAtlasSprite sprite = quad.materialInfo().sprite();
        return share(UVPair.unpackU(quad.packedUV(corner)), sprite.getU0(), sprite.getU1());
    }

    private static float v(BakedQuad quad, int corner) {
        TextureAtlasSprite sprite = quad.materialInfo().sprite();
        return share(UVPair.unpackV(quad.packedUV(corner)), sprite.getV0(), sprite.getV1());
    }

    private static float share(float value, float from, float to) {
        return Math.clamp((value - from) / (to - from), 0F, 1F);
    }

    /** All the snow on one block. */
    private record Pile(List<BlockStateModelPart> snow) implements BlockStateModel {
        @Override
        public void collectParts(RandomSource random, List<BlockStateModelPart> output) {
            output.addAll(snow);
        }

        @Override
        public Material.Baked particleMaterial() {
            return snow.getFirst().particleMaterial();
        }

        @Override
        public int materialFlags() {
            return BakedQuad.FLAG_TRANSLUCENT;
        }
    }
}
