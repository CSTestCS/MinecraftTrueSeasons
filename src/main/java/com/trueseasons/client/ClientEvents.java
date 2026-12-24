package com.trueseasons.client;

import com.trueseasons.Config;
import com.trueseasons.TrueSeasons;
import com.trueseasons.client.fx.Ambience;
import com.trueseasons.client.fx.Soundscape;
import com.trueseasons.client.model.ModelInstaller;
import com.trueseasons.client.sky.Atmosphere;
import com.trueseasons.client.sky.SkyEvents;
import com.trueseasons.client.ui.FrostOverlay;
import com.trueseasons.client.ui.SeasonCommand;
import com.trueseasons.client.ui.SeasonToast;
import com.trueseasons.client.world.GroundCover;
import com.trueseasons.client.world.SnowDepth;
import com.trueseasons.season.Climate;
import com.trueseasons.season.SeasonClock;
import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RegisterHudLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaHudLayers;
import net.neoforged.neoforge.common.NeoForge;

public final class ClientEvents {
    private static final int DATE_CHECK_INTERVAL = 200;

    private static volatile boolean redraw;
    private static boolean greet;
    private static int untilDateCheck;

    private ClientEvents() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(ModConfigEvent.Loading.class, event -> SeasonClock.refresh());
        modBus.addListener(ModConfigEvent.Reloading.class, event -> requestRefresh());
        modBus.addListener(RegisterColorHandlersEvent.ColorResolvers.class, event -> event.register(Climate.RESOLVER));
        // Last, so that colours registered by other mods get wrapped too.
        modBus.addListener(EventPriority.LOWEST, RegisterColorHandlersEvent.BlockTintSources.class, SeasonColors::wrapLeaves);
        modBus.addListener(EventPriority.LOWEST, ModelInstaller::onModifyBakingResult);
        modBus.addListener(RegisterHudLayersEvent.class,
            event -> event.registerAbove(VanillaHudLayers.CAMERA_OVERLAYS, TrueSeasons.id("frost"), FrostOverlay::render));

        IEventBus game = NeoForge.EVENT_BUS;
        game.addListener(ClientTickEvent.Post.class, event -> tick(Minecraft.getInstance()));
        game.addListener(ClientPlayerNetworkEvent.LoggingIn.class, event -> {
            greet = true;
            SnowDepth.onJoin();
        });
        game.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> SnowDepth.onLeave());
        game.addListener(GroundCover::onAddSectionGeometry);
        game.addListener(SkyEvents::onSubmitGeometry);
        game.addListener(Atmosphere::onRenderFog);
        game.addListener(Atmosphere::onFogColor);
        game.addListener(Soundscape::onSelectMusic);
        game.addListener(net.neoforged.neoforge.event.PlayLevelSoundEvent.AtEntity.class, Soundscape::onPlaySound);
        game.addListener(net.neoforged.neoforge.event.PlayLevelSoundEvent.AtPosition.class, Soundscape::onPlaySound);
        game.addListener(SeasonCommand::register);
    }

    /** Re-read the date and settings and redraw the world on the next tick. Safe to call from any thread. */
    public static void requestRefresh() {
        redraw = true;
    }

    private static void tick(Minecraft minecraft) {
        if (redraw || --untilDateCheck <= 0) {
            untilDateCheck = DATE_CHECK_INTERVAL;
            boolean dayChanged = SeasonClock.refresh();
            if ((dayChanged || redraw) && minecraft.level != null) {
                minecraft.level.clearTintCaches();
                minecraft.levelExtractor.allChanged();
            }
            redraw = false;
        }
        if (minecraft.level == null || minecraft.player == null || minecraft.isPaused() || !minecraft.level.tickRateManager().runsNormally()) {
            return;
        }
        if (greet && minecraft.gui.screen() == null) {
            greet = false;
            if (Config.GREETING.get()) {
                SeasonToast.show();
            }
        }
        Ambience.tick(minecraft, minecraft.level, minecraft.player);
        Atmosphere.tick(minecraft.level);
        SkyEvents.tick(minecraft.level);
        SnowDepth.tick(minecraft, minecraft.level);
    }
}
