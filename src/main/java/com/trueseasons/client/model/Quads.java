package com.trueseasons.client.model;

import java.util.List;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.client.model.quad.BakedColors;
import net.neoforged.neoforge.client.model.quad.BakedNormals;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/** Helpers for building quads directly, without going through model files. Positions are in blocks. */
public final class Quads {
    private static final float TILT = 1.0E-4F;
    public static final BlockStateModelPart NOTHING = new Part(QuadCollection.EMPTY, new Material.Baked(null, false), true);

    private Quads() {
    }

    public static BakedQuad.MaterialInfo material(TextureAtlasSprite sprite, int tintIndex, boolean ambientOcclusion) {
        return BakedQuad.MaterialInfo.of(new Material.Baked(sprite, false), sprite.transparency(), tintIndex, null, 0, ambientOcclusion);
    }

    /** Corners run counter-clockwise seen from the front; UVs are in texture pixels, 0-16. */
    public static BakedQuad quad(BakedQuad.MaterialInfo material, int color, Direction shade, Vector3fc a, Vector3fc b, Vector3fc c, Vector3fc d,
        float ua, float va, float ub, float vb, float uc, float vc, float ud, float vd) {
        TextureAtlasSprite sprite = material.sprite();
        return new BakedQuad(new Vector3f(a), new Vector3f(b), new Vector3f(c), new Vector3f(d), uv(sprite, ua, va), uv(sprite, ub, vb),
            uv(sprite, uc, vc), uv(sprite, ud, vd), shade, material, BakedNormals.of(BakedNormals.computeQuadNormal(a, b, c, d)), BakedColors.of(color));
    }

    private static long uv(TextureAtlasSprite sprite, float u, float v) {
        return UVPair.pack(sprite.getU(u / 16F), sprite.getV(v / 16F));
    }

    /** One face of an axis-aligned box, textured as if cut from a full block. */
    public static BakedQuad face(BakedQuad.MaterialInfo material, int color, Direction side, float x0, float y0, float z0, float x1, float y1, float z1) {
        float w = 16;
        return switch (side) {
            case UP -> quad(material, color, side, v(x0, y1, z0), v(x0, y1, z1), v(x1, y1, z1), v(x1, y1, z0),
                x0 * w, z0 * w, x0 * w, z1 * w, x1 * w, z1 * w, x1 * w, z0 * w);
            case DOWN -> quad(material, color, side, v(x0, y0, z1), v(x0, y0, z0), v(x1, y0, z0), v(x1, y0, z1),
                x0 * w, z1 * w, x0 * w, z0 * w, x1 * w, z0 * w, x1 * w, z1 * w);
            case NORTH -> quad(material, color, side, v(x1, y1, z0), v(x1, y0, z0), v(x0, y0, z0), v(x0, y1, z0),
                x0 * w, w - y1 * w, x0 * w, w - y0 * w, x1 * w, w - y0 * w, x1 * w, w - y1 * w);
            case SOUTH -> quad(material, color, side, v(x0, y1, z1), v(x0, y0, z1), v(x1, y0, z1), v(x1, y1, z1),
                x0 * w, w - y1 * w, x0 * w, w - y0 * w, x1 * w, w - y0 * w, x1 * w, w - y1 * w);
            case WEST -> quad(material, color, side, v(x0, y1, z0), v(x0, y0, z0), v(x0, y0, z1), v(x0, y1, z1),
                z0 * w, w - y1 * w, z0 * w, w - y0 * w, z1 * w, w - y0 * w, z1 * w, w - y1 * w);
            case EAST -> quad(material, color, side, v(x1, y1, z1), v(x1, y0, z1), v(x1, y0, z0), v(x1, y1, z0),
                z0 * w, w - y1 * w, z0 * w, w - y0 * w, z1 * w, w - y0 * w, z1 * w, w - y1 * w);
        };
    }

    /** Two crossed, double-sided vertical planes, like a flower. */
    public static void cross(QuadCollection.Builder out, BakedQuad.MaterialInfo material, float cx, float y0, float cz, float radius, float height) {
        for (int i = 0; i < 2; i++) {
            float dx = radius;
            float dz = i == 0 ? radius : -radius;
            Vector3f a = v(cx - dx, y0 + height, cz - dz);
            Vector3f b = v(cx - dx, y0, cz - dz);
            Vector3f c = v(cx + dx, y0, cz + dz);
            Vector3f d = v(cx + dx, y0 + height, cz + dz);
            out.addUnculledFace(quad(material, -1, Direction.UP, a, b, c, d, 0, 0, 0, 16, 16, 16, 16, 0));
            out.addUnculledFace(quad(material, -1, Direction.UP, d, c, b, a, 16, 0, 16, 16, 0, 16, 0, 0));
        }
    }

    public static Vector3f v(float x, float y, float z) {
        return new Vector3f(x, y, z);
    }

    public static BlockStateModelPart part(QuadCollection.Builder quads, TextureAtlasSprite particle) {
        return new Part(quads.build(), new Material.Baked(particle, false), true);
    }

    /**
     * Lit evenly by the light in the block itself.
     *
     * <p>Leaves count as full blocks, and for those the game lights every level or upright face from the block next door, even
     * if the face is well inside. Beside a log that is pitch black. Tilting the faces by a hair avoids it.
     */
    public static BlockStateModelPart evenlyLit(QuadCollection.Builder quads, TextureAtlasSprite particle) {
        QuadCollection.Builder tilted = new QuadCollection.Builder();
        for (BakedQuad quad : quads.build().getQuads(null)) {
            Vector3f corner = new Vector3f(quad.position0());
            int axis = quad.direction().getAxis().ordinal();
            corner.setComponent(axis, corner.get(axis) + (corner.get(axis) < 0.5F ? TILT : -TILT));
            tilted.addUnculledFace(new BakedQuad(corner, quad.position1(), quad.position2(), quad.position3(), quad.packedUV0(), quad.packedUV1(),
                quad.packedUV2(), quad.packedUV3(), quad.direction(), quad.materialInfo(), quad.bakedNormals(), quad.bakedColors()));
        }
        return new Part(tilted.build(), new Material.Baked(particle, false), false);
    }

    private record Part(QuadCollection quads, Material.Baked particleMaterial, boolean useAmbientOcclusion) implements BlockStateModelPart {
        @Override
        public List<BakedQuad> getQuads(@Nullable Direction direction) {
            return quads.getQuads(direction);
        }

        @Override
        public int materialFlags() {
            return quads.materialFlags();
        }
    }
}
