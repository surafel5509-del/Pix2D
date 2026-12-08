#!/usr/bin/env python3
"""
Pix2D starter asset generator.

Produces the pixel-art sprite sheets and sound effects that ship inside the app
as template content. Output is committed to the repository so the app has real
art on first launch; re-run this script to regenerate.

    python3 tools/assets/generate_assets.py

Output: engine/src/main/assets/library/{Sprites,Audio}
"""

from __future__ import annotations

import math
import struct
import wave
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent.parent
OUT = ROOT / "engine" / "src" / "main" / "assets" / "library"
SPRITES = OUT / "Sprites"
AUDIO = OUT / "Audio"

TRANSPARENT = (0, 0, 0, 0)


# ---------------------------------------------------------------- PNG writer

def write_png(path: Path, pixels: list[list[tuple[int, int, int, int]]]) -> None:
    """Minimal RGBA PNG encoder (no third-party dependencies)."""
    height = len(pixels)
    width = len(pixels[0])

    raw = bytearray()
    for row in pixels:
        raw.append(0)  # filter type 0 (None)
        for r, g, b, a in row:
            raw.extend((r & 0xFF, g & 0xFF, b & 0xFF, a & 0xFF))

    def chunk(tag: bytes, data: bytes) -> bytes:
        return (struct.pack(">I", len(data)) + tag + data
                + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF))

    header = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    png = (b"\x89PNG\r\n\x1a\n"
           + chunk(b"IHDR", header)
           + chunk(b"IDAT", zlib.compress(bytes(raw), 9))
           + chunk(b"IEND", b""))
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(png)


def canvas(width: int, height: int) -> list[list[tuple[int, int, int, int]]]:
    return [[TRANSPARENT for _ in range(width)] for _ in range(height)]


def put(px, x: int, y: int, color) -> None:
    if 0 <= y < len(px) and 0 <= x < len(px[0]):
        px[y][x] = color


def rect(px, x0: int, y0: int, w: int, h: int, color) -> None:
    for y in range(y0, y0 + h):
        for x in range(x0, x0 + w):
            put(px, x, y, color)


def shade(color, factor: float):
    r, g, b, a = color
    return (min(255, int(r * factor)), min(255, int(g * factor)),
            min(255, int(b * factor)), a)


# ------------------------------------------------------------------- art

SKIN = (255, 214, 170, 255)
HAIR = (74, 46, 34, 255)
SHIRT = (61, 139, 255, 255)
PANTS = (38, 58, 96, 255)
BOOT = (26, 26, 34, 255)
OUTLINE = (22, 24, 32, 255)


def draw_hero(px, ox: int, phase: int) -> None:
    """16x16 hero, 4-frame walk cycle. phase 0..3."""
    # head
    rect(px, ox + 5, 1, 6, 5, SKIN)
    rect(px, ox + 5, 1, 6, 2, HAIR)
    rect(px, ox + 4, 2, 1, 3, HAIR)
    put(px, ox + 7, 4, OUTLINE)
    put(px, ox + 9, 4, OUTLINE)
    # torso
    rect(px, ox + 4, 6, 8, 5, SHIRT)
    rect(px, ox + 4, 6, 8, 1, shade(SHIRT, 1.25))
    # arms swing with the walk phase
    arm_lift = 0 if phase in (0, 2) else 1
    rect(px, ox + 3, 7 + arm_lift, 1, 3, SKIN)
    rect(px, ox + 12, 7 + (1 - arm_lift), 1, 3, SKIN)
    # legs
    if phase == 0:
        rect(px, ox + 5, 11, 2, 3, PANTS); rect(px, ox + 9, 11, 2, 4, PANTS)
        rect(px, ox + 5, 14, 3, 1, BOOT); rect(px, ox + 9, 15, 3, 1, BOOT)
    elif phase == 1:
        rect(px, ox + 6, 11, 2, 4, PANTS); rect(px, ox + 9, 11, 2, 3, PANTS)
        rect(px, ox + 6, 15, 3, 1, BOOT); rect(px, ox + 9, 14, 3, 1, BOOT)
    elif phase == 2:
        rect(px, ox + 4, 11, 2, 3, PANTS); rect(px, ox + 10, 11, 2, 3, PANTS)
        rect(px, ox + 4, 14, 3, 1, BOOT); rect(px, ox + 10, 14, 3, 1, BOOT)
    else:
        rect(px, ox + 6, 11, 2, 3, PANTS); rect(px, ox + 9, 11, 2, 4, PANTS)
        rect(px, ox + 6, 14, 3, 1, BOOT); rect(px, ox + 9, 15, 3, 1, BOOT)


