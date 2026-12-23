package com.trueseasons.client;

import com.trueseasons.Config;
import com.trueseasons.season.Climate;
import com.trueseasons.season.Noise;
import com.trueseasons.season.SeasonClock;
import com.trueseasons.season.SeasonState;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/** What True Seasons knows about one kind of leaf block, and how it behaves on a given day at a given place. */
public final class LeafKind {
    /** How the vanilla texture relates to the season. */
    public enum Look {
        /** Greyscale texture coloured by the game; we only need to change the colour. */
        TINTED,
        /** Pre-coloured blossom (cherry): real in spring, ordinary leaves for the rest of the year. */
        SPRING_ONLY,
        /** Pre-coloured autumn foliage (poplar): real in autumn, green leaves before that. */
        AUTUMN_ONLY,
        /** Pre-coloured and left alone. */
        FIXED
    }

    private static final Map<Block, LeafKind> KINDS = new IdentityHashMap<>();
    /** Colours a canopy passes through as it turns: start, middle, end. */
    private static final int[] RUSSET = {0xF2C63C, 0xF08A28, 0xC05A22};
    private static final int[] GOLD = {0xF6E24A, 0xFFCB22, 0xE8A42A};
    private static final int[] CRIMSON = {0xF5A02E, 0xE2452A, 0xA82E28};
    private static final int[] CORAL = {0xFFC04E, 0xFF7A44, 0xD84C36};

    public final String name;
    public final Look look;
    /** Three colours the leaves pass through in autumn. */
    public final int[] palette;
    /** Trees of this kind may carry blossom in spring, in this colour; 0 for none. */
    public final int blossom;
    public final Identifier logTexture;
    private final Identifier id;
    private volatile boolean hasBranches;

    private LeafKind(Identifier id) {
        this.id = id;
        this.name = id.getPath();
        String wood = name.replace("flowering_", "").replace("_leaves", "");
        if (wood.endsWith("_poplar")) {
            wood = "poplar";
        }
        this.look = switch (wood) {
            case "cherry" -> Look.SPRING_ONLY;
            case "poplar" -> Look.AUTUMN_ONLY;
            case "pale_oak", "azalea" -> Look.FIXED;
            default -> Look.TINTED;
        };
        this.palette = switch (wood) {
            case "birch", "poplar", "aspen", "willow", "ginkgo", "larch" -> GOLD;
            case "dark_oak", "maple", "red_maple" -> CRIMSON;
            case "cherry" -> CORAL;
            default -> RUSSET;
        };
        this.blossom = switch (wood) {
            case "oak", "apple" -> 0xFFF1F4;
            case "dark_oak", "maple" -> 0xF7E9B8;
            default -> 0;
        };
        this.logTexture = Identifier.fromNamespaceAndPath(id.getNamespace(), "block/" + wood + "_log");
    }

    /** @return null if the block is not made of leaves */
    public static @Nullable LeafKind of(BlockState state) {
        if (!(state.getBlock() instanceof LeavesBlock)) {
            return null;
        }
        synchronized (KINDS) {
            return KINDS.computeIfAbsent(state.getBlock(), block -> new LeafKind(BuiltInRegistries.BLOCK.getKey(block)));
        }
    }

    public boolean isEvergreen() {
        for (String entry : Config.EVERGREENS.get()) {
            if (!entry.isEmpty() && (entry.indexOf(':') >= 0 ? id.toString().equals(entry) : name.contains(entry))) {
                return true;
            }
        }
        return false;
    }

    /** Neighbouring blocks agree on this value, so whole trees turn and drop together while the next tree lags behind. */
    public static float treeNoise(BlockPos pos) {
        return Noise.smooth(pos.getX(), pos.getZ(), 6.5F, 11);
    }

    /** Without a matching log texture there is nothing to make branches from, so such leaves stay on. */
    public void setHasBranches(boolean hasBranches) {
        this.hasBranches = hasBranches;
    }

    /** Has this leaf block dropped its leaves? */
    public boolean isBare(BlockState state, BlockPos pos, int climate) {
        SeasonState season = SeasonClock.get();
        float share = season.bareness * Climate.seasonality(climate);
        if (share <= 0 || !hasBranches || !Config.BARE_BRANCHES.get() || state.getValue(LeavesBlock.PERSISTENT) && !Config.PLACED_LEAVES.get() || isEvergreen()) {
            return false;
        }
        return share >= 0.98F || treeNoise(pos) * 0.6F + Noise.unit(pos, 12) * 0.4F < share;
    }

    public static boolean isBare(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        LeafKind kind = of(state);
        return kind != null && kind.isBare(state, pos, Climate.sample(level, pos));
    }

    /** Should the pre-coloured vanilla texture be swapped for plain, tinted leaves today? */
    public boolean isSwapped(BlockPos pos, int climate) {
        if (look != Look.SPRING_ONLY && look != Look.AUTUMN_ONLY || !Config.SEASONAL_COLORS.get() || Climate.seasonality(climate) < 0.5F) {
            return false;
        }
        SeasonState season = SeasonClock.get();
        float threshold = 0.15F + treeNoise(pos) * 0.5F + Noise.unit(pos, 13) * 0.15F;
        return look == Look.SPRING_ONLY ? season.blossom < threshold : season.autumn < threshold;
    }

    public boolean hasBlossom(BlockPos pos, int climate) {
        float amount = SeasonClock.get().blossom * Climate.seasonality(climate);
        return blossom != 0 && amount > 0 && treeNoise(pos.offset(37, 0, 91)) < 0.5F && Noise.unit(pos, 14) < amount * 0.75F;
    }
}
