package com.trueseasons;

import com.trueseasons.client.ClientEvents;
import com.trueseasons.client.world.SnowMasks;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.registries.RegisterEvent;

@Mod(value = TrueSeasons.MOD_ID, dist = Dist.CLIENT)
public final class TrueSeasons {
    public static final String MOD_ID = "trueseasons";

    public TrueSeasons(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, Config.SPEC);
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        // A registry of the client itself, unknown to servers.
        modBus.addListener(RegisterEvent.class, event -> event.register(ClientRegistries.SPRITE_SOURCE_TYPE, id("snow_masks"), () -> SnowMasks.CODEC));
        ClientEvents.register(modBus);
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }
}
