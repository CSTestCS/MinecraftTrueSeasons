package com.trueseasons.client.model;

import com.trueseasons.season.Noise;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import org.joml.Vector3f;

/**
 * The gnarled style of branches for one kind of wood, grown on demand: tapering, crooked and dense.
 *
 * <p>Every bare leaf block owns a <em>joint</em>, a point somewhere inside it. A limb runs from the joint to the face
 * shared with the next block towards the trunk, where that block's own limb picks it up. Both sides derive the meeting
 * point from the same hash, so limbs join up across blocks without either knowing about the other.
 *
 * <p>Nothing leaves the block it belongs to, so a bare tree keeps the outline it had in leaf, and every block has twigs
 * reaching into all parts of it, so no block of the crown looks empty.
 *
 * <p>Minecraft stores each distinct quad once per chunk section, so joints and meeting points come from a small set of
 * variants. That keeps the shapes irregular to the eye while nearly all of the geometry is shared.
 */
final class BranchLibrary {
    private static final int JOINTS = 6;
    private static final int CROSSINGS = 3;
    private static final int TWIGS = 10;
    /** Room left between twig tips and the sides of the block, for the thickness of the twig and its buds. */
    private static final float MARGIN = 0.08F;
    private static final int SNOW_COLOR = 0xFFF6FAFF;

    private final TextureAtlasSprite barkSprite;
    private final BakedQuad.MaterialInfo bark;
    private final BakedQuad.MaterialInfo snow;
    private final BakedQuad.MaterialInfo bud;
    private final int budColor;
    private final Map<Integer, BlockStateModelPart> limbs = new ConcurrentHashMap<>();
    private final Map<Integer, BlockStateModelPart> twigs = new ConcurrentHashMap<>();

    BranchLibrary(TextureAtlasSprite bark, TextureAtlasSprite snow, TextureAtlasSprite bud, int budColor) {
        this.barkSprite = bark;
        this.bark = Quads.material(bark, -1, false);
        this.snow = Quads.material(snow, -1, false);
        this.bud = Quads.material(bud, -1, false);
        this.budColor = budColor;
    }

    /**
     * @param towards direction from the joint to the shared face
     * @param distance leaf distance of the outer of the two blocks, which sets the thickness where they meet
     * @param own leaf distance of this block
     */
    BlockStateModelPart limb(BlockPos pos, Direction towards, int distance, int own, boolean snowy) {
        int joint = joint(pos);
        int crossing = crossing(pos, towards);
        int key = (((joint * 6 + towards.ordinal()) * CROSSINGS * CROSSINGS + crossing) * 8 + distance) * 8 + own;
        return limbs.computeIfAbsent(key * 2 + (snowy ? 1 : 0), k -> {
            QuadCollection.Builder quads = new QuadCollection.Builder();
            prism(quads, jointPosition(joint), crossingPosition(towards, crossing), radius(own), radius(distance - 0.5F), joint * 3, snowy);
            return Quads.part(quads, barkSprite);
        });
    }

    /** Fine growth filling the block around a joint. The ends of limbs get the most of it. */
    BlockStateModelPart twigs(BlockPos pos, int own, boolean tip, boolean snowy, boolean budding) {
        int joint = joint(pos);
        int variant = Noise.hash(pos, 43) >>> 8;
        int shape = variant % TWIGS;
        int count = tip ? 4 + (variant >>> 12) % 2 : 3;
        int key = ((joint * TWIGS + shape) * 6 + count) * 8 + own;
        return twigs.computeIfAbsent(key * 4 + (snowy ? 2 : 0) + (budding ? 1 : 0), k -> {
            QuadCollection.Builder quads = new QuadCollection.Builder();
            RandomSource random = RandomSource.create(shape * 7919L + joint * 104729L);
            float spin = random.nextFloat() * Mth.TWO_PI;
            for (int i = 0; i < count; i++) {
                // Evenly around the joint. Most reach up for light, every other one fills the lower half of the block.
                float angle = spin + (i + random.nextFloat() * 0.35F) * Mth.TWO_PI / count;
                float rise = i % 2 == 0 ? 0.7F + random.nextFloat() * 0.9F : -1.2F + random.nextFloat() * 0.8F;
                Vector3f start = jointPosition(joint);
                Vector3f middle = grow(start, angle, rise, 0.45F + random.nextFloat() * 0.2F);
                float bend = angle + (random.nextFloat() - 0.5F) * 1.5F;
                Vector3f end = grow(middle, bend, rise + 0.3F, 0.75F + random.nextFloat() * 0.25F);
                float thick = Math.min(radius(own) * 0.75F, 0.034F);
                prism(quads, start, middle, thick, thick * 0.75F, i * 5, snowy);
                prism(quads, middle, end, thick * 0.75F, thick * 0.4F, i * 5 + 2, false);
                if (budding) {
                    float s = 0.045F;
                    for (Direction side : Direction.values()) {
                        quads.addUnculledFace(Quads.face(bud, budColor, side, end.x - s, end.y - s, end.z - s, end.x + s, end.y + s * 1.6F, end.z + s));
                    }
                }
            }
            return Quads.part(quads, barkSprite);
        });
    }

    /** A point in the given direction, at some share of the way to the side of the block. */
    private static Vector3f grow(Vector3f from, float angle, float rise, float share) {
        Vector3f way = new Vector3f((float) Math.cos(angle), rise, (float) Math.sin(angle)).normalize();
        float room = 0.62F;
        for (int axis = 0; axis < 3; axis++) {
            float step = way.get(axis);
            if (Math.abs(step) > 1.0E-4F) {
                room = Math.min(room, ((step > 0 ? 1 - MARGIN : MARGIN) - from.get(axis)) / step);
            }
        }
        return way.mul(room * share).add(from);
    }

