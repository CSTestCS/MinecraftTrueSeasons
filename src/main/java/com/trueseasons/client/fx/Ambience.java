package com.trueseasons.client.fx;

import com.trueseasons.Config;
import com.trueseasons.client.LeafKind;
import com.trueseasons.client.SeasonColors;
import com.trueseasons.client.fx.SeasonParticle.Kind;
import com.trueseasons.client.world.GroundCover;
import com.trueseasons.season.Climate;
import com.trueseasons.season.SeasonClock;
import com.trueseasons.season.SeasonState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Fills the air around the player with whatever belongs there today. */
public final class Ambience {
    private static final int RADIUS = 22;

    /** How seasonal the climate is where the camera stands, eased so that crossing a biome border is not abrupt. */
    public static float seasonality;
    /** 0-1, rises during snowy thunderstorms. */
    public static float blizzard;
    /** 0-1, how exposed to the sky the camera is. */
    public static float exposure;

    private Ambience() {
    }

    public static void tick(Minecraft minecraft, ClientLevel level, LocalPlayer player) {
        SeasonState season = SeasonClock.get();
        BlockPos camera = BlockPos.containing(minecraft.gameRenderer.mainCamera().position());
        boolean loaded = level.hasChunkAt(camera);
        int climate = loaded ? Climate.sample(level, camera) : 0;
        boolean outdoors = level.dimensionType().hasSkyLight();
        float rain = level.getRainLevel(1);
        float thunder = level.getThunderLevel(1);
        seasonality += ((outdoors ? Climate.seasonality(climate) : 0) - seasonality) * 0.05F;
        float sky = loaded && outdoors ? Math.clamp((level.getBrightness(LightLayer.SKY, camera) - 6) / 8F, 0F, 1F) : 0;
        exposure += (sky - exposure) * 0.05F;
        boolean snowing = loaded && level.getPrecipitationAt(camera) == Biome.Precipitation.SNOW;
        float storm = Config.SEASONAL_WEATHER.get() && snowing ? thunder * season.cold * seasonality * exposure : 0;
        blizzard += (storm - blizzard) * 0.03F;
        Wind.tick(level.getGameTime(), season, rain, thunder);

        if (outdoors && loaded) {
            Soundscape.tick(minecraft, level, camera, season, rain);
            float amount = Config.PARTICLES.get().floatValue() * switch (minecraft.options.particles().get()) {
                case ParticleStatus.ALL -> 1F;
                case ParticleStatus.DECREASED -> 0.5F;
                case ParticleStatus.MINIMAL -> 0F;
            };
            if (amount > 0 && seasonality > 0.05F) {
                fromLeaves(level, camera, season, amount);
                fromAir(level, camera, season, rain, snowing, amount);
                fromGround(level, camera, season, rain, amount);
                fromCreatures(level, player, season, climate);
            }
        }
    }

    private static BlockPos randomNearby(RandomSource random, BlockPos center, int radius, int height) {
        return center.offset(random.nextInt(radius * 2 + 1) - radius, random.nextInt(height * 2 + 1) - height, random.nextInt(radius * 2 + 1) - radius);
    }

