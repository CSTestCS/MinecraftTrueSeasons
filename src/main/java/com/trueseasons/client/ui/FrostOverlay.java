package com.trueseasons.client.ui;

import com.trueseasons.Config;
import com.trueseasons.TrueSeasons;
import com.trueseasons.client.fx.Ambience;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;

/** Frost creeping over the view during a blizzard. Clears again under a roof. */
public final class FrostOverlay {
    private static final Identifier TEXTURE = TrueSeasons.id("textures/misc/frost.png");

    private FrostOverlay() {
    }

    public static void render(GuiGraphicsExtractor graphics) {
        float amount = Ambience.blizzard;
        if (amount < 0.02F || !Config.FROST_OVERLAY.get() || !Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
            return;
        }
        graphics.blit(GuiPipeline.TEXTURED, TEXTURE, 0, 0, 0, 0, graphics.guiWidth(), graphics.guiHeight(), 256, 256, 256, 256, ARGB.white(amount * 0.55F));
    }
}
