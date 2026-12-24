package com.trueseasons.client.world;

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
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * A flat, see-through layer of snow. It copies the top faces the block is really drawn with, rotation and all, so that the
 * masks from {@link SnowMasks} line up with the texture underneath.
 */
public final class SnowDusting {
    private static final float LIFT = 0.004F;
    /** Some mods build new faces for every block; do not collect those forever. */
    private static final int CACHE_LIMIT = 16384;

    private record Key(BakedQuad top, int level) {
    }

    private final Map<BlockState, BlockStateModel> models;
    private final Function<Identifier, @Nullable TextureAtlasSprite> sprites;
    private final @Nullable TextureAtlasSprite plain;
    private final Map<Key, BlockStateModel> cache = new ConcurrentHashMap<>();

    /** @param sprites returns null for sprites that do not exist */
    public SnowDusting(Map<BlockState, BlockStateModel> models, Function<Identifier, @Nullable TextureAtlasSprite> sprites) {
        this.models = models;
        this.sprites = sprites;
        this.plain = sprites.apply(SnowMasks.maskOf(Identifier.withDefaultNamespace("block/white_concrete")));
    }

    /** Models to be drawn standing on the block. */
    List<BlockStateModel> on(BlockAndTintGetter level, BlockPos pos, BlockState state, int amount) {
        BlockStateModel model = models.get(state);
        if (model == null || plain == null) {
            return List.of();
        }
        List<BlockStateModelPart> parts = new ArrayList<>();
        // The same seed as the block itself, for blocks that are turned at random.
        model.collectParts(level, pos, state, RandomSource.createThreadLocalInstance(state.getSeed(pos)), parts);
        List<BlockStateModel> result = new ArrayList<>(1);
        List<Vector3fc> done = new ArrayList<>(1);
        for (BlockStateModelPart part : parts) {
            collect(part.getQuads(Direction.UP), amount, done, result);
            collect(part.getQuads(null), amount, done, result);
        }
        return result;
    }

    private void collect(List<BakedQuad> quads, int amount, List<Vector3fc> done, List<BlockStateModel> result) {
        for (BakedQuad quad : quads) {
            // Several faces in the same place are layers of one surface and need snow only once.
            if (quad.direction() == Direction.UP && isTop(quad) && !done.contains(quad.position0())) {
                done.add(quad.position0());
                if (cache.size() > CACHE_LIMIT) {
                    cache.clear();
                }
                result.add(cache.computeIfAbsent(new Key(quad, amount), this::dust));
            }
        }
    }

    private static boolean isTop(BakedQuad quad) {
        for (int i = 0; i < BakedQuad.VERTEX_COUNT; i++) {
            if (Math.abs(quad.position(i).y() - 1) > 0.01F) {
                return false;
            }
        }
        return true;
    }

    private BlockStateModel dust(Key key) {
        BakedQuad top = key.top;
        TextureAtlasSprite under = top.materialInfo().sprite();
        TextureAtlasSprite mask = sprites.apply(SnowMasks.maskOf(under.contents().name()));
        if (mask == null) {
            mask = plain;
        }
        Vector3fc[] at = new Vector3fc[4];
        float[] u = new float[4];
        float[] v = new float[4];
        for (int i = 0; i < 4; i++) {
            Vector3fc corner = top.position(i);
            at[i] = Quads.v(corner.x(), LIFT, corner.z());
            u[i] = share(UVPair.unpackU(top.packedUV(i)), under.getU0(), under.getU1()) * 16;
            v[i] = (share(UVPair.unpackV(top.packedUV(i)), under.getV0(), under.getV1()) + key.level) / SnowMasks.LEVELS * 16;
        }
        QuadCollection.Builder quads = new QuadCollection.Builder();
        quads.addUnculledFace(Quads.quad(Quads.material(mask, -1, true), -1, Direction.UP, at[0], at[1], at[2], at[3],
            u[0], v[0], u[1], v[1], u[2], v[2], u[3], v[3]));
        return Decorations.model(quads, mask);
    }

    private static float share(float value, float from, float to) {
        return Math.clamp((value - from) / (to - from), 0F, 1F);
    }
}
