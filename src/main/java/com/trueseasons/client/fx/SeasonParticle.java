package com.trueseasons.client.fx;

import com.trueseasons.TrueSeasons;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.data.AtlasIds;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;

/**
 * Every particle the mod uses. They are created directly rather than through registered particle types: the particle
 * registry is synchronised with servers, and a client-only mod must not change it.
 */
public final class SeasonParticle extends SingleQuadParticle {
    public enum Kind {
        LEAF(0.0035F, 0.055F, 1.0F, 0.075F, 260, "leaf_0", "leaf_1", "leaf_2"),
        PETAL(0.0022F, 0.038F, 0.9F, 0.05F, 260, "petal_0", "petal_1"),
        FLAKE(0.0040F, 0.060F, 0.7F, 0.045F, 260, "flake_0", "flake_1", "flake_2"),
        BLIZZARD(0.0100F, 0.170F, 4.5F, 0.05F, 110, "flake_1", "flake_1", "flake_2"),
        SEED(0.0004F, 0.010F, 1.0F, 0.07F, 420, "seed"),
        POLLEN(0.0001F, 0.004F, 0.5F, 0.022F, 260, "glow"),
        FIREFLY(0, 0.02F, 0.05F, 0.13F, 200, "glow"),
        BREATH(-0.0012F, 0.012F, 0.25F, 0.09F, 32, "breath"),
        KICKED(0.0070F, 0.080F, 0.4F, 0.065F, 40, "leaf_0", "leaf_1", "leaf_2"),
        POWDER(0.0060F, 0.090F, 0.3F, 0.04F, 24, "flake_1");

        final float weight;
        final float terminal;
        /** How readily the wind carries it. */
        final float drift;
        final float size;
        final int life;
        final String[] sprites;

        Kind(float weight, float terminal, float drift, float size, int life, String... sprites) {
            this.weight = weight;
            this.terminal = terminal;
            this.drift = drift;
            this.size = size;
            this.life = life;
            this.sprites = sprites;
        }
    }

    private final Kind kind;
    private final float phase;
    private final float spin;
    private float shownAlpha = 1;
    private int landed;

    private SeasonParticle(ClientLevel level, double x, double y, double z, Kind kind, TextureAtlasSprite sprite) {
        super(level, x, y, z, sprite);
        this.kind = kind;
        this.phase = random.nextFloat() * Mth.TWO_PI;
        this.spin = (random.nextFloat() - 0.5F) * 0.12F;
        this.quadSize = kind.size * (0.75F + random.nextFloat() * 0.6F);
        this.lifetime = (int) (kind.life * (0.7F + random.nextFloat() * 0.6F));
        this.roll = this.oRoll = phase;
        this.setSize(0.05F, 0.05F);
        this.hasPhysics = kind != Kind.POLLEN && kind != Kind.BREATH;
        updateAlpha();
    }

    public static SeasonParticle spawn(ClientLevel level, Kind kind, double x, double y, double z, int color) {
        String name = kind.sprites[level.getRandom().nextInt(kind.sprites.length)];
        Minecraft minecraft = Minecraft.getInstance();
        TextureAtlasSprite sprite = minecraft.getAtlasManager().getAtlasOrThrow(AtlasIds.PARTICLES).getSprite(TrueSeasons.id(name));
        SeasonParticle particle = new SeasonParticle(level, x, y, z, kind, sprite);
        particle.setColor(ARGB.redFloat(color), ARGB.greenFloat(color), ARGB.blueFloat(color));
        minecraft.particleEngine.add(particle);
        return particle;
    }

    public SeasonParticle moving(double dx, double dy, double dz) {
        setParticleSpeed(dx, dy, dz);
        return this;
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        oRoll = roll;
        if (++age >= lifetime) {
            remove();
            return;
        }
        if (onGround) {
            // Settle for a moment, unless a gust picks it up again.
            if (kind == Kind.LEAF && Wind.gust > 0.75F && random.nextInt(12) == 0) {
                onGround = false;
                yd = 0.09;
            } else if (++landed > (kind == Kind.LEAF ? 60 : 14)) {
                remove();
                return;
            }
            updateAlpha();
            return;
        }
        float t = age * 0.11F + phase;
        double sway = switch (kind) {
            case LEAF -> 0.0042;
            case PETAL, SEED -> 0.0026;
            case FLAKE -> 0.0014;
            case FIREFLY -> 0.0060;
            default -> 0.0003;
        };
        xd += Mth.sin(t) * sway + (Wind.x * kind.drift - xd) * 0.06;
        zd += Mth.cos(t * 0.83F + 1) * sway + (Wind.z * kind.drift - zd) * 0.06;
        if (kind == Kind.FIREFLY) {
            yd = Mth.sin(t * 0.7F) * 0.012;
        } else {
            yd = Math.max(yd - kind.weight, -kind.terminal);
            if (kind == Kind.LEAF || kind == Kind.PETAL) {
                yd += Math.abs(Mth.sin(t)) * 0.002;
            }
        }
        move(xd, yd, zd);
        roll += kind == Kind.LEAF ? spin + Mth.sin(t) * 0.09F : spin * 0.5F;
        if (level.getFluidState(BlockPos.containing(x, y, z)).isSource()) {
            onGround = true;
        }
        updateAlpha();
    }

    private void updateAlpha() {
        float fade = Math.min(1, Math.min(age / 8F, (lifetime - age) / 14F));
        shownAlpha = switch (kind) {
            case FIREFLY -> fade * (float) Math.pow(Math.max(0, Mth.sin(age * 0.14F + phase)), 1.6);
            case POLLEN -> fade * 0.7F;
            case BREATH -> 0.55F * (1 - age / (float) lifetime);
            case LEAF, PETAL, FLAKE -> Math.min(fade, 1 - Math.max(0, landed - (kind == Kind.LEAF ? 40 : 4)) / 20F);
            default -> fade;
        };
        setAlpha(Math.clamp(shownAlpha, 0F, 1F));
    }

    @Override
    public float getQuadSize(float partialTick) {
        return kind == Kind.BREATH ? quadSize * (1 + (age + partialTick) / lifetime * 2.2F) : quadSize;
    }

    @Override
    protected int getLightCoords(float partialTick) {
        return kind == Kind.FIREFLY ? LightCoordsUtil.pack(15, 15) : super.getLightCoords(partialTick);
    }

    @Override
    protected Layer getLayer() {
        return Layer.TRANSLUCENT;
    }
}
