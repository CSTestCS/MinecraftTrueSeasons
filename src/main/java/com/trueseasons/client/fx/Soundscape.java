package com.trueseasons.client.fx;

import com.trueseasons.Config;
import com.trueseasons.TrueSeasons;
import com.trueseasons.client.world.GroundCover;
import com.trueseasons.season.Season;
import com.trueseasons.season.SeasonClock;
import com.trueseasons.season.SeasonState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.Music;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.SelectMusicEvent;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import org.jspecify.annotations.Nullable;

/** Birdsong, insects and wind, seasonal footsteps, and a nudge to the background music. */
public final class Soundscape {
    private static int untilBird = 60;
    private static int untilInsect = 40;
    private static int untilWind = 100;

    private Soundscape() {
    }

    static void tick(Minecraft minecraft, ClientLevel level, BlockPos camera, SeasonState season, float rain) {
        float volume = Config.AMBIENCE_VOLUME.get().floatValue() * Ambience.exposure;
        if (volume <= 0.01F) {
            return;
        }
        RandomSource random = level.getRandom();
        long time = Math.floorMod(level.getOverworldClockTime(), 24000L);
        boolean dawn = time > 22500 || time < 3000;
        boolean day = time < 12500 || dawn;
        float here = Ambience.seasonality;

        // The dawn chorus is loudest in spring and all but gone by midwinter.
        float birds = (season.weight(Season.SPRING) + season.weight(Season.SUMMER) * 0.45F + season.weight(Season.AUTUMN) * 0.12F) * here;
        if (day && rain < 0.4F && birds > 0 && --untilBird <= 0) {
            untilBird = (int) ((dawn ? 50 : 130) / Math.max(0.15F, birds)) + random.nextInt(120);
            BlockPos perch = findLeaves(level, camera, random);
            if (perch != null) {
                play(minecraft, "bird", Vec3.atCenterOf(perch), volume * 0.55F, 0.9F + random.nextFloat() * 0.25F, random);
            }
        }
        boolean cicadas = day && season.heat > 0.2F && time > 3500 && time < 11500;
        boolean crickets = !day && season.fireflies > 0.1F;
        if ((cicadas || crickets) && rain < 0.2F && here > 0.2F && --untilInsect <= 0) {
            untilInsect = (cicadas ? 150 : 50) + random.nextInt(cicadas ? 260 : 70);
            BlockPos perch = cicadas ? findLeaves(level, camera, random) : camera.offset(random.nextInt(17) - 8, -1, random.nextInt(17) - 8);
            if (perch != null) {
                float strength = cicadas ? season.heat * 0.22F : season.fireflies * 0.2F;
                play(minecraft, cicadas ? "cicada" : "cricket", Vec3.atCenterOf(perch), volume * strength, 0.92F + random.nextFloat() * 0.16F, random);
            }
        }
        untilWind--;
        if (Wind.gust > 0.35F && untilWind <= 0) {
            untilWind = 110 + random.nextInt(140) - (int) (Ambience.blizzard * 80);
            float bleak = Math.max(season.cold, rain * 0.6F);
            Vec3 from = Vec3.atCenterOf(camera).add(-Wind.x * 30, 3, -Wind.z * 30);
            if (bleak > 0.05F) {
                play(minecraft, "wind", from, volume * bleak * (0.35F + Ambience.blizzard * 0.6F), 0.9F + random.nextFloat() * 0.2F, random);
            }
            if (season.bareness < 0.7F && season.autumn > 0.1F && findLeaves(level, camera, random) != null) {
                play(minecraft, "rustle", from, volume * 0.35F * season.autumn, 0.9F + random.nextFloat() * 0.2F, random);
            }
        }
    }

    private static void play(Minecraft minecraft, String name, Vec3 pos, float volume, float pitch, RandomSource random) {
        minecraft.getSoundManager().play(new SimpleSoundInstance(TrueSeasons.id("ambient." + name), SoundSource.AMBIENT, volume, pitch, random, false, 0,
            SoundInstance.Attenuation.LINEAR, pos.x, pos.y, pos.z, false));
    }

