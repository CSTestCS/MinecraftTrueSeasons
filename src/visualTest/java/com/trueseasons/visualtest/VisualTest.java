package com.trueseasons.visualtest;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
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
            case "quit" -> minecraft.stop();
            default -> LOGGER.error("[visualtest] unknown instruction {}", line);
        }
    }
}
