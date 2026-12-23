package com.trueseasons.mixin;

import com.trueseasons.client.LeafKind;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Smooth lighting darkens anything next to leaves. Without leaves, trunks should stand in the open light. */
@Mixin(targets = "net.minecraft.client.renderer.block.BlockModelLighter$Cache")
abstract class ShadeCacheMixin {
    @Inject(method = "getShadeBrightness", at = @At("HEAD"), cancellable = true)
    private void trueseasons$bareBranchesCastNoShade(BlockState state, BlockAndTintGetter level, BlockPos pos, CallbackInfoReturnable<Float> result) {
        if (LeafKind.isBare(level, pos, state)) {
            result.setReturnValue(1F);
        }
    }
}