    /** Falling leaves in autumn, blossom petals in spring, and snow sliding off evergreen boughs in winter. */
    private static void fromLeaves(ClientLevel level, BlockPos camera, SeasonState season, float amount) {
        if (season.leafFall <= 0 && season.blossom <= 0 && season.snow <= 0) {
            return;
        }
        RandomSource random = level.getRandom();
        int samples = (int) (150 * amount * (1 + Wind.gust * 2));
        for (int i = 0; i < samples; i++) {
            BlockPos pos = randomNearby(random, camera, RADIUS, 14);
            BlockState state = level.getBlockState(pos);
            LeafKind kind = LeafKind.of(state);
            if (kind == null || !level.getBlockState(pos.below()).isAir()) {
                continue;
            }
            int climate = Climate.sample(level, pos);
            double x = pos.getX() + random.nextDouble();
            double y = pos.getY() - 0.06;
            double z = pos.getZ() + random.nextDouble();
            if (kind.isEvergreen()) {
                if (Climate.snow(season, climate) > 0.4F && random.nextInt(60) == 0) {
                    for (int n = 0; n < 7; n++) {
                        SeasonParticle.spawn(level, Kind.POWDER, x + random.nextGaussian() * 0.12, y, z + random.nextGaussian() * 0.12, 0xFFFFFF);
                    }
                }
            } else if (random.nextFloat() < season.leafFall * 0.35F * Climate.seasonality(climate) && !kind.isBare(state, pos, climate)
                && kind.look != LeafKind.Look.FIXED) {
                int base = kind.palette[random.nextInt(3)];
                int color = kind.look == LeafKind.Look.TINTED ? SeasonColors.mix(SeasonColors.leaves(kind, base, pos, climate), base, 0.3F) : base;
                SeasonParticle.spawn(level, Kind.LEAF, x, y, z, color);
            } else if (random.nextFloat() < 0.16F && kind.hasBlossom(pos, climate)) {
                SeasonParticle.spawn(level, Kind.PETAL, x, y, z, kind.blossom);
            }
        }
    }

    private static void fromAir(ClientLevel level, BlockPos camera, SeasonState season, float rain, boolean snowing, float amount) {
        RandomSource random = level.getRandom();
        if (Config.SEASONAL_WEATHER.get()) {
            // Light flurries come and go on dry winter days; real snowfall gets extra flakes between the vanilla sheets.
            float flurry = Math.clamp(Mth.sin(level.getGameTime() * 0.0009F) + Mth.sin(level.getGameTime() * 0.00037F + 1) * 0.8F, 0F, 1F);
            float flakes = snowing ? Math.max(flurry * 0.5F * (1 - rain), rain * 1.2F) * Math.min(1, season.cold * 1.4F) * seasonality : 0;
            spawnFalling(level, camera, Kind.FLAKE, flakes * 9 * amount, 13, 0xFFFFFF);
            spawnFalling(level, camera, Kind.BLIZZARD, blizzard * 40 * amount, 12, 0xF4F8FF);
        }
        // Loose leaves torn from somewhere upwind.
        if (Wind.gust > 0.4F && rain < 0.7F) {
            int[] palette = LeafKind.of(Blocks.OAK_LEAVES.defaultBlockState()).palette;
            spawnFalling(level, camera, Kind.LEAF, season.leafFall * Wind.gust * 0.9F * seasonality * amount, 16, palette[random.nextInt(3)]);
        }
    }