def hero_sheet() -> None:
    px = canvas(64, 16)
    for phase in range(4):
        draw_hero(px, phase * 16, phase)
    write_png(SPRITES / "hero.png", px)


SLIME = (78, 203, 113, 255)


def slime_sheet() -> None:
    """Two-frame squish cycle, 16x16 cells."""
    px = canvas(32, 16)
    for frame in range(2):
        ox = frame * 16
        if frame == 0:
            rect(px, ox + 3, 7, 10, 8, SLIME)
            rect(px, ox + 2, 10, 12, 5, SLIME)
            rect(px, ox + 4, 6, 8, 2, shade(SLIME, 1.2))
            put(px, ox + 5, 9, OUTLINE); put(px, ox + 6, 9, OUTLINE)
            put(px, ox + 9, 9, OUTLINE); put(px, ox + 10, 9, OUTLINE)
            rect(px, ox + 6, 12, 4, 1, shade(SLIME, 0.6))
        else:
            rect(px, ox + 2, 9, 12, 6, SLIME)
            rect(px, ox + 1, 11, 14, 4, SLIME)
            rect(px, ox + 3, 8, 10, 2, shade(SLIME, 1.2))
            put(px, ox + 4, 11, OUTLINE); put(px, ox + 5, 11, OUTLINE)
            put(px, ox + 10, 11, OUTLINE); put(px, ox + 11, 11, OUTLINE)
            rect(px, ox + 6, 13, 4, 1, shade(SLIME, 0.6))
    write_png(SPRITES / "slime.png", px)


COIN = (255, 205, 71, 255)


def coin_sheet() -> None:
    """4-frame spin, 8x8 cells."""
    px = canvas(32, 8)
    widths = [6, 4, 2, 4]
    for frame, w in enumerate(widths):
        ox = frame * 8
        x0 = ox + (8 - w) // 2
        rect(px, x0, 1, w, 6, COIN)
        rect(px, x0, 1, w, 1, shade(COIN, 1.2))
        rect(px, x0, 5, w, 2, shade(COIN, 0.75))
        if w >= 4:
            rect(px, x0 + 1, 3, 1, 2, shade(COIN, 1.35))
    write_png(SPRITES / "coin.png", px)


DIRT = (120, 86, 62, 255)
DIRT_DARK = (96, 68, 49, 255)
GRASS = (86, 186, 84, 255)
GRASS_LIGHT = (124, 216, 112, 255)
STONE = (108, 112, 128, 255)
STONE_LIGHT = (136, 141, 158, 255)


