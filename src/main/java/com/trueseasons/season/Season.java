package com.trueseasons.season;

import java.util.Locale;
import net.minecraft.network.chat.Component;

public enum Season {
    SPRING,
    SUMMER,
    AUTUMN,
    WINTER;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public Component displayName() {
        return Component.translatable("trueseasons.season." + id());
    }
}