    private static @Nullable BlockPos findLeaves(ClientLevel level, BlockPos camera, RandomSource random) {
        for (int i = 0; i < 40; i++) {
            BlockPos pos = camera.offset(random.nextInt(33) - 16, random.nextInt(18) - 3, random.nextInt(33) - 16);
            if (level.getBlockState(pos).getBlock() instanceof LeavesBlock) {
                return pos;
            }
        }
        return null;
    }

    /** Swaps the sound of a step for the ground cover that is drawn there. */
    public static void onPlaySound(PlayLevelSoundEvent event) {
        if (!Config.FOOTSTEPS.get() || !event.getLevel().isClientSide() || event.getSound() == null
            || !event.getSound().value().location().getPath().endsWith(".step") || !(event.getLevel() instanceof BlockAndTintGetter level)) {
            return;
        }
        Vec3 at;
        if (event instanceof PlayLevelSoundEvent.AtEntity entity) {
            at = entity.getEntity().position();
        } else if (event instanceof PlayLevelSoundEvent.AtPosition position) {
            at = position.getPosition();
        } else {
            return;
        }
        BlockPos ground = BlockPos.containing(at.x, at.y - 0.2, at.z);
        var expected = event.getLevel().getBlockState(ground).getSounds(event.getLevel(), ground, null).stepSound();
        if (expected.isEmpty() || !event.getSound().value().location().equals(expected.get().value().location())) {
            return; // the creature's own footfall, not the ground's
        }
        if (GroundCover.isSnowCovered(level, ground)) {
            replace(event, BlockSoundSets.SNOW);
        } else if (GroundCover.isLitterCovered(level, ground)) {
            replace(event, BlockSoundSets.LEAF_LITTER);
        }
    }

    private static void replace(PlayLevelSoundEvent event, ResourceKey<BlockSoundSet> sounds) {
        event.getLevel().registryAccess().get(sounds).flatMap(set -> set.value().stepSound()).ifPresent(step -> {
            event.setSound(step);
            event.setNewVolume(event.getNewVolume() * 1.2F);
        });
    }

    /** Only ever replaces the generic overworld tracks; biomes with music of their own keep it. */
    public static void onSelectMusic(SelectMusicEvent event) {
        Music music = event.getOriginalMusic();
        Minecraft minecraft = Minecraft.getInstance();
        if (!Config.MUSIC.get() || music == null || minecraft.level == null || Ambience.seasonality < 0.3F
            || !(music.sound().is(SoundEvents.MUSIC_GAME.unwrapKey().orElseThrow()) || music.sound().is(SoundEvents.MUSIC_CREATIVE.unwrapKey().orElseThrow()))) {
            return;
        }
        // Changes its mind every quarter of an hour, so ordinary music still gets a turn.
        long slot = minecraft.level.getGameTime() / 18000;
        if ((slot * 0x9E3779B97F4A7C15L >>> 62) == 0) {
            return;
        }
        Holder<SoundEvent> track = switch (SeasonClock.get().season) {
            case SPRING -> slot % 2 == 0 ? SoundEvents.MUSIC_BIOME_CHERRY_GROVE : SoundEvents.MUSIC_BIOME_FLOWER_FOREST;
            case SUMMER -> SoundEvents.MUSIC_BIOME_MEADOW;
            case AUTUMN -> slot % 2 == 0 ? SoundEvents.MUSIC_BIOME_FOREST : SoundEvents.MUSIC_BIOME_GROVE;
            case WINTER -> slot % 2 == 0 ? SoundEvents.MUSIC_BIOME_SNOWY_SLOPES : SoundEvents.MUSIC_BIOME_FROZEN_PEAKS;
        };
        event.setMusic(new Music(track, music.minDelay(), music.maxDelay(), music.replaceCurrentMusic()));
    }
}
