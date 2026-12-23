package com.trueseasons.client.sky;

import com.trueseasons.Config;
import com.trueseasons.client.fx.Ambience;
import com.trueseasons.season.Season;
import com.trueseasons.season.SeasonClock;
import com.trueseasons.season.SeasonState;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.material.FogType;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.joml.Vector4f;

/** Seasonal colour of sky, light, cloud and fog. */
public final class Atmosphere {
    // Red, green and blue multipliers for spring, summer, autumn, winter.
    private static final float[][] SKY = {{0.98F, 1.04F, 1.02F}, {0.84F, 0.98F, 1.08F}, {1.12F, 1.02F, 0.88F}, {1.14F, 1.08F, 0.97F}};
    private static final float[][] LIGHT = {{1.00F, 1.00F, 0.96F}, {1.00F, 0.98F, 0.91F}, {1.00F, 0.93F, 0.81F}, {0.88F, 0.94F, 1.00F}};
    private static final float[][] SUNSET = {{1.00F, 0.94F, 1.08F}, {1.06F, 0.96F, 0.80F}, {1.15F, 0.80F, 0.62F}, {1.00F, 0.86F, 1.25F}};
    private static final float[][] CLOUD = {{1.00F, 1.00F, 1.00F}, {1.00F, 1.00F, 1.00F}, {1.00F, 0.96F, 0.90F}, {0.92F, 0.95F, 1.00F}};
    private static final float[][] WATER_FOG = {{0.95F, 1.08F, 1.00F}, {0.95F, 1.06F, 1.08F}, {1.10F, 0.98F, 0.80F}, {0.86F, 0.92F, 1.02F}};

    private static float mist;

    private Atmosphere() {
    }

    /** Called while a client level is being constructed. */
    public static void addLayers(ClientLevel level, EnvironmentAttributeSystem.Builder builder) {
        if (!level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling()) {
            return;
        }
        builder.addTimeBasedLayer(EnvironmentAttributes.SKY_COLOR, (color, tick) -> tint(color, SKY));
        builder.addTimeBasedLayer(EnvironmentAttributes.FOG_COLOR, (color, tick) -> tint(color, SKY));
        builder.addTimeBasedLayer(EnvironmentAttributes.SKY_LIGHT_COLOR, (color, tick) -> tint(color, LIGHT));
        builder.addTimeBasedLayer(EnvironmentAttributes.WATER_FOG_COLOR, (color, tick) -> tint(color, WATER_FOG));
        builder.addTimeBasedLayer(EnvironmentAttributes.SUNRISE_SUNSET_COLOR, (color, tick) -> withAlpha(tint(new Vector3f(color.x(), color.y(), color.z()), SUNSET), color.w()));
        builder.addTimeBasedLayer(EnvironmentAttributes.CLOUD_COLOR, (color, tick) -> withAlpha(tint(new Vector3f(color.x(), color.y(), color.z()), CLOUD), color.w()));
    }

    private static Vector4f withAlpha(Vector3fc rgb, float alpha) {
        return new Vector4f(rgb.x(), rgb.y(), rgb.z(), alpha);
    }

    private static Vector3fc tint(Vector3fc color, float[][] table) {
        float strength = Config.ATMOSPHERE.get() ? Ambience.seasonality : 0;
        if (strength <= 0.001F) {
            return color;
        }
        SeasonState season = SeasonClock.get();
        float[] rgb = new float[3];
        for (Season which : Season.values()) {
            float weight = season.weight(which);
            for (int i = 0; i < 3; i++) {
                rgb[i] += table[which.ordinal()][i] * weight;
            }
        }
        return new Vector3f(channel(color.x(), rgb[0], strength), channel(color.y(), rgb[1], strength), channel(color.z(), rgb[2], strength));
    }

    private static float channel(float value, float multiplier, float strength) {
        return Math.clamp(value * (1 + (multiplier - 1) * strength), 0F, 1F);
    }

    public static void tick(ClientLevel level) {
        // Mist gathers before dawn and burns off by mid-morning.
        long time = Math.floorMod(level.getOverworldClockTime() + 3000, 24000L);
        float morning = Math.clamp(Math.min(time / 1500F, (6500 - time) / 2500F), 0F, 1F);
        float target = Config.ATMOSPHERE.get() ? SeasonClock.get().mist * morning * Ambience.seasonality * Ambience.exposure : 0;
        mist += (target - mist) * 0.02F;
    }

    public static void onRenderFog(ViewportEvent.RenderFog event) {
        if (event.getType() != FogType.ATMOSPHERIC || !Config.ATMOSPHERE.get()) {
            return;
        }
        float blizzard = Ambience.blizzard;
        if (mist > 0.01F) {
            thicken(event, mist * 0.85F, -8, 130);
        }
        if (blizzard > 0.01F) {
            thicken(event, blizzard, -4, 38);
        }
    }

    private static void thicken(ViewportEvent.RenderFog event, float amount, float near, float far) {
        // Interpolate visibility rather than distance; otherwise the last few percent do all the work.
        float end = Math.min(event.getFarPlaneDistance(), 1024);
        if (end <= far) {
            return;
        }
        event.setNearPlaneDistance(Mth.lerp(amount, Math.min(event.getNearPlaneDistance(), end), near));
        event.setFarPlaneDistance(1 / Mth.lerp(amount, 1 / end, 1 / far));
        event.getFogData().skyEnd = Mth.lerp(amount, event.getFogData().skyEnd, Math.min(event.getFogData().skyEnd, far * 1.6F));
    }

    public static void onFogColor(ViewportEvent.ComputeFogColor event) {
        float blizzard = Ambience.blizzard * 0.55F;
        if (blizzard > 0.01F && Config.ATMOSPHERE.get()) {
            float grey = (event.getRed() + event.getGreen() + event.getBlue()) / 3;
            float white = Math.min(1, grey * 1.55F);
            event.setRed(Mth.lerp(blizzard, event.getRed(), white * 0.96F));
            event.setGreen(Mth.lerp(blizzard, event.getGreen(), white * 0.98F));
            event.setBlue(Mth.lerp(blizzard, event.getBlue(), white));
        }
    }
}
