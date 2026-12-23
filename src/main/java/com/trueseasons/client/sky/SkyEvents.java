package com.trueseasons.client.sky;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.trueseasons.Config;
import com.trueseasons.client.fx.Ambience;
import com.trueseasons.season.SeasonClock;
import com.trueseasons.season.SeasonState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;

/** Rare things to look up for: rainbows after rain, auroras on clear winter nights, silent lightning in summer heat. */
public final class SkyEvents {
    private static final int[] RAINBOW = {0xFF3020, 0xFF8A1E, 0xFFE838, 0x46D84A, 0x2AA4F0, 0x3A54E0, 0x8A3CD0};
    private static final int ARC_STEPS = 48;
    private static final int CURTAIN_STEPS = 64;

    private static float wetness;
    private static float rainbow;
    private static float aurora;
    private static int thunderIn = -1;

    private SkyEvents() {
    }

    public static void tick(ClientLevel level) {
        SeasonState season = SeasonClock.get();
        boolean enabled = Config.SKY_EVENTS.get() && level.dimensionType().hasSkyLight();
        float rain = level.getRainLevel(1);
        long time = Math.floorMod(level.getOverworldClockTime(), 24000L);

        // Rain fills the air with water; a rainbow needs that and the sun together.
        wetness = rain > 0.5F ? Math.min(1, wetness + 0.004F) : Math.max(0, wetness - 1 / 3000F);
        boolean sunUp = time > 400 && time < 11600;
        float likely = Math.clamp(season.fresh + season.lush * 0.7F + season.leafFall * 0.3F, 0F, 1F);
        float rainbowTarget = enabled && sunUp ? Math.clamp(wetness * 1.6F, 0F, 1F) * Math.clamp(1 - rain * 1.6F, 0F, 1F) * likely : 0;
        rainbow += (rainbowTarget * Ambience.seasonality - rainbow) * 0.01F;

        boolean night = time > 13600 && time < 22400;
        // Not every night: the aurora fades in and out over several days.
        float activity = Math.clamp(0.55F + Mth.sin(level.getOverworldClockTime() / 24000 * 2.399F) * 0.8F, 0F, 1F);
        float auroraTarget = enabled && night ? Math.clamp(season.cold * 1.3F - 0.2F, 0F, 1F) * activity * (1 - rain) * Ambience.seasonality : 0;
        aurora += (auroraTarget - aurora) * 0.008F;

        if (enabled && season.heat > 0.3F && time > 12800 && time < 22500 && rain < 0.1F && Ambience.seasonality > 0.3F && level.getRandom().nextInt(900) == 0) {
            level.setSkyFlashTime(2 + level.getRandom().nextInt(3));
            thunderIn = 60 + level.getRandom().nextInt(80);
        }
        if (thunderIn >= 0 && thunderIn-- == 0) {
            var camera = Minecraft.getInstance().gameRenderer.mainCamera().position();
            level.playLocalSound(camera.x, camera.y + 12, camera.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 0.16F * Ambience.exposure, 0.5F, false);
        }
    }

