import math
import numpy as np
from PIL import Image, ImageDraw, ImageFilter


def parse_hex_rgb(hex_str: str, fallback=(34, 34, 38)):
    if not isinstance(hex_str, str):
        return fallback
    s = hex_str.strip().lstrip("#")
    if len(s) == 3:
        s = "".join(c * 2 for c in s)
    if len(s) != 6:
        return fallback
    try:
        return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16))
    except Exception:
        return fallback


def sample_clean_fabric_patch(
    rgb_np: np.ndarray,
    cloth_mask: np.ndarray,
    patch_size: int = 160,
):
    """Extracts a skin-free interior fabric color + optional seamless texture tile
    from the segmented clothing region (used only for fabric color/pattern, never raw body pixels)."""
    if cloth_mask is None or cloth_mask.size == 0:
        return None, None

    h, w = rgb_np.shape[:2]
    if cloth_mask.shape[:2] != (h, w):
        m_img = Image.fromarray((np.clip(cloth_mask, 0.0, 1.0) * 255).astype(np.uint8), mode="L")
        cloth_mask = np.asarray(m_img.resize((w, h), Image.Resampling.BILINEAR), dtype=np.float32) / 255.0

    # Erode mask inward so edges, arms, and background never pollute fabric color
    core_img = Image.fromarray((cloth_mask > 0.60).astype(np.uint8) * 255, mode="L")
    eroded = core_img.filter(ImageFilter.MinFilter(9))
    interior = np.asarray(eroded, dtype=np.uint8) > 128
    if int(interior.sum()) < 80:
        interior = cloth_mask > 0.45
    if int(interior.sum()) < 40:
        return None, None

    # Exclude obvious warm skin tones so hands/neck never tint fabric
    r = rgb_np[:, :, 0].astype(np.float32)
    g = rgb_np[:, :, 1].astype(np.float32)
    b = rgb_np[:, :, 2].astype(np.float32)
    cb = 128.0 - 0.168736 * r - 0.331264 * g + 0.5 * b
    cr = 128.0 + 0.5 * r - 0.418688 * g - 0.081312 * b
    not_skin = ~((cb >= 77) & (cb <= 127) & (cr >= 133) & (cr <= 173) & (r > g) & (g > b))
    clean_mask = interior & not_skin
    if int(clean_mask.sum()) < 40:
        clean_mask = interior

    pts = rgb_np[clean_mask]
    med = np.median(pts, axis=0)
    median_rgb = (int(med[0]), int(med[1]), int(med[2]))

    # Build a small seamless mirrored fabric tile from the densest clean square
    ys, xs = np.where(clean_mask)
    y0, y1 = int(ys.min()), int(ys.max())
    x0, x1 = int(xs.min()), int(xs.max())
    cy, cx = (y0 + y1) // 2, (x0 + x1) // 2
    half = max(18, min((y1 - y0) // 3, (x1 - x0) // 3, 48))
    sy0, sy1 = max(0, cy - half), min(h, cy + half)
    sx0, sx1 = max(0, cx - half), min(w, cx + half)
    tile = None
    if sy1 - sy0 >= 20 and sx1 - sx0 >= 20:
        sub_mask = clean_mask[sy0:sy1, sx0:sx1]
        if float(sub_mask.mean()) > 0.78:
            sub = rgb_np[sy0:sy1, sx0:sx1].copy()
            # Fill any remaining non-clean pixel in the patch with median
            sub[~sub_mask] = med.astype(np.uint8)
            sub_pil = Image.fromarray(sub, mode="RGB").resize((patch_size // 2, patch_size // 2), Image.Resampling.BICUBIC)
            # Mirror-tile 2x2 so borders wrap seamlessly without seams
            mirror = Image.new("RGB", (patch_size, patch_size))
            s2 = sub_pil.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
            s3 = sub_pil.transpose(Image.Transpose.FLIP_TOP_BOTTOM)
            s4 = s2.transpose(Image.Transpose.FLIP_TOP_BOTTOM)
            hs = patch_size // 2
            mirror.paste(sub_pil, (0, 0))
            mirror.paste(s2, (hs, 0))
            mirror.paste(s3, (0, hs))
            mirror.paste(s4, (hs, hs))
            tile = np.asarray(mirror, dtype=np.float32)

    return median_rgb, tile


def _blend_rgb(c1, c2, t: float):
    return (
        int(round(c1[0] * (1.0 - t) + c2[0] * t)),
        int(round(c1[1] * (1.0 - t) + c2[1] * t)),
        int(round(c1[2] * (1.0 - t) + c2[2] * t)),
    )


def _shade_color(rgb, factor: float):
    return (
        max(0, min(255, int(round(rgb[0] * factor)))),
        max(0, min(255, int(round(rgb[1] * factor)))),
        max(0, min(255, int(round(rgb[2] * factor)))),
    )


def _build_pattern_canvas(
    w: int,
    h: int,
    primary_rgb,
    secondary_rgb,
    pattern: str,
    stripe_count: int = 12,
    fabric_tile=None,
    fabric_tag: str = "Cotton",
) -> np.ndarray:
    """Builds a crisp [H, W, 3] float32 base fabric image with subtle weave/denim grain."""
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    p = (pattern or "solid").strip().lower()
    p1 = np.array(primary_rgb, dtype=np.float32)
    p2 = np.array(secondary_rgb, dtype=np.float32)

    # Check if secondary is actually distinct from primary
    color_diff = float(np.linalg.norm(p1 - p2))

    if p in ("floral", "printed", "tie_dye", "graphic", "leopard") and fabric_tile is not None:
        th, tw = fabric_tile.shape[:2]
        tx = (xx.astype(np.int32) % tw)
        ty = (yy.astype(np.int32) % th)
        base = fabric_tile[ty, tx].copy()
        # Normalize brightness gently toward studio level while preserving pattern
        tile_mean = float(base.mean())
        if tile_mean < 45.0:
            base = np.clip(base * 1.15 + 8.0, 0, 255)
    elif p in ("horizontal_stripes", "stripes", "striped") and color_diff > 18.0:
        n_stripes = max(6, min(24, int(stripe_count or 12)))
        period = float(h) / float(n_stripes)
        # Gentle natural fabric drape wave so stripes follow body curve slightly
        wave = np.sin((xx / w - 0.5) * math.pi) * (period * 0.14)
        phase = ((yy + wave) % period) / period
        # Crisp ~32% accent stripe with anti-aliased transition
        stripe_mask = np.clip((0.36 - np.abs(phase - 0.5)) * 12.0, 0.0, 1.0)[:, :, None]
        base = p1 * (1.0 - stripe_mask) + p2 * stripe_mask
    elif p == "vertical_stripes" and color_diff > 18.0:
        n_stripes = max(8, min(28, int(stripe_count or 14)))
        period = float(w) / float(n_stripes)
        phase = (xx % period) / period
        stripe_mask = np.clip((0.34 - np.abs(phase - 0.5)) * 12.0, 0.0, 1.0)[:, :, None]
        base = p1 * (1.0 - stripe_mask) + p2 * stripe_mask
    elif p in ("polka", "polka_dots", "dots", "spotted") and color_diff > 18.0:
        step = max(24.0, w / 14.0)
        gx = ((xx + (np.floor(yy / step) % 2) * (step * 0.5)) % step) - (step * 0.5)
        gy = (yy % step) - (step * 0.5)
        dist = np.sqrt(gx * gx + gy * gy)
        dot_r = step * 0.16
        dot_mask = np.clip((dot_r + 1.5 - dist) / 2.5, 0.0, 1.0)[:, :, None]
        base = p1 * (1.0 - dot_mask) + p2 * dot_mask
    elif p in ("plaid", "checkered", "checks") and color_diff > 18.0:
        px = (xx % (w / 10.0)) / (w / 10.0)
        py = (yy % (h / 12.0)) / (h / 12.0)
        mx = np.clip((0.28 - np.abs(px - 0.5)) * 10.0, 0.0, 1.0)
        my = np.clip((0.28 - np.abs(py - 0.5)) * 10.0, 0.0, 1.0)
        m = np.clip(0.5 * mx + 0.5 * my, 0.0, 1.0)[:, :, None]
        base = p1 * (1.0 - m) + p2 * m
    else:
        base = np.broadcast_to(p1, (h, w, 3)).copy()

    # Add subtle realistic fabric grain (denim twill, ribbed knit, or soft cotton weave)
    ft = (fabric_tag or "").lower()
    if "denim" in ft or p == "denim":
        twill = np.sin((xx + yy) * 0.65) * 4.5 + np.sin(xx * 1.4) * 2.5
        rng = np.random.default_rng(42)
        slub = rng.normal(0.0, 3.2, size=(h, w)).astype(np.float32)
        base = np.clip(base + (twill + slub)[:, :, None], 0, 255)
    elif "rib" in ft or "knit" in ft:
        rib = np.sin(xx * 0.95) * 4.2
        base = np.clip(base + rib[:, :, None], 0, 255)
    elif "linen" in ft or "woven" in ft:
        weave = np.sin(xx * 0.8) * 2.0 + np.sin(yy * 0.8) * 2.0
        base = np.clip(base + weave[:, :, None], 0, 255)
    else:
        rng = np.random.default_rng(7)
        grain = rng.normal(0.0, 1.6, size=(h, w)).astype(np.float32)
        base = np.clip(base + grain[:, :, None], 0, 255)

    return base


def _apply_studio_volume(
    base_rgb: np.ndarray,
    alpha_mask: np.ndarray,
    inner_mask: np.ndarray | None = None,
    fold_centers=(0.30, 0.50, 0.70),
    fold_strength: float = 0.08,
    rim_boost: float = 16.0,
) -> Image.Image:
    """Applies studio 3D cylindrical volume, soft drape folds, darker back-collar depth,
    and subtle outer studio rim highlight (matching Attira Dev's bundled assets)."""
    h, w = alpha_mask.shape
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    nx = xx / max(1.0, w - 1.0)
    ny = yy / max(1.0, h - 1.0)

    # Gentle cylindrical front-lit volume (brighter center, softer sides)
    cyl = 1.06 - 0.24 * ((nx - 0.5) * 2.0) ** 2
    # Vertical studio gradient (soft top highlight, slightly grounded lower hem)
    vgrad = 1.04 - 0.12 * (ny ** 1.3)

    # Natural subtle drape folds
    folds = np.zeros((h, w), dtype=np.float32)
    for fc in fold_centers:
        dist = (nx - fc) / 0.075
        folds -= fold_strength * np.exp(-0.5 * dist * dist) * np.clip((ny - 0.12) * 1.4, 0.0, 1.0)

    shade = np.clip(cyl * vgrad + folds, 0.68, 1.14)
    lit = np.clip(base_rgb * shade[:, :, None], 0, 255)

    # Darken back-collar interior visible inside open necklines
    if inner_mask is not None and np.any(inner_mask):
        in_f = inner_mask[:, :, None].astype(np.float32)
        lit = lit * (1.0 - 0.42 * in_f)

    # Soft inner-edge rim highlight so black clothes stand out crisply on dark paper
    a_img = Image.fromarray((np.clip(alpha_mask, 0.0, 1.0) * 255).astype(np.uint8), mode="L")
    eroded = np.asarray(a_img.filter(ImageFilter.MinFilter(5)), dtype=np.float32) / 255.0
    rim = np.clip(alpha_mask - eroded, 0.0, 1.0)[:, :, None]
    lit = np.clip(lit + rim * rim_boost, 0, 255)

    rgba = np.dstack([lit.astype(np.uint8), (np.clip(alpha_mask, 0.0, 1.0) * 255).astype(np.uint8)])
    return Image.fromarray(rgba, mode="RGBA")


def _render_tank_or_cami(W, H, spec, base_canvas):
    mask = Image.new("L", (W, H), 0)
    inner = Image.new("L", (W, H), 0)
    draw = ImageDraw.Draw(mask)
    idraw = ImageDraw.Draw(inner)

    is_cami = spec.get("subtype") in ("cami", "spaghetti", "halter") or spec.get("sleeveLength") == "spaghetti"
    is_crop = spec.get("garmentLength") == "cropped"
    cx = W * 0.5
    top_y = H * 0.02
    hem_y = H * (0.64 if is_crop else 0.88)

    strap_out_x = W * 0.30
    strap_in_x = W * (0.275 if is_cami else 0.215)
    chest_x = W * 0.335
    waist_x = W * 0.295
    hem_x = W * (0.315 if is_crop else 0.345)

    neck_drop = H * (0.24 if spec.get("neckline") == "vneck" else 0.21)
    arm_drop = H * 0.31

    # Back collar inner depth (drawn inside upper neckline scoop)
    idraw.polygon([
        (cx - strap_out_x, top_y),
        (cx + strap_out_x, top_y),
        (cx + strap_out_x * 0.85, neck_drop + 16),
        (cx - strap_out_x * 0.85, neck_drop + 16),
    ], fill=255)

    # Build smooth front garment polygon with quadratic points
    pts = []
    # Left strap outer -> armpit -> waist -> hem
    pts.append((cx - strap_out_x, top_y))
    for i in range(1, 13):
        t = i / 12.0
        # Armhole curve inward then out to chest
        px = (cx - strap_out_x) * (1 - t) + (cx - chest_x) * t + math.sin(t * math.pi) * (W * 0.045)
        py = top_y + (arm_drop - top_y) * (t ** 0.85)
        pts.append((px, py))
    for i in range(1, 13):
        t = i / 12.0
        # Smooth waist taper
        w_curve = math.sin(t * math.pi)
        px = cx - (chest_x * (1 - t) + hem_x * t - (chest_x - waist_x) * 0.75 * w_curve)
        py = arm_drop + (hem_y - arm_drop) * t
        pts.append((px, py))
    # Gentle curved bottom hem
    for i in range(1, 13):
        t = i / 12.0
        px = (cx - hem_x) + (2 * hem_x) * t
        py = hem_y + math.sin(t * math.pi) * (H * 0.018)
        pts.append((px, py))
    # Right side bottom -> armpit -> right strap outer
    for i in range(1, 13):
        t = i / 12.0
        rt = 1.0 - t
        w_curve = math.sin(rt * math.pi)
        px = cx + (chest_x * (1 - rt) + hem_x * rt - (chest_x - waist_x) * 0.75 * w_curve)
        py = arm_drop + (hem_y - arm_drop) * rt
        pts.append((px, py))
    for i in range(1, 13):
        t = i / 12.0
        rt = 1.0 - t
        px = (cx + strap_out_x) * (1 - rt) + (cx + chest_x) * rt - math.sin(rt * math.pi) * (W * 0.045)
        py = top_y + (arm_drop - top_y) * (rt ** 0.85)
        pts.append((px, py))
    # Right strap top -> neckline scoop -> left strap top
    pts.append((cx + strap_in_x, top_y))
    for i in range(1, 17):
        t = i / 16.0
        px = (cx + strap_in_x) * (1 - t) + (cx - strap_in_x) * t
        if spec.get("neckline") == "vneck":
            py = top_y + (neck_drop - top_y) * (1.0 - abs(2 * t - 1.0))
        elif spec.get("neckline") == "square":
            py = top_y + (neck_drop - top_y) * (1.0 if 0.14 < t < 0.86 else 0.25)
        else:
            py = top_y + (neck_drop - top_y) * math.sin(t * math.pi)
        pts.append((px, py))

    draw.polygon(pts, fill=255)
    # Soft back neck band across top
    back_neck = Image.new("L", (W, H), 0)
    bdraw = ImageDraw.Draw(back_neck)
    bdraw.chord(
        [cx - strap_in_x - 8, top_y - 24, cx + strap_in_x + 8, top_y + H * 0.07],
        start=0,
        end=180,
        fill=255,
    )
    # Combine: inner back panel fills behind neckline
    mask_np = np.maximum(np.asarray(mask, dtype=np.float32), np.asarray(back_neck, dtype=np.float32)) / 255.0
    inner_np = (np.asarray(back_neck, dtype=np.float32) > 128) & (np.asarray(mask, dtype=np.float32) < 128)

    out = _apply_studio_volume(base_canvas, mask_np, inner_np, fold_centers=(0.35, 0.65), fold_strength=0.06, rim_boost=20.0)
    # Add subtle neckline & armhole binding stitch lines
    odraw = ImageDraw.Draw(out)
    line_col = (255, 255, 255, 26)
    neck_pts = []
    for i in range(17):
        t = i / 16.0
        px = (cx - strap_in_x + 4) + (2 * strap_in_x - 8) * t
        py = top_y + (neck_drop - top_y + 7) * math.sin(t * math.pi)
        neck_pts.append((px, py))
    odraw.line(neck_pts, fill=line_col, width=3)
    return out


def _render_top_or_jacket(W, H, spec, base_canvas):
    mask = Image.new("L", (W, H), 0)
    back_neck = Image.new("L", (W, H), 0)
    draw = ImageDraw.Draw(mask)
    bdraw = ImageDraw.Draw(back_neck)

    subtype = spec.get("subtype", "tshirt")
    sleeve_len = spec.get("sleeveLength", "short")
    is_long = sleeve_len in ("long", "three_quarter") or subtype in ("sweater", "hoodie", "jacket", "blazer", "long_sleeve")
    is_crop = spec.get("garmentLength") == "cropped"
    cx = W * 0.5
    top_y = H * 0.02
    shoulder_y = H * 0.08
    hem_y = H * (0.64 if is_crop else 0.85)

    neck_w = W * 0.145
    shoulder_x = W * 0.275
    body_x = W * 0.265
    hem_x = W * (0.275 if is_crop else 0.285)

    # Sleeve endpoint geometry (drapes naturally downward along hanger)
    if is_long:
        sl_out_x = W * 0.415
        sl_out_y = H * 0.71
        sl_in_x = W * 0.335
        sl_in_y = H * 0.725
        armpit_y = H * 0.29
    else:
        sl_out_x = W * 0.395
        sl_out_y = H * 0.365
        sl_in_x = W * 0.315
        sl_in_y = H * 0.395
        armpit_y = H * 0.295

    neck_drop = H * (0.14 if spec.get("neckline") == "vneck" else 0.105)

    # Back collar visible behind neck scoop
    bdraw.chord(
        [cx - neck_w - 4, top_y - 14, cx + neck_w + 4, top_y + H * 0.07],
        start=0,
        end=180,
        fill=255,
    )

    pts = [
        (cx - neck_w, top_y),
        (cx - shoulder_x, shoulder_y),
        (cx - sl_out_x, sl_out_y),
        (cx - sl_in_x, sl_in_y),
        (cx - body_x, armpit_y),
        (cx - body_x * 0.96, (armpit_y + hem_y) * 0.52),
        (cx - hem_x, hem_y),
    ]
    for i in range(1, 11):
        t = i / 10.0
        pts.append(((cx - hem_x) + (2 * hem_x) * t, hem_y + math.sin(t * math.pi) * (H * 0.015)))
    pts.extend([
        (cx + hem_x, hem_y),
        (cx + body_x * 0.96, (armpit_y + hem_y) * 0.52),
        (cx + body_x, armpit_y),
        (cx + sl_in_x, sl_in_y),
        (cx + sl_out_x, sl_out_y),
        (cx + shoulder_x, shoulder_y),
        (cx + neck_w, top_y),
    ])
    for i in range(1, 15):
        t = i / 14.0
        px = (cx + neck_w) * (1 - t) + (cx - neck_w) * t
        if spec.get("neckline") == "vneck":
            py = top_y + (neck_drop - top_y) * (1.0 - abs(2 * t - 1.0))
        else:
            py = top_y + (neck_drop - top_y) * math.sin(t * math.pi)
        pts.append((px, py))

    draw.polygon(pts, fill=255)
    mask_np = np.maximum(np.asarray(mask, dtype=np.float32), np.asarray(back_neck, dtype=np.float32)) / 255.0
    inner_np = (np.asarray(back_neck, dtype=np.float32) > 128) & (np.asarray(mask, dtype=np.float32) < 128)

    out = _apply_studio_volume(base_canvas, mask_np, inner_np, fold_centers=(0.38, 0.62), fold_strength=0.055, rim_boost=18.0)
    odraw = ImageDraw.Draw(out)
    # Subtle center placket / collar detail for shirts & jackets
    if subtype in ("shirt", "blouse", "jacket", "blazer"):
        odraw.line([(cx, neck_drop), (cx, hem_y)], fill=(0, 0, 0, 38), width=4)
        odraw.line([(cx + 3, neck_drop), (cx + 3, hem_y)], fill=(255, 255, 255, 24), width=2)
        for k in range(5):
            by = neck_drop + 36 + k * ((hem_y - neck_drop - 60) / 5.0)
            odraw.ellipse([cx - 6, by - 6, cx + 6, by + 6], fill=(230, 225, 215, 130))
    return out


def _render_dress(W, H, spec, base_canvas):
    mask = Image.new("L", (W, H), 0)
    back_neck = Image.new("L", (W, H), 0)
    draw = ImageDraw.Draw(mask)
    bdraw = ImageDraw.Draw(back_neck)

    subtype = spec.get("subtype", "midi_dress")
    sleeve_len = spec.get("sleeveLength", "sleeveless")
    has_sleeves = sleeve_len in ("short", "three_quarter", "long")
    cx = W * 0.5
    top_y = H * 0.015
    waist_y = H * 0.36
    hem_y = H * (0.76 if subtype == "mini_dress" else 0.94)

    strap_out = W * (0.28 if has_sleeves else 0.24)
    strap_in = W * 0.165
    bust_x = W * 0.26
    waist_x = W * 0.215
    hem_x = W * (0.37 if subtype == "maxi_dress" else 0.34)
    neck_drop = H * 0.16

    bdraw.chord(
        [cx - strap_in - 6, top_y - 16, cx + strap_in + 6, top_y + H * 0.06],
        start=0,
        end=180,
        fill=255,
    )

    pts = [(cx - strap_out, top_y)]
    if has_sleeves:
        sl_y = H * (0.58 if sleeve_len == "long" else 0.25)
        sl_x = W * (0.39 if sleeve_len == "long" else 0.36)
        pts.extend([(cx - sl_x, sl_y), (cx - bust_x - 26, sl_y + 18), (cx - bust_x, H * 0.22)])
    else:
        pts.append((cx - bust_x, H * 0.22))
    pts.append((cx - waist_x, waist_y))
    for i in range(1, 11):
        t = i / 10.0
        px = cx - (waist_x * (1 - t) + hem_x * t)
        py = waist_y + (hem_y - waist_y) * t
        pts.append((px, py))
    for i in range(1, 13):
        t = i / 12.0
        px = (cx - hem_x) + (2 * hem_x) * t
        py = hem_y + math.sin(t * math.pi) * (H * 0.022)
        pts.append((px, py))
    for i in range(1, 11):
        t = i / 10.0
        rt = 1.0 - t
        px = cx + (waist_x * (1 - rt) + hem_x * rt)
        py = waist_y + (hem_y - waist_y) * rt
        pts.append((px, py))
    pts.append((cx + waist_x, waist_y))
    if has_sleeves:
        sl_y = H * (0.58 if sleeve_len == "long" else 0.25)
        sl_x = W * (0.39 if sleeve_len == "long" else 0.36)
        pts.extend([(cx + bust_x, H * 0.22), (cx + bust_x + 26, sl_y + 18), (cx + sl_x, sl_y)])
    else:
        pts.append((cx + bust_x, H * 0.22))
    pts.extend([(cx + strap_out, top_y), (cx + strap_in, top_y)])
    for i in range(1, 15):
        t = i / 14.0
        px = (cx + strap_in) * (1 - t) + (cx - strap_in) * t
        py = top_y + (neck_drop - top_y) * math.sin(t * math.pi)
        pts.append((px, py))

    draw.polygon(pts, fill=255)
    mask_np = np.maximum(np.asarray(mask, dtype=np.float32), np.asarray(back_neck, dtype=np.float32)) / 255.0
    inner_np = (np.asarray(back_neck, dtype=np.float32) > 128) & (np.asarray(mask, dtype=np.float32) < 128)
    return _apply_studio_volume(base_canvas, mask_np, inner_np, fold_centers=(0.34, 0.50, 0.66), fold_strength=0.10, rim_boost=20.0)


def _render_skirt_or_shorts(W, H, spec, base_canvas):
    mask = Image.new("L", (W, H), 0)
    draw = ImageDraw.Draw(mask)
    cx = W * 0.5
    top_y = H * 0.02
    subtype = spec.get("subtype", "midi_skirt")
    is_shorts = subtype == "shorts"
    hem_y = H * (0.50 if is_shorts else (0.62 if subtype == "mini_skirt" else 0.86))

    waist_x = W * 0.285
    hem_x = W * (0.35 if is_shorts else 0.41)

    if is_shorts:
        inseam_y = H * 0.34
        pts = [
            (cx - waist_x, top_y),
            (cx - hem_x, hem_y),
            (cx - W * 0.035, hem_y),
            (cx, inseam_y),
            (cx + W * 0.035, hem_y),
            (cx + hem_x, hem_y),
            (cx + waist_x, top_y),
        ]
    else:
        pts = [(cx - waist_x, top_y)]
        for i in range(1, 11):
            t = i / 10.0
            pts.append((cx - (waist_x * (1 - t) + hem_x * t), top_y + (hem_y - top_y) * t))
        for i in range(1, 13):
            t = i / 12.0
            pts.append(((cx - hem_x) + (2 * hem_x) * t, hem_y + math.sin(t * math.pi) * (H * 0.025)))
        for i in range(1, 11):
            t = i / 10.0
            rt = 1.0 - t
            pts.append((cx + (waist_x * (1 - rt) + hem_x * rt), top_y + (hem_y - top_y) * rt))
        pts.append((cx + waist_x, top_y))

    draw.polygon(pts, fill=255)
    mask_np = np.asarray(mask, dtype=np.float32) / 255.0
    out = _apply_studio_volume(base_canvas, mask_np, None, fold_centers=(0.30, 0.43, 0.57, 0.70), fold_strength=0.11, rim_boost=18.0)
    odraw = ImageDraw.Draw(out)
    # Waistband stitch line
    wb_y = top_y + H * 0.048
    odraw.line([(cx - waist_x - 4, wb_y), (cx + waist_x + 4, wb_y)], fill=(0, 0, 0, 52), width=4)
    return out


def _render_jeans_or_trousers(W, H, spec, base_canvas):
    mask = Image.new("L", (W, H), 0)
    draw = ImageDraw.Draw(mask)
    cx = W * 0.5
    top_y = H * 0.02
    hip_y = H * 0.24
    crotch_y = H * 0.34
    hem_y = H * 0.94

    is_wide = spec.get("subtype") in ("wide_jeans", "wide_trousers") or spec.get("fit") in ("wide_leg", "flared", "oversized")
    waist_x = W * 0.245
    hip_x = W * 0.305
    knee_x = W * (0.295 if is_wide else 0.245)
    hem_out_x = W * (0.315 if is_wide else 0.235)
    hem_in_x = W * (0.045 if is_wide else 0.065)

    pts = [
        (cx - waist_x, top_y),
        (cx - hip_x, hip_y),
        (cx - knee_x, H * 0.60),
        (cx - hem_out_x, hem_y),
        (cx - hem_in_x, hem_y),
        (cx - W * 0.025, H * 0.60),
        (cx, crotch_y),
        (cx + W * 0.025, H * 0.60),
        (cx + hem_in_x, hem_y),
        (cx + hem_out_x, hem_y),
        (cx + knee_x, H * 0.60),
        (cx + hip_x, hip_y),
        (cx + waist_x, top_y),
    ]
    draw.polygon(pts, fill=255)
    mask_np = np.asarray(mask, dtype=np.float32) / 255.0

    # Add subtle front thigh highlight for realistic jeans volume
    h_np, w_np = mask_np.shape
    yy, xx = np.mgrid[0:h_np, 0:w_np].astype(np.float32)
    nx = xx / max(1.0, w_np - 1.0)
    ny = yy / max(1.0, h_np - 1.0)
    thigh_l = np.exp(-0.5 * ((nx - 0.33) / 0.075) ** 2) * np.exp(-0.5 * ((ny - 0.45) / 0.22) ** 2)
    thigh_r = np.exp(-0.5 * ((nx - 0.67) / 0.075) ** 2) * np.exp(-0.5 * ((ny - 0.45) / 0.22) ** 2)
    denim_lit = np.clip(base_canvas + (thigh_l + thigh_r)[:, :, None] * 18.0, 0, 255)

    out = _apply_studio_volume(denim_lit, mask_np, None, fold_centers=(0.33, 0.67), fold_strength=0.05, rim_boost=16.0)
    odraw = ImageDraw.Draw(out)

    # Waistband, button, fly & front scoop pockets
    wb_y = top_y + H * 0.045
    stitch = (225, 200, 145, 115) if "denim" in (spec.get("fabricTag") or "").lower() or spec.get("color") == "BLUE" else (255, 255, 255, 45)
    odraw.line([(cx - waist_x, wb_y), (cx + waist_x, wb_y)], fill=stitch, width=3)
    odraw.line([(cx, wb_y), (cx, crotch_y - 18)], fill=(0, 0, 0, 70), width=4)
    odraw.ellipse([cx - 9, top_y + 10, cx + 9, top_y + 28], fill=(205, 195, 175, 210), outline=(60, 55, 50, 180))
    # Front pockets
    odraw.arc([cx - hip_x - 20, wb_y - 30, cx - waist_x + 40, hip_y - 20], start=0, end=120, fill=stitch, width=3)
    odraw.arc([cx + waist_x - 40, wb_y - 30, cx + hip_x + 20, hip_y - 20], start=60, end=180, fill=stitch, width=3)
    return out


def _render_shoes(W, H, spec, base_canvas):
    mask = Image.new("L", (W, H), 0)
    draw = ImageDraw.Draw(mask)
    # Render a sleek pair side-by-side near the bottom shelf
    # Left shoe slightly angled behind, right shoe crisp in front
    for ox, oy, scale in [(-W * 0.12, -H * 0.04, 0.90), (W * 0.08, H * 0.03, 1.0)]:
        cx = W * 0.5 + ox
        by = H * 0.88 + oy
        sw = W * 0.36 * scale
        sh = H * 0.22 * scale
        pts = [
            (cx - sw * 0.45, by - sh * 0.85),
            (cx - sw * 0.20, by - sh * 0.95),
            (cx + sw * 0.05, by - sh * 0.45),
            (cx + sw * 0.48, by - sh * 0.26),
            (cx + sw * 0.52, by),
            (cx - sw * 0.48, by),
        ]
        draw.polygon(pts, fill=255)
    mask_np = np.asarray(mask, dtype=np.float32) / 255.0
    return _apply_studio_volume(base_canvas, mask_np, None, fold_centers=(0.50,), fold_strength=0.04, rim_boost=18.0)


def render_studio_garment(
    spec: dict,
    rgb_np: np.ndarray | None = None,
    cloth_mask: np.ndarray | None = None,
    out_w: int = 512,
    out_h: int = 576,
) -> Image.Image:
    """Synthesizes a crisp, straight, body-free, studio-hung garment PNG
    driven by Gemini Vision detection + real sampled fabric color/texture."""
    W, H = out_w * 2, out_h * 2

    gemini_p1 = parse_hex_rgb(spec.get("primaryHex"), (34, 34, 38))
    gemini_p2 = parse_hex_rgb(spec.get("secondaryHex"), gemini_p1)
    sampled_rgb, tile = (None, None)
    if rgb_np is not None and cloth_mask is not None:
        sampled_rgb, tile = sample_clean_fabric_patch(rgb_np, cloth_mask)

    # Blend real sampled fabric color with Gemini hex when non-striped so tones stay true
    pattern = (spec.get("pattern") or "solid").strip().lower()
    if sampled_rgb is not None and pattern in ("solid", "denim", ""):
        primary_rgb = _blend_rgb(gemini_p1, sampled_rgb, 0.55)
        secondary_rgb = gemini_p2
    else:
        primary_rgb = gemini_p1
        secondary_rgb = gemini_p2

    base_canvas = _build_pattern_canvas(
        W,
        H,
        primary_rgb,
        secondary_rgb,
        pattern=pattern,
        stripe_count=int(spec.get("stripeCount") or 12),
        fabric_tile=tile,
        fabric_tag=str(spec.get("fabricTag") or "Cotton"),
    )

    cat = str(spec.get("category") or "TOPS").upper()
    shape = str(spec.get("shape") or "TSHIRT").upper()

    if cat == "SHOES" or shape == "SANDAL":
        hi_res = _render_shoes(W, H, spec, base_canvas)
    elif shape == "DRESS":
        hi_res = _render_dress(W, H, spec, base_canvas)
    elif shape == "TANK_TOP":
        hi_res = _render_tank_or_cami(W, H, spec, base_canvas)
    elif cat == "BOTTOMS" and shape == "JEANS":
        hi_res = _render_jeans_or_trousers(W, H, spec, base_canvas)
    elif cat == "BOTTOMS":
        hi_res = _render_skirt_or_shorts(W, H, spec, base_canvas)
    else:
        hi_res = _render_top_or_jacket(W, H, spec, base_canvas)

    # Soft anti-aliased downsample to studio 512x576
    return hi_res.resize((out_w, out_h), Image.Resampling.LANCZOS)
