package com.trueseasons.season;

import net.minecraft.network.chat.Component;

/**
 * An immutable snapshot of everything the date implies about the world. Nothing in the mod switches on the four
 * seasons directly; each trait follows its own curve so the year flows continuously, one real day at a time.
 *
 * <p>{@link #day} counts from the first day of spring: spring 0-91, summer 92-183, autumn 184-274, winter 275-365.
 */
public final class SeasonState {
    public static final int YEAR = 366;
    private static final int[] STARTS = {0, 92, 184, 275};

    // Trees
    private static final Curve BARENESS = Curve.of(0, 1, 14, .9F, 30, .45F, 45, 0, 232, 0, 245, .6F, 252, 1);
    private static final Curve AUTUMN = Curve.of(0, 1, 25, 0, 178, 0, 200, .25F, 220, .7F, 240, 1);
    private static final Curve BLOSSOM = Curve.of(10, 0, 32, .9F, 55, 1, 72, .4F, 85, 0);
    private static final Curve BUDS = Curve.of(0, .25F, 18, 1, 45, 1, 50, 0, 350, 0);
    private static final Curve LEAF_FALL = Curve.of(0, 0, 190, 0, 215, .4F, 240, 1, 252, .6F, 262, .1F, 275, 0);
    // Ground cover
    private static final Curve FRESH = Curve.of(0, 0, 10, .15F, 35, 1, 80, .7F, 110, 0);
    private static final Curve LUSH = Curve.of(80, 0, 110, 1, 165, 1, 185, 0);
    private static final Curve GOLDEN = Curve.of(120, 0, 150, .5F, 180, .75F, 210, .3F, 230, 0);
    private static final Curve DORMANT = Curve.of(0, .75F, 25, 0, 195, 0, 225, .5F, 250, .85F, 285, 1);
    private static final Curve SNOW = Curve.of(0, .3F, 12, 0, 262, 0, 280, .45F, 300, .92F, 320, 1, 345, .9F, 360, .5F);
    private static final Curve FLOWERS = Curve.of(3, 0, 30, .8F, 60, 1, 100, .5F, 150, .25F, 190, .1F, 220, 0);
    private static final Curve LITTER = Curve.of(0, .2F, 30, 0, 205, 0, 230, .5F, 250, 1, 285, .8F, 320, .4F);
    // Air
    private static final Curve COLD = Curve.of(0, .5F, 25, 0, 235, 0, 262, .4F, 285, .8F, 320, 1, 350, .8F);
    private static final Curve CHILL = Curve.of(0, .55F, 20, .2F, 40, 0, 250, 0, 275, .55F, 305, .8F, 345, .75F);
    private static final Curve HEAT = Curve.of(95, 0, 125, 1, 165, 1, 190, 0);
    private static final Curve MIST = Curve.of(0, .4F, 40, .35F, 80, 0, 190, 0, 215, .7F, 250, 1, 280, .5F, 320, .3F);
    private static final Curve FIREFLIES = Curve.of(80, 0, 105, .8F, 135, 1, 170, .7F, 190, 0);

    /** Days since the first day of spring, in [0, {@link #YEAR}). */
    public final int day;
    public final Season season;

    /** Share of deciduous leaf blocks that have dropped their leaves and show branches instead. */
    public final float bareness;
    /** How far leaves have turned: 0 is green, 1 is the end of the colour show. */
    public final float autumn;
    public final float blossom;
    /** Swelling buds on the tips of branches that have not leafed out yet. */
    public final float buds;
    public final float leafFall;
    public final float fresh;
    public final float lush;
    public final float golden;
    public final float dormant;
    public final float snow;
    public final float flowers;
    public final float litter;
    /** Drives cold light, visible breath and winter sounds. */
    public final float cold;
    /** How many degrees (on the biome temperature scale) are taken off when choosing between rain and snow. */
    public final float chill;
    public final float heat;
    public final float mist;
    public final float fireflies;

    public SeasonState(int day) {
        this.day = Math.floorMod(day, YEAR);
        this.season = seasonAt(this.day);
        float d = this.day;
        bareness = BARENESS.at(d);
        autumn = AUTUMN.at(d);
        blossom = BLOSSOM.at(d);
        buds = BUDS.at(d);
        leafFall = LEAF_FALL.at(d);
        fresh = FRESH.at(d);
        lush = LUSH.at(d);
        golden = GOLDEN.at(d);
        dormant = DORMANT.at(d);
        snow = SNOW.at(d);
        flowers = FLOWERS.at(d);
        litter = LITTER.at(d);
        cold = COLD.at(d);
        chill = CHILL.at(d);
        heat = HEAT.at(d);
        mist = MIST.at(d);
        fireflies = FIREFLIES.at(d);
    }

    private static Season seasonAt(int day) {
        int index = 3;
        while (day < STARTS[index]) {
            index--;
        }
        return Season.values()[index];
    }

    /** Days since the current season began. */
    public int dayOfSeason() {
        return day - STARTS[season.ordinal()];
    }

    /** Weight of a season around this date, blending across the boundaries. Weights always sum to one. */
    public float weight(Season which) {
        float centre = which.ordinal() * 91.5F + 45.75F;
        float distance = Math.abs(day - centre);
        distance = Math.min(distance, YEAR - distance);
        return Math.clamp((60.75F - distance) / 30F, 0F, 1F);
    }

    /** 0 = early, 1 = mid, 2 = late. */
    public int third() {
        return Math.min(2, dayOfSeason() / 31);
    }

    public Component displayName() {
        String part = switch (third()) {
            case 0 -> "early";
            case 1 -> "mid";
            default -> "late";
        };
        return Component.translatable("trueseasons.part." + part, season.displayName());
    }
}
