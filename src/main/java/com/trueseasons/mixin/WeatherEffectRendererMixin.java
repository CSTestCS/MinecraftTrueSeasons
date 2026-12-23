package com.trueseasons.mixin;

import com.trueseasons.Config;
import com.trueseasons.client.fx.Ambience;
import com.trueseasons.season.Season;
import com.trueseasons.season.SeasonClock;
import com.trueseasons.season.SeasonState;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Soft spring showers and autumn drizzle against heavy summer downpours. */
@Mixin(WeatherEffectRenderer.class)
abstract class WeatherEffectRendererMixin {
    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void trueseasons$intensity(ClientLevel level, float partialTicks, Vec3 cameraPos, WeatherRenderState state, CallbackInfo callback) {
        if (state.intensity > 0 && Config.SEASONAL_WEATHER.get()) {
            SeasonState season = SeasonClock.get();
            float gentle = season.weight(Season.SPRING) * 0.6F + season.weight(Season.AUTUMN) * 0.72F + season.weight(Season.SUMMER) + season.weight(Season.WINTER);
            float storm = level.getThunderLevel(partialTicks);
            state.intensity *= Mth.lerp(Ambience.seasonality, 1, Mth.lerp(storm, gentle, 1));
        }
    }
}
