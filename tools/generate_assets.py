#!/usr/bin/env python3
"""Generates every original texture and sound shipped with True Seasons.

Requires numpy, Pillow and ffmpeg (with libvorbis). Output is deterministic.
Usage: python3 tools/generate_assets.py
"""
import subprocess
from pathlib import Path

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent / "src/main/resources/assets/trueseasons"
BLOCK, PARTICLE, SOUND = ROOT / "textures/block", ROOT / "textures/particle", ROOT / "sounds"
SR = 44100


# ---------------------------------------------------------------- textures
def save(folder, name, px):
    folder.mkdir(parents=True, exist_ok=True)
    Image.fromarray(np.clip(px, 0, 255).astype(np.uint8), "RGBA").save(folder / f"{name}.png")


def blank(n=16):
    return np.zeros((n, n, 4))


def art(rows, palette):
    px = np.zeros((len(rows), len(rows[0]), 4))
    for y, row in enumerate(rows):
        for x, c in enumerate(row):
            if c != ".":
                px[y, x] = (*palette[c], 255)
    return px


def blossom():
    """Clusters of five-petalled flowers, laid over leaf faces."""
    rng, px = np.random.default_rng(7), blank()
    for _ in range(13):
        cx, cy = rng.integers(0, 16, 2)
        for dx, dy, v in ((0, 0, 0), (1, 0, 250), (-1, 0, 238), (0, 1, 226), (0, -1, 255)):
            c = (246, 214, 110) if v == 0 else (v, v, v)
            px[(cy + dy) % 16, (cx + dx) % 16] = (*c, 255)
    save(BLOCK, "blossom", px)


def litter(name, count, seed):
    """Greyscale scattered leaves; tinted per tree species in code."""
    rng, px = np.random.default_rng(seed), blank()
    shapes = [[(0, 0), (1, 0), (1, 1)], [(0, 0), (1, 0), (0, 1), (1, 1), (2, 1)],
              [(0, 0), (0, 1), (1, 1), (1, 2)], [(1, 0), (0, 1), (1, 1), (2, 1), (1, 2)]]
    for _ in range(count):
        shape, (cx, cy), v = shapes[rng.integers(4)], rng.integers(0, 16, 2), rng.integers(150, 250)
        for i, (dx, dy) in enumerate(shape):
            w = v - 28 * (i % 2)
            px[(cy + dy) % 16, (cx + dx) % 16] = (w, w, w, 255)
    save(BLOCK, name, px)


def icicles():
    rng, px = np.random.default_rng(3), blank()
    x = 0
    while x < 15:
        w, length = int(rng.integers(1, 3)), int(rng.integers(4, 14))
        for y in range(length):
            cw = w if y < length * 0.55 else 1
            for i in range(cw):
                shade = 205 + (30 if i == 0 else 0) + rng.integers(-8, 8)
                px[y, x + i] = (shade - 32, shade - 8, 255, 255)
        x += w + int(rng.integers(1, 3))
    save(BLOCK, "icicles", px)


def flowers():
    g, d = (78, 140, 52), (56, 110, 42)
    kinds = {
        "meadow_crocus": ({"p": (150, 96, 214), "q": (188, 142, 240), "y": (250, 190, 60)},
                          ["pq...", "ppq..", "pyp..", ".g...", "dg.d."]),
        "meadow_snowdrop": ({"p": (250, 252, 255), "q": (214, 226, 232), "y": (150, 200, 120)},
                            [".gg..", "g.pq.", "g.pp.", "g.y..", "gd..."]),
        "meadow_daffodil": ({"p": (255, 226, 74), "q": (255, 244, 150), "y": (246, 150, 36)},
                            ["pqp..", "qyq..", "pqp..", ".g.d.", ".gd.."]),
        "meadow_bluebell": ({"p": (88, 104, 226), "q": (134, 148, 246), "y": (60, 72, 180)},
                            [".gg..", "pg.p.", "qpgq.", ".pg..", "d.gd."]),
        "meadow_daisy": ({"p": (255, 255, 255), "q": (232, 236, 240), "y": (250, 204, 60)},
                         [".p...", "pyq..", ".q...", ".g...", ".gd.."]),
        "meadow_clover": ({"p": (222, 120, 186), "q": (244, 172, 216), "y": (180, 80, 150)},
                          [".q...", "pqp..", "ypy..", ".g.g.", "dgdg."]),
    }
    for seed, (name, (pal, rows)) in enumerate(kinds.items()):
        rng, px = np.random.default_rng(seed + 20), blank()
        stamp = art(rows, {**pal, "g": g, "d": d})
        for x in (0 + rng.integers(0, 2), 6 + rng.integers(0, 2), 11):
            lift = int(rng.integers(0, 3))
            y0 = 16 - 5 - lift
            region = px[y0:y0 + 5, x:x + 5]
            mask = stamp[:, :region.shape[1], 3] > 0
            region[mask] = stamp[:, :region.shape[1]][mask]
            for s in range(lift):
                px[15 - s, x + 1] = (*g, 255)
        save(BLOCK, name, px)