def tileset() -> None:
    """
    8x2 grid of 16x16 tiles (128x32). Tile id is 1-based, row-major:
      1 grass top    2 dirt        3 stone      4 stone brick
      5 grass edge   6 grass edge  7 platform   8 water
      9 sand        10 ladder     11 spike     12 crate
     13 bridge     14 ice         15 cloud     16 lava
    """
    px = canvas(128, 32)

    def tile(col: int, row: int, x0: int, y0: int, w: int, h: int, color) -> None:
        rect(px, col * 16 + x0, row * 16 + y0, w, h, color)

    # row 0 -------------------------------------------------------------
    # 1 grass-topped dirt
    rect(px, 0, 0, 16, 16, DIRT)
    rect(px, 0, 0, 16, 4, GRASS)
    rect(px, 0, 0, 16, 1, GRASS_LIGHT)
    for x in range(0, 16, 4):
        put(px, x + 1, 6, DIRT_DARK); put(px, x + 2, 11, DIRT_DARK)
    # 2 plain dirt
    rect(px, 16, 0, 16, 16, DIRT)
    for x in range(16, 32, 4):
        put(px, x + 1, 4, DIRT_DARK); put(px, x + 2, 9, DIRT_DARK); put(px, x, 13, DIRT_DARK)
    # 3 stone
    rect(px, 32, 0, 16, 16, STONE)
    rect(px, 32, 0, 16, 1, STONE_LIGHT)
    for y in range(3, 16, 4):
        for x in range(32, 48, 4):
            put(px, x + y % 3, y, STONE_LIGHT)
    # 4 stone brick
    rect(px, 48, 0, 16, 16, STONE_LIGHT)
    for row in range(4):
        y = row * 4
        offset = 0 if row % 2 == 0 else 4
        rect(px, 48, y, 16, 1, shade(STONE_LIGHT, 0.85))
        for x in range(48 + offset, 64, 8):
            rect(px, x, y, 1, 4, shade(STONE_LIGHT, 0.8))
    # 5 grass edge left, 6 grass edge right
    for slot, edge in ((4, "left"), (5, "right")):
        ox = slot * 16
        rect(px, ox, 0, 16, 16, DIRT)
        rect(px, ox, 0, 16, 4, GRASS)
        if edge == "left":
            rect(px, ox, 0, 2, 16, GRASS)
        else:
            rect(px, ox + 14, 0, 2, 16, GRASS)
    # 7 wooden platform
    rect(px, 96, 0, 16, 16, (150, 104, 63, 255))
    rect(px, 96, 0, 16, 1, (186, 136, 88, 255))
    rect(px, 96, 4, 16, 1, (110, 74, 44, 255))
    rect(px, 96, 9, 16, 1, (110, 74, 44, 255))
    rect(px, 96, 14, 16, 1, (110, 74, 44, 255))
    # 8 water
    rect(px, 112, 0, 16, 16, (54, 122, 214, 255))
    rect(px, 112, 0, 16, 2, (94, 168, 240, 255))
    for x in range(112, 128, 4):
        put(px, x + 1, 6, (150, 205, 255, 255)); put(px, x + 2, 12, (150, 205, 255, 255))

    # row 1 -------------------------------------------------------------
    # 9 sand
    rect(px, 0, 16, 16, 16, (222, 196, 130, 255))
    rect(px, 0, 16, 16, 1, (238, 216, 158, 255))
    for x in range(0, 16, 5):
        put(px, x + 2, 21, (198, 172, 112, 255)); put(px, x + 4, 27, (198, 172, 112, 255))
    # 10 ladder
    for y in range(16, 32):
        put(px, 19, y, (166, 118, 70, 255)); put(px, 28, y, (166, 118, 70, 255))
    for y in range(18, 32, 4):
        rect(px, 19, y, 10, 2, (194, 144, 92, 255))
    # 11 spikes
    rect(px, 32, 29, 16, 3, STONE)
    for i in range(4):
        base = 32 + i * 4
        for h in range(7):
            rect(px, base + h // 3, 29 - h, max(1, 4 - h // 2), 1, (206, 214, 226, 255))
    # 12 wooden crate
    rect(px, 48, 16, 16, 16, (150, 104, 63, 255))
    rect(px, 48, 16, 16, 1, (186, 136, 88, 255))
    rect(px, 48, 16, 1, 16, (186, 136, 88, 255))
    rect(px, 48, 24, 16, 1, (110, 74, 44, 255))
    rect(px, 55, 16, 1, 16, (110, 74, 44, 255))
    # 13 bridge planks
    for i in range(4):
        rect(px, 64, 16 + i * 4, 16, 3, (140, 96, 58, 255))
        rect(px, 64, 16 + i * 4, 16, 1, (172, 124, 78, 255))
    # 14 ice
    rect(px, 80, 16, 16, 16, (150, 214, 240, 255))
    rect(px, 80, 16, 16, 2, (206, 240, 255, 255))
    for i in range(3):
        put(px, 84 + i * 3, 22 + i, (110, 178, 210, 255))
        put(px, 86 + i * 3, 27 - i, (110, 178, 210, 255))
    # 15 cloud
    for (cx, cy, r) in ((88, 22, 4), (92, 20, 5), (98, 22, 4), (94, 24, 5)):
        for y in range(cy - r, cy + r):
            for x in range(cx - r, cx + r):
                if (x - cx) ** 2 + (y - cy) ** 2 <= r * r:
                    put(px, x, y, (238, 244, 255, 255))
    # 16 lava
    rect(px, 112, 16, 16, 16, (214, 78, 26, 255))
    rect(px, 112, 16, 16, 2, (255, 168, 62, 255))
    for x in range(112, 128, 3):
        put(px, x + 1, 22, (255, 210, 96, 255)); put(px, x, 27, (255, 140, 40, 255))

    write_png(SPRITES / "tileset.png", px)


def bullet() -> None:
    px = canvas(8, 8)
    for y in range(8):
        for x in range(8):
            dx, dy = x - 3.5, y - 3.5
            if dx * dx + dy * dy <= 9:
                px[y][x] = (255, 240, 150, 255) if dx * dx + dy * dy < 3 else (255, 160, 60, 255)
    write_png(SPRITES / "bullet.png", px)


def heart() -> None:
    px = canvas(11, 10)
    pattern = [
        "011001100  ",
        "111111111  ",
        "111111111  ",
        "011111110  ",
        "001111100  ",
        "000111000  ",
        "000010000  ",
    ]
    for y, row in enumerate(pattern):
        for x, ch in enumerate(row[:11]):
            if ch == "1":
                put(px, x, y + 1, (255, 72, 96, 255))
    px[2][3] = (255, 180, 190, 255)
    write_png(SPRITES / "heart.png", px)


def pixel(size: int, color, name: str) -> None:
    write_png(SPRITES / name, [[color for _ in range(size)] for _ in range(size)])


def particle() -> None:
    px = canvas(8, 8)
    for y in range(8):
        for x in range(8):
            dx, dy = x - 3.5, y - 3.5
            d = math.sqrt(dx * dx + dy * dy)
            if d <= 3.6:
                t = 1.0 - d / 3.6
                a = int(255 * min(1.0, 0.35 + t))
                px[y][x] = (255, int(200 + 55 * t), int(120 + 120 * t), a)
    write_png(SPRITES / "spark.png", px)


def background() -> None:
    px = canvas(64, 64)
    for y in range(64):
        t = y / 63
        r = int(28 + 40 * t)
        g = int(38 + 52 * t)
        b = int(64 + 78 * t)
        for x in range(64):
            px[y][x] = (r, g, b, 255)
    # stars
    for (x, y, c) in [(6, 8, 200), (20, 4, 150), (41, 13, 220), (55, 6, 170),
                      (12, 30, 120), (33, 44, 140), (50, 36, 110), (26, 21, 255)]:
        px[y][x] = (c, c, c, 255)
    write_png(SPRITES / "background.png", px)


# ----------------------------------------------------------------- audio

def write_wav(path: Path, samples: list[float], rate: int = 22050) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    data = b"".join(struct.pack("<h", max(-32767, min(32767, int(s * 32767)))) for s in samples)
    with wave.open(str(path), "wb") as f:
        f.setnchannels(1)
        f.setsampwidth(2)
        f.setframerate(rate)
        f.writeframes(data)


def envelope(n: int, attack: float = 0.01, release: float = 0.5) -> list[float]:
    a = max(1, int(n * attack))
    r = max(1, int(n * release))
    out = []
    for i in range(n):
        if i < a:
            out.append(i / a)
        elif i > n - r:
            out.append((n - i) / r)
        else:
            out.append(1.0)
    return out


def tone(freq: float, seconds: float, rate: int = 22050, wave_kind: str = "sine",
         volume: float = 0.5, slide: float = 0.0) -> list[float]:
    n = int(rate * seconds)
    env = envelope(n)
    out = []
    phase = 0.0
    for i in range(n):
        f = freq * (1.0 + slide * (i / n))
        phase += 2 * math.pi * f / rate
        if wave_kind == "square":
            s = 1.0 if math.sin(phase) >= 0 else -1.0
        elif wave_kind == "saw":
            s = 2.0 * ((phase / (2 * math.pi)) % 1.0) - 1.0
        else:
            s = math.sin(phase)
        out.append(s * env[i] * volume)
    return out


def mix(*tracks: list[float]) -> list[float]:
    n = max(len(t) for t in tracks)
    out = [0.0] * n
    for t in tracks:
        for i, v in enumerate(t):
            out[i] += v
    return [max(-1.0, min(1.0, v)) for v in out]


def delay(track: list[float], seconds: float, rate: int = 22050) -> list[float]:
    pad = int(rate * seconds)
    return [0.0] * pad + track


def sounds() -> None:
    write_wav(AUDIO / "jump.wav", tone(420, 0.18, wave_kind="square", volume=0.35, slide=0.9))
    write_wav(AUDIO / "coin.wav", mix(tone(880, 0.07, volume=0.4),
                                      delay(tone(1320, 0.12, volume=0.4), 0.06)))
    write_wav(AUDIO / "hit.wav", mix(tone(180, 0.12, wave_kind="saw", volume=0.35, slide=-0.5),
                                     tone(90, 0.18, wave_kind="square", volume=0.25)))
    write_wav(AUDIO / "explosion.wav", mix(
        [ (math.sin(i * 0.9) * 0.5 + math.sin(i * 3.7) * 0.3 + math.sin(i * 11.3) * 0.2)
          * max(0.0, 1.0 - i / 9000) * 0.45 for i in range(9000) ],
        tone(70, 0.4, wave_kind="sine", volume=0.3, slide=-0.6)))
    write_wav(AUDIO / "laser.wav", tone(1400, 0.11, wave_kind="square", volume=0.28, slide=-0.75))
    write_wav(AUDIO / "powerup.wav", mix(
        tone(523, 0.08, volume=0.3), delay(tone(659, 0.08, volume=0.3), 0.07),
        delay(tone(784, 0.14, volume=0.3), 0.14)))
    write_wav(AUDIO / "land.wav", tone(140, 0.09, wave_kind="square", volume=0.22, slide=-0.4))

    # A short looping chiptune melody in A minor.
    rate = 22050
    beat = 0.18
    melody = [440, 523, 659, 523, 587, 440, 392, 440,
              523, 659, 784, 659, 587, 523, 440, 392]
    track: list[float] = []
    for i, note in enumerate(melody):
        lead = tone(note, beat, rate=rate, wave_kind="square", volume=0.16)
        track = mix(track, delay(lead, beat * i, rate)) if track else delay(lead, beat * i, rate)
    bass_notes = [110, 110, 146, 146, 98, 98, 110, 110]
    for i, note in enumerate(bass_notes):
        bass = tone(note, beat * 2, rate=rate, wave_kind="saw", volume=0.10)
        track = mix(track, delay(bass, beat * 2 * i, rate))
    write_wav(AUDIO / "music_loop.wav", track, rate=rate)


# ------------------------------------------------------------------ main

def main() -> None:
    hero_sheet()
    slime_sheet()
    coin_sheet()
    tileset()
    bullet()
    heart()
    particle()
    background()
    pixel(4, (255, 255, 255, 255), "white.png")
    sounds()

    files = sorted(list(SPRITES.glob("*.png")) + list(AUDIO.glob("*.wav")))
    total = sum(f.stat().st_size for f in files)
    print(f"generated {len(files)} asset(s), {total // 1024} KB, into {OUT.relative_to(ROOT)}")
    for f in files:
        print(f"  {f.relative_to(OUT)}  {f.stat().st_size:>7} B")


if __name__ == "__main__":
    main()
