package com.trueseasons.client.ui;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.trueseasons.client.ClientEvents;
import com.trueseasons.season.Season;
import com.trueseasons.season.SeasonClock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

/** {@code /trueseasons}: see what season it is, or preview another. Runs entirely on the client. */
public final class SeasonCommand {
    private static final String[] THIRDS = {"early", "mid", "late"};

    private SeasonCommand() {
    }

    public static void register(RegisterClientCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> preview = Commands.literal("preview");
        for (Season season : Season.values()) {
            LiteralArgumentBuilder<CommandSourceStack> node = Commands.literal(season.id())
                .executes(context -> show(context.getSource(), SeasonClock.middleOf(season, 1)));
            for (int i = 0; i < THIRDS.length; i++) {
                int third = i;
                node.then(Commands.literal(THIRDS[i]).executes(context -> show(context.getSource(), SeasonClock.middleOf(season, third))));
            }
            preview.then(node);
        }
        event.getDispatcher().register(Commands.literal("trueseasons")
            .executes(context -> report(context.getSource()))
            .then(preview)
            .then(Commands.literal("date").then(Commands.argument("month", IntegerArgumentType.integer(1, 12))
                .then(Commands.argument("day", IntegerArgumentType.integer(1, 31)).executes(context -> {
                    try {
                        return show(context.getSource(), LocalDate.of(LocalDate.now().getYear(), IntegerArgumentType.getInteger(context, "month"),
                            IntegerArgumentType.getInteger(context, "day")));
                    } catch (DateTimeException e) {
                        context.getSource().sendFailure(Component.translatable("trueseasons.command.bad_date"));
                        return 0;
                    }
                }))))
            .then(Commands.literal("today").executes(context -> show(context.getSource(), null))));
    }

    private static int show(CommandSourceStack source, @org.jspecify.annotations.Nullable LocalDate date) {
        SeasonClock.preview(date);
        ClientEvents.requestRefresh();
        SeasonClock.refresh();
        return report(source);
    }

    private static int report(CommandSourceStack source) {
        String date = SeasonClock.date().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG));
        String key = SeasonClock.isPreviewing() ? "trueseasons.command.preview" : "trueseasons.command.current";
        Component hemisphere = Component.translatable(SeasonClock.isSouthern() ? "trueseasons.hemisphere.southern" : "trueseasons.hemisphere.northern");
        source.sendSuccess(() -> Component.translatable(key, SeasonClock.get().displayName(), date, hemisphere), false);
        return 1;
    }
}
