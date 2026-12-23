package com.trueseasons.client.ui;

import com.trueseasons.season.SeasonClock;
import com.trueseasons.season.SeasonState;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A small card naming the season, shown on joining a world and when the date moves on to a new part of the year. */
public final class SeasonToast implements Toast {
    private static final Identifier BACKGROUND = Identifier.withDefaultNamespace("toast/recipe");
    private static final long SHOWN_FOR = 5000;

    private final Component title;
    private final String date;
    private final ItemStack icon;
    private Visibility visibility = Visibility.SHOW;

    private SeasonToast(SeasonState season) {
        title = season.displayName();
        date = SeasonClock.date().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(gameLocale()));
        icon = new ItemStack(switch (season.season) {
            case SPRING -> Items.PINK_PETALS;
            case SUMMER -> Items.SUNFLOWER;
            case AUTUMN -> Items.LEAF_LITTER;
            case WINTER -> Items.SNOWBALL;
        });
    }

    public static void show() {
        ToastManager toasts = Minecraft.getInstance().gui.toastManager();
        if (toasts.getToast(SeasonToast.class, NO_TOKEN) == null) {
            toasts.addToast(new SeasonToast(SeasonClock.get()));
        }
    }

    private static Locale gameLocale() {
        return Locale.forLanguageTag(Minecraft.getInstance().getLanguageManager().getSelected().replace('_', '-'));
    }

    @Override
    public Visibility getWantedVisibility() {
        return visibility;
    }

    @Override
    public void update(ToastManager manager, long visibleFor) {
        visibility = visibleFor >= SHOWN_FOR * manager.getNotificationDisplayTimeMultiplier() ? Visibility.HIDE : Visibility.SHOW;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, Font font, long visibleFor) {
        graphics.blitSprite(GuiPipeline.TEXTURED, BACKGROUND, 0, 0, width(), height());
        graphics.fakeItem(icon, 8, 8);
        graphics.text(font, title, 30, 7, 0xFF5A3A1E, false);
        graphics.text(font, date, 30, 18, 0xFF000000, false);
    }
}
