package com.trueseasons.client.world;

import com.trueseasons.TrueSeasons;
import com.trueseasons.client.model.Quads;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import org.jspecify.annotations.Nullable;

/** The small models scattered over the ground, built once per resource reload and shared between all chunks. */
public final class Decorations {
    static final int FLOWERS = 6;
    static final int FLOWER_SPOTS = 6;
    private static final String[] FLOWER_NAMES = {"snowdrop", "crocus", "daffodil", "bluebell", "clover", "daisy"};
    private static final String[] LITTER_NAMES = {"sparse", "medium", "dense"};

    private static volatile @Nullable Decorations instance;

    private final TextureAtlasSprite snowSprite;
    private final BakedQuad.MaterialInfo[] litter = new BakedQuad.MaterialInfo[LITTER_NAMES.length];
    private final BlockStateModel[] snow = new BlockStateModel[2 * 16];
    private final BlockStateModel[] flowers = new BlockStateModel[FLOWERS * FLOWER_SPOTS];
    private final BlockStateModel[] icicles = new BlockStateModel[4];
    private final Map<Long, BlockStateModel> litterModels = new ConcurrentHashMap<>();

    final SnowDusting dusting;

    private Decorations(Function<Identifier, TextureAtlasSprite> sprites, SnowDusting dusting) {
        this.dusting = dusting;
        snowSprite = sprites.apply(Identifier.withDefaultNamespace("block/snow"));
        BakedQuad.MaterialInfo snowMaterial = Quads.material(snowSprite, -1, true);
        for (int i = 0; i < snow.length; i++) {
            float height = (i >> 4) == 0 ? 1 / 16F : 2 / 16F;
            QuadCollection.Builder quads = new QuadCollection.Builder();
            quads.addUnculledFace(Quads.face(snowMaterial, -1, Direction.UP, 0, 0, 0, 1, height, 1));
            for (Direction side : Direction.Plane.HORIZONTAL) {
                if ((i & 1 << side.get2DDataValue()) != 0) {
                    quads.addUnculledFace(Quads.face(snowMaterial, -1, side, 0, 0, 0, 1, height, 1));
                }
            }
            snow[i] = model(quads, snowSprite);
        }
        for (int i = 0; i < LITTER_NAMES.length; i++) {
            litter[i] = Quads.material(sprites.apply(TrueSeasons.id("block/litter_" + LITTER_NAMES[i])), -1, true);
        }
        for (int kind = 0; kind < FLOWERS; kind++) {
            TextureAtlasSprite sprite = sprites.apply(TrueSeasons.id("block/meadow_" + FLOWER_NAMES[kind]));
            BakedQuad.MaterialInfo material = Quads.material(sprite, -1, false);
            RandomSource random = RandomSource.create(kind * 31L + 5);
            for (int spot = 0; spot < FLOWER_SPOTS; spot++) {
                QuadCollection.Builder quads = new QuadCollection.Builder();
                float size = 0.26F + random.nextFloat() * 0.08F;
                Quads.cross(quads, material, 0.35F + random.nextFloat() * 0.3F, 0, 0.35F + random.nextFloat() * 0.3F, size, size * 2);
                flowers[kind * FLOWER_SPOTS + spot] = model(quads, sprite);
            }
        }
        TextureAtlasSprite ice = sprites.apply(TrueSeasons.id("block/icicles"));
        BakedQuad.MaterialInfo iceMaterial = Quads.material(ice, -1, false);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            icicles[side.get2DDataValue()] = icicleRow(iceMaterial, side);
        }
    }

    public static void rebuild(Function<Identifier, TextureAtlasSprite> sprites, SnowDusting dusting) {
        instance = new Decorations(sprites, dusting);
    }

    static @Nullable Decorations get() {
        return instance;
    }

    BlockStateModel snow(boolean deep, int openSides) {
        return snow[(deep ? 16 : 0) + openSides];
    }

    BlockStateModel flower(int kind, int spot) {
        return flowers[kind * FLOWER_SPOTS + spot];
    }

    BlockStateModel icicles(Direction side) {
        return icicles[side.get2DDataValue()];
    }

    /** @param turn quarter turns, so that neighbouring blocks do not repeat */
    BlockStateModel litter(int density, int turn, int color) {
        long key = (long) (density * 4 + turn) << 32 | color & 0xFFFFFFFFL;
        return litterModels.computeIfAbsent(key, k -> {
            QuadCollection.Builder quads = new QuadCollection.Builder();
            float y = 0.006F + density * 0.004F + turn * 0.001F;
            float[][] uv = {{0, 0}, {0, 16}, {16, 16}, {16, 0}};
            float[] a = uv[turn];
            float[] b = uv[turn + 1 & 3];
            float[] c = uv[turn + 2 & 3];
            float[] d = uv[turn + 3 & 3];
            quads.addUnculledFace(Quads.quad(litter[density], ARGB.opaque(color), Direction.UP, Quads.v(0, y, 0), Quads.v(0, y, 1), Quads.v(1, y, 1),
                Quads.v(1, y, 0), a[0], a[1], b[0], b[1], c[0], c[1], d[0], d[1]));
            return model(quads, litter[density].sprite());
        });
    }

    /** Hangs just inside the given edge. Drawn from the block above, so it reaches down from y = 0. */
    private static BlockStateModel icicleRow(BakedQuad.MaterialInfo material, Direction side) {
        QuadCollection.Builder quads = new QuadCollection.Builder();
        for (float inset : new float[] {0.03F, 0.16F}) {
            float cx = 0.5F + side.getStepX() * (0.5F - inset);
            float cz = 0.5F + side.getStepZ() * (0.5F - inset);
            float hx = Math.abs(side.getStepZ()) * 0.5F;
            float hz = Math.abs(side.getStepX()) * 0.5F;
            float length = inset < 0.1F ? 0.62F : 0.4F;
            boolean flip = inset > 0.1F;
            var a = Quads.v(cx - hx, 0, cz - hz);
            var b = Quads.v(cx - hx, -length, cz - hz);
            var c = Quads.v(cx + hx, -length, cz + hz);
            var d = Quads.v(cx + hx, 0, cz + hz);
            float left = flip ? 16 : 0;
            float right = 16 - left;
            quads.addUnculledFace(Quads.quad(material, -1, side, a, b, c, d, left, 0, left, 16, right, 16, right, 0));
            quads.addUnculledFace(Quads.quad(material, -1, side, d, c, b, a, right, 0, right, 16, left, 16, left, 0));
        }
        return model(quads, material.sprite());
    }

    static BlockStateModel model(QuadCollection.Builder quads, TextureAtlasSprite particle) {
        return new Single(Quads.part(quads, particle));
    }

    private record Single(BlockStateModelPart part) implements BlockStateModel {
        @Override
        public void collectParts(RandomSource random, List<BlockStateModelPart> output) {
            output.add(part);
        }

        @Override
        public Material.Baked particleMaterial() {
            return part.particleMaterial();
        }

        @Override
        public int materialFlags() {
            return part.materialFlags();
        }
    }
}
