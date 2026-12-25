package com.trueseasons.visualtest;

import com.mojang.logging.LogUtils;
import com.trueseasons.Config;
import com.trueseasons.client.ClientEvents;
import com.trueseasons.client.LeafKind;
import com.trueseasons.client.world.SnowDepth;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import com.mojang.blaze3d.vertex.QuadInstance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockModelLighter;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.LightLayer;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.ClientCommandHandler;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.minecraft.world.level.storage.LevelResource;
import org.joml.Vector3fc;
import org.slf4j.Logger;

/**
 * Plays back a text script. One instruction per line:
 * <pre>
 * server COMMAND      run a server command
 * client COMMAND      run a client command
 * biome ID [DY]       teleport the player to the nearest such biome
 * wait TICKS
 * chunks              wait until everything in view has been drawn
 * shot NAME           save screenshots/NAME.png
 * hide                hide the HUD
 * snow STYLE          switch the snow style setting
 * branch STYLE        switch the branch style setting
 * minutes BUILD DELAY FADE  how fast snow builds up and fades
 * depth               log the snow depth
 * rejoin              leave the world and open it again
 * branches            measure every bare leaf block within 48 blocks: nothing may stick out of it, and none may be empty
 * quit
 * </pre>
 */
@Mod(value = "visualtest", dist = Dist.CLIENT)
public final class VisualTest {
    private static final Logger LOGGER = LogUtils.getLogger();
    private final Deque<String> script = new ArrayDeque<>();
    private boolean started;
    private int wait = 40;
    private int waitedForChunks;