def buds():
    rng, px = np.random.default_rng(5), blank()
    v = rng.integers(205, 256, (16, 16))
    px[..., 0] = px[..., 1] = px[..., 2] = v
    px[..., 3] = 255
    save(BLOCK, "bud", px)


def particles():
    w = {"a": (255, 255, 255), "b": (214, 214, 214), "c": (170, 170, 170)}
    save(PARTICLE, "leaf_0", art(["...a....", "..aba...", ".aabba..", "aabcbba.", ".abcba..", "..aca...", "...c....", "...c...."], w))
    save(PARTICLE, "leaf_1", art([".a..a...", ".aa.aba.", "aabaabba", ".abcbba.", "aabcbaa.", ".aacaa..", "..c.....", ".c......"], w))
    save(PARTICLE, "leaf_2", art(["......aa", "....aab.", "..aabcb.", ".aabcba.", ".abcba..", "aacba...", ".cba....", "c......."], w))
    save(PARTICLE, "petal_0", art(["........", "..aa....", ".aaab...", ".aabb...", "..bbb...", "...b....", "........", "........"], w))
    save(PARTICLE, "petal_1", art(["........", "....a...", "..aaab..", ".aabbb..", "..bb....", "........", "........", "........"], w))
    save(PARTICLE, "flake_0", art(["...a....", ".a.a.a..", "..aba...", "aabcbaa.", "..aba...", ".a.a.a..", "...a....", "........"], w))
    save(PARTICLE, "flake_1", art(["........", "........", "...a....", "..aba...", "...a....", "........", "........", "........"], w))
    save(PARTICLE, "flake_2", art(["........", ".a...a..", "..a.a...", "...b....", "..a.a...", ".a...a..", "........", "........"], w))
    save(PARTICLE, "seed", art([".a.a.a..", "..aba...", ".a.b.a..", "...b....", "...b....", "...c....", "...c....", "........"], w))
    yy, xx = np.mgrid[0:16, 0:16] - 7.5
    r = np.hypot(xx, yy) / 8
    glow = blank()
    glow[..., :3] = 255
    glow[..., 3] = np.where(r < 0.22, 255, np.clip(1 - r, 0, 1) ** 2.2 * 190)
    save(PARTICLE, "glow", glow)
    rng = np.random.default_rng(11)
    puff = blank()
    puff[..., :3] = 255
    puff[..., 3] = np.clip(1 - r, 0, 1) ** 1.2 * (120 + rng.integers(-18, 18, (16, 16)))
    save(PARTICLE, "breath", puff)


def frost():
    """Screen-edge hoarfrost, grown as branching crystals from the border."""
    n, rng = 256, np.random.default_rng(42)
    a = np.zeros((n, n))
    for _ in range(620):
        side, t = rng.integers(4), rng.uniform(0, n)
        x, y = [(t, 0), (t, n - 1), (0, t), (n - 1, t)][side]
        ang = [np.pi / 2, -np.pi / 2, 0, np.pi][side] + rng.normal(0, 0.55)
        length = rng.gamma(2.2, 13)
        stack = [(x, y, ang, length, 1.0)]
        while stack:
            x, y, ang, length, s = stack.pop()
            for i in range(int(length)):
                x, y = x + np.cos(ang), y + np.sin(ang)
                if not (0 <= x < n and 0 <= y < n):
                    break
                a[int(y), int(x)] = max(a[int(y), int(x)], s * (1 - i / length))
                if s > 0.4 and rng.random() < 0.10:
                    stack.append((x, y, ang + rng.choice([-1, 1]) * np.pi / 3, length * 0.35, s * 0.6))
    yy, xx = np.mgrid[0:n, 0:n] / (n - 1) * 2 - 1
    edge = np.clip((np.maximum(abs(xx), abs(yy)) - 0.62) / 0.38, 0, 1)
    px = np.full((n, n, 4), 255.0)
    px[..., 0], px[..., 1] = 222, 240
    px[..., 3] = np.clip(a * 210 + edge ** 2 * 120, 0, 255) * np.clip(edge * 3, 0, 1)
    save(ROOT / "textures/misc", "frost", px)


