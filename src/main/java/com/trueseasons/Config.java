package com.trueseasons;

import java.util.List;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class Config {
    public enum Hemisphere {
        AUTO,
        NORTHERN,
        SOUTHERN
    }

    public enum SnowStyle {
        /** Half-transparent flecks that leave the block underneath recognisable. */
        DUSTING,
        /** An opaque layer with real thickness. */
        LAYER
    }

    public enum BranchStyle {
        /** Square beams at right angles or 45 degrees, forking from a few main limbs. */
        BLOCKY,
        /** Tapering, crooked and tangled. */
        GNARLED
    }

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    // calendar
    public static final ModConfigSpec.EnumValue<Hemisphere> HEMISPHERE;
    public static final ModConfigSpec.BooleanValue ASTRONOMICAL;
    // trees
    public static final ModConfigSpec.BooleanValue SEASONAL_COLORS;
    public static final ModConfigSpec.BooleanValue BARE_BRANCHES;
    public static final ModConfigSpec.EnumValue<BranchStyle> BRANCH_STYLE;
    public static final ModConfigSpec.BooleanValue PLACED_LEAVES;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> EVERGREENS;
    // ground
    public static final ModConfigSpec.BooleanValue SNOW_COVER;
    public static final ModConfigSpec.EnumValue<SnowStyle> SNOW_STYLE;
    public static final ModConfigSpec.BooleanValue SNOW_ACCUMULATION;
    public static final ModConfigSpec.DoubleValue SNOW_BUILD_MINUTES;
    public static final ModConfigSpec.DoubleValue SNOW_FADE_DELAY;
    public static final ModConfigSpec.DoubleValue SNOW_FADE_MINUTES;
    public static final ModConfigSpec.DoubleValue SNOW_REMNANT;
    public static final ModConfigSpec.BooleanValue GROUND_DETAILS;
    // air
    public static final ModConfigSpec.BooleanValue SEASONAL_WEATHER;
    public static final ModConfigSpec.BooleanValue ATMOSPHERE;
    public static final ModConfigSpec.BooleanValue SKY_EVENTS;
    public static final ModConfigSpec.DoubleValue PARTICLES;
    public static final ModConfigSpec.BooleanValue FROST_OVERLAY;
    // sound
    public static final ModConfigSpec.DoubleValue AMBIENCE_VOLUME;
    public static final ModConfigSpec.BooleanValue FOOTSTEPS;
    public static final ModConfigSpec.BooleanValue MUSIC;
    // interface
    public static final ModConfigSpec.BooleanValue GREETING;

    static {
        BUILDER.push("calendar");
        HEMISPHERE = BUILDER.comment("Which half of the world you live in. AUTO works it out from your time zone.")
            .translation("trueseasons.configuration.hemisphere").defineEnum("hemisphere", Hemisphere.AUTO);
        ASTRONOMICAL = flag("astronomicalSeasons", false, "Start seasons on the equinoxes and solstices (around the 20th) instead of the 1st of the month.");
        BUILDER.pop().push("trees");
        SEASONAL_COLORS = flag("seasonalColors", true, "Tint grass and leaves to match the season.");
        BARE_BRANCHES = flag("bareBranches", true, "Replace the leaves of deciduous trees with 3D branches in late autumn and winter.");
        BRANCH_STYLE = BUILDER.comment("Shape of bare branches. BLOCKY is square and orderly, at 45 and 90 degree angles only. GNARLED is tapering, crooked and dense.")
            .translation("trueseasons.configuration.branchStyle").defineEnum("branchStyle", BranchStyle.BLOCKY);
        PLACED_LEAVES = flag("placedLeavesFall", false, "Also bare leaf blocks placed by players. When off, hedges keep russet winter leaves.");
        EVERGREENS = BUILDER.comment("Leaf blocks that never drop their leaves. Entries match a full id, or any part of the block name.")
            .translation("trueseasons.configuration.evergreens")
            .defineListAllowEmpty("evergreens", List.of("spruce", "jungle", "mangrove", "acacia", "azalea", "pine", "fir", "cedar", "redwood",
                "cypress", "palm", "eucalyptus", "holly", "yew", "juniper", "hemlock", "olive", "mahogany"), () -> "", o -> o instanceof String);
        BUILDER.pop().push("ground");
        SNOW_COVER = flag("snowCover", true, "Cover the landscape with visual snow in winter, with icicles under ledges.");
        SNOW_STYLE = BUILDER.comment("How snow on the ground looks. DUSTING is flat and see-through, so you can still tell blocks apart. LAYER is thick and opaque.")
            .translation("trueseasons.configuration.snowStyle").defineEnum("snowStyle", SnowStyle.DUSTING);
        SNOW_ACCUMULATION = flag("snowAccumulation", true, "Let the DUSTING style build up while it rains or snows, and fade again in dry weather.");
        SNOW_BUILD_MINUTES = number("snowBuildUpMinutes", 8, 0.1, 600, "Minutes of rain or snowfall it takes to go from bare ground to full snow.");
        SNOW_FADE_DELAY = number("snowFadeDelayMinutes", 5, 0, 600, "Minutes of dry weather before snow starts to fade.");
        SNOW_FADE_MINUTES = number("snowFadeMinutes", 40, 0.1, 6000, "Minutes it then takes to go from full snow to bare ground.");
        SNOW_REMNANT = number("snowRemnant", 0.12, 0, 1, "Snow that never fades in winter, as a share of full snow. 0 lets it disappear completely.");
        GROUND_DETAILS = flag("groundDetails", true, "Scatter fallen leaves in autumn and tiny meadow flowers in spring and summer.");
        BUILDER.pop().push("air");
        SEASONAL_WEATHER = flag("seasonalWeather", true, "Let rain fall as snow in winter and vary its strength through the year.");
        ATMOSPHERE = flag("atmosphere", true, "Shift sky, light and fog colours, with autumn mist and winter blizzards.");
        SKY_EVENTS = flag("skyEvents", true, "Rainbows after rain, winter auroras and summer heat lightning.");
        PARTICLES = BUILDER.comment("Amount of falling leaves, petals, snowflakes, fireflies and so on.")
            .translation("trueseasons.configuration.particles").defineInRange("particles", 1.0, 0.0, 3.0);
        FROST_OVERLAY = flag("frostOverlay", true, "Let frost creep in at the edges of the screen during a blizzard.");
        BUILDER.pop().push("sound");
        AMBIENCE_VOLUME = BUILDER.comment("Volume of birdsong, insects and wind.")
            .translation("trueseasons.configuration.ambienceVolume").defineInRange("ambienceVolume", 0.7, 0.0, 1.0);
        FOOTSTEPS = flag("seasonalFootsteps", true, "Crunch through snow and rustle through fallen leaves.");
        MUSIC = flag("seasonalMusic", true, "Sometimes pick background music that suits the season.");
        BUILDER.pop().push("interface");
        GREETING = flag("greeting", true, "Show the current season when you join a world.");
        BUILDER.pop();
    }

    static final ModConfigSpec SPEC = BUILDER.build();

    private Config() {
    }

    private static ModConfigSpec.DoubleValue number(String name, double value, double min, double max, String comment) {
        return BUILDER.comment(comment).translation("trueseasons.configuration." + name).defineInRange(name, value, min, max);
    }

    private static ModConfigSpec.BooleanValue flag(String name, boolean value, String comment) {
        return BUILDER.comment(comment).translation("trueseasons.configuration." + name).define(name, value);
    }
}