    public VisualTest() throws IOException {
        for (String line : Files.readAllLines(Path.of(System.getProperty("visualtest.script")))) {
            if (!line.isBlank() && !line.startsWith("#")) {
                script.add(line.strip());
            }
        }
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> tick(Minecraft.getInstance()));
    }

    private void tick(Minecraft minecraft) {
        minecraft.options.pauseOnLostFocus = false;
        if (minecraft.level == null) {
            if (!started && minecraft.gui.overlay() == null && minecraft.gui.screen() != null) {
                started = true;
                minecraft.options.onboardAccessibility = false;
                var settings = new LevelSettings("visual", GameType.CREATIVE, LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
                minecraft.createWorldOpenFlows().createFreshLevel("visual-" + System.currentTimeMillis(), settings, new WorldOptions(20260321L, false, false),
                    WorldPresets::createNormalWorldDimensions, new TitleScreen());
            }
            return;
        }
        if (minecraft.player == null || --wait > 0 || script.isEmpty()) {
            return;
        }
        String line = script.peek();
        String[] words = line.split(" ", 2);
        if (words[0].equals("chunks") && waitedForChunks++ < 2400
            && !(minecraft.levelExtractor.countRenderedSections() > 10 && minecraft.levelRenderer.hasRenderedAllSections())) {
            return;
        }
        waitedForChunks = 0;
        script.poll();
        LOGGER.info("[visualtest] {}", line);
        var server = minecraft.getSingleplayerServer();
        switch (words[0]) {
            case "server" -> server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), words[1]));
            case "client" -> ClientCommandHandler.runCommand(words[1]);
            case "wait" -> wait = Integer.parseInt(words[1]);
            case "chunks" -> wait = 40;
            case "biome" -> {
                String[] args = words[1].split(" ");
                server.execute(() -> {
                    var level = server.overworld();
                    var player = server.getPlayerList().getPlayers().getFirst();
                    var found = level.findClosestBiome3d((Holder<net.minecraft.world.level.biome.Biome> b) -> b.is(Identifier.parse(args[0])),
                        BlockPos.containing(0, 70, 0), 6400, 32, 64);
                    if (found == null) {
                        LOGGER.error("[visualtest] no biome {}", args[0]);
                        return;
                    }
                    BlockPos at = found.getFirst().offset(24, 0, 24);
                    int y = level.getChunk(at).getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
                    player.teleportTo(at.getX() + 0.5, y + 1 + (args.length > 1 ? Integer.parseInt(args[1]) : 0), at.getZ() + 0.5);
                    LOGGER.info("[visualtest] {} at {} y {}", args[0], at, y);
                });
                wait = 60;
            }
            case "shot" -> {
                Screenshot.grab(minecraft.gameDirectory, words[1] + ".png", minecraft.gameRenderer.mainRenderTarget(), 1, message -> {
                });
                wait = 4;
            }
            case "hide" -> minecraft.gui.hud.toggle();
            case "snow" -> {
                Config.SNOW_STYLE.set(Config.SnowStyle.valueOf(words[1]));
                ClientEvents.requestRefresh();
                wait = 10;
            }
            case "branch" -> {
                Config.BRANCH_STYLE.set(Config.BranchStyle.valueOf(words[1]));
                ClientEvents.requestRefresh();
                wait = 10;
            }
            case "minutes" -> {
                String[] args = words[1].split(" ");
                Config.SNOW_BUILD_MINUTES.set(Double.parseDouble(args[0]));
                Config.SNOW_FADE_DELAY.set(Double.parseDouble(args[1]));
                Config.SNOW_FADE_MINUTES.set(Double.parseDouble(args[2]));
            }
            case "rejoin" -> {
                String name = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName().toString();
                minecraft.disconnectFromWorld(Component.literal("rejoin"));
                minecraft.createWorldOpenFlows().openWorld(name, () -> LOGGER.error("[visualtest] could not rejoin"));
                wait = 60;
            }
            case "depth" -> LOGGER.info("[visualtest] DEPTH {} at {}", SnowDepth.get(), minecraft.level.getGameTime());
            case "branches" -> measureBranches(minecraft);
            case "quit" -> minecraft.stop();
            default -> LOGGER.error("[visualtest] unknown instruction {}", line);
        }
    }

    private static void measureBranches(Minecraft minecraft) {
        var level = minecraft.level;
        var models = minecraft.getModelManager().getBlockStateModelSet();
        int bare = 0;
        int empty = 0;
        int outside = 0;
        long quads = 0;
        int dark = 0;
        int misprinted = 0;
        BlockModelLighter lighter = net.neoforged.neoforge.client.model.ao.EnhancedBlockModelLighter.newInstance();
        QuadInstance lit = new QuadInstance();
        Map<String, Integer> kinds = new TreeMap<>();
        int[] corners = new int[9];
        BlockPos center = minecraft.player.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-48, -48, -48), center.offset(48, 48, 48))) {
            var state = level.getBlockState(pos);
            if (!LeafKind.isBare(level, pos, state)) {
                continue;
            }
            bare++;
            lighter.reset();
            kinds.merge(state.getBlock().toString(), 1, Integer::sum);
            List<BlockStateModelPart> parts = new ArrayList<>();
            models.get(state).collectParts(level, pos.immutable(), state, RandomSource.create(state.getSeed(pos)), parts);
            boolean leaves = false;
            int reached = 0;
            for (BlockStateModelPart part : parts) {
                for (BakedQuad quad : part.getQuads(null)) {
                    quads++;
                    var sprite = quad.materialInfo().sprite();
                    boolean misprint = false;
                    for (long uv : new long[] {quad.packedUV0(), quad.packedUV1(), quad.packedUV2(), quad.packedUV3()}) {
                        float u = UVPair.unpackU(uv);
                        float v = UVPair.unpackV(uv);
                        misprint |= u < sprite.getU0() - 1.0E-5F || u > sprite.getU1() + 1.0E-5F || v < sprite.getV0() - 1.0E-5F || v > sprite.getV1() + 1.0E-5F;
                    }
                    misprinted += misprint ? 1 : 0;
                    if (part.useAmbientOcclusion()) {
                        lighter.prepareQuadAmbientOcclusion(level, state, pos.immutable(), quad, lit);
                    } else {
                        lighter.prepareQuadFlat(level, state, pos.immutable(), -1, quad, lit);
                    }
                    int light = 0;
                    for (int i = 0; i < 4; i++) {
                        light = Math.max(light, Math.min(lit.getBrightness(i), LightCoordsUtil.smoothSky(lit.getLightCoords(i))));
                    }
                    // Only outdoors: leaves can be buried in real shade as well.
                    if (light < 25 && level.getBrightness(LightLayer.SKY, pos) > 8) {
                        if (dark++ < 6) {
                            LOGGER.info("[visualtest] dark {} facing {} light {} brightness {}: {} {} {} {}", pos.toShortString(), quad.direction(),
                                Integer.toHexString(lit.getLightCoords(0)), lit.getBrightness(0), quad.position0(), quad.position1(), quad.position2(), quad.position3());
                        }
                    }
                    for (Vector3fc v : List.of(quad.position0(), quad.position1(), quad.position2(), quad.position3())) {
                        leaves |= Math.min(v.x(), Math.min(v.y(), v.z())) < -1.0E-5F || Math.max(v.x(), Math.max(v.y(), v.z())) > 1 + 1.0E-5F;
                        // Which eighths of the block have any wood in them?
                        reached |= 1 << ((v.x() > 0.5F ? 1 : 0) + (v.y() > 0.5F ? 2 : 0) + (v.z() > 0.5F ? 4 : 0));
                    }
                }
            }
            outside += leaves ? 1 : 0;
            empty += reached == 0 ? 1 : 0;
            corners[Integer.bitCount(reached)]++;
        }
        LOGGER.info("[visualtest] BRANCHES {}: {} bare blocks, {} empty, {} sticking out, {} dark, {} misprinted, {} quads each; blocks by eighths filled {}; {}",
            bare > 0 && empty == 0 && outside == 0 && dark == 0 && misprinted == 0 ? "PASS" : "FAIL", bare, empty, outside, dark, misprinted, quads / Math.max(1, bare), Arrays.toString(corners), kinds);
    }
}
