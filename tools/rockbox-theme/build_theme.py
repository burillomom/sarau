#!/usr/bin/env python3
"""
Generate the official Sarau ("Gabinete Acústico & Encarte") Rockbox theme pack
for iPod Video 5.5G (320x240, 16-bit LCD) across all 5 Sarau accent tints.

Outputs committed assets into:
  apps/desktop/src-tauri/rockbox-theme/
    fonts/sarau-{11,13,14b,17b}.fnt
    themes/sarau-<tint>.cfg
    wps/sarau-<tint>.wps
    wps/sarau-<tint>.sbs
    wps/sarau-<tint>/*.bmp

Also writes 2x verification previews into --preview-dir (if given).
"""

from __future__ import annotations

import argparse
import math
import os
import re
import struct
from pathlib import Path
from typing import Dict, List, Optional, Tuple

from PIL import Image, ImageDraw, ImageFont

REPO_ROOT = Path(__file__).resolve().parents[2]
FONT_DIR = REPO_ROOT / "apps" / "android" / "app" / "src" / "main" / "res" / "font"
BRAND_MARK_TSX = REPO_ROOT / "apps" / "desktop" / "src" / "components" / "BrandMark.tsx"
OUT_ROOT = REPO_ROOT / "apps" / "desktop" / "src-tauri" / "rockbox-theme"

# Warm obsidian / jacarandá palette matching tokens.css ("Gabinete Acústico & Encarte")
BG = (0x18, 0x15, 0x12)          # #181512
TOPBAR_BG = (0x1E, 0x1A, 0x16)   # #1E1A16
BOTTOMBAR_BG = (0x1F, 0x1B, 0x17)  # #1F1B17
SURFACE = (0x22, 0x1E, 0x1A)     # #221E1A
ELEVATED = (0x2C, 0x27, 0x22)    # #2C2722
BORDER = (0x3A, 0x33, 0x2C)      # #3A332C
BORDER_SUBTLE = (0x2D, 0x27, 0x21)
INK = (0xF0, 0xEC, 0xE4)         # #F0ECE4
MUTED = (0xAB, 0xA3, 0x97)       # #ABA397
SUBTLE = (0x7F, 0x77, 0x6D)      # #7F776D

TINTS: Dict[str, Tuple[int, int, int]] = {
    "brass": (0xD4, 0xA1, 0x47),       # #D4A147
    "emerald": (0x4C, 0xB8, 0x82),     # #4CB882
    "terracotta": (0xD9, 0x6F, 0x4B),  # #D96F4B
    "indigo": (0x6C, 0x8E, 0xE8),      # #6C8EE8
    "berry": (0xC8, 0x6B, 0xB6),       # #C86BB6
}

# Sarau VFD Deck (MiniDisc / 2004-2006 Japanese Hi-Fi phosphor palettes)
VFD_OUTER = (0x09, 0x0A, 0x0B)
VFD_PANEL = (0x0E, 0x10, 0x12)
VFD_TOPBAR = (0x08, 0x09, 0x0A)
VFD_BEZEL = (0x2A, 0x2C, 0x2E)
VFD_RULE = (0x22, 0x24, 0x26)
VFD_ART_BG = (0x04, 0x05, 0x06)
VFD_SEG_OFF = (0x20, 0x1D, 0x17)

VFD_TINTS: Dict[str, Dict[str, Tuple[int, int, int]]] = {
    "brass": {
        "vfd": (0xE8, 0xB2, 0x4A),
        "hi": (0xFF, 0xD8, 0x82),
        "dim": (0x44, 0x34, 0x18),
        "sel_bg": (0x2C, 0x22, 0x10),
    },
    "emerald": {
        "vfd": (0x4C, 0xE0, 0xA0),
        "hi": (0xA6, 0xFF, 0xD8),
        "dim": (0x16, 0x42, 0x30),
        "sel_bg": (0x0F, 0x2C, 0x20),
    },
    "terracotta": {
        "vfd": (0xE8, 0x78, 0x4E),
        "hi": (0xFF, 0xB8, 0x98),
        "dim": (0x44, 0x24, 0x18),
        "sel_bg": (0x2E, 0x18, 0x10),
    },
    "indigo": {
        "vfd": (0x6E, 0xA0, 0xFF),
        "hi": (0xBC, 0xD4, 0xFF),
        "dim": (0x1C, 0x2C, 0x4A),
        "sel_bg": (0x12, 0x1E, 0x34),
    },
    "berry": {
        "vfd": (0xD8, 0x76, 0xC8),
        "hi": (0xF4, 0xBC, 0xEB),
        "dim": (0x3E, 0x1E, 0x38),
        "sel_bg": (0x2A, 0x14, 0x26),
    },
}

FIRST_CHAR = 0x20
LAST_CHAR = 0xFF
DEFAULT_CHAR = ord("?")
GLYPH_COUNT = LAST_CHAR - FIRST_CHAR + 1
MAX_FONTSIZE_FOR_16BIT_OFFSETS = 0xFFDB


def hex_rgb(c: Tuple[int, int, int]) -> str:
    return f"{c[0]:02x}{c[1]:02x}{c[2]:02x}"


# ---------------------------------------------------------------------------
# Rockbox RB12 4-bit Anti-Aliased Font Compiler (per firmware/font.c)
# ---------------------------------------------------------------------------

def glyph_bytes_count(width: int, height: int) -> int:
    # Matches Rockbox 14-OpenSans-SemiBold.fnt verified on live ipodvideo 5.5G:
    # packed 4-bit alpha stream, exact ceil((w * h) / 2) bytes per glyph.
    return (height * width + 1) // 2


def compile_rb12_font(ttf_path: Path, px_size: int, out_path: Path, name: str) -> dict:
    font = ImageFont.truetype(str(ttf_path), size=px_size)
    ascent_raw, descent_raw = font.getmetrics()
    # Keep tight balanced vertical metrics for crisp 320x240 layouts.
    ascent = int(ascent_raw)
    descent = int(max(2, descent_raw))
    height = ascent + descent

    widths: List[int] = []
    offsets: List[int] = []
    bits = bytearray()
    maxwidth = 0

    for code in range(FIRST_CHAR, LAST_CHAR + 1):
        ch = chr(code)
        adv = font.getlength(ch)
        bbox = font.getbbox(ch, anchor="ls")
        if bbox is not None:
            left, top, right, bottom = bbox
        else:
            left, top, right, bottom = 0, 0, 0, 0
        # Ensure glyph fits cleanly without clipping wide accents / italic overhangs
        w = max(1, int(math.ceil(max(adv, right))))
        if code == 0x20:
            w = max(3, int(round(adv)))
        if left < 0:
            draw_x = -left
            w = max(w, right - left)
        else:
            draw_x = 0

        img = Image.new("L", (w, height), 0)
        draw = ImageDraw.Draw(img)
        if code != 0x20:
            draw.text((draw_x, ascent), ch, font=font, fill=255, anchor="ls")

        pixels = img.tobytes()
        g_size = glyph_bytes_count(w, height)
        g_buf = bytearray([0xFF] * g_size)  # 0xF = fully transparent

        total_px = w * height
        for idx in range(total_px):
            cov = pixels[idx]
            alpha = 15 - int(round(cov * 15 / 255))
            alpha = max(0, min(15, alpha))
            byte_i = idx >> 1
            if (idx & 1) == 0:
                g_buf[byte_i] = (g_buf[byte_i] & 0xF0) | alpha
            else:
                g_buf[byte_i] = (g_buf[byte_i] & 0x0F) | (alpha << 4)

        offsets.append(len(bits))
        widths.append(w)
        bits.extend(g_buf)
        if w > maxwidth:
            maxwidth = w

    bits_size = len(bits)
    use_long = bits_size >= MAX_FONTSIZE_FOR_16BIT_OFFSETS

    # Header (36 bytes): RB12 + 4x u16 + 6x u32
    data = bytearray()
    data.extend(b"RB12")
    data.extend(struct.pack("<HHHH", maxwidth, height, ascent, 1))  # depth = 1 (4-bit AA)
    data.extend(
        struct.pack(
            "<IIIIII",
            FIRST_CHAR,
            DEFAULT_CHAR,
            GLYPH_COUNT,
            bits_size,
            GLYPH_COUNT,  # noffset
            GLYPH_COUNT,  # nwidth
        )
    )
    assert len(data) == 36
    data.extend(bits)

    # Alignment padding matching firmware/font.c font_load_in_memory()
    if not use_long:
        while len(data) & 1:
            data.append(0)
        for off in offsets:
            data.extend(struct.pack("<H", off))
    else:
        while len(data) & 3:
            data.append(0)
        for off in offsets:
            data.extend(struct.pack("<I", off))

    data.extend(bytes(widths))

    out_path.parent.mkdir(parents=True, exist_ok=True)
    out_path.write_bytes(data)

    meta = validate_rb12_font(out_path)
    meta["name"] = name
    return meta


def validate_rb12_font(path: Path) -> dict:
    raw = path.read_bytes()
    assert len(raw) >= 36, f"{path}: too short"
    assert raw[:4] == b"RB12", f"{path}: bad magic {raw[:4]!r}"
    maxwidth, height, ascent, depth = struct.unpack("<HHHH", raw[4:12])
    firstchar, defaultchar, size, bits_size, noffset, nwidth = struct.unpack("<IIIIII", raw[12:36])
    assert depth == 1
    assert size == noffset == nwidth == GLYPH_COUNT
    assert firstchar == FIRST_CHAR
    pos = 36 + bits_size
    use_long = bits_size >= MAX_FONTSIZE_FOR_16BIT_OFFSETS
    if not use_long:
        pos = (pos + 1) & ~1
        offsets = list(struct.unpack(f"<{noffset}H", raw[pos : pos + noffset * 2]))
        pos += noffset * 2
    else:
        pos = (pos + 3) & ~3
        offsets = list(struct.unpack(f"<{noffset}I", raw[pos : pos + noffset * 4]))
        pos += noffset * 4
    widths = list(raw[pos : pos + nwidth])
    pos += nwidth
    assert pos == len(raw), f"{path}: expected {pos} bytes, got {len(raw)}"
    assert offsets[0] == 0
    for i in range(size):
        assert widths[i] <= maxwidth
        expected_len = glyph_bytes_count(widths[i], height)
        assert offsets[i] + expected_len <= bits_size
    return {
        "maxwidth": maxwidth,
        "height": height,
        "ascent": ascent,
        "bytes": len(raw),
        "long_offset": use_long,
    }


