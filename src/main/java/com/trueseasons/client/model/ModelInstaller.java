package com.trueseasons.client.model;

import com.trueseasons.TrueSeasons;
import com.trueseasons.client.LeafKind;
import com.trueseasons.client.world.Decorations;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.event.ModelEvent;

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
        event.getBakingResult().blockStateModels().replaceAll((state, model) -> {
            LeafKind kind = LeafKind.of(state);
            if (kind == null) {
                return model;
            }
            String plain = kind.look == LeafKind.Look.AUTUMN_ONLY ? "block/birch_leaves" : "block/oak_leaves";
            return wrapped.computeIfAbsent(model, original -> new SeasonalLeavesModel(original, kind, atlas.getSprite(kind.logTexture), snow, bud,
                sprite(atlas, Identifier.withDefaultNamespace(plain)), blossom));
        });
        Decorations.rebuild(id -> sprite(atlas, id));
    }

    private static TextureAtlasSprite sprite(SpriteLoader.Preparations atlas, Identifier id) {
        TextureAtlasSprite sprite = atlas.getSprite(id);
        return sprite != null ? sprite : atlas.missing();
    }
}
