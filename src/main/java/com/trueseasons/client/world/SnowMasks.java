package com.trueseasons.client.world;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.MapCodec;
import com.trueseasons.TrueSeasons;
import com.trueseasons.season.Noise;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.ARGB;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Makes a dusting of snow to fit every block texture in the game, including those of resource packs and other mods.
 *
 * <p>Snow is half transparent and settles in the darkest pixels first: the cracks between cobbles, the gaps between
 * blades of grass. The bright pixels that give a block its look stay clear for longest. Each generated sprite holds
 * {@link #LEVELS} amounts of snow stacked on top of each other, lightest first.
 */
public record SnowMasks() implements SpriteSource {
    public static final MapCodec<SnowMasks> CODEC = MapCodec.unit(new SnowMasks());
    static final int LEVELS = 4;

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final FileToIdConverter BLOCK_TEXTURES = new FileToIdConverter("textures/block", ".png");
    /** Share of the pixels that are covered at each level. */
    private static final float[] COVERAGE = {0.18F, 0.36F, 0.54F, 0.72F};
    private static final int ALPHA = 128;
    private static final int MAX_SIZE = 32;

    /** The mask belonging to a sprite of the block atlas. */
    static Identifier maskOf(Identifier sprite) {
        return TrueSeasons.id("snow/" + sprite.getNamespace() + "/" + sprite.getPath());
    }

    @Override
    public void run(ResourceManager resources, SpriteSource.Output output) {
        BLOCK_TEXTURES.listMatchingResources(resources).forEach((file, resource) -> {
            if (!file.getNamespace().equals(TrueSeasons.MOD_ID)) {
                Identifier mask = maskOf(BLOCK_TEXTURES.fileToId(file).withPrefix("block/"));
                output.add(mask, loader -> create(mask, resource));
            }
        });
    }

    /** @return null for textures that cannot be the top of a block, such as flowers, doors and glass */
    private static @Nullable SpriteContents create(Identifier id, Resource resource) {
        try (InputStream stream = resource.open(); NativeImage texture = NativeImage.read(stream)) {
            // Animations are a strip of square frames; the first one will do.
            int frame = Math.min(texture.getWidth(), texture.getHeight());
            int size = Math.min(frame, MAX_SIZE);
            float[] brightness = new float[size * size];
            int solid = 0;
            for (int i = 0; i < brightness.length; i++) {
                int pixel = texture.getPixel(i % size * frame / size, i / size * frame / size);
                boolean opaque = ARGB.alpha(pixel) > 200;
                solid += opaque ? 1 : 0;
                brightness[i] = opaque ? ARGB.red(pixel) * 0.30F + ARGB.green(pixel) * 0.59F + ARGB.blue(pixel) * 0.11F : -1;
            }
            if (solid < brightness.length * (id.getPath().contains("leaves") ? 0.3F : 0.95F)) {
                return null;
            }
            return new SpriteContents(id, new FrameSize(size, size * LEVELS), paint(brightness, size, solid));
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("No snow for {}", id, e);
            return null;
        }
    }

    private static NativeImage paint(float[] brightness, int size, int solid) {
        float[] sorted = brightness.clone();
        Arrays.sort(sorted);
        int clear = sorted.length - solid;
        float[] order = new float[brightness.length];
        for (int i = 0; i < order.length; i++) {
            if (brightness[i] < 0) {
                order[i] = Float.MAX_VALUE;
                continue;
            }
            // Rank rather than brightness, so that dark, pale and low-contrast textures all get their share. Equal pixels tie.
            float rank = (firstAbove(sorted, brightness[i], false) + firstAbove(sorted, brightness[i], true) - 2 * clear) / (2F * solid);
            int x = i % size * 16 / size;
            int y = i / size * 16 / size;
            // Some disorder keeps it from looking like a printed pattern, and lets it gather in clumps on plain blocks.
            order[i] = rank * 0.74F + Noise.smooth(x, y, 3.2F, 91) * 0.16F + (Noise.hash(i % size, 0, i / size, 92) >>> 8) / (float) (1 << 24) * 0.10F;
        }
        float[] ranked = order.clone();
        Arrays.sort(ranked);
        NativeImage image = new NativeImage(size, size * LEVELS, true);
        for (int level = 0; level < LEVELS; level++) {
            float limit = ranked[Math.min(solid - 1, Math.round(solid * COVERAGE[level]))];
            for (int i = 0; i < order.length; i++) {
                int shade = 238 + (Noise.hash(i % size, 1, i / size, 93) >>> 8) % 18;
                int color = ARGB.color(order[i] < limit ? ALPHA : 0, shade - 6, shade - 2, Math.min(255, shade + 4));
                image.setPixel(i % size, level * size + i / size, color);
            }
        }
        return image;
    }

    private static int firstAbove(float[] sorted, float value, boolean strictly) {
        int low = 0;
        int high = sorted.length;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (sorted[middle] < value || strictly && sorted[middle] == value) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }

    @Override
    public MapCodec<SnowMasks> codec() {
        return CODEC;
    }
}