def render_rb12_text(
    canvas: Image.Image,
    x: int,
    y: int,
    text: str,
    fnt_path: Path,
    color: Tuple[int, int, int],
    align: str = "left",
    box_w: int = 0,
) -> None:
    """Render text using our exact generated RB12 .fnt bytes for true-to-hardware preview."""
    raw = fnt_path.read_bytes()
    _, height, _, _ = struct.unpack("<HHHH", raw[4:12])
    firstchar, defaultchar, size, bits_size, noffset, nwidth = struct.unpack("<IIIIII", raw[12:36])
    bits = raw[36 : 36 + bits_size]
    pos = 36 + bits_size
    if bits_size < MAX_FONTSIZE_FOR_16BIT_OFFSETS:
        pos = (pos + 1) & ~1
        offsets = list(struct.unpack(f"<{noffset}H", raw[pos : pos + noffset * 2]))
        pos += noffset * 2
    else:
        pos = (pos + 3) & ~3
        offsets = list(struct.unpack(f"<{noffset}I", raw[pos : pos + noffset * 4]))
        pos += noffset * 4
    widths = list(raw[pos : pos + nwidth])

    glyphs = []
    total_w = 0
    for ch in text:
        code = ord(ch)
        if code < firstchar or code >= firstchar + size:
            code = defaultchar
        idx = code - firstchar
        w = widths[idx]
        glyphs.append((idx, w))
        total_w += w

    if align == "right" and box_w > 0:
        cx = x + box_w - total_w
    elif align == "center" and box_w > 0:
        cx = x + (box_w - total_w) // 2
    else:
        cx = x

    px = canvas.load()
    cw, ch_img = canvas.size
    for idx, gw in glyphs:
        off = offsets[idx]
        for gy in range(height):
            dy = y + gy
            if dy < 0 or dy >= ch_img:
                continue
            for gx in range(gw):
                dx = cx + gx
                if dx < 0 or dx >= cw:
                    continue
                if box_w > 0 and dx >= x + box_w:
                    continue
                p_idx = gy * gw + gx
                b = bits[off + (p_idx >> 1)]
                alpha_rb = (b & 0x0F) if (p_idx & 1) == 0 else (b >> 4)
                if alpha_rb == 15:
                    continue
                cov = (15 - alpha_rb) / 15.0
                br, bg, bb = px[dx, dy]
                nr = int(round(br * (1 - cov) + color[0] * cov))
                ng = int(round(bg * (1 - cov) + color[1] * cov))
                nb = int(round(bb * (1 - cov) + color[2] * cov))
                px[dx, dy] = (nr, ng, nb)
        cx += gw


# ---------------------------------------------------------------------------
# Vector Wordmark Parser from BrandMark.tsx (exact Sarau logo geometry)
# ---------------------------------------------------------------------------

def parse_svg_subpaths(d: str, steps: int = 8) -> List[List[Tuple[float, float]]]:
    tokens = re.findall(r"[MLQZmlqz]|-?\d+(?:\.\d+)?", d)
    i = 0
    cmd = ""
    cx = cy = 0.0
    subpaths: List[List[Tuple[float, float]]] = []
    cur: List[Tuple[float, float]] = []

    while i < len(tokens):
        tok = tokens[i]
        if tok in ("M", "L", "Q", "Z"):
            cmd = tok
            i += 1
            if cmd == "Z":
                if cur:
                    subpaths.append(cur)
                    cur = []
                continue
        if cmd == "M":
            if cur:
                subpaths.append(cur)
                cur = []
            cx, cy = float(tokens[i]), float(tokens[i + 1])
            i += 2
            cur.append((cx, cy))
            cmd = "L"
        elif cmd == "L":
            nx, ny = float(tokens[i]), float(tokens[i + 1])
            i += 2
            cur.append((nx, ny))
            cx, cy = nx, ny
        elif cmd == "Q":
            qx, qy = float(tokens[i]), float(tokens[i + 1])
            ex, ey = float(tokens[i + 2]), float(tokens[i + 3])
            i += 4
            for s in range(1, steps + 1):
                t = s / steps
                u = 1.0 - t
                px = u * u * cx + 2 * u * t * qx + t * t * ex
                py = u * u * cy + 2 * u * t * qy + t * t * ey
                cur.append((px, py))
            cx, cy = ex, ey
        else:
            i += 1
    if cur:
        subpaths.append(cur)
    return subpaths


def load_wordmark_paths() -> Tuple[str, str]:
    src = BRAND_MARK_TSX.read_text(encoding="utf-8")
    body_m = re.search(r'export const WORDMARK_BODY =\s*"([^"]+)"', src)
    sq_m = re.search(r'export const WORDMARK_SQUARE =\s*"([^"]+)"', src)
    if not body_m or not sq_m:
        raise RuntimeError("Could not locate WORDMARK_BODY / WORDMARK_SQUARE in BrandMark.tsx")
    return body_m.group(1), sq_m.group(1)


def render_wordmark(
    canvas: Image.Image,
    x: int,
    y: int,
    target_height: int,
    ink_color: Tuple[int, int, int],
    accent_color: Tuple[int, int, int],
    bg_color: Tuple[int, int, int],
) -> int:
    body_d, sq_d = load_wordmark_paths()
    vb_w, vb_h = 326.97, 64.0
    ss = 4
    tw = int(round(target_height * (vb_w / vb_h)))
    sw, sh = tw * ss, target_height * ss
    scale = sh / vb_h

    # Render nonzero-ish body using separate glyph subpaths; counters (holes in a/e) use bg_color
    body_layer = Image.new("RGBA", (sw, sh), (0, 0, 0, 0))
    b_draw = ImageDraw.Draw(body_layer)
    # Odd-even parity fill using Pillow per-subpath mask XOR
    mask = Image.new("L", (sw, sh), 0)
    for sp in parse_svg_subpaths(body_d):
        pts = [(px * scale, py * scale) for px, py in sp]
        if len(pts) < 3:
            continue
        sub = Image.new("L", (sw, sh), 0)
        ImageDraw.Draw(sub).polygon(pts, fill=255)
        # XOR combine for clean counters inside 'a', 's', etc.
        mb = bytearray(mask.tobytes())
        sb = sub.tobytes()
        for k in range(len(mb)):
            if sb[k]:
                mb[k] ^= 255
        mask = Image.frombytes("L", (sw, sh), bytes(mb))

    ink_img = Image.new("RGB", (sw, sh), ink_color)
    bg_img = Image.new("RGB", (sw, sh), bg_color)
    comp = Image.composite(ink_img, bg_img, mask)

    sq_mask = Image.new("L", (sw, sh), 0)
    sq_draw = ImageDraw.Draw(sq_mask)
    for sp in parse_svg_subpaths(sq_d):
        pts = [(px * scale, py * scale) for px, py in sp]
        sq_draw.polygon(pts, fill=255)
    acc_img = Image.new("RGB", (sw, sh), accent_color)
    comp = Image.composite(acc_img, comp, sq_mask)

    small = comp.resize((tw, target_height), Image.Resampling.LANCZOS)
    canvas.paste(small, (x, y))
    return tw


# ---------------------------------------------------------------------------
# BMP Asset Generators (24-bit uncompressed RGB BMP for Rockbox LCD)
# ---------------------------------------------------------------------------

def save_bmp(img: Image.Image, path: Path) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    img.convert("RGB").save(path, format="BMP")


def draw_vinyl_placeholder(draw: ImageDraw.ImageDraw, cx: int, cy: int, tint: Tuple[int, int, int]) -> None:
    # Subtle architectural vinyl grooves inside 136x136 slot
    for r, col in [(46, (0x2D, 0x27, 0x21)), (38, (0x29, 0x24, 0x1E)), (30, (0x2D, 0x27, 0x21)), (22, (0x29, 0x24, 0x1E))]:
        draw.ellipse((cx - r, cy - r, cx + r, cy + r), outline=col, width=1)
    # Center label ring + accent square spindle
    draw.ellipse((cx - 12, cy - 12, cx + 12, cy + 12), fill=SURFACE, outline=BORDER, width=1)
    draw.rectangle((cx - 2, cy - 2, cx + 2, cy + 2), fill=tint)


def build_backdrop_wps(tint: Tuple[int, int, int]) -> Image.Image:
    img = Image.new("RGB", (320, 240), BG)
    draw = ImageDraw.Draw(img)

    # Top console bar (y = 0..25)
    draw.rectangle((0, 0, 319, 25), fill=TOPBAR_BG)
    draw.line((0, 25, 319, 25), fill=BORDER, width=1)
    render_wordmark(img, 14, 7, 12, INK, tint, TOPBAR_BG)

    # Cover frame slot (136x136 at x=14..149, y=34..169) -> art drawn inside (15, 35, 134, 134)
    draw.rectangle((14, 34, 149, 169), fill=SURFACE, outline=BORDER, width=1)
    draw_vinyl_placeholder(draw, 82, 98, tint)

    # Editorial horizontal rule separating track info from "A SEGUIR"
    draw.line((160, 124, 306, 124), fill=BORDER_SUBTLE, width=1)
    # Accent micro-square next to metadata block header
    draw.rectangle((160, 137, 163, 140), fill=tint)

    # Bottom console area (y = 184..239)
    draw.rectangle((0, 184, 319, 239), fill=BOTTOMBAR_BG)
    draw.line((0, 184, 319, 184), fill=BORDER, width=1)
    # Subtle outer frame for progress bar at (14, 196, 292x6)
    draw.rectangle((13, 195, 306, 202), fill=ELEVATED, outline=BORDER_SUBTLE, width=1)

    return img