    private static void spawnFalling(ClientLevel level, BlockPos camera, Kind kind, float perTick, int radius, int color) {
        RandomSource random = level.getRandom();
        for (float left = perTick; left > 0 && (left >= 1 || random.nextFloat() < left); left--) {
            // Start upwind so that the flakes arrive around the player rather than blowing away from them.
            double x = camera.getX() + (random.nextDouble() * 2 - 1) * radius - Wind.x * kind.drift * 40;
            double z = camera.getZ() + (random.nextDouble() * 2 - 1) * radius - Wind.z * kind.drift * 40;
            double y = camera.getY() + 2 + random.nextDouble() * 9;
            BlockPos pos = BlockPos.containing(x, y, z);
            if (level.hasChunkAt(pos) && level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) <= y) {
                SeasonParticle.spawn(level, kind, x, y, z, color).moving(Wind.x * kind.drift, -kind.terminal, Wind.z * kind.drift);
            }
        }
    }

    /** Pollen and dandelion clocks by day, fireflies at dusk. */
    private static void fromGround(ClientLevel level, BlockPos camera, SeasonState season, float rain, float amount) {
        if (rain > 0.3F) {
            return;
        }
        RandomSource random = level.getRandom();
        long time = Math.floorMod(level.getOverworldClockTime(), 24000L);
        boolean day = time < 12000;
        boolean dusk = time > 12600 && time < 21000;
        for (int i = 0; i < (dusk ? 40 : 14) * amount; i++) {
            BlockPos pos = randomNearby(random, camera, RADIUS, 6);
            BlockState state = level.getBlockState(pos);
            boolean meadow = state.is(Blocks.GRASS_BLOCK) || state.getBlock() instanceof VegetationBlock;
            if (!meadow || !level.canSeeSky(pos.above())) {
                continue;
            }
            float here = Climate.seasonality(Climate.sample(level, pos));
            double x = pos.getX() + random.nextDouble();
            double y = pos.getY() + 1.2 + random.nextDouble();
            double z = pos.getZ() + random.nextDouble();
            if (day) {
                if (random.nextFloat() < (season.flowers * 0.35F + season.lush * 0.12F) * here) {
                    SeasonParticle.spawn(level, Kind.POLLEN, x, y, z, 0xFFF0A8);
                }
                if (random.nextFloat() < (season.heat * 0.05F + season.flowers * 0.03F) * here) {
                    SeasonParticle.spawn(level, Kind.SEED, x, y, z, 0xFFFFFF).moving(0, 0.03, 0);
                }
            } else if (dusk && random.nextFloat() < season.fireflies * 0.9F * here) {
                SeasonParticle.spawn(level, Kind.FIREFLY, x, y, z, 0xD6FF5A);
            }
        }
    }

    /** Breath in the cold, and snow or leaves kicked up by feet. */
    private static void fromCreatures(ClientLevel level, LocalPlayer self, SeasonState season, int climate) {
        RandomSource random = level.getRandom();
        long time = level.getGameTime();
        for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, self.getBoundingBox().inflate(18))) {
            boolean breathes = entity instanceof Player || entity instanceof Animal || entity instanceof AbstractVillager;
            if (entity.isInvisible() || entity.isSpectator()) {
                continue;
            }
            float cold = season.cold * seasonality;
            // Two short puffs every few seconds, out of step with everyone else's.
            long beat = (time + entity.getId() * 37L) % (entity.isSprinting() ? 26 : 58);
            if (breathes && cold > 0.3F && beat < 4 && !entity.isUnderWater() && level.getBrightness(LightLayer.BLOCK, entity.blockPosition()) < 12) {
                Vec3 look = entity.getViewVector(1);
                Vec3 mouth = entity.getEyePosition().add(look.scale(entity.getBbWidth() * 0.5 + 0.25)).add(0, -0.18, 0);
                SeasonParticle.spawn(level, Kind.BREATH, mouth.x, mouth.y, mouth.z, 0xFFFFFF)
                    .moving(look.x * 0.035 + random.nextGaussian() * 0.004, 0.008, look.z * 0.035 + random.nextGaussian() * 0.004);
            }
            Vec3 step = entity.position().subtract(entity.xo, entity.yo, entity.zo);
            if (entity.onGround() && step.horizontalDistanceSqr() > 0.012 && random.nextInt(3) == 0) {
                BlockPos ground = BlockPos.containing(entity.getX(), entity.getY() - 0.2, entity.getZ());
                boolean snow = GroundCover.isSnowCovered(level, ground);
                if (snow || GroundCover.isLitterCovered(level, ground)) {
                    int color = snow ? 0xFFFFFF : LeafKind.of(Blocks.OAK_LEAVES.defaultBlockState()).palette[random.nextInt(3)];
                    for (int i = 0; i < (snow ? 3 : 1); i++) {
                        SeasonParticle.spawn(level, snow ? Kind.POWDER : Kind.KICKED, entity.getX() + random.nextGaussian() * 0.2, entity.getY() + 0.12,
                            entity.getZ() + random.nextGaussian() * 0.2, ARGB.opaque(color))
                            .moving(-step.x * 0.2 + random.nextGaussian() * 0.03, 0.07 + random.nextDouble() * 0.05, -step.z * 0.2 + random.nextGaussian() * 0.03);
                    }
                }
            }
        }
    }
}