def icon():
    """Mod logo: one tree seen through four seasons."""
    n, rng = 32, np.random.default_rng(1)
    px = np.zeros((n, n, 4))
    px[..., 3] = 255
    skies = [(168, 214, 240), (96, 170, 236), (232, 186, 130), (196, 208, 224)]
    leaves = [(246, 178, 206), (70, 158, 50), (214, 104, 34), None]
    ground = [(122, 200, 74), (86, 150, 48), (170, 140, 66), (244, 248, 252)]
    for x in range(n):
        s = x // 8
        px[:, x, :3] = skies[s]
        px[26:, x, :3] = ground[s]
        for y in range(3, 19):
            if (x - 15.5) ** 2 / 150 + (y - 11) ** 2 / 60 < 1 and leaves[s]:
                px[y, x, :3] = np.array(leaves[s]) + rng.integers(-18, 18)
    bark = (92, 66, 40)
    px[12:27, 15:17, :3] = bark
    for i in range(10):
        px[16 - i // 2, 16 + i, :3] = bark
        if i < 6:
            px[12 - i, 17 + i, :3] = bark
            px[15 - i // 2 - i // 3, 22 + min(i, 5), :3] = bark
    save(ROOT.parent.parent, "trueseasons", np.kron(px, np.ones((8, 8, 1))))


# ---------------------------------------------------------------- sounds
def write(name, y, peak=0.8):
    SOUND.mkdir(parents=True, exist_ok=True)
    y = y / (np.abs(y).max() + 1e-9) * peak
    n = int(0.01 * SR)
    y[:n] *= np.linspace(0, 1, n)
    y[-n:] *= np.linspace(1, 0, n)
    pcm = (y * 32767).astype("<i2").tobytes()
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "s16le", "-ar", str(SR), "-ac", "1", "-i", "-",
                    "-fflags", "+bitexact", "-flags:a", "+bitexact", "-map_metadata", "-1",
                    "-c:a", "libvorbis", "-q:a", "3", str(SOUND / f"{name}.ogg")], input=pcm, check=True)


def band(noise, lo, hi):
    f = np.fft.rfft(noise)
    fr = np.fft.rfftfreq(len(noise), 1 / SR)
    f *= np.exp(-((np.log(fr + 1) - np.log(np.sqrt(lo * hi))) / np.log(hi / lo) * 1.6) ** 2 * 2)
    return np.fft.irfft(f, len(noise))


def smooth(rng, n, points):
    return np.interp(np.arange(n), np.linspace(0, n, points), rng.uniform(0, 1, points))


def birds():
    for k in range(5):
        rng = np.random.default_rng(100 + k)
        out, base = np.zeros(int(SR * 2.4)), rng.uniform(2600, 4300)
        pos = 0.05
        motif = [(rng.uniform(.05, .16), rng.uniform(-.25, .3), rng.uniform(-.35, .35), rng.uniform(.03, .1)) for _ in range(3 + k % 3)]
        while pos < 2.0:
            for dur, off, sweep, gap in motif:
                n = int(dur * SR)
                if int(pos * SR) + n >= len(out):
                    pos = 9
                    break
                t = np.linspace(0, 1, n)
                f = base * (1 + off + sweep * t + 0.035 * np.sin(2 * np.pi * (28 + 9 * k) * t * dur))
                ph = 2 * np.pi * np.cumsum(f) / SR
                out[int(pos * SR):int(pos * SR) + n] += (np.sin(ph) + .12 * np.sin(2 * ph)) * np.sin(np.pi * t) ** 1.3
                pos += dur + gap
            pos += rng.uniform(.12, .4)
        echo = np.zeros_like(out)
        for d, g in ((.061, .22), (.113, .13), (.19, .07)):
            echo[int(d * SR):] += out[:-int(d * SR)] * g
        write(f"bird{k + 1}", out + echo)


def insects():
    for k in range(2):
        rng, n = np.random.default_rng(200 + k), int(SR * 6)
        t = np.arange(n) / SR
        buzz = band(rng.normal(size=n), 4200 + 500 * k, 7600) * (.55 + .45 * np.sign(np.sin(2 * np.pi * (92 + 11 * k) * t)))
        write(f"cicada{k + 1}", buzz * np.interp(t, [0, 1.6, 4.2, 6], [0, 1, .9, 0]) ** 1.5, .6)
        n = int(SR * 4)
        t = np.arange(n) / SR
        pulse = np.clip(np.sin(2 * np.pi * 27 * t), 0, 1) ** 2 * (np.sin(2 * np.pi * (1.35 + .3 * k) * t) > -.1)
        pulse = np.convolve(pulse, np.ones(160) / 160, "same")
        write(f"cricket{k + 1}", np.sin(2 * np.pi * (4350 + 260 * k) * t) * pulse * np.sin(np.pi * t / 4) ** .5, .55)


def winds():
    for k in range(3):
        rng, n = np.random.default_rng(300 + k), int(SR * 7)
        env = np.sin(np.pi * np.arange(n) / n) ** 1.4 * (.45 + .55 * smooth(rng, n, 11))
        noise = rng.normal(size=n)
        howl = band(noise, 380 + 90 * k, 560 + 90 * k) * smooth(rng, n, 7) ** 2 * 1.5
        write(f"wind{k + 1}", (band(noise, 90, 420) + howl) * env, .8)
        rustle = band(rng.normal(size=n), 1800, 7000) * (.2 + .8 * smooth(rng, n, 60) ** 2) * env
        write(f"rustle{k + 1}", rustle + band(noise, 150, 500) * env * .35, .6)


if __name__ == "__main__":
    blossom(); icicles(); flowers(); buds(); particles(); frost(); icon()
    litter("litter_sparse", 5, 1); litter("litter_medium", 13, 2); litter("litter_dense", 30, 3)
    birds(); insects(); winds()
    print("assets written to", ROOT)