    private static float radius(float distance) {
        return 0.135F * (float) Math.pow(0.74, Math.max(0, distance - 1)) + 0.012F;
    }

    private static int joint(BlockPos pos) {
        return (Noise.hash(pos, 41) >>> 8) % JOINTS;
    }

    private static Vector3f jointPosition(int joint) {
        return new Vector3f(0.32F + 0.36F * fraction(joint, 1), 0.30F + 0.36F * fraction(joint, 2), 0.32F + 0.36F * fraction(joint, 3));
    }

    /** The same number for both blocks that share the face. */
    private static int crossing(BlockPos pos, Direction side) {
        int x = pos.getX() + Math.min(0, side.getStepX());
        int y = pos.getY() + Math.min(0, side.getStepY());
        int z = pos.getZ() + Math.min(0, side.getStepZ());
        return (Noise.hash(x, y, z, 50 + side.getAxis().ordinal()) >>> 8) % (CROSSINGS * CROSSINGS);
    }

    private static Vector3f crossingPosition(Direction side, int crossing) {
        float a = 0.34F + 0.16F * (crossing % CROSSINGS);
        float b = 0.34F + 0.16F * (crossing / CROSSINGS);
        float edge = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0;
        return switch (side.getAxis()) {
            case X -> new Vector3f(edge, a, b);
            case Y -> new Vector3f(a, edge, b);
            case Z -> new Vector3f(a, b, edge);
        };
    }

    private static float fraction(int value, int salt) {
        return (Noise.hash(value, salt, 0, 77) >>> 8) / (float) (1 << 24);
    }

    /** A tapered four-sided limb between two points, bark running along its length. */
    private void prism(QuadCollection.Builder out, Vector3f from, Vector3f to, float r0, float r1, int barkOffset, boolean snowy) {
        Vector3f axis = new Vector3f(to).sub(from);
        float length = axis.length();
        if (length < 1.0E-3F) {
            return;
        }
        axis.div(length);
        // Overlap a little so that bends do not show a gap.
        Vector3f start = new Vector3f(axis).mul(-r0 * 0.5F).add(from);
        Vector3f end = new Vector3f(axis).mul(r1 * 0.5F).add(to);
        Vector3f side = Math.abs(axis.y) > 0.95F ? new Vector3f(1, 0, 0) : new Vector3f(0, 1, 0).cross(axis).normalize();
        Vector3f up = new Vector3f(axis).cross(side).normalize();
        side.set(up).cross(axis).normalize();
        Vector3f[] ring = {
            new Vector3f(side).add(up), new Vector3f(side).negate().add(up), new Vector3f(side).negate().sub(up), new Vector3f(side).sub(up)
        };
        float u = 1 + barkOffset % 10;
        float width = Math.clamp(r0 * 32, 1, 5);
        float run = Math.min(16, length * 16);
        for (int i = 0; i < 4; i++) {
            Vector3f p = ring[i];
            Vector3f q = ring[(i + 1) % 4];
            Vector3f a = new Vector3f(p).mul(r0).add(start);
            Vector3f b = new Vector3f(q).mul(r0).add(start);
            Vector3f c = new Vector3f(q).mul(r1).add(end);
            Vector3f d = new Vector3f(p).mul(r1).add(end);
            Vector3f normal = new Vector3f(p).add(q);
            out.addUnculledFace(outward(bark, -1, normal, a, b, c, d, u, 0, width, run));
            if (snowy && i == 0 && Math.abs(axis.y) < 0.8F && normal.y > 0) {
                // A ridge of snow resting on the upper side.
                Vector3f lift = new Vector3f(up).mul(0.022F);
                Vector3f sa = new Vector3f(p).mul(r0 * 0.9F).add(start).add(lift);
                Vector3f sb = new Vector3f(q).mul(r0 * 0.9F).add(start).add(lift);
                Vector3f sc = new Vector3f(q).mul(r1 * 0.9F).add(end).add(lift);
                Vector3f sd = new Vector3f(p).mul(r1 * 0.9F).add(end).add(lift);
                out.addUnculledFace(outward(snow, SNOW_COLOR, normal, sa, sb, sc, sd, u, 0, width, run));
                out.addUnculledFace(outward(snow, SNOW_COLOR, new Vector3f(side), sa, a, d, sd, u, 0, 1, run));
                out.addUnculledFace(outward(snow, SNOW_COLOR, new Vector3f(side).negate(), sb, b, c, sc, u, 0, 1, run));
            }
        }
    }

    /** Corners right on the side of the block would be lit from the next block, which is pitch dark if that is a log. */
    private static final float EDGE = 0.0003F;

    /** Orders the corners so that the quad faces along {@code normal}. {@code a-b} is the short edge. */
    static BakedQuad outward(BakedQuad.MaterialInfo material, int color, Vector3f normal, Vector3f a, Vector3f b, Vector3f c, Vector3f d,
        float u, float v, float width, float run) {
        // Cuts limbs off flush with the side of the block, where the next block carries on.
        for (Vector3f corner : new Vector3f[] {a, b, c, d}) {
            corner.set(Math.clamp(corner.x, EDGE, 1 - EDGE), Math.clamp(corner.y, EDGE, 1 - EDGE), Math.clamp(corner.z, EDGE, 1 - EDGE));
        }
        Direction shade = Direction.getApproximateNearest(normal.x, normal.y, normal.z);
        Vector3f facing = new Vector3f(b).sub(a).cross(new Vector3f(d).sub(a));
        return facing.dot(normal) > 0
            ? Quads.quad(material, color, shade, a, b, c, d, u, v, u + width, v, u + width, v + run, u, v + run)
            : Quads.quad(material, color, shade, d, c, b, a, u, v + run, u + width, v + run, u + width, v, u, v);
    }
}
