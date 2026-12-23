package com.trueseasons.mixin;

import com.trueseasons.Config;
import com.trueseasons.client.SeasonColors;
import com.trueseasons.client.sky.Atmosphere;
import com.trueseasons.season.Climate;
import com.trueseasons.season.Noise;
import com.trueseasons.season.SeasonClock;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.core.BlockPos;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientLevel.class)
abstract class ClientLevelMixin {
    /** Runs when a colour enters the tint cache, so each column is only worked out once. */
    @Inject(method = "calculateBlockTint", at = @At("RETURN"), cancellable = true)
    private void trueseasons$tint(BlockPos pos, ColorResolver resolver, CallbackInfoReturnable<Integer> result) {
        boolean grass = resolver == BiomeColors.GRASS_COLOR_RESOLVER;
        boolean water = resolver == BiomeColors.WATER_COLOR_RESOLVER;
        if (grass || water || resolver == BiomeColors.DRY_FOLIAGE_COLOR_RESOLVER) {
            int climate = ((ClientLevel) (Object) this).getBlockTint(pos, Climate.RESOLVER);
            int base = result.getReturnValueI();
            result.setReturnValue(grass ? SeasonColors.grass(base, pos, climate)
                : water ? SeasonColors.water(base, climate) : SeasonColors.dryFoliage(base, climate));
        }
    }

    /**
     * Only this client-side query is changed: it decides what falls from the sky on screen. The rules that matter to
     * gameplay (riptide, fire, crops) use Level#precipitationAt and still follow the server.
     */
    @Inject(method = "getPrecipitationAt", at = @At("RETURN"), cancellable = true)
    private void trueseasons$rainToSnow(BlockPos pos, CallbackInfoReturnable<Biome.Precipitation> result) {
        float chill = SeasonClock.get().chill;
        if (chill <= 0 || result.getReturnValue() != Biome.Precipitation.RAIN || !Config.SEASONAL_WEATHER.get()) {
            return;
        }
        int climate = ((ClientLevel) (Object) this).getBlockTint(pos, Climate.RESOLVER);
        float temperature = Climate.temperature(climate) - chill * Climate.seasonality(climate);
        // Around freezing, rain and snow fall side by side as sleet.
        if (temperature < 0.05F + Noise.unit(pos.atY(0), 91) * 0.25F) {
            result.setReturnValue(Biome.Precipitation.SNOW);
        }
    }

    @Inject(method = "addEnvironmentAttributeLayers", at = @At("RETURN"))
    private void trueseasons$atmosphere(EnvironmentAttributeSystem.Builder builder, CallbackInfoReturnable<EnvironmentAttributeSystem.Builder> result) {
        Atmosphere.addLayers((ClientLevel) (Object) this, builder);
    }
}
