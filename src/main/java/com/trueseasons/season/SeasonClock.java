package com.trueseasons.season;

import com.trueseasons.Config;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.ZoneId;
import java.util.Locale;
import org.jspecify.annotations.Nullable;

/** Turns the computer's calendar date into the current {@link SeasonState}. */
public final class SeasonClock {
    private static volatile SeasonState current = new SeasonState(0);
    private static volatile @Nullable LocalDate preview;

    private SeasonClock() {
    }

    /** Safe to call from chunk building threads. */
    public static SeasonState get() {
        return current;
    }

    public static LocalDate date() {
        LocalDate override = preview;
        return override != null ? override : LocalDate.now();
    }

    public static boolean isPreviewing() {
        return preview != null;
    }

    /** Pretend it is another date, or pass null to return to the real one. Not persisted. */
    public static void preview(@Nullable LocalDate date) {
        preview = date;
    }

    /** @return true if the day changed and the world needs to be redrawn */
    public static boolean refresh() {
        int day = seasonDay(date(), isSouthern(), Config.ASTRONOMICAL.get());
        if (day == current.day) {
            return false;
        }
        current = new SeasonState(day);
        return true;
    }

    /** Days since the first day of spring for the given hemisphere. */
    public static int seasonDay(LocalDate date, boolean southern, boolean astronomical) {
        // Count in a fixed leap year so that every date maps to the same day each year.
        int dayOfYear = MonthDay.from(date).atYear(2024).getDayOfYear();
        int springStart = MonthDay.of(3, astronomical ? 20 : 1).atYear(2024).getDayOfYear();
        return Math.floorMod(dayOfYear - springStart + (southern ? SeasonState.YEAR / 2 : 0), SeasonState.YEAR);
    }

    /** The next date (from today) that falls in the middle of the given season in the player's hemisphere. */
    public static LocalDate middleOf(Season season, int third) {
        LocalDate date = LocalDate.now();
        boolean southern = isSouthern();
        boolean astronomical = Config.ASTRONOMICAL.get();
        for (int i = 0; i < SeasonState.YEAR; i++, date = date.plusDays(1)) {
            SeasonState state = new SeasonState(seasonDay(date, southern, astronomical));
            if (state.season == season && state.third() == third && state.dayOfSeason() % 31 == 15) {
                return date;
            }
        }
        return LocalDate.now();
    }

    public static boolean isSouthern() {
        return switch (Config.HEMISPHERE.get()) {
            case NORTHERN -> false;
            case SOUTHERN -> true;
            case AUTO -> looksSouthern(ZoneId.systemDefault(), Locale.getDefault().getCountry());
        };
    }

    /**
     * Zones that observe daylight saving time give their hemisphere away: clocks go forward in local summer. Zones that
     * do not fall back to the region they are named after, then to the system country.
     */
    static boolean looksSouthern(ZoneId zone, String country) {
        var rules = zone.getRules();
        int year = LocalDate.now().getYear();
        boolean january = rules.isDaylightSavings(LocalDate.of(year, 1, 10).atStartOfDay(zone).toInstant());
        boolean july = rules.isDaylightSavings(LocalDate.of(year, 7, 10).atStartOfDay(zone).toInstant());
        if (january != july && !zone.getId().equals("Europe/Dublin") && !zone.getId().equals("Eire")) {
            return january;
        }
        String id = zone.getId();
        if (id.startsWith("Australia/") || id.startsWith("Antarctica/") || id.startsWith("America/Argentina/") || id.startsWith("Brazil/")) {
            return true;
        }
        return switch (id) {
            case "America/Sao_Paulo", "America/Bahia", "America/Recife", "America/Fortaleza", "America/Maceio", "America/Cuiaba",
                "America/Campo_Grande", "America/Buenos_Aires", "America/Montevideo", "America/Asuncion", "America/La_Paz", "America/Lima",
                "America/Santiago", "America/Punta_Arenas", "Africa/Johannesburg", "Africa/Maputo", "Africa/Harare", "Africa/Lusaka",
                "Africa/Windhoek", "Africa/Gaborone", "Africa/Luanda", "Africa/Dar_es_Salaam", "Africa/Maseru", "Africa/Mbabane",
                "Indian/Antananarivo", "Indian/Mauritius", "Indian/Reunion", "Pacific/Auckland", "Pacific/Fiji", "Pacific/Noumea",
                "Asia/Jakarta", "NZ" -> true;
            case "UTC", "GMT", "Etc/UTC", "Etc/GMT", "Z" -> switch (country) {
                case "AU", "NZ", "ZA", "AR", "CL", "UY", "PY", "BR", "BO", "PE", "ZW", "ZM", "MZ", "NA", "BW", "MG", "FJ" -> true;
                default -> false;
            };
            default -> false;
        };
    }
}
