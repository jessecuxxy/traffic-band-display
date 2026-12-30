#!/usr/bin/env python3
"""Render the Xiaomi Band 9 landscape startup animation concept (490x192 @ 2x)."""
import math, os, sys, random
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parent.parent
COMMON = ROOT / 'band' / 'src' / 'common'
OUT = ROOT / 'docs' / 'startup-animation'
KEY = OUT / 'keyframes'
S = 2                      # preview scale; logical design is 490x192
W, H = 490 * S, 192 * S
DURATION = 5.4
FPS = 30

# logical layout (1x, 490x192)
LIGHTS = [('red', 96, 74, 'l1.png'), ('yellow', 156, 74, 'l2.png'), ('green', 216, 74, 'l3.png')]
LIGHT_D = 54
DIGITS = [('8', 306, 48), ('8', 372, 48)]
DIGIT_W, DIGIT_H = 58, 96
PILL_X, PILL_Y, PILL_W, PILL_H = 54, 132, 204, 46

def clamp(x, a=0.0, b=1.0):
    return max(a, min(b, x))

def seg(t, a, b):
    if b <= a:
        return 1.0 if t >= b else 0.0
    return clamp((t - a) / (b - a))

def ease_out_cubic(x):
    x = clamp(x)
    return 1 - (1 - x) ** 3

def ease_in_out_cubic(x):
    x = clamp(x)
    return 4 * x * x * x if x < 0.5 else 1 - ((-2 * x + 2) ** 3) / 2

def ease_out_quint(x):
    x = clamp(x)
    return 1 - (1 - x) ** 5

def bell(t, center, width):
    x = (t - center) / width
    return math.exp(-x * x * 2.2)

def smooth(x):
    x = clamp(x)
    return x * x * (3 - 2 * x)

def load_asset(name, w, h, blur=0.0):
    im = Image.open(COMMON / name).convert('RGB')
    im = im.resize((max(1, int(round(w * S))), max(1, int(round(h * S)))), Image.LANCZOS)
    if blur > 0:
        im = im.filter(ImageFilter.GaussianBlur(blur * S))
    return np.asarray(im, dtype=np.float32) / 255.0

def paste_add(base, layer, x, y, opacity=1.0):
    """Additive paste of an RGB float layer; x,y are 1x top-left."""
    if opacity <= 0:
        return
    x = int(round(x * S)); y = int(round(y * S))
    h, w = layer.shape[:2]
    x0, y0 = max(0, x), max(0, y)
    x1, y1 = min(base.shape[1], x + w), min(base.shape[0], y + h)
    if x1 <= x0 or y1 <= y0:
        return
    src = layer[y0 - y:y1 - y, x0 - x:x1 - x]
    base[y0:y1, x0:x1] += src * opacity

def paste_alpha_masked(base, layer, x, y, opacity=1.0, mask=None):
    if opacity <= 0:
        return
    x = int(round(x * S)); y = int(round(y * S))
    h, w = layer.shape[:2]
    x0, y0 = max(0, x), max(0, y)
    x1, y1 = min(base.shape[1], x + w), min(base.shape[0], y + h)
    if x1 <= x0 or y1 <= y0:
        return
    src = layer[y0 - y:y1 - y, x0 - x:x1 - x]
    if mask is not None:
        src = src * mask[y0 - y:y1 - y, x0 - x:x1 - x, None]
    base[y0:y1, x0:x1] += src * opacity