def build_backdrop_sbs(tint: Tuple[int, int, int]) -> Image.Image:
    img = Image.new("RGB", (320, 240), BG)
    draw = ImageDraw.Draw(img)

    # Top console bar (y = 0..26)
    draw.rectangle((0, 0, 319, 26), fill=TOPBAR_BG)
    draw.line((0, 26, 319, 26), fill=BORDER, width=1)
    render_wordmark(img, 12, 8, 11, INK, tint, TOPBAR_BG)
    # Subtle hairline separator after wordmark
    draw.line((74, 7, 74, 19), fill=BORDER, width=1)

    # Bottom "Na vitrola" mini-bar (y = 213..239)
    draw.rectangle((0, 213, 319, 239), fill=BOTTOMBAR_BG)
    draw.line((0, 213, 319, 213), fill=BORDER, width=1)
    draw.rectangle((12, 224, 16, 228), fill=tint)

    return img


def build_pb_strip(width: int, height: int, fill_col: Tuple[int, int, int]) -> Image.Image:
    return Image.new("RGB", (width, height), fill_col)


def build_playmode_strip(bg_col: Tuple[int, int, int], tint: Tuple[int, int, int]) -> Image.Image:
    # 5 tiles vertically (10x10 each): 0=stop, 1=play, 2=pause, 3=ff, 4=rw
    tw, th = 10, 10
    img = Image.new("RGB", (tw, th * 5), bg_col)
    d = ImageDraw.Draw(img)
    # 0: stop
    d.rectangle((2, 2, 7, 7), fill=SUBTLE)
    # 1: play
    oy = th * 1
    d.polygon([(2, oy + 1), (8, oy + 5), (2, oy + 9)], fill=tint)
    # 2: pause
    oy = th * 2
    d.rectangle((2, oy + 1, 4, oy + 8), fill=INK)
    d.rectangle((6, oy + 1, 8, oy + 8), fill=INK)
    # 3: ff
    oy = th * 3
    d.polygon([(1, oy + 2), (5, oy + 5), (1, oy + 8)], fill=tint)
    d.polygon([(5, oy + 2), (9, oy + 5), (5, oy + 8)], fill=tint)
    # 4: rw
    oy = th * 4
    d.polygon([(5, oy + 2), (1, oy + 5), (5, oy + 8)], fill=tint)
    d.polygon([(9, oy + 2), (5, oy + 5), (9, oy + 8)], fill=tint)
    return img


def build_battery_strip(bg_col: Tuple[int, int, int], tint: Tuple[int, int, int]) -> Image.Image:
    # 11 tiles vertically (22x10 each): 0=charging, 1=0% (empty), 2..10 = progressive levels
    tw, th = 22, 10
    img = Image.new("RGB", (tw, th * 11), bg_col)
    d = ImageDraw.Draw(img)
    for idx in range(11):
        oy = idx * th
        # Outline + terminal nub
        d.rectangle((0, oy + 1, 18, oy + 8), outline=MUTED, width=1)
        d.rectangle((19, oy + 3, 20, oy + 6), fill=MUTED)
        if idx == 0:
            # Charging bolt
            d.rectangle((2, oy + 3, 16, oy + 6), fill=ELEVATED)
            d.polygon([(10, oy + 1), (7, oy + 5), (10, oy + 5), (8, oy + 8), (13, oy + 4), (10, oy + 4)], fill=tint)
        elif idx >= 2:
            # 1..9 segments mapped cleanly to 15px inner width
            level = idx - 1  # 1..9
            fill_w = max(1, int(round((level / 9.0) * 15)))
            col = (0xD8, 0x5A, 0x4A) if level <= 1 else tint
            d.rectangle((2, oy + 3, 2 + fill_w - 1, oy + 6), fill=col)
    return img


def build_shuffle_strip(bg_col: Tuple[int, int, int], tint: Tuple[int, int, int]) -> Image.Image:
    # 2 tiles vertically (11x10 each): 0=off, 1=on
    tw, th = 11, 10
    img = Image.new("RGB", (tw, th * 2), bg_col)
    d = ImageDraw.Draw(img)
    for idx, col in enumerate([SUBTLE, tint]):
        oy = idx * th
        d.line((1, oy + 3, 3, oy + 3, 7, oy + 7, 9, oy + 7), fill=col, width=1)
        d.line((1, oy + 7, 3, oy + 7, 7, oy + 3, 9, oy + 3), fill=col, width=1)
    return img


def build_repeat_strip(bg_col: Tuple[int, int, int], tint: Tuple[int, int, int]) -> Image.Image:
    # 5 tiles vertically (11x10 each): 0=off, 1=all, 2=one, 3=shuffle, 4=ab
    tw, th = 11, 10
    img = Image.new("RGB", (tw, th * 5), bg_col)
    d = ImageDraw.Draw(img)
    for idx in range(5):
        oy = idx * th
        col = SUBTLE if idx == 0 else tint
        d.rectangle((1, oy + 2, 9, oy + 7), outline=col, width=1)
        if idx == 2:
            # Little "1" dot inside repeat-one
            d.line((5, oy + 3, 5, oy + 6), fill=col, width=1)
        elif idx == 4:
            # A-B markers
            d.point((4, oy + 4), fill=col)
            d.point((6, oy + 5), fill=col)
    return img


def build_hold_strip(bg_col: Tuple[int, int, int], tint: Tuple[int, int, int]) -> Image.Image:
    # 2 tiles vertically (8x10 each): 0=unlocked (blank), 1=locked padlock
    tw, th = 8, 10
    img = Image.new("RGB", (tw, th * 2), bg_col)
    d = ImageDraw.Draw(img)
    oy = th
    d.arc((2, oy + 1, 6, oy + 6), start=180, end=0, fill=tint, width=1)
    d.rectangle((1, oy + 4, 6, oy + 8), fill=tint)
    return img


