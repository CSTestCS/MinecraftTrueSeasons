package com.trueseasons.client.model;

import com.trueseasons.TrueSeasons;
import com.trueseasons.client.LeafKind;
import com.trueseasons.client.world.Decorations;
import com.trueseasons.client.world.SnowDusting;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ModelEvent;
import org.jspecify.annotations.Nullable;

/** Wraps the finished models of every leaf block. Runs again whenever resource packs change. */
public final class ModelInstaller {
    private ModelInstaller() {
    }

    public static void onModifyBakingResult(ModelEvent.ModifyBakingResult event) {
        SpriteLoader.Preparations atlas = event.getBlockAtlasPreparations();
        TextureAtlasSprite snow = sprite(atlas, Identifier.withDefaultNamespace("block/snow"));
        TextureAtlasSprite bud = sprite(atlas, TrueSeasons.id("block/bud"));
        TextureAtlasSprite blossom = sprite(atlas, TrueSeasons.id("block/blossom"));
        Map<BlockStateModel, BlockStateModel> wrapped = new HashMap<>();
        Map<BlockState, BlockStateModel> models = event.getBakingResult().blockStateModels();
        // The particle texture of a log is its bark, whatever the mod it comes from calls the file.
        Function<BlockState, @Nullable TextureAtlasSprite> barkOf = log -> {
            BlockStateModel model = models.get(log.getBlock().defaultBlockState());
            return model == null ? null : model.particleMaterial().sprite();
        };
        models.replaceAll((state, model) -> {
            LeafKind kind = LeafKind.of(state);
            if (kind == null) {
                return model;
            }
            String plain = kind.look == LeafKind.Look.AUTUMN_ONLY ? "block/birch_leaves" : "block/oak_leaves";
            return wrapped.computeIfAbsent(model, original -> new SeasonalLeavesModel(original, kind, barkOf, atlas.getSprite(kind.logTexture), snow, bud,
                sprite(atlas, Identifier.withDefaultNamespace(plain)), blossom));
        });
        Decorations.rebuild(id -> sprite(atlas, id), new SnowDusting(models, atlas::getSprite));
    }

    private static TextureAtlasSprite sprite(SpriteLoader.Preparations atlas, Identifier id) {
        TextureAtlasSprite sprite = atlas.getSprite(id);
        return sprite != null ? sprite : atlas.missing();
    }
}