def additive_layer(layer, opacity=1.0, blur=0.0):
    if blur > 0:
        img = Image.fromarray(np.clip(layer * 255, 0, 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(blur * S))
        layer = np.asarray(img, dtype=np.float32) / 255.0
    return layer * opacity

# cached assets
A = {}
def asset(name, w, h, blur=0.0):
    key = (name, round(w, 2), round(h, 2), blur)
    if key not in A:
        A[key] = load_asset(name, w, h, blur)
    return A[key]

LIGHT_IMG = {c: asset(f, LIGHT_D, LIGHT_D) for c, _, _, f in LIGHTS}
LIGHT_GLOW = {c: asset(f, LIGHT_D, LIGHT_D, blur=7.0) for c, _, _, f in LIGHTS}
DARK_IMG = asset('l0.png', LIGHT_D, LIGHT_D)
DARK_GLOW = asset('l0.png', LIGHT_D, LIGHT_D, blur=5.0)
DIGIT_IMG = {d: asset(f'd0_{d}.png', DIGIT_W, DIGIT_H) for d in '0123456789'}
DIGIT_GLOW = {d: asset(f'd0_{d}.png', DIGIT_W, DIGIT_H, blur=4.0) for d in '0123456789'}
PILL_IMG = asset('slogan_up.png', PILL_W, PILL_H)
PILL_GLOW = asset('slogan_up.png', PILL_W, PILL_H, blur=5.0)
# green-white LED tint and jade glow for the countdown
DIGIT_MINT = {d: DIGIT_IMG[d] * np.array([0.86, 1.0, 0.93], dtype=np.float32) for d in DIGIT_IMG}
DIGIT_GLOW_JADE = {d: DIGIT_GLOW[d] * np.array([0.30, 1.0, 0.66], dtype=np.float32) for d in DIGIT_GLOW}

# ambient radial maps (computed once at 2x, low-res then upscaled for speed)
def radial_map(cx, cy, sx, sy, power=2.0):
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    dx = (xx - cx * S) / (sx * S)
    dy = (yy - cy * S) / (sy * S)
    r = np.sqrt(dx * dx + dy * dy)
    return np.clip(np.exp(-(r ** power) * 1.8), 0, 1)

AMBIENT_GREEN_MAIN = radial_map(216, 74, 190, 118, 2.0)
AMBIENT_GREEN_RIGHT = radial_map(372, 98, 175, 105, 2.0)
AMBIENT_GOLD = radial_map(430, 125, 155, 95, 2.0)
AMBIENT_GOLD2 = radial_map(156, 74, 85, 65, 2.0)
# vignette
yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
VIGNETTE = 1.0 - 0.32 * np.clip(((xx / W - 0.5) ** 2 * 2.6 + (yy / H - 0.5) ** 2 * 2.2), 0, 1)
# scanlines
SCAN = 1.0 - 0.035 * ((np.arange(H) % (2 * S)) < S).astype(np.float32).reshape(H, 1)
# subtle grain
rng = np.random.default_rng(20261230)
GRAIN = rng.normal(0, 0.008, (H, W, 1)).astype(np.float32)

def ring_layer(cx, cy, radius, start_deg, sweep_deg, color, width=2.0, alpha=1.0, glow=3.0):
    """Draw an anti-aliased arc ring on a full-canvas float layer (1x coords)."""
    scale = 4
    img = Image.new('L', (W * scale // S, H * scale // S), 0)  # at S*scale?
    # draw at 1x*scale, then resize to canvas
    lw = max(1, int((W * scale) / S))
    lh = max(1, int((H * scale) / S))
    img = Image.new('L', (lw, lh), 0)
    d = ImageDraw.Draw(img)
    pad = width * 2 + 4
    box = [(cx - radius - pad) * scale, (cy - radius - pad) * scale,
           (cx + radius + pad) * scale, (cy + radius + pad) * scale]
    d.arc(box, start=start_deg, end=start_deg + sweep_deg, fill=255, width=max(1, int(width * scale)))
    img = img.resize((int(round(W / S * S)), int(round(H / S * S))), Image.LANCZOS) if False else img
    # proper resize to final preview size
    img = img.resize((W, H), Image.LANCZOS)
    arr = np.asarray(img, dtype=np.float32) / 255.0
    if glow > 0:
        g = np.asarray(Image.fromarray((arr * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(glow * S)), dtype=np.float32) / 255.0
        arr = np.clip(arr + g * 0.9, 0, 1)
    return (arr * alpha)[:, :, None] * np.array(color, dtype=np.float32)[None, None, :]

def draw_scanline(base, t):
    """Thin warm horizon seam appearing from black."""
    p = seg(t, 0.10, 0.55)
    if p <= 0:
        return
    fade = 1 - seg(t, 0.85, 1.35)
    if fade <= 0:
        return
    e = ease_out_cubic(p)
    half = 150 * e
    intensity = 0.55 * fade * (0.55 + 0.45 * (1 - e))
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    cy = 96 * S
    cx0 = 216 * S
    x1 = (cx0 - half * S); x2 = (cx0 + half * S)
    core = np.exp(-((yy - cy) / (1.2 * S)) ** 2) * np.clip((xx - x1) / (8 * S), 0, 1) * np.clip((x2 - xx) / (8 * S), 0, 1)
    halo = np.exp(-((yy - cy) / (8 * S)) ** 2) * np.clip((xx - x1) / (20 * S), 0, 1) * np.clip((x2 - xx) / (20 * S), 0, 1)
    base += (core * 0.50)[:, :, None] * np.array([0.62, 1.0, 0.72])[None, None, :] * intensity
    base += (halo * 0.10)[:, :, None] * np.array([1.0, 0.78, 0.38])[None, None, :] * intensity

def draw_ember(base, t):
    p = seg(t, 0.08, 0.46)
    fade = 1 - seg(t, 0.9, 1.4)
    if p <= 0 or fade <= 0:
        return
    strength = ease_out_cubic(p) * fade
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    dx = (xx - 216 * S) / (14 * S); dy = (yy - 74 * S) / (14 * S)
    g = np.exp(-(dx * dx + dy * dy) * 1.6)
    base += (g * 0.55 * strength)[:, :, None] * np.array([0.28, 1.0, 0.64])[None, None, :]

def draw_arcs(base, t):
    # green power ring
    pr = ease_in_out_cubic(seg(t, 0.32, 1.02))
    if pr > 0:
        alpha = (0.95 - 0.85 * seg(t, 1.35, 2.15)) * (0.4 + 0.6 * pr)
        base += ring_layer(216, 74, 31.5, -90, 360 * pr, (0.35, 1.0, 0.68), width=1.9, alpha=alpha, glow=3.0)
        # a bright head on the sweeping arc
        if pr < 0.995:
            ang = math.radians(-90 + 360 * pr)
            hx, hy = 216 + 31.5 * math.cos(ang), 74 + 31.5 * math.sin(ang)
            yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
            g = np.exp(-(((xx - hx * S) ** 2 + (yy - hy * S) ** 2) / (7 * S) ** 2))
            base += (g * 0.9 * alpha)[:, :, None] * np.array([0.78, 1.0, 0.80])[None, None, :]
    # very light gold rim glints on the red / yellow rings: show the cluster
    # without ever lighting red or yellow as a signal.
    for cx, center in [(96, 0.94), (156, 1.08)]:
        b = bell(t, center, 0.15)
        if b > 0.01:
            base += ring_layer(cx, 74, 31.5, -90, 360 * ease_out_cubic(seg(t, center - 0.14, center + 0.16)), (1.0, 0.80, 0.42), width=1.1, alpha=0.30 * b, glow=2.5)

def draw_lights(base, t):
    # dark rings for red/yellow appear as the cluster wakes up
    dark_p = smooth(seg(t, 0.55, 1.12))
    if dark_p > 0:
        for c, cx, cy, f in LIGHTS[:2]:
            paste_add(base, DARK_IMG, cx - LIGHT_D / 2, cy - LIGHT_D / 2, 0.86 * dark_p)
    # green is the only lamp that ever lights up
    p = ease_out_cubic(seg(t, 0.32, 1.06))
    if p > 0:
        breath = 1.0 + 0.013 * math.sin((t - 1.1) * 2 * math.pi / 2.1) if t > 1.1 else 1.0
        scale = (0.74 + 0.26 * p) * breath
        w = LIGHT_D * scale
        img = asset('l3.png', w, w)
        ox = 216 - w / 2; oy = 74 - w / 2
        paste_add(base, img, ox, oy, p)
        glow_p = 0.62 + 0.10 * math.sin((t - 1.1) * 2 * math.pi / 2.1) if t > 1.1 else 0.62
        gw = LIGHT_D * (1.85 + 0.30 * p)
        glow = asset('l3.png', gw, gw, blur=9.0)
        paste_add(base, glow, 216 - gw / 2, 74 - gw / 2, p * glow_p)

def draw_shockwave(base, t):
    q = seg(t, 0.82, 1.48)
    if q <= 0 or q >= 1:
        return
    radius = 34 + 64 * ease_out_cubic(q)
    alpha = (1 - q) ** 2 * 0.55
    base += ring_layer(216, 74, radius, 0, 360, (0.38, 1.0, 0.68), width=1.0, alpha=alpha, glow=4.0)

def digit_layer(d, t, idx, reveal=True):
    """Render one digit with optional top-down wipe; returns (layer, y_offset, mask_info)."""
    x, y = DIGITS[idx][1], DIGITS[idx][2]
    img = DIGIT_IMG[d]
    layer = np.zeros((H, W, 3), dtype=np.float32)
    # wipe progress per digit
    start = 1.34 + idx * 0.075
    p = ease_out_cubic(seg(t, start, start + 0.40)) if reveal else 1.0
    if p <= 0:
        return layer, None
    # build full-size mask on the digit's bounding box
    h = int(round(DIGIT_H * S)); w = int(round(DIGIT_W * S))
    x_s = int(round(x * S)); y_s = int(round(y * S))
    yy = np.arange(h)[:, None].astype(np.float32)
    cut = y_s + h * p
    # smooth leading edge
    mask = np.clip((cut - (y_s + yy)) / (1.0 * S), 0, 1)
    mask = np.repeat(mask, w, axis=1)
    # place asset into full canvas
    full_mask = np.zeros((H, W), dtype=np.float32)
    full_mask[y_s:y_s + h, x_s:x_s + w] = mask
    layer[y_s:y_s + h, x_s:x_s + w] = img
    return layer, full_mask

def draw_digits(base, t):
    # ghost 88 boot check
    ghost = seg(t, 1.10, 1.30) * (1 - seg(t, 1.46, 1.72))
    if ghost > 0:
        for d, x, y in [('8', DIGITS[0][1], DIGITS[0][2]), ('8', DIGITS[1][1], DIGITS[1][2])]:
            paste_add(base, DIGIT_MINT[d], x, y, 0.13 * ghost)
            paste_add(base, DIGIT_GLOW_JADE[d], x, y, 0.06 * ghost)
    # actual digits with wipe
    total = np.zeros((H, W, 3), dtype=np.float32)
    glow_total = np.zeros((H, W, 3), dtype=np.float32)
    mask_total = None
    for idx, (d, x, y) in enumerate(DIGITS):
        layer, mask = digit_layer(d, t, idx, reveal=True)
        total += layer
        # accumulate this digit's glow at its real position
        gx = int(round(x * S)); gy = int(round(y * S))
        gimg = DIGIT_GLOW_JADE[d]
        glow_total[gy:gy + gimg.shape[0], gx:gx + gimg.shape[1]] += gimg
        layer = layer * np.array([0.86, 1.0, 0.93], dtype=np.float32)
        if mask is not None:
            mask_total = mask if mask_total is None else np.maximum(mask_total, mask)
    if mask_total is not None:
        paste_alpha_masked(base, total, 0, 0, 1.0, mask_total)
        paste_alpha_masked(base, glow_total, 0, 0, 0.46, mask_total)
        # glowing scan edge confined to the LED area
        p = ease_out_cubic(seg(t, 1.34, 1.84))
        if 0.01 < p < 0.99:
            yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
            edge_y = 48 * S + DIGIT_H * S * p
            xmask = np.clip((xx - (DIGITS[0][1] - 10) * S) / (8 * S), 0, 1) * np.clip(((DIGITS[-1][1] + DIGIT_W + 10) * S - xx) / (8 * S), 0, 1)
            g = np.exp(-((yy - edge_y) / (1.8 * S)) ** 2) * xmask
            base += (g * 0.38)[:, :, None] * np.array([0.74, 1.0, 0.84])[None, None, :]
    # glint sweep across digits
    q = seg(t, 1.82, 2.20)
    if 0 < q < 1:
        gx = (DIgITS_X0 := DIGITS[0][1] - 8) + (DIGITS[-1][1] + DIGIT_W + 16 - DIGITS[0][1] + 8) * q
        yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
        band = np.exp(-((xx - gx * S) / (8 * S)) ** 2) * np.clip((xx - (DIGITS[0][1] - 10) * S) / (8 * S), 0, 1) * np.clip(((DIGITS[-1][1] + DIGIT_W + 10) * S - xx) / (8 * S), 0, 1)
        band *= np.clip((yy - 44 * S) / (10 * S), 0, 1) * np.clip(((146) * S - yy) / (10 * S), 0, 1)
        base += (band * 0.38 * math.sin(q * math.pi))[:, :, None] * np.array([1.0, 0.85, 0.48])[None, None, :]

def draw_pill(base, t):
    p = ease_out_cubic(seg(t, 1.52, 2.06))
    if p <= 0:
        return
    dx = -18 * (1 - p)
    op = p
    # slide in; mask nothing; additive
    paste_add(base, PILL_IMG, PILL_X + dx, PILL_Y, op)
    paste_add(base, PILL_GLOW, PILL_X + dx, PILL_Y, 0.38 * op)
    # glint sweeping across the pill
    q = seg(t, 1.92, 2.26)
    if 0 < q < 1:
        yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
        gx = (PILL_X - 8) + (PILL_W + 16) * q
        band = np.exp(-((xx - gx * S) / (7 * S)) ** 2)
        band *= np.clip((yy - PILL_Y * S) / (6 * S), 0, 1) * np.clip(((PILL_Y + PILL_H) * S - yy) / (6 * S), 0, 1)
        base += (band * 0.45 * math.sin(q * math.pi))[:, :, None] * np.array([1.0, 0.85, 0.6])[None, None, :]

# deterministic gold/jade motes: small, slow, lucky-dust feel
_rng = random.Random(20261230)
PARTICLES = []
for _ in range(26):
    PARTICLES.append(dict(
        x=_rng.uniform(70, 462), y=_rng.uniform(34, 176),
        r=_rng.uniform(0.7, 1.7), a=_rng.uniform(0.18, 0.52),
        vx=_rng.uniform(-3.5, 5.0), vy=_rng.uniform(-9.0, -2.0),
        start=_rng.uniform(0.72, 1.65), tw=_rng.uniform(0.01, 0.03),
        phase=_rng.uniform(0, 6.28), color=('gold' if _rng.random() < 0.68 else 'jade')))

def draw_particles(base, t):
    fade_in = smooth(seg(t, 0.72, 1.20))
    fade_out = 1.0 - smooth(seg(t, 3.4, 4.55))
    if fade_in <= 0 or fade_out <= 0:
        return
    for p in PARTICLES:
        born = smooth(seg(t, p['start'], p['start'] + 0.45))
        if born <= 0:
            continue
        dt = t - p['start']
        x = p['x'] + p['vx'] * dt + 2.0 * math.sin(dt * 0.9 + p['phase'])
        y = p['y'] + p['vy'] * dt
        if y < -8 or x < -8 or x > W / S + 8:
            continue
        twinkle = 0.62 + 0.38 * math.sin((t + p['phase']) * (2 * math.pi) * 1.1)
        alpha = p['a'] * born * fade_in * fade_out * twinkle
        if alpha <= 0.004:
            continue
        col = (1.0, 0.80, 0.42) if p['color'] == 'gold' else (0.42, 1.0, 0.70)
        rr = p['r'] * S
        cx = x * S; cy = y * S
        x0 = max(0, int(cx - 4 * rr)); x1 = min(W, int(cx + 4 * rr) + 1)
        y0 = max(0, int(cy - 4 * rr)); y1 = min(H, int(cy + 4 * rr) + 1)
        if x1 <= x0 or y1 <= y0:
            continue
        yy, xx = np.mgrid[y0:y1, x0:x1].astype(np.float32)
        g = np.exp(-(((xx - cx) ** 2 + (yy - cy) ** 2) / (2 * rr * rr)))
        base[y0:y1, x0:x1] += (g * alpha)[:, :, None] * np.array(col, dtype=np.float32)[None, None, :]

def draw_star(base, t):
    # one soft four-point gold star on the green lamp after the countdown lands
    q = seg(t, 1.80, 2.10)
    fade = seg(t, 1.80, 1.96) * (1 - seg(t, 2.32, 2.72))
    if q <= 0 or fade <= 0:
        return
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    dx = (xx - 216 * S) / (9.5 * S); dy = (yy - 74 * S) / (9.5 * S)
    core = np.exp(-(dx * dx + dy * dy) * 1.7)
    star = np.exp(-(np.abs(dx) * 0.9 + np.abs(dy) * 5.5)) + np.exp(-(np.abs(dx) * 5.5 + np.abs(dy) * 0.9))
    val = (core * 0.9 + star * 0.55) * fade * 0.34
    base += val[:, :, None] * np.array([1.0, 0.86, 0.56])[None, None, :]

def draw_global_effects(base, t):
    # scanline overlay + grain + vignette
    base *= SCAN[:, :, None]
    base *= VIGNETTE[:, :, None]
    base += GRAIN * (0.4 + 0.6 * (1 - seg(t, 0.0, 0.7))) * (0.4 + 0.6 * (1 - seg(t, 2.5, 4.5)))

def render(t):
    base = np.zeros((H, W, 3), dtype=np.float32)
    # exposure envelope for slow emergence and final fade
    intro = 0.45 + 0.55 * smooth(seg(t, 0.05, 1.0))
    outro = 1.0 - smooth(seg(t, 4.55, 5.02))
    expose = intro * outro

    # jade ambient around the green lamp + green/right and a warm gold lift
    ar = smooth(seg(t, 0.18, 1.25)) * outro
    if ar > 0:
        base += AMBIENT_GREEN_MAIN[:, :, None] * np.array([0.16, 1.0, 0.58])[None, None, :] * (0.20 * ar)
        base += AMBIENT_GREEN_RIGHT[:, :, None] * np.array([0.12, 0.85, 0.52])[None, None, :] * (0.10 * ar)
        base += AMBIENT_GOLD[:, :, None] * np.array([1.0, 0.72, 0.30])[None, None, :] * (0.055 * ar)
    # warm gold shimmer around the cluster during the gold rim sweep
    for center, img in [(0.94, AMBIENT_GOLD2), (1.08, AMBIENT_GOLD2)]:
        b = bell(t, center, 0.34)
        if b > 0.01:
            base += img[:, :, None] * np.array([1.0, 0.72, 0.32])[None, None, :] * (0.06 * b)

    draw_ember(base, t)
    draw_scanline(base, t)
    draw_lights(base, t)
    draw_shockwave(base, t)
    draw_arcs(base, t)
    draw_particles(base, t)
    draw_digits(base, t)
    draw_pill(base, t)
    draw_star(base, t)
    draw_global_effects(base, t)
    base *= expose
    # final soft lift to avoid pure black; keep black background
    return np.clip(base, 0, 1)

def to_image(arr):
    return Image.fromarray((np.clip(arr, 0, 1) * 255 + 0.5).astype(np.uint8), 'RGB')

def render_frame(t):
    return to_image(render(t))

def render_video(path):
    import subprocess, tempfile, shutil
    tmp = Path(tempfile.mkdtemp(prefix='startup_frames_'))
    n = int(round(DURATION * FPS))
    for i in range(n):
        t = i / FPS
        im = render_frame(t)
        im.save(tmp / f'f_{i:04d}.png')
    cmd = ['ffmpeg', '-y', '-framerate', str(FPS), '-i', str(tmp / 'f_%04d.png'),
           '-c:v', 'libx264', '-pix_fmt', 'yuv420p', '-preset', 'slow', '-crf', '16',
           '-movflags', '+faststart', str(path)]
    subprocess.run(cmd, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    shutil.rmtree(tmp, ignore_errors=True)

def render_gif(path, width=735, fps=15):
    import subprocess, tempfile, shutil
    tmp = Path(tempfile.mkdtemp(prefix='startup_gif_'))
    n = int(round(DURATION * fps))
    for i in range(n):
        t = i / fps
        im = render_frame(t)
        im = im.resize((width, int(round(width * H / W))), Image.LANCZOS)
        im.save(tmp / f'g_{i:04d}.png')
    palette = tmp / 'palette.png'
    subprocess.run(['ffmpeg', '-y', '-framerate', str(fps), '-i', str(tmp / 'g_%04d.png'),
                    '-vf', 'palettegen=max_colors=128:stats_mode=diff', str(palette)],
                   check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    subprocess.run(['ffmpeg', '-y', '-framerate', str(fps), '-i', str(tmp / 'g_%04d.png'),
                    '-i', str(palette), '-lavfi', 'paletteuse=dither=bayer:bayer_scale=3:diff_mode=rectangle',
                    '-loop', '0', str(path)], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    shutil.rmtree(tmp, ignore_errors=True)

def make_storyboard():
    times = [(0.22, '0.22s', '黑暗里第一粒翠绿余烬 + 青绿光缝'),
             (0.62, '0.62s', '绿环点亮，绿灯由暗到亮'),
             (1.02, '1.02s', '红/黄暗环就位；金色边缘反光扫过，不整灯亮起'),
             (1.42, '1.42s', 'LED 试探“88”，读数开始点亮'),
             (1.78, '1.78s', '读数定格“88”，金色「↑ 一路绿灯」胶囊滑入'),
             (2.42, '2.42s', '读数定格 88；绿灯呼吸 + 金粉/星芒 + ↑ 一路绿灯')]
    # layout 3 columns x 2 rows, frame 490x192 at 1x with pixel-doubling for text clarity? Use 490x192 frames.
    cols, rows = 3, 2
    fw, fh = 490, 192
    gap = 26
    pad = 42
    header = 96
    label_h = 62
    tile_w = fw; tile_h = fh + label_h
    board_w = pad * 2 + cols * fw + (cols - 1) * gap
    board_h = header + pad + rows * tile_h + (rows - 1) * gap + 64
    board = Image.new('RGB', (board_w, board_h), (7, 11, 10))
    d = ImageDraw.Draw(board)
    def font(size, bold=False):
        for p in ['/System/Library/Fonts/PingFang.ttc', '/System/Library/Fonts/STHeiti Medium.ttc', '/System/Library/Fonts/Supplemental/Arial Bold.ttf']:
            try:
                return ImageFont.truetype(p, size)
            except Exception:
                pass
        return ImageFont.load_default()
    f_title = font(30)
    f_sub = font(16)
    f_time = font(18)
    f_label = font(15)
    d.text((pad, 28), '一路绿灯  ·  Green Wave', font=f_title, fill=(228, 255, 240))
    d.text((pad, 68), '小米手环 9 横版启动动画  /  逻辑画布 490 × 192  /  展开约 2.6 秒  /  绿灯为主角 · 金色为吉庆 · 底部 ↑ 一路绿灯', font=f_sub, fill=(140, 172, 156))
    for i, (t, ts, label) in enumerate(times):
        col = i % cols; row = i // cols
        x = pad + col * (fw + gap)
        y = header + pad + row * (tile_h + gap)
        im = render_frame(t).resize((fw, fh), Image.LANCZOS)
        board.paste(im, (x, y))
        d.rectangle([x - 1, y - 1, x + fw, y + fh], outline=(30, 54, 45), width=1)
        d.text((x, y + fh + 12), ts, font=f_time, fill=(84, 245, 174))
        d.text((x, y + fh + 36), label, font=f_label, fill=(210, 224, 216))
    # timeline
    ty = board_h - 46
    d.line([(pad, ty), (board_w - pad, ty)], fill=(34, 58, 49), width=2)
    for label, frac, color in [('0s', 0.0, (70, 235, 160)), ('0.30  点亮', 0.30/2.6, (70, 235, 160)), ('1.02  金边', 1.02/2.6, (255, 198, 104)), ('1.35  LED', 1.35/2.6, (255, 210, 150)), ('1.55  胶囊', 1.55/2.6, (255, 200, 110)), ('2.6  完成', 1.0, (120, 240, 180))]:
        px = pad + (board_w - pad * 2) * frac
        d.ellipse([px - 4, ty - 4, px + 4, ty + 4], fill=color)
    board.save(OUT / 'storyboard.png')

def main():
    OUT.mkdir(parents=True, exist_ok=True)
    KEY.mkdir(parents=True, exist_ok=True)
    if len(sys.argv) > 1 and sys.argv[1] == 'stills':
        for t in [0.22, 0.62, 1.02, 1.42, 1.78, 2.42]:
            render_frame(t).save(KEY / f't{t:04.2f}.png')
        make_storyboard()
        print('stills done')
    elif len(sys.argv) > 1 and sys.argv[1] == 'video':
        render_video(OUT / 'startup-landscape.mp4')
        print('video done')
    elif len(sys.argv) > 1 and sys.argv[1] == 'gif':
        render_gif(OUT / 'startup-landscape.gif')
        print('gif done')
    elif len(sys.argv) > 1 and sys.argv[1] == 'all':
        for t in [0.22, 0.62, 1.02, 1.42, 1.78, 2.42]:
            render_frame(t).save(KEY / f't{t:04.2f}.png')
        make_storyboard()
        render_gif(OUT / 'startup-landscape.gif')
        render_video(OUT / 'startup-landscape.mp4')
        print('all done')
    else:
        render_frame(1.42).save(OUT / 'preview.png')
        print('preview done')

if __name__ == '__main__':
    main()
