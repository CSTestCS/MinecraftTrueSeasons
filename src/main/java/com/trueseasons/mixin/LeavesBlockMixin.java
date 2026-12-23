package com.trueseasons.mixin;

import com.trueseasons.client.LeafKind;
import com.trueseasons.season.Climate;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FallingParticlesLeavesBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Bare branches should not shed leaves, and green summer poplars should not shed red ones. */
@Mixin({LeavesBlock.class, FallingParticlesLeavesBlock.class})
abstract class LeavesBlockMixin {
    @Inject(method = "animateTick", at = @At("HEAD"), cancellable = true)
    private void trueseasons$noLeavesToDrop(BlockState state, Level level, BlockPos pos, RandomSource random, CallbackInfo callback) {
        LeafKind kind = LeafKind.of(state);
        if (kind != null && level instanceof ClientLevel client) {
            int climate = Climate.sample(client, pos);
            if (kind.isBare(state, pos, climate) || kind.isSwapped(pos, climate)) {
                callback.cancel();
            }
        }
    }
}