    public static void onSubmitGeometry(SubmitCustomGeometryEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || rainbow < 0.01F && aurora < 0.01F) {
            return;
        }
        // Everything is placed by angle, so the distance only has to stay in front of the fog at the edge of the world.
        float distance = Math.min(minecraft.options.getEffectiveRenderDistance() * 16 * 0.8F, 230);
        long clock = Math.floorMod(minecraft.level.getOverworldClockTime(), 24000L);
        float time = event.getLevelRenderState().gameTime % 240000L + event.getLevelRenderState().worldPartialTicks;
        if (rainbow >= 0.01F) {
            // Blended rather than added: added light turns white against a bright sky. This type also draws both sides.
            float strength = rainbow;
            event.getSubmitNodeCollector().submitCustomGeometry(event.getPoseStack(), RenderTypes.debugQuads(),
                (pose, buffer) -> drawRainbow(pose, buffer, distance, strength, clock));
        }
        if (aurora >= 0.01F) {
            float strength = aurora;
            event.getSubmitNodeCollector().submitCustomGeometry(event.getPoseStack(), RenderTypes.lightning(),
                (pose, buffer) -> drawAurora(pose, buffer, distance, strength, time));
        }
    }

    /** A 42 degree arc around the point opposite the sun. */
    private static void drawRainbow(PoseStack.Pose pose, VertexConsumer buffer, float distance, float strength, long clock) {
        float sun = clock / 12000F * Mth.PI;
        float west = clock < 6000 ? -1 : 1;
        // Physically there is no rainbow at noon. Keep the top of the arc visible all day instead.
        float drop = Math.min(Mth.sin(sun) * 0.9F, 0.36F);
        for (int pass = 0; pass < 2; pass++) {
            float inner = pass == 0 ? 0.71F : 0.92F;
            float width = pass == 0 ? 0.0125F : 0.015F;
            float alpha = strength * (pass == 0 ? 0.42F : 0.14F);
            for (int band = 0; band < RAINBOW.length; band++) {
                int color = RAINBOW[pass == 0 ? RAINBOW.length - 1 - band : band];
                float r0 = inner + band * width;
                float r1 = r0 + width * 1.25F;
                for (int i = 0; i < ARC_STEPS; i++) {
                    float a0 = Mth.PI * i / ARC_STEPS;
                    float a1 = Mth.PI * (i + 1) / ARC_STEPS;
                    int c0 = ARGB.color(alpha * footFade(a0, r0, drop), color);
                    int c1 = ARGB.color(alpha * footFade(a1, r0, drop), color);
                    arc(pose, buffer, distance, west, drop, a0, r0, c0);
                    arc(pose, buffer, distance, west, drop, a0, r1, c0);
                    arc(pose, buffer, distance, west, drop, a1, r1, c1);
                    arc(pose, buffer, distance, west, drop, a1, r0, c1);
                }
            }
        }
    }

    private static float footFade(float angle, float radius, float drop) {
        return Math.clamp((Mth.sin(angle) * radius - drop + 0.12F) * 5, 0F, 1F);
    }

    private static void arc(PoseStack.Pose pose, VertexConsumer buffer, float distance, float west, float drop, float angle, float radius, int color) {
        float x = west * distance * 0.8F;
        float y = (Mth.sin(angle) * radius - drop) * distance * 0.8F;
        float z = Mth.cos(angle) * radius * distance * 0.8F;
        buffer.addVertex(pose, x, y, z).setColor(color);
    }

    /** Folded curtains of light in the northern sky. */
    private static void drawAurora(PoseStack.Pose pose, VertexConsumer buffer, float distance, float strength, float time) {
        for (int curtain = 0; curtain < 3; curtain++) {
            float base = 0.36F + curtain * 0.2F;
            float height = 0.34F - curtain * 0.05F;
            float phase = curtain * 2.1F;
            for (int i = 0; i < CURTAIN_STEPS; i++) {
                float t0 = i / (float) CURTAIN_STEPS;
                float t1 = (i + 1) / (float) CURTAIN_STEPS;
                float a0 = curtainAlpha(t0, phase, time) * strength;
                float a1 = curtainAlpha(t1, phase, time) * strength;
                int low0 = ARGB.color(a0 * 0.85F, 0x38F08A);
                int low1 = ARGB.color(a1 * 0.85F, 0x38F08A);
                int mid0 = ARGB.color(a0 * 0.5F, 0x2CC8B4);
                int mid1 = ARGB.color(a1 * 0.5F, 0x2CC8B4);
                int top = ARGB.color(0F, 0x8A3CD8);
                for (int side = 0; side < 2; side++) {
                    boolean flip = side == 1;
                    strip(pose, buffer, distance, flip ? t1 : t0, flip ? t0 : t1, phase, time, base - 0.05F, base, 0, 0, flip ? low1 : low0, flip ? low0 : low1);
                    strip(pose, buffer, distance, flip ? t1 : t0, flip ? t0 : t1, phase, time, base, base + height * 0.4F, flip ? low1 : low0,
                        flip ? low0 : low1, flip ? mid1 : mid0, flip ? mid0 : mid1);
                    strip(pose, buffer, distance, flip ? t1 : t0, flip ? t0 : t1, phase, time, base + height * 0.4F, base + height, flip ? mid1 : mid0,
                        flip ? mid0 : mid1, top, top);
                }
            }
        }
    }

    private static float curtainAlpha(float t, float phase, float time) {
        float ends = Mth.sin(t * Mth.PI);
        float rays = 0.55F + 0.45F * Mth.sin(t * 47 + time * 0.021F + phase * 3) * Mth.sin(t * 19 - time * 0.013F + phase);
        float pulse = 0.65F + 0.35F * Mth.sin(t * 6 - time * 0.009F + phase);
        return ends * rays * pulse;
    }

    private static void strip(PoseStack.Pose pose, VertexConsumer buffer, float distance, float t0, float t1, float phase, float time, float low, float high,
        int low0, int low1, int high0, int high1) {
        curtain(pose, buffer, distance, t0, phase, time, low, low0);
        curtain(pose, buffer, distance, t1, phase, time, low, low1);
        curtain(pose, buffer, distance, t1, phase, time, high, high1);
        curtain(pose, buffer, distance, t0, phase, time, high, high0);
    }

    private static void curtain(PoseStack.Pose pose, VertexConsumer buffer, float distance, float t, float phase, float time, float elevation, int color) {
        float azimuth = (t - 0.5F) * 2.7F + Mth.sin(t * 13 + time * 0.0042F + phase) * 0.09F + Mth.sin(t * 29 - time * 0.0071F + phase * 2) * 0.03F;
        float lift = elevation + Mth.sin(t * 7 + time * 0.003F + phase) * 0.06F;
        float flat = Mth.cos(lift) * distance;
        buffer.addVertex(pose, Mth.sin(azimuth) * flat, Mth.sin(lift) * distance, -Mth.cos(azimuth) * flat).setColor(color);
    }
}
