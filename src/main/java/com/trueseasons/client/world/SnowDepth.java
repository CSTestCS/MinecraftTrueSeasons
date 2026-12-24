package com.trueseasons.client.world;

import com.mojang.logging.LogUtils;
import com.trueseasons.Config;
import com.trueseasons.season.Climate;
import com.trueseasons.season.SeasonClock;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * How much of the dusting lies on the ground: it builds up while it rains (which is snow, in winter) and wears away once
 * the sky has been clear for a while. Servers know nothing about it, so it is remembered here, per world.
 */
public final class SnowDepth {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Chunks are only rebuilt when the depth passes one of these steps. */
    private static final int STEPS = 24;
    private static final int TICKS_PER_MINUTE = 1200;
    /** Spread each redraw over this many ticks, so that it is never felt. */
    private static final int SWEEP_TICKS = 240;
    /** A longer gap means we were away, and nobody saw what the weather did. */
    private static final int AWAY = 200;
    private static final float FIRST_VISIT = 0.5F;

    private static float depth = FIRST_VISIT;
    private static long lastTime = -1;
    private static long dryTicks;
    private static @Nullable String world;
    private static int settle;
    private static int untilSave;

    private static volatile int drawnStep = Math.round(FIRST_VISIT * STEPS);
    private static final Deque<ChunkPos> SWEEP = new ArrayDeque<>();
    private static int columnsPerTick = 1;

    private SnowDepth() {
    }

    /** From 0 to 1, as currently drawn. Safe to call from chunk building threads. */
    public static float get() {
        return Config.SNOW_ACCUMULATION.get() ? drawnStep / (float) STEPS : 0.65F;
    }

    public static void onJoin() {
        world = null;
        // The first moments after joining may still have the wrong time and weather.
        settle = 20;
        SWEEP.clear();
    }

    public static void onLeave() {
        save();
        world = null;
        SWEEP.clear();
    }

    public static void tick(Minecraft minecraft, ClientLevel level) {
        if (!level.dimensionType().hasSkyLight() || settle > 0 && --settle > 0) {
            return;
        }
        if (world == null) {
            load(minecraft);
        }
        long now = level.getGameTime();
        long passed = lastTime < 0 ? 0 : Math.max(0, now - lastTime);
        lastTime = now;
        advance(passed, passed < AWAY && level.getRainLevel(1) > 0.2F);
        if (--untilSave <= 0) {
            untilSave = 5 * TICKS_PER_MINUTE;
            save();
        }
        redraw(minecraft, level);
    }

    private static void advance(long passed, boolean raining) {
        if (raining) {
            dryTicks = 0;
            depth += passed / (float) (Config.SNOW_BUILD_MINUTES.get() * TICKS_PER_MINUTE);
        } else {
            long delay = Math.round(Config.SNOW_FADE_DELAY.get() * TICKS_PER_MINUTE);
            long before = Math.max(dryTicks, delay);
            dryTicks += passed;
            depth -= Math.max(0, dryTicks - before) / (float) (Config.SNOW_FADE_MINUTES.get() * TICKS_PER_MINUTE);
        }
        depth = Math.clamp(depth, Config.SNOW_REMNANT.get().floatValue(), 1F);
    }

    /** Rebuilds the surface of the world a few columns at a time, nearest first. */
    private static void redraw(Minecraft minecraft, ClientLevel level) {
        int step = Math.round(depth * STEPS);
        if (SWEEP.isEmpty()) {
            if (step == drawnStep) {
                return;
            }
            drawnStep = step;
            if (SeasonClock.get().snow <= 0 || !Config.SNOW_COVER.get() || !Config.SNOW_ACCUMULATION.get()
                || Config.SNOW_STYLE.get() != Config.SnowStyle.DUSTING || minecraft.player == null) {
                return;
            }
            ChunkPos center = minecraft.player.chunkPosition();
            int radius = minecraft.options.getEffectiveRenderDistance() + 1;
            List<ChunkPos> columns = new ArrayList<>();
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    columns.add(new ChunkPos(center.x() + x, center.z() + z));
                }
            }
            columns.sort(Comparator.comparingInt(pos -> square(pos.x() - center.x()) + square(pos.z() - center.z())));
            SWEEP.addAll(columns);
            columnsPerTick = (columns.size() + SWEEP_TICKS - 1) / SWEEP_TICKS;
        }
        for (int i = 0; i < columnsPerTick && !SWEEP.isEmpty(); i++) {
            redrawColumn(minecraft, level, SWEEP.poll());
        }
    }

    private static void redrawColumn(Minecraft minecraft, ClientLevel level, ChunkPos pos) {
        if (!level.getChunkSource().hasChunk(pos.x(), pos.z())) {
            return;
        }
        var chunk = level.getChunk(pos.x(), pos.z());
        int lowest = Integer.MAX_VALUE;
        int highest = Integer.MIN_VALUE;
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                lowest = Math.min(lowest, chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z));
                highest = Math.max(highest, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z));
            }
        }
        if (Climate.seasonality(Climate.sample(level, pos.getMiddleBlockPosition(highest))) <= 0
            && Climate.seasonality(Climate.sample(level, pos.getWorldPosition())) <= 0) {
            return;
        }
        for (int y = lowest >> 4; y <= highest >> 4; y++) {
            minecraft.levelExtractor.setSectionDirty(pos.x(), y, pos.z());
        }
    }

    private static int square(int value) {
        return value * value;
    }

    private static Path file(Minecraft minecraft) {
        return minecraft.gameDirectory.toPath().resolve("trueseasons").resolve("snow.properties");
    }

    private static void load(Minecraft minecraft) {
        var server = minecraft.getSingleplayerServer();
        var remote = minecraft.getCurrentServer();
        world = server != null ? "world/" + server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName()
            : remote != null ? "server/" + remote.ip : "unknown";
        depth = FIRST_VISIT;
        lastTime = -1;
        dryTicks = 0;
        untilSave = 5 * TICKS_PER_MINUTE;
        String saved = read(file(minecraft)).getProperty(world);
        if (saved != null) {
            try {
                String[] parts = saved.split(" ");
                depth = Math.clamp(Float.parseFloat(parts[0]), 0F, 1F);
                lastTime = Long.parseLong(parts[1]);
                dryTicks = Math.max(0, Long.parseLong(parts[2]));
            } catch (RuntimeException e) {
                LOGGER.warn("Ignoring unreadable snow depth '{}'", saved);
            }
        }
    }

    private static Properties read(Path file) {
        Properties all = new Properties();
        if (Files.exists(file)) {
            try (Reader reader = Files.newBufferedReader(file)) {
                all.load(reader);
            } catch (IOException | IllegalArgumentException e) {
                LOGGER.warn("Could not read {}", file, e);
            }
        }
        return all;
    }

    private static void save() {
        if (world == null || lastTime < 0) {
            return;
        }
        Path file = file(Minecraft.getInstance());
        Properties all = read(file);
        all.setProperty(world, depth + " " + lastTime + " " + dryTicks);
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file)) {
                all.store(writer, "True Seasons: snow depth, game time and ticks since the last snowfall in each world");
            }
        } catch (IOException e) {
            LOGGER.warn("Could not save {}", file, e);
        }
    }
}