def build_gabinete_usb_screen(tint: Tuple[int, int, int]) -> Image.Image:
    """Warm obsidian Sarau USB Connected screen (320x240, 24-bit RGB BMP)."""
    img = Image.new("RGB", (320, 240), BG)
    d = ImageDraw.Draw(img)

    # Top console bar (battery drawn dynamically at 286,8,22,10)
    d.rectangle((0, 0, 319, 25), fill=TOPBAR_BG)
    d.line((0, 25, 319, 25), fill=BORDER, width=1)
    render_wordmark(img, 14, 7, 12, INK, tint, TOPBAR_BG)

    # Architectural centered card
    d.rectangle((22, 42, 297, 198), fill=SURFACE, outline=BORDER, width=1)
    d.rectangle((22, 42, 297, 44), fill=tint)

    # Minimal iPod + data link + host graphic
    # iPod silhouette (left)
    d.rounded_rectangle((78, 66, 114, 114), radius=4, fill=ELEVATED, outline=MUTED, width=1)
    d.rectangle((83, 71, 109, 90), fill=BG, outline=BORDER)
    d.ellipse((86, 94, 106, 110), outline=MUTED, width=1)
    d.ellipse((93, 99, 99, 105), fill=tint)
    # Segmented link + center node
    for sx in range(122, 198, 8):
        col = tint if ((sx - 122) // 8) % 2 == 0 else BORDER
        d.rectangle((sx, 88, sx + 5, 92), fill=col)
    d.ellipse((152, 82, 168, 98), fill=BG, outline=tint, width=1)
    d.rectangle((158, 88, 162, 92), fill=tint)
    # Host / Sarau node (right)
    d.rounded_rectangle((206, 68, 244, 104), radius=3, fill=ELEVATED, outline=MUTED, width=1)
    d.rectangle((211, 73, 239, 97), fill=BG, outline=BORDER)
    d.rectangle((218, 106, 232, 109), fill=MUTED)
    d.rectangle((212, 109, 238, 111), fill=MUTED)
    d.rectangle((223, 83, 227, 87), fill=tint)

    f17b = OUT_ROOT / "fonts" / "sarau-17b.fnt"
    f11 = OUT_ROOT / "fonts" / "sarau-11.fnt"
    if f17b.is_file() and f11.is_file():
        render_rb12_text(img, 24, 128, "CONECTADO AO PC", f17b, INK, align="center", box_w=272)
        render_rb12_text(img, 24, 155, "Sincronização Sarau · Não desconecte", f11, MUTED, align="center", box_w=272)
        render_rb12_text(img, 24, 174, "USB 2.0  ·  ROCKBOX", f11, tint, align="center", box_w=272)

    # Bottom console bar
    d.rectangle((0, 213, 319, 239), fill=BOTTOMBAR_BG)
    d.line((0, 213, 319, 213), fill=BORDER, width=1)
    if f11.is_file():
        render_rb12_text(img, 14, 219, "Ejete com segurança antes de remover", f11, SUBTLE, align="center", box_w=292)
    return img


def build_vfd_usb_screen(pal: Dict[str, Tuple[int, int, int]]) -> Image.Image:
    """Smoked-acrylic VFD Deck USB Connected screen (320x240, 24-bit RGB BMP)."""
    img = Image.new("RGB", (320, 240), VFD_OUTER)
    d = ImageDraw.Draw(img)
    vfd, hi, dim = pal["vfd"], pal["hi"], pal["dim"]

    # Outer faceplate
    d.rectangle((3, 3, 316, 236), fill=VFD_PANEL, outline=VFD_BEZEL, width=1)
    # Top telemetry well (battery drawn live at 279,9,30,11)
    d.rectangle((5, 5, 314, 24), fill=VFD_TOPBAR, outline=VFD_RULE, width=1)

    f11 = OUT_ROOT / "fonts" / "sarau-11.fnt"
    f17b = OUT_ROOT / "fonts" / "sarau-17b.fnt"
    if f11.is_file():
        render_rb12_text(img, 10, 7, "USB LINK", f11, vfd, box_w=64)
        render_rb12_text(img, 76, 7, "· DATA TRANSFER", f11, MUTED, box_w=160)

    # Recessed centerpiece VFD panel with phosphor reticle corners
    d.rectangle((18, 36, 301, 198), fill=VFD_ART_BG, outline=dim, width=1)
    for cx, cy, dx, dy in [
        (18, 36, 1, 1), (301, 36, -1, 1),
        (18, 198, 1, -1), (301, 198, -1, -1),
    ]:
        d.line((cx, cy, cx + dx * 10, cy), fill=vfd, width=1)
        d.line((cx, cy, cx, cy + dy * 10), fill=vfd, width=1)

    # Subtle scanline ticks along top/bottom of panel for authentic MiniDisc glow
    for sx in range(36, 286, 8):
        d.line((sx, 41, sx + 4, 41), fill=dim, width=1)
        d.line((sx, 193, sx + 4, 193), fill=dim, width=1)

    # Mini iPod 5.5G silhouette (left)
    d.rounded_rectangle((56, 56, 98, 112), radius=5, fill=VFD_PANEL, outline=vfd, width=1)
    d.rectangle((62, 62, 92, 84), fill=VFD_ART_BG, outline=hi, width=1)
    # Tiny glowing screen bars inside iPod
    d.rectangle((66, 67, 88, 69), fill=vfd)
    d.rectangle((66, 73, 82, 75), fill=dim)
    d.rectangle((66, 78, 86, 80), fill=dim)
    # Mini clickwheel
    d.ellipse((65, 88, 89, 108), outline=vfd, width=1)
    d.ellipse((74, 95, 80, 101), fill=hi)

    # Segmented phosphor bidirectional link + center USB trident badge
    for i, sx in enumerate(range(108, 144, 7)):
        col = hi if i % 2 == 0 else vfd
        d.rectangle((sx, 82, sx + 4, 86), fill=col)
    for i, sx in enumerate(range(176, 212, 7)):
        col = vfd if i % 2 == 0 else hi
        d.rectangle((sx, 82, sx + 4, 86), fill=col)

    # USB emblem diamond/circle
    d.rectangle((146, 70, 173, 97), fill=VFD_PANEL, outline=hi, width=1)
    # Classic minimal USB trident icon inside (center 160, 84)
    d.line((159, 92, 159, 75), fill=hi, width=2)
    d.polygon([(159, 73), (156, 77), (162, 77)], fill=hi)
    d.ellipse((156, 90, 162, 95), fill=hi)
    # Left branch -> square
    d.line((159, 86, 153, 82), fill=vfd, width=1)
    d.line((153, 82, 153, 79), fill=vfd, width=1)
    d.rectangle((151, 77, 155, 80), fill=vfd)
    # Right branch -> circle
    d.line((159, 84, 165, 80), fill=vfd, width=1)
    d.line((165, 80, 165, 78), fill=vfd, width=1)
    d.ellipse((163, 75, 167, 79), fill=vfd)

    # Mini Host / PC deck block (right)
    d.rounded_rectangle((220, 62, 266, 96), radius=3, fill=VFD_PANEL, outline=vfd, width=1)
    d.rectangle((226, 68, 260, 90), fill=VFD_ART_BG, outline=hi, width=1)
    # Tiny "S" Sarau equalizer/bars inside PC display
    for bx, bh in [(231, 6), (236, 12), (241, 9), (246, 14), (251, 8)]:
        d.rectangle((bx, 86 - bh, bx + 3, 86), fill=hi if bh >= 12 else vfd)
    d.rectangle((236, 98, 250, 102), fill=vfd)
    d.rectangle((228, 102, 258, 105), fill=hi)

    # Center text block
    if f17b.is_file():
        render_rb12_text(img, 20, 120, "CONECTADO AO PC", f17b, hi, align="center", box_w=280)
    if f11.is_file():
        render_rb12_text(img, 20, 147, "SYNC SARAU · NÃO DESCONECTE", f11, INK, align="center", box_w=280)

    # Pill spec row
    d.rounded_rectangle((62, 168, 258, 185), radius=2, fill=pal["sel_bg"], outline=dim, width=1)
    if f11.is_file():
        render_rb12_text(img, 62, 169, "USB 2.0  ·  FAT32  ·  ROCKBOX", f11, hi, align="center", box_w=196)

    # Bottom status well + vector sarau wordmark
    d.rectangle((5, 211, 314, 234), fill=VFD_TOPBAR, outline=VFD_RULE, width=1)
    if f11.is_file():
        render_rb12_text(img, 12, 216, "EJETE ANTES DE REMOVER", f11, SUBTLE, box_w=234)
    render_wordmark(img, 252, 217, 11, INK, vfd, VFD_TOPBAR)
    return img


# ---------------------------------------------------------------------------
# Rockbox Skin Files (.cfg, .wps, .sbs)
# ---------------------------------------------------------------------------

def render_cfg(tint_name: str, tint: Tuple[int, int, int]) -> str:
    th = hex_rgb(tint)
    return f"""# Sarau ("Gabinete Acustico & Encarte") - {tint_name.capitalize()}
# Target: iPod Video 5.5G (320x240, 16-bit LCD)
wps: /.rockbox/wps/sarau-{tint_name}.wps
sbs: /.rockbox/wps/sarau-{tint_name}.sbs
font: /.rockbox/fonts/sarau-13.fnt
foreground color: {hex_rgb(INK)}
background color: {hex_rgb(BG)}
selector type: bar (color)
line selector start color: {hex_rgb(ELEVATED)}
line selector end color: {hex_rgb(ELEVATED)}
line selector text color: {th}
show icons: off
statusbar: off
scrollbar: right
scrollbar width: 4
dithering enabled: on
fms: -
iconset: -
viewers iconset: -
backdrop: -
ui viewport: -
"""


def render_wps(tint_name: str, tint: Tuple[int, int, int]) -> str:
    th = hex_rgb(tint)
    return f"""# Sarau WPS ({tint_name}) - 320x240 iPod Video 5.5G
%wd
%X(backdrop-wps.bmp)
%Fl(2,sarau-11.fnt)
%Fl(3,sarau-13.fnt)
%Fl(4,sarau-17b.fnt)

%xl(P,playmode.bmp,0,0,5)
%xl(B,battery.bmp,0,0,11)
%xl(S,shuffle.bmp,0,0,2)
%xl(R,repeat.bmp,0,0,5)
%xl(H,hold.bmp,0,0,2)

%?C<%Vd(a)|%Vd(b)>
%?mv(2)<%Vd(v)|%Vd(p)>

# Top bar status cluster
%V(192,8,8,10,-)
%?mh<%xd(Hb)|%xd(Ha)>
%V(205,8,11,10,-)
%?ps<%xd(Sb)|%xd(Sa)>
%V(220,8,11,10,-)
%?mm<%xd(Ra)|%xd(Rb)|%xd(Rc)|%xd(Rd)|%xd(Re)>
%V(235,8,10,10,-)
%?mp<%xd(Pa)|%xd(Pb)|%xd(Pc)|%xd(Pd)|%xd(Pe)>
%V(248,5,34,15,2)
%Vf({hex_rgb(MUTED)})
%ar%?cc<%cH:%cM|>
%V(286,8,22,10,-)
%?bp<%?bc<%xd(Ba)|%xd(Bk)>|%?bl<%xd(Bb)|%xd(Bc)|%xd(Bd)|%xd(Be)|%xd(Bf)|%xd(Bg)|%xd(Bh)|%xd(Bi)|%xd(Bj)|%xd(Bk)>>

# Album Art (134x134 centered inside 136x136 architectural frame)
%Vl(a,15,35,134,134,-)
%Cl(0,0,134,134,c,c)
%Cd

%Vl(b,15,142,134,16,2)
%Vf({hex_rgb(SUBTLE)})
%acSEM CAPA

# Right column: track metadata
%V(160,36,148,22,4)
%Vf({hex_rgb(INK)})
%s%al%?it<%it|%fn>

%V(160,61,148,18,3)
%Vf({th})
%s%al%?ia<%ia|%?iA<%iA|%d(2)>>

%V(160,81,148,15,2)
%Vf({hex_rgb(MUTED)})
%s%al%?id<%id|%d(1)>%?iy< · %iy|>

%V(160,101,148,15,2)
%Vf({hex_rgb(SUBTLE)})
%al%fc · %fbk · %pp/%pe

%V(167,132,141,14,2)
%Vf({hex_rgb(SUBTLE)})
%alA SEGUIR

%V(160,147,148,18,3)
%Vf({hex_rgb(MUTED)})
%s%al%?It<%It|%Fn>

# Bottom console: progress bar (morphs to live volume bar for 2s on Click Wheel turn)
%Vl(p,14,196,292,6,-)
%pb(0,0,292,6,pb.bmp)
%Vl(v,14,196,292,6,-)
%pv(0,0,292,6,pb.bmp)

%V(14,209,292,16,2)
%Vf({hex_rgb(MUTED)})
%al%pc%ac%?mv(2)<VOL %pv dB|%?mp<|TOCANDO|PAUSADO|AVANCANDO|RETROCEDENDO>>%ar%pt
"""


def render_sbs(tint_name: str, tint: Tuple[int, int, int]) -> str:
    return f"""# Sarau SBS ({tint_name}) - 320x240 iPod Video 5.5G
%X(backdrop-sbs.bmp)
%Fl(2,sarau-11.fnt)
%Fl(4,sarau-14b.fnt)

%xl(P,playmode.bmp,0,0,5)
%xl(B,battery.bmp,0,0,11)
%xl(U,usb.bmp,0,0)

# Main UI list viewport
%Vi(-,10,32,300,174,1)
%?if(%cs, =, 21)<%Vd(u)%Vd(ub)>

# Header screen title
%V(82,3,142,19,4)
%Vf({hex_rgb(INK)})
%s%al%Lt

# Header right: playmode + clock + battery
%V(235,8,10,10,-)
%?mp<%xd(Pa)|%xd(Pb)|%xd(Pc)|%xd(Pd)|%xd(Pe)>
%V(248,5,34,15,2)
%Vf({hex_rgb(MUTED)})
%ar%?cc<%cH:%cM|>
%V(286,8,22,10,-)
%?bp<%?bc<%xd(Ba)|%xd(Bk)>|%?bl<%xd(Bb)|%xd(Bc)|%xd(Bd)|%xd(Be)|%xd(Bf)|%xd(Bg)|%xd(Bh)|%xd(Bi)|%xd(Bj)|%xd(Bk)>>

# Bottom mini "Na vitrola" bar
%V(22,217,286,16,2)
%Vf({hex_rgb(MUTED)})
%?mp<sarau · pronto|%s%al%?it<%it|%fn> · %?ia<%ia|%d(2)>|%s%alPAUSA · %?it<%it|%fn>|%s%al%?it<%it|%fn>|%s%al%?it<%it|%fn>>

# Custom USB Connected overlay (screen 21 = ACTIVITY_USBSCREEN; fonts disabled during USB)
%Vl(u,0,0,320,240,-)
%xd(U)
%Vl(ub,286,8,22,10,-)
%?bp<%?bc<%xd(Ba)|%xd(Bk)>|%?bl<%xd(Bb)|%xd(Bc)|%xd(Bd)|%xd(Be)|%xd(Bf)|%xd(Bg)|%xd(Bh)|%xd(Bi)|%xd(Bj)|%xd(Bk)>>
"""


# ---------------------------------------------------------------------------
# Sarau VFD Deck (MiniDisc / 2004-2006 Japanese Hi-Fi) Assets & Skin Files
# ---------------------------------------------------------------------------

def _vfd_seg_positions(width: int = 292, seg_w: int = 5, gap: int = 2) -> List[int]:
    xs: List[int] = []
    x = 0
    while x + seg_w <= width:
        xs.append(x)
        x += seg_w + gap
    return xs


def build_vfd_pb_strip(pal: Dict[str, Tuple[int, int, int]], lit: bool, width: int = 292, height: int = 14) -> Image.Image:
    img = Image.new("RGB", (width, height), VFD_PANEL)
    d = ImageDraw.Draw(img)
    for sx in _vfd_seg_positions(width):
        if lit:
            d.rectangle((sx, 0, sx + 4, height - 1), fill=pal["vfd"])
            d.rectangle((sx, 0, sx + 4, 1), fill=pal["hi"])
        else:
            d.rectangle((sx, 0, sx + 4, height - 1), fill=VFD_SEG_OFF)
    return img


def build_vfd_vol_strip(pal: Dict[str, Tuple[int, int, int]], width: int = 292, height: int = 14) -> Image.Image:
    """Segmented phosphor volume bar with classic Japanese Hi-Fi peak ramp on top 20%."""
    img = Image.new("RGB", (width, height), VFD_PANEL)
    d = ImageDraw.Draw(img)
    xs = _vfd_seg_positions(width)
    peak_start = int(len(xs) * 0.80)
    peak_fill = (0xE8, 0x5C, 0x3E)
    peak_hi = (0xFF, 0x9C, 0x80)
    for idx, sx in enumerate(xs):
        if idx >= peak_start:
            d.rectangle((sx, 0, sx + 4, height - 1), fill=peak_fill)
            d.rectangle((sx, 0, sx + 4, 1), fill=peak_hi)
        else:
            d.rectangle((sx, 0, sx + 4, height - 1), fill=pal["hi"])
            d.rectangle((sx, 0, sx + 4, 1), fill=(
                min(255, pal["hi"][0] + 24),
                min(255, pal["hi"][1] + 24),
                min(255, pal["hi"][2] + 24),
            ))
    return img


def build_vfd_backdrop_wps(pal: Dict[str, Tuple[int, int, int]]) -> Image.Image:
    img = Image.new("RGB", (320, 240), VFD_OUTER)
    d = ImageDraw.Draw(img)
    vfd, hi, dim = pal["vfd"], pal["hi"], pal["dim"]

    # Recessed smoked-acrylic faceplate
    d.rectangle((3, 3, 316, 236), fill=VFD_PANEL, outline=VFD_BEZEL, width=1)
    # Top telemetry well
    d.rectangle((5, 5, 314, 24), fill=VFD_TOPBAR, outline=VFD_RULE, width=1)

    # Recessed album-art window (art fits inside 14,34 -> 121,141 = 108x108)
    d.rectangle((12, 32, 123, 143), fill=VFD_ART_BG, outline=dim, width=1)
    # 8px phosphor corner reticle brackets
    for cx, cy, dx, dy in [
        (12, 32, 1, 1), (123, 32, -1, 1),
        (12, 143, 1, -1), (123, 143, -1, -1),
    ]:
        d.line((cx, cy, cx + dx * 8, cy), fill=vfd, width=1)
        d.line((cx, cy, cx, cy + dy * 8), fill=vfd, width=1)
    # Subtle MiniDisc optical ring placeholder for no-cover tracks
    mcx, mcy = 68, 88
    for r, col in [(34, dim), (26, (0x1B, 0x1D, 0x20)), (18, dim)]:
        d.ellipse((mcx - r, mcy - r, mcx + r, mcy + r), outline=col, width=1)
    d.ellipse((mcx - 8, mcy - 8, mcx + 8, mcy + 8), fill=VFD_PANEL, outline=vfd, width=1)
    d.rectangle((mcx - 2, mcy - 2, mcx + 2, mcy + 2), fill=hi)

    # Right technical divider under TRK / codec
    d.line((136, 48, 307, 48), fill=dim, width=1)

    # Stereo VU meter housing + crisp L/R labels
    d.rectangle((150, 114, 307, 138), fill=VFD_ART_BG, outline=dim, width=1)
    f11 = OUT_ROOT / "fonts" / "sarau-11.fnt"
    if f11.is_file():
        render_rb12_text(img, 137, 113, "L", f11, vfd, box_w=12)
        render_rb12_text(img, 137, 125, "R", f11, vfd, box_w=12)
    else:
        d.text((138, 114), "L", fill=vfd)
        d.text((138, 126), "R", fill=vfd)

    # Horizontal faceplate groove divider
    d.line((12, 153, 307, 153), fill=VFD_BEZEL, width=1)
    d.line((12, 154, 307, 154), fill=VFD_ART_BG, width=1)

    # Unlit segmented phosphor progress track (pixel-aligned with pb.bmp)
    pb_bg = build_vfd_pb_strip(pal, lit=False)
    img.paste(pb_bg, (14, 193))

    # Bottom LED rail divider + vector wordmark
    d.line((12, 213, 307, 213), fill=VFD_RULE, width=1)
    render_wordmark(img, 252, 219, 11, INK, vfd, VFD_PANEL)
    return img


def build_vfd_backdrop_sbs(pal: Dict[str, Tuple[int, int, int]]) -> Image.Image:
    img = Image.new("RGB", (320, 240), VFD_OUTER)
    d = ImageDraw.Draw(img)
    vfd = pal["vfd"]

    d.rectangle((3, 3, 316, 236), fill=VFD_PANEL, outline=VFD_BEZEL, width=1)
    # Top telemetry well
    d.rectangle((5, 5, 314, 24), fill=VFD_TOPBAR, outline=VFD_RULE, width=1)
    # Bottom live deck well
    d.rectangle((5, 211, 314, 234), fill=VFD_TOPBAR, outline=VFD_RULE, width=1)
    render_wordmark(img, 252, 217, 11, INK, vfd, VFD_TOPBAR)
    return img


def build_vfd_battery_strip(pal: Dict[str, Tuple[int, int, int]]) -> Image.Image:
    # 11 tiles vertically (30x11 each, bg=#08090A): 0=charging, 1=empty, 2..10 = 1..4 blocks
    tw, th = 30, 11
    img = Image.new("RGB", (tw, th * 11), VFD_TOPBAR)
    d = ImageDraw.Draw(img)
    vfd, hi, dim = pal["vfd"], pal["hi"], pal["dim"]
    for idx in range(11):
        oy = idx * th
        if idx == 0:
            # Charging: 4 soft blocks + bright bolt
            for i in range(4):
                sx = 1 + i * 7
                d.rectangle((sx, oy + 1, sx + 5, oy + 9), fill=dim, outline=vfd)
            d.polygon([(16, oy + 1), (12, oy + 6), (15, oy + 6), (13, oy + 10), (19, oy + 4), (16, oy + 4)], fill=hi)
        else:
            lit_blocks = 0 if idx == 1 else min(4, max(1, (idx + 1) // 2))
            if idx == 10:
                lit_blocks = 4
            for i in range(4):
                sx = 1 + i * 7
                if idx == 2 and i == 0:
                    col = (0xE0, 0x5A, 0x47)  # Critical low red-orange
                    d.rectangle((sx, oy + 1, sx + 5, oy + 9), fill=col)
                elif i < lit_blocks:
                    d.rectangle((sx, oy + 1, sx + 5, oy + 9), fill=vfd)
                    d.rectangle((sx, oy + 1, sx + 5, oy + 2), fill=hi)
                else:
                    d.rectangle((sx, oy + 1, sx + 5, oy + 9), fill=dim)
    return img


def build_vfd_playmode_strip(bg_col: Tuple[int, int, int], pal: Dict[str, Tuple[int, int, int]]) -> Image.Image:
    tw, th = 10, 10
    img = Image.new("RGB", (tw, th * 5), bg_col)
    d = ImageDraw.Draw(img)
    vfd, hi = pal["vfd"], pal["hi"]
    # 0: stop
    d.rectangle((2, 2, 7, 7), fill=pal["dim"])
    # 1: play
    oy = th * 1
    d.polygon([(2, oy + 1), (8, oy + 5), (2, oy + 9)], fill=hi)
    # 2: pause
    oy = th * 2
    d.rectangle((2, oy + 1, 4, oy + 8), fill=vfd)
    d.rectangle((6, oy + 1, 8, oy + 8), fill=vfd)
    # 3: ff
    oy = th * 3
    d.polygon([(1, oy + 2), (5, oy + 5), (1, oy + 8)], fill=hi)
    d.polygon([(5, oy + 2), (9, oy + 5), (5, oy + 8)], fill=hi)
    # 4: rw
    oy = th * 4
    d.polygon([(5, oy + 2), (1, oy + 5), (5, oy + 8)], fill=hi)
    d.polygon([(9, oy + 2), (5, oy + 5), (9, oy + 8)], fill=hi)
    return img


def _draw_led_tile(canvas: Image.Image, oy: int, label: str, on: bool, pal: Dict[str, Tuple[int, int, int]], fnt: ImageFont.FreeTypeFont) -> None:
    d = ImageDraw.Draw(canvas)
    led_col = pal["hi"] if on else (0x24, 0x22, 0x1D)
    txt_col = pal["hi"] if on else (0x54, 0x4E, 0x46)
    d.rectangle((0, oy + 3, 5, oy + 8), fill=led_col)
    d.text((8, oy + 0), label, font=fnt, fill=txt_col)


def build_vfd_led_strip(labels: List[Tuple[str, bool]], width: int, pal: Dict[str, Tuple[int, int, int]]) -> Image.Image:
    th = 11
    img = Image.new("RGB", (width, th * len(labels)), VFD_PANEL)
    fnt = ImageFont.truetype(str(FONT_DIR / "satoshi_bold.ttf"), 9)
    for idx, (lbl, on) in enumerate(labels):
        _draw_led_tile(img, idx * th, lbl, on, pal, fnt)
    return img


def render_vfd_cfg(tint_name: str, pal: Dict[str, Tuple[int, int, int]]) -> str:
    return f"""# Sarau VFD Deck (Y2K MiniDisc Edition) - {tint_name.capitalize()}
# Target: iPod Video 5.5G (320x240, 16-bit LCD)
wps: /.rockbox/wps/sarau-vfd-{tint_name}.wps
sbs: /.rockbox/wps/sarau-vfd-{tint_name}.sbs
font: /.rockbox/fonts/sarau-13.fnt
foreground color: {hex_rgb(INK)}
background color: {hex_rgb(VFD_PANEL)}
selector type: bar (color)
line selector start color: {hex_rgb(pal["sel_bg"])}
line selector end color: {hex_rgb(pal["sel_bg"])}
line selector text color: {hex_rgb(pal["hi"])}
show icons: off
statusbar: off
scrollbar: right
scrollbar width: 4
dithering enabled: on
peak meter dbfs: on
peak meter release: 8
peak meter hold: 500ms
peak meter clip hold: 16
peak meter min: 60
peak meter max: 0
fms: -
iconset: -
viewers iconset: -
backdrop: -
ui viewport: -
"""


def render_vfd_wps(tint_name: str, pal: Dict[str, Tuple[int, int, int]]) -> str:
    vfd_h = hex_rgb(pal["hi"])
    vfd_m = hex_rgb(pal["vfd"])
    return f"""# Sarau VFD Deck WPS ({tint_name}) - 320x240 iPod Video 5.5G
%wd
%X(backdrop-wps.bmp)
%Fl(2,sarau-11.fnt)
%Fl(3,sarau-13.fnt)
%Fl(4,sarau-17b.fnt)
%Fl(5,sarau-22b.fnt)

%xl(P,playmode.bmp,0,0,5)
%xl(B,battery.bmp,0,0,11)
%xl(S,led-shf.bmp,0,0,2)
%xl(R,led-rpt.bmp,0,0,5)
%xl(H,led-hold.bmp,0,0,2)

%?C<%Vd(a)|%Vd(b)>
%?mv(2)<%Vd(v)|%Vd(p)>

# Top VFD telemetry well
%V(10,7,48,14,2)
%Vf({vfd_m})
%alDECK A
%V(60,7,172,14,2)
%Vf({hex_rgb(MUTED)})
%s%al%fc · %ffHz · %fbk
%V(236,7,38,14,2)
%Vf({vfd_h})
%ar%?cc<%cH:%cM|>
%V(279,9,30,11,-)
%?bp<%?bc<%xd(Ba)|%xd(Bk)>|%?bl<%xd(Bb)|%xd(Bc)|%xd(Bd)|%xd(Be)|%xd(Bf)|%xd(Bg)|%xd(Bh)|%xd(Bi)|%xd(Bj)|%xd(Bk)>>

# Left album art window (108x108)
%Vl(a,14,34,108,108,-)
%Cl(0,0,108,108,c,c)
%Cd
%Vl(b,14,124,108,14,2)
%Vf({hex_rgb(SUBTLE)})
%acNO DISC ART

# Right VFD track metadata
%V(136,31,110,15,2)
%Vf({vfd_m})
%alTRK %pp/%pe
%V(248,31,59,15,2)
%Vf({vfd_h})
%ar%fc

%V(136,51,172,22,4)
%Vf({vfd_h})
%s%al%?it<%it|%fn>

%V(136,74,172,17,3)
%Vf({hex_rgb(INK)})
%s%al%?ia<%ia|%?iA<%iA|%d(2)>>

%V(136,93,172,15,2)
%Vf({hex_rgb(MUTED)})
%s%al%?id<%id|%d(1)>%?iy< · %iy|>

# Real-time stereo L/R Peak Meter
%V(152,116,153,20,-)
%Vf({vfd_m})
%Vb({hex_rgb(VFD_ART_BG)})
%pm

# Lower VFD digital deck timer & live volume/bitrate readout
%V(14,167,10,10,-)
%?mp<%xd(Pa)|%xd(Pb)|%xd(Pc)|%xd(Pd)|%xd(Pe)>
%V(28,158,84,29,5)
%Vf({vfd_h})
%al%pc
%V(114,167,72,16,3)
%Vf({hex_rgb(MUTED)})
%al/ %pt
%V(194,167,113,16,2)
%Vf({vfd_m})
%ar%?mv(2)<VOL %pv dB|%fb KBPS>

# Segmented phosphor progress bar (morphs to live volume bar for 2s on Click Wheel turn)
%Vl(p,14,193,292,14,-)
%pb(0,0,292,14,pb.bmp)
%Vl(v,14,193,292,14,-)
%pv(0,0,292,14,vol.bmp)

# Bottom LED status rail (wordmark sits cleanly at x=252..308)
%V(14,219,36,11,-)
%?ps<%xd(Sb)|%xd(Sa)>
%V(58,219,36,11,-)
%?mm<%xd(Ra)|%xd(Rb)|%xd(Rc)|%xd(Rd)|%xd(Re)>
%V(102,219,42,11,-)
%?mh<%xd(Hb)|%xd(Ha)>
%V(150,218,96,14,2)
%Vf({hex_rgb(SUBTLE)})
%s%al%?mp<|NEXT %?It<%It|%Fn>|PAUSED|FF|RW>
"""


def render_vfd_sbs(tint_name: str, pal: Dict[str, Tuple[int, int, int]]) -> str:
    vfd_h = hex_rgb(pal["hi"])
    vfd_m = hex_rgb(pal["vfd"])
    return f"""# Sarau VFD Deck SBS ({tint_name}) - 320x240 iPod Video 5.5G
%X(backdrop-sbs.bmp)
%Fl(2,sarau-11.fnt)

%xl(P,playmode-sbs.bmp,0,0,5)
%xl(B,battery.bmp,0,0,11)
%xl(U,usb.bmp,0,0)

# Main UI list viewport
%Vi(-,10,30,298,176,1)
%?if(%cs, =, 21)<%Vd(u)%Vd(ub)>

# Top telemetry well
%V(10,7,44,14,2)
%Vf({vfd_m})
%alMENU
%V(56,7,176,14,2)
%Vf({hex_rgb(MUTED)})
%s%al· %Lt
%V(236,7,38,14,2)
%Vf({vfd_h})
%ar%?cc<%cH:%cM|>
%V(279,9,30,11,-)
%?bp<%?bc<%xd(Ba)|%xd(Bk)>|%?bl<%xd(Bb)|%xd(Bc)|%xd(Bd)|%xd(Be)|%xd(Bf)|%xd(Bg)|%xd(Bh)|%xd(Bi)|%xd(Bj)|%xd(Bk)>>

# Bottom live deck well (stops at x=246 cleanly before sarau wordmark)
%V(11,218,10,10,-)
%?mp<%xd(Pa)|%xd(Pb)|%xd(Pc)|%xd(Pd)|%xd(Pe)>
%V(24,216,222,15,2)
%Vf({vfd_h})
%?mp<DECK STANDBY|%s%al%?it<%it|%fn> · %pc/%pt|%s%alPAUSA · %?it<%it|%fn>|%s%al%?it<%it|%fn>|%s%al%?it<%it|%fn>>

# Custom VFD USB Connected overlay (screen 21 = ACTIVITY_USBSCREEN; fonts disabled during USB)
%Vl(u,0,0,320,240,-)
%xd(U)
%Vl(ub,279,9,30,11,-)
%?bp<%?bc<%xd(Ba)|%xd(Bk)>|%?bl<%xd(Bb)|%xd(Bc)|%xd(Bd)|%xd(Be)|%xd(Bf)|%xd(Bg)|%xd(Bh)|%xd(Bi)|%xd(Bj)|%xd(Bk)>>
"""


def render_vfd_wps_image(tint_name: str, pal: Dict[str, Tuple[int, int, int]], sample_cover: Image.Image) -> Image.Image:
    asset_dir = OUT_ROOT / "wps" / f"sarau-vfd-{tint_name}"
    f11 = OUT_ROOT / "fonts" / "sarau-11.fnt"
    f13 = OUT_ROOT / "fonts" / "sarau-13.fnt"
    f17b = OUT_ROOT / "fonts" / "sarau-17b.fnt"
    f22b = OUT_ROOT / "fonts" / "sarau-22b.fnt"

    wps = Image.open(asset_dir / "backdrop-wps.bmp").convert("RGB")
    wd = ImageDraw.Draw(wps)
    vfd, hi = pal["vfd"], pal["hi"]

    # Top bar
    render_rb12_text(wps, 10, 7, "DECK A", f11, vfd, box_w=48)
    render_rb12_text(wps, 60, 7, "FLAC · 44.1kHz · 942k", f11, MUTED, box_w=172)
    render_rb12_text(wps, 236, 7, "17:42", f11, hi, align="right", box_w=38)
    wps.paste(Image.open(asset_dir / "battery.bmp").crop((0, 77, 30, 88)), (279, 9))

    # Album art
    wps.paste(sample_cover, (14, 34))

    # Right VFD info
    render_rb12_text(wps, 136, 31, "TRK 01/17", f11, vfd, box_w=110)
    render_rb12_text(wps, 248, 31, "FLAC", f11, hi, align="right", box_w=59)
    render_rb12_text(wps, 136, 51, "Come Together", f17b, hi, box_w=172)
    render_rb12_text(wps, 136, 74, "The Beatles", f13, INK, box_w=172)
    render_rb12_text(wps, 136, 93, "Abbey Road · 1969", f11, MUTED, box_w=172)

    # Simulated stereo L/R %pm peak meter inside recessed housing (152,116,153,20)
    for row_y, level in [(118, 17), (128, 15)]:
        for seg in range(21):
            sx = 154 + seg * 7
            if seg < level:
                col = (0xE8, 0x5C, 0x3E) if seg >= 18 else (hi if seg >= 14 else vfd)
            else:
                col = (0x1B, 0x19, 0x14)
            wd.rectangle((sx, row_y, sx + 4, row_y + 6), fill=col)

    # Lower deck timer
    wps.paste(Image.open(asset_dir / "playmode.bmp").crop((0, 10, 10, 20)), (14, 167))
    render_rb12_text(wps, 28, 158, "01:52", f22b, hi, box_w=84)
    render_rb12_text(wps, 114, 167, "/ 04:20", f13, MUTED, box_w=72)
    render_rb12_text(wps, 194, 167, "942 KBPS", f11, vfd, align="right", box_w=113)

    # Segmented phosphor progress bar (44%)
    pb_w = int(292 * 0.44)
    pb_fg = Image.open(asset_dir / "pb.bmp").crop((0, 0, pb_w, 14))
    wps.paste(pb_fg, (14, 193))

    # Bottom LED status rail
    wps.paste(Image.open(asset_dir / "led-shf.bmp").crop((0, 0, 36, 11)), (14, 219))
    wps.paste(Image.open(asset_dir / "led-rpt.bmp").crop((0, 11, 36, 22)), (58, 219))
    wps.paste(Image.open(asset_dir / "led-hold.bmp").crop((0, 0, 42, 11)), (102, 219))
    render_rb12_text(wps, 150, 218, "NEXT Something", f11, SUBTLE, box_w=96)
    return wps


def render_vfd_previews(preview_dir: Path, cover_path: Optional[Path] = None) -> None:
    preview_dir.mkdir(parents=True, exist_ok=True)
    # Build sample cover from --cover / SARAU_PREVIEW_COVER if provided, else procedural disc art
    resolved_cover: Optional[Path] = cover_path
    if resolved_cover is None:
        env_cover = os.environ.get("SARAU_PREVIEW_COVER", "").strip()
        if env_cover:
            resolved_cover = Path(env_cover)

    loaded_cover = None
    if resolved_cover is not None and resolved_cover.is_file():
        try:
            loaded_cover = Image.open(resolved_cover).convert("RGB").resize((108, 108), Image.Resampling.LANCZOS)
        except Exception:
            loaded_cover = None

    sample_cover = loaded_cover
    if sample_cover is None:
        sample_cover = Image.new("RGB", (108, 108), (0x1B, 0x16, 0x11))
        cd = ImageDraw.Draw(sample_cover)
        for r in range(48, 6, -4):
            shade = (min(255, 0x20 + (48 - r) * 2), min(255, 0x18 + (48 - r)), 0x12)
            cd.ellipse((54 - r, 54 - r, 54 + r, 54 + r), fill=shade)
        cd.ellipse((38, 38, 70, 70), fill=VFD_TINTS["brass"]["vfd"])
        cd.ellipse((50, 50, 58, 58), fill=VFD_PANEL)

    # 1. Brass WPS 2x
    wps_brass = render_vfd_wps_image("brass", VFD_TINTS["brass"], sample_cover)
    wps_brass.resize((640, 480), Image.Resampling.NEAREST).save(preview_dir / "rockbox-preview-wps-vfd-brass.png")

    # 2. Brass SBS 2x
    asset_dir = OUT_ROOT / "wps" / "sarau-vfd-brass"
    f11 = OUT_ROOT / "fonts" / "sarau-11.fnt"
    f13 = OUT_ROOT / "fonts" / "sarau-13.fnt"
    pal = VFD_TINTS["brass"]
    sbs = Image.open(asset_dir / "backdrop-sbs.bmp").convert("RGB")
    sd = ImageDraw.Draw(sbs)
    render_rb12_text(sbs, 10, 7, "MENU", f11, pal["vfd"], box_w=44)
    render_rb12_text(sbs, 56, 7, "· Álbuns", f11, MUTED, box_w=176)
    render_rb12_text(sbs, 236, 7, "17:42", f11, pal["hi"], align="right", box_w=38)
    sbs.paste(Image.open(asset_dir / "battery.bmp").crop((0, 77, 30, 88)), (279, 9))

    rows = [
        "01  Artistas",
        "02  Álbuns",
        "03  Músicas",
        "04  Gêneros",
        "05  Agora Tocando",
        "06  Arquivos (/Music)",
        "07  Configurações",
    ]
    row_h = 24
    for i, lbl in enumerate(rows):
        ry = 34 + i * row_h
        if i == 1:
            sd.rectangle((10, ry, 300, ry + row_h - 3), fill=pal["sel_bg"], outline=pal["vfd"])
            sd.rectangle((10, ry, 13, ry + row_h - 3), fill=pal["hi"])
            render_rb12_text(sbs, 19, ry + 3, lbl, f13, pal["hi"], box_w=274)
        else:
            sd.line((14, ry + row_h - 2, 300, ry + row_h - 2), fill=(0x1A, 0x1C, 0x1E))
            render_rb12_text(sbs, 19, ry + 3, lbl, f13, pal["vfd"] if i == 4 else INK, box_w=274)

    for seg in range(17):
        sy = 34 + seg * 10
        col = pal["vfd"] if 2 <= seg <= 6 else (0x1D, 0x1F, 0x22)
        sd.rectangle((304, sy, 307, sy + 6), fill=col)

    sbs.paste(Image.open(asset_dir / "playmode-sbs.bmp").crop((0, 10, 10, 20)), (11, 218))
    render_rb12_text(sbs, 24, 216, "Come Together · 01:52/04:20", f11, pal["hi"], box_w=222)
    sbs.resize((640, 480), Image.Resampling.NEAREST).save(preview_dir / "rockbox-preview-sbs-vfd-brass.png")

    # 3. 5-tint VFD phosphor showcase board
    names = list(VFD_TINTS.keys())
    board = Image.new("RGB", (5 * 320 + 6 * 12, 240 + 64), (0x06, 0x07, 0x08))
    bd = ImageDraw.Draw(board)
    f14b = OUT_ROOT / "fonts" / "sarau-14b.fnt"
    render_rb12_text(board, 12, 10, "Sarau VFD Deck - 5 Phosphor Tints (320x240 native)", f14b, INK, box_w=600)
    for idx, tname in enumerate(names):
        ox = 12 + idx * (320 + 12)
        tpal = VFD_TINTS[tname]
        # Use provided cover when available, otherwise procedural per-tint disc art
        if loaded_cover is not None:
            cov = loaded_cover
        else:
            cov = Image.new("RGB", (108, 108), (0x12, 0x13, 0x16))
            cd = ImageDraw.Draw(cov)
            v = tpal["vfd"]
            for r in range(48, 8, -4):
                k = (48 - r) / 48.0 * 0.42
                shade = (int(0x16 + v[0] * k), int(0x16 + v[1] * k), int(0x18 + v[2] * k))
                cd.ellipse((54 - r, 54 - r, 54 + r, 54 + r), fill=shade)
            cd.ellipse((38, 38, 70, 70), fill=v)
            cd.ellipse((50, 50, 58, 58), fill=VFD_PANEL)
        wimg = render_vfd_wps_image(tname, tpal, cov)
        bd.rectangle((ox - 1, 35, ox + 320, 276), outline=tpal["dim"])
        board.paste(wimg, (ox, 36))
        render_rb12_text(board, ox, 281, f"sarau-vfd-{tname}", f11, tpal["hi"], align="center", box_w=320)
    board.save(preview_dir / "rockbox-preview-vfd-all-tints.png")

    # 4. VFD USB Connected Screen 2x preview
    usb_img = Image.open(asset_dir / "usb.bmp").convert("RGB")
    usb_img.paste(Image.open(asset_dir / "battery.bmp").crop((0, 0, 30, 11)), (279, 9))
    usb_img.resize((640, 480), Image.Resampling.NEAREST).save(preview_dir / "rockbox-preview-usb-vfd-brass.png")


# ---------------------------------------------------------------------------
# True-to-hardware 2x Preview Renderer (uses compiled RB12 .fnt & BMPs)
# ---------------------------------------------------------------------------

def render_previews(preview_dir: Path, tint_name: str, tint: Tuple[int, int, int]) -> None:
    preview_dir.mkdir(parents=True, exist_ok=True)
    asset_dir = OUT_ROOT / "wps" / f"sarau-{tint_name}"
    f11 = OUT_ROOT / "fonts" / "sarau-11.fnt"
    f13 = OUT_ROOT / "fonts" / "sarau-13.fnt"
    f14b = OUT_ROOT / "fonts" / "sarau-14b.fnt"
    f17b = OUT_ROOT / "fonts" / "sarau-17b.fnt"

    # --- WPS Preview ---
    wps = Image.open(asset_dir / "backdrop-wps.bmp").convert("RGB")
    # Simulate an album cover swatch inside (15, 35, 134, 134)
    cover = Image.new("RGB", (134, 134), (0x2D, 0x22, 0x1D))
    cd = ImageDraw.Draw(cover)
    for r in range(62, 6, -4):
        shade = (min(255, 0x26 + (62 - r) * 2), min(255, 0x1B + (62 - r)), 0x16)
        cd.ellipse((67 - r, 67 - r, 67 + r, 67 + r), fill=shade)
    cd.ellipse((46, 46, 88, 88), fill=tint)
    cd.ellipse((63, 63, 71, 71), fill=BG)
    wps.paste(cover, (15, 35))

    # Top bar icons + clock
    wps.paste(Image.open(asset_dir / "hold.bmp").crop((0, 0, 8, 10)), (192, 8))
    wps.paste(Image.open(asset_dir / "shuffle.bmp").crop((0, 10, 11, 20)), (205, 8))
    wps.paste(Image.open(asset_dir / "repeat.bmp").crop((0, 10, 11, 20)), (220, 8))
    wps.paste(Image.open(asset_dir / "playmode.bmp").crop((0, 10, 10, 20)), (235, 8))
    render_rb12_text(wps, 248, 5, "21:42", f11, MUTED, align="right", box_w=34)
    wps.paste(Image.open(asset_dir / "battery.bmp").crop((0, 80, 22, 90)), (286, 8))

    # Metadata right column
    render_rb12_text(wps, 160, 36, "Construção", f17b, INK, box_w=148)
    render_rb12_text(wps, 160, 61, "Chico Buarque", f13, tint, box_w=148)
    render_rb12_text(wps, 160, 81, "Construção · 1971", f11, MUTED, box_w=148)
    render_rb12_text(wps, 160, 101, "FLAC · 842k · 04/10", f11, SUBTLE, box_w=148)
    render_rb12_text(wps, 167, 132, "A SEGUIR", f11, SUBTLE, box_w=141)
    render_rb12_text(wps, 160, 147, "Deus lhe Pague", f13, MUTED, box_w=148)

    # Progress bar (62%)
    pb_w = int(292 * 0.62)
    pb_bg = Image.open(asset_dir / "pb-bg.bmp")
    pb_fg = Image.open(asset_dir / "pb.bmp").crop((0, 0, pb_w, 6))
    wps.paste(pb_bg, (14, 196))
    wps.paste(pb_fg, (14, 196))
    render_rb12_text(wps, 14, 209, "03:52", f11, MUTED, align="left", box_w=90)
    render_rb12_text(wps, 14, 209, "TOCANDO", f11, MUTED, align="center", box_w=292)
    render_rb12_text(wps, 14, 209, "06:24", f11, MUTED, align="right", box_w=292)

    wps_2x = wps.resize((640, 480), Image.Resampling.NEAREST)
    wps_2x.save(preview_dir / f"rockbox-preview-wps-{tint_name}.png")

    # --- SBS Preview ---
    sbs = Image.open(asset_dir / "backdrop-sbs.bmp").convert("RGB")
    sd = ImageDraw.Draw(sbs)
    render_rb12_text(sbs, 82, 3, "Álbuns", f14b, INK, box_w=142)
    sbs.paste(Image.open(asset_dir / "playmode.bmp").crop((0, 10, 10, 20)), (235, 8))
    render_rb12_text(sbs, 248, 5, "21:42", f11, MUTED, align="right", box_w=34)
    sbs.paste(Image.open(asset_dir / "battery.bmp").crop((0, 80, 22, 90)), (286, 8))

    rows = [
        "Alice in Chains · Jar of Flies",
        "Chico Buarque · Construção",
        "Clube da Esquina · 1972",
        "Incubus · Morning View",
        "Los Hermanos · Ventura",
        "Milton Nascimento · Minas",
        "Rage Against the Machine",
        "Rodrigo Amarante · Drama",
    ]
    selected = 1
    row_h = 20
    for i, label in enumerate(rows):
        ry = 34 + i * row_h
        if i == selected:
            sd.rectangle((10, ry, 304, ry + row_h - 1), fill=ELEVATED)
            render_rb12_text(sbs, 16, ry + 1, label, f13, tint, box_w=282)
        else:
            render_rb12_text(sbs, 16, ry + 1, label, f13, INK, box_w=282)

    # Scrollbar on right
    sd.rectangle((308, 34, 311, 198), fill=SURFACE)
    sd.rectangle((308, 52, 311, 108), fill=tint)

    render_rb12_text(sbs, 22, 217, "Construção · Chico Buarque", f11, MUTED, box_w=286)
    sbs_2x = sbs.resize((640, 480), Image.Resampling.NEAREST)
    sbs_2x.save(preview_dir / f"rockbox-preview-sbs-{tint_name}.png")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--preview-dir", type=Path, default=None)
    parser.add_argument(
        "--cover",
        type=Path,
        default=None,
        help="Optional sample album cover image used when rendering previews (or set SARAU_PREVIEW_COVER).",
    )
    args = parser.parse_args()

    # 1. Compile Satoshi fonts into RB12 .fnt
    med_ttf = FONT_DIR / "satoshi_medium.ttf"
    bold_ttf = FONT_DIR / "satoshi_bold.ttf"
    font_specs = [
        ("sarau-11.fnt", med_ttf, 11),
        ("sarau-13.fnt", med_ttf, 13),
        ("sarau-14b.fnt", bold_ttf, 14),
        ("sarau-17b.fnt", bold_ttf, 17),
        ("sarau-22b.fnt", bold_ttf, 22),
    ]
    print("Compiling Satoshi -> Rockbox RB12 .fnt:")
    for fname, ttf, sz in font_specs:
        meta = compile_rb12_font(ttf, sz, OUT_ROOT / "fonts" / fname, fname)
        print(f"  {fname}: {meta['bytes']} bytes, h={meta['height']} asc={meta['ascent']} maxw={meta['maxwidth']} long={meta['long_offset']}")

    # 2. Generate all 5 tints
    print("Generating 5 tint themes:")
    for tint_name, tint_rgb in TINTS.items():
        t_dir = OUT_ROOT / "wps" / f"sarau-{tint_name}"
        save_bmp(build_backdrop_wps(tint_rgb), t_dir / "backdrop-wps.bmp")
        save_bmp(build_backdrop_sbs(tint_rgb), t_dir / "backdrop-sbs.bmp")
        save_bmp(build_pb_strip(292, 6, tint_rgb), t_dir / "pb.bmp")
        save_bmp(build_pb_strip(292, 6, ELEVATED), t_dir / "pb-bg.bmp")
        save_bmp(build_playmode_strip(TOPBAR_BG, tint_rgb), t_dir / "playmode.bmp")
        save_bmp(build_battery_strip(TOPBAR_BG, tint_rgb), t_dir / "battery.bmp")
        save_bmp(build_shuffle_strip(TOPBAR_BG, tint_rgb), t_dir / "shuffle.bmp")
        save_bmp(build_repeat_strip(TOPBAR_BG, tint_rgb), t_dir / "repeat.bmp")
        save_bmp(build_hold_strip(TOPBAR_BG, tint_rgb), t_dir / "hold.bmp")
        save_bmp(build_gabinete_usb_screen(tint_rgb), t_dir / "usb.bmp")

        cfg_path = OUT_ROOT / "themes" / f"sarau-{tint_name}.cfg"
        cfg_path.parent.mkdir(parents=True, exist_ok=True)
        cfg_path.write_text(render_cfg(tint_name, tint_rgb), encoding="utf-8")
        (OUT_ROOT / "wps" / f"sarau-{tint_name}.wps").write_text(render_wps(tint_name, tint_rgb), encoding="utf-8")
        (OUT_ROOT / "wps" / f"sarau-{tint_name}.sbs").write_text(render_sbs(tint_name, tint_rgb), encoding="utf-8")
        print(f"  sarau-{tint_name} ({hex_rgb(tint_rgb)}) OK")

    # 2b. Generate all 5 Sarau VFD Deck (Y2K) themes
    print("Generating 5 VFD Deck phosphor themes:")
    for tint_name, pal in VFD_TINTS.items():
        t_dir = OUT_ROOT / "wps" / f"sarau-vfd-{tint_name}"
        save_bmp(build_vfd_backdrop_wps(pal), t_dir / "backdrop-wps.bmp")
        save_bmp(build_vfd_backdrop_sbs(pal), t_dir / "backdrop-sbs.bmp")
        save_bmp(build_vfd_pb_strip(pal, lit=True), t_dir / "pb.bmp")
        save_bmp(build_vfd_pb_strip(pal, lit=False), t_dir / "pb-bg.bmp")
        save_bmp(build_vfd_vol_strip(pal), t_dir / "vol.bmp")
        save_bmp(build_vfd_playmode_strip(VFD_PANEL, pal), t_dir / "playmode.bmp")
        save_bmp(build_vfd_playmode_strip(VFD_TOPBAR, pal), t_dir / "playmode-sbs.bmp")
        save_bmp(build_vfd_battery_strip(pal), t_dir / "battery.bmp")
        save_bmp(build_vfd_led_strip([("SHF", False), ("SHF", True)], 36, pal), t_dir / "led-shf.bmp")
        save_bmp(build_vfd_led_strip([("RPT", False), ("RPT", True), ("RPT1", True), ("RPTS", True), ("RPTA", True)], 36, pal), t_dir / "led-rpt.bmp")
        save_bmp(build_vfd_led_strip([("HOLD", False), ("HOLD", True)], 42, pal), t_dir / "led-hold.bmp")
        save_bmp(build_vfd_usb_screen(pal), t_dir / "usb.bmp")

        cfg_path = OUT_ROOT / "themes" / f"sarau-vfd-{tint_name}.cfg"
        cfg_path.write_text(render_vfd_cfg(tint_name, pal), encoding="utf-8")
        (OUT_ROOT / "wps" / f"sarau-vfd-{tint_name}.wps").write_text(render_vfd_wps(tint_name, pal), encoding="utf-8")
        (OUT_ROOT / "wps" / f"sarau-vfd-{tint_name}.sbs").write_text(render_vfd_sbs(tint_name, pal), encoding="utf-8")
        print(f"  sarau-vfd-{tint_name} ({hex_rgb(pal['vfd'])}) OK")

    # 3. Render visual preview PNGs if requested
    if args.preview_dir is not None:
        render_previews(args.preview_dir, "brass", TINTS["brass"])
        render_vfd_previews(args.preview_dir, cover_path=args.cover)
        print(f"Previews saved to {args.preview_dir}")


if __name__ == "__main__":
    main()
