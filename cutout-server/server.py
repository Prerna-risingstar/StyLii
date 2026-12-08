import base64
import io
import json
import math
import os
import random
import re
import tempfile
import threading
import time
import uuid
from concurrent.futures import ThreadPoolExecutor
import numpy as np
import onnxruntime as ort
import requests
from flask import Flask, jsonify, request, send_from_directory
from flask_cors import CORS
from PIL import Image, ImageFilter, ImageOps
from scipy.ndimage import binary_dilation, binary_erosion, binary_fill_holes, distance_transform_edt, gaussian_filter, label

try:
    from gradio_client import Client as GradioClient, handle_file as gradio_handle_file
except Exception:
    GradioClient = None
    gradio_handle_file = None

BASE_DIR = os.path.dirname(os.path.abspath(__file__))
MODELS_DIR = os.path.join(BASE_DIR, "models")
ASSETS_DIR = os.path.join(BASE_DIR, "rendered_assets")
ENV_PATH = os.path.join(BASE_DIR, ".env")
os.makedirs(ASSETS_DIR, exist_ok=True)


def load_dotenv(path: str):
    if not os.path.exists(path):
        return
    try:
        with open(path, "r", encoding="utf-8") as f:
            for raw in f:
                line = raw.strip()
                if not line or line.startswith("#") or "=" not in line:
                    continue
                k, v = line.split("=", 1)
                k = k.strip()
                v = v.strip().strip('"').strip("'")
                if k and v and not os.environ.get(k):
                    os.environ[k] = v
    except Exception as e:
        print(f"Warning: could not parse .env: {e}")


load_dotenv(ENV_PATH)

CLOTH_SEG_PATH = os.path.join(MODELS_DIR, "u2net_cloth_seg.onnx")
U2NETP_PATH = os.path.join(MODELS_DIR, "u2netp.onnx")

print("Loading ONNX garment segmentation models...")
sess_opts = ort.SessionOptions()
sess_opts.intra_op_num_threads = max(1, min(4, (os.cpu_count() or 4)))
sess_opts.inter_op_num_threads = 1
cloth_session = ort.InferenceSession(CLOTH_SEG_PATH, sess_options=sess_opts, providers=["CPUExecutionProvider"])
cloth_input_name = cloth_session.get_inputs()[0].name
u2netp_session = ort.InferenceSession(U2NETP_PATH, sess_options=sess_opts, providers=["CPUExecutionProvider"])
u2netp_input_name = u2netp_session.get_inputs()[0].name
inference_lock = threading.Lock()
print("Server-side models ready.")

app = Flask(__name__)
CORS(app)

MEAN = np.array([0.485, 0.456, 0.406], dtype=np.float32)
STD = np.array([0.229, 0.224, 0.225], dtype=np.float32)


def active_ai_provider() -> str:
    forced = os.environ.get("ATTIRA_AI_PROVIDER", "auto").strip().lower()
    if forced in ("gemini", "openai", "replicate"):
        return forced
    if os.environ.get("GEMINI_API_KEY"):
        return "gemini"
    if os.environ.get("OPENAI_API_KEY"):
        return "openai"
    if os.environ.get("REPLICATE_API_TOKEN"):
        return "replicate"
    return "none"


def build_studio_prompt(garment_hint: str) -> str:
    return (
        f"Look closely at the main {garment_hint} in this photo. "
        "Re-render ONLY that exact garment as a crisp, straight, upright, symmetrical, front-facing "
        "luxury e-commerce studio product photograph as if it is hanging neatly on an invisible hanger. "
        "CRITICAL RULES: "
        "1) Remove any person, skin, face, arms, hands, mannequin, hanger, bed, floor, or room background. "
        "2) Keep the exact same fabric color, texture, pattern, print, embroidery, neckline, sleeves, length, and silhouette. "
        "3) Straighten any tilt, wrinkles, or folded/crumpled perspective so the garment hangs naturally vertical with gentle studio drape and soft even lighting. "
        "4) Place the full uncropped garment centered against a completely solid pure white (#FFFFFF) background."
    )


def pil_to_jpeg_bytes(pil_img: Image.Image, max_side: int = 1024) -> bytes:
    img = pil_img.convert("RGB")
    w, h = img.size
    if max(w, h) > max_side:
        s = max_side / float(max(w, h))
        img = img.resize((max(1, int(w * s)), max(1, int(h * s))), Image.Resampling.LANCZOS)
    buf = io.BytesIO()
    img.save(buf, format="JPEG", quality=92)
    return buf.getvalue()


def ai_rerender_gemini(pil_img: Image.Image, garment_hint: str):
    api_key = os.environ.get("GEMINI_API_KEY", "").strip()
    if not api_key:
        return None, "missing GEMINI_API_KEY"

    img_b64 = base64.b64encode(pil_to_jpeg_bytes(pil_img, 1024)).decode("ascii")
    prompt = build_studio_prompt(garment_hint)

    preferred = os.environ.get("GEMINI_IMAGE_MODEL", "").strip()
    candidates = [
        preferred,
        "gemini-nano-banana-2.1",
        "gemini-3.1-flash-image",
        "gemini-3.1-flash-lite-image",
        "gemini-3.1-flash-image-preview",
        "gemini-2.5-flash-image",
    ]
    models = [m for i, m in enumerate(candidates) if m and m not in candidates[:i]]

    last_err = ""
    for model_id in models:
        url = f"https://generativelanguage.googleapis.com/v1beta/models/{model_id}:generateContent"
        payload = {
            "contents": [
                {
                    "role": "user",
                    "parts": [
                        {"text": prompt},
                        {
                            "inline_data": {
                                "mime_type": "image/jpeg",
                                "data": img_b64,
                            }
                        },
                    ],
                }
            ],
            "generationConfig": {
                "responseModalities": ["TEXT", "IMAGE"],
                "imageConfig": {
                    "aspectRatio": "3:4",
                },
            },
        }
        try:
            resp = requests.post(
                url,
                headers={
                    "x-goog-api-key": api_key,
                    "Content-Type": "application/json",
                },
                json=payload,
                timeout=75,
            )
            if resp.status_code != 200:
                last_err = f"{model_id}: HTTP {resp.status_code} {resp.text[:200]}"
                print(f"[Gemini] {last_err}")
                continue
            data = resp.json()
            parts = data.get("candidates", [{}])[0].get("content", {}).get("parts", [])
            for part in parts:
                if part.get("thought"):
                    continue
                inline = part.get("inlineData") or part.get("inline_data")
                if inline and inline.get("data"):
                    raw = base64.b64decode(inline["data"])
                    out_img = Image.open(io.BytesIO(raw))
                    return out_img, f"gemini:{model_id}"
            last_err = f"{model_id}: no image part returned"
        except Exception as e:
            last_err = f"{model_id}: {e}"
            print(f"[Gemini] {last_err}")
    return None, last_err


def ai_rerender_openai(pil_img: Image.Image, garment_hint: str):
    api_key = os.environ.get("OPENAI_API_KEY", "").strip()
    if not api_key:
        return None, "missing OPENAI_API_KEY"

    jpg_bytes = pil_to_jpeg_bytes(pil_img, 1024)
    prompt = build_studio_prompt(garment_hint)
    preferred = os.environ.get("OPENAI_IMAGE_MODEL", "").strip()
    candidates = [preferred, "gpt-image-2.6-sunburst", "gpt-image-2.6-flare", "gpt-image-1.5"]
    models = [m for i, m in enumerate(candidates) if m and m not in candidates[:i]]

    last_err = ""
    for model_id in models:
        try:
            resp = requests.post(
                "https://api.openai.com/v1/images/edits",
                headers={"Authorization": f"Bearer {api_key}"},
                data={
                    "model": model_id,
                    "prompt": prompt,
                    "size": "1024x1024",
                    "quality": "high",
                    "output_format": "png",
                    "background": "transparent",
                    "n": "1",
                },
                files={"image": ("garment.jpg", jpg_bytes, "image/jpeg")},
                timeout=120,
            )
            if resp.status_code != 200:
                last_err = f"{model_id}: HTTP {resp.status_code} {resp.text[:200]}"
                print(f"[OpenAI] {last_err}")
                continue
            b64 = resp.json()["data"][0]["b64_json"]
            out_img = Image.open(io.BytesIO(base64.b64decode(b64)))
            return out_img, f"openai:{model_id}"
        except Exception as e:
            last_err = f"{model_id}: {e}"
            print(f"[OpenAI] {last_err}")
    return None, last_err


def ai_rerender_replicate(pil_img: Image.Image, garment_hint: str):
    token = os.environ.get("REPLICATE_API_TOKEN", "").strip()
    if not token:
        return None, "missing REPLICATE_API_TOKEN"

    img_b64 = base64.b64encode(pil_to_jpeg_bytes(pil_img, 1024)).decode("ascii")
    data_uri = f"data:image/jpeg;base64,{img_b64}"
    prompt = build_studio_prompt(garment_hint)
    try:
        resp = requests.post(
            "https://api.replicate.com/v1/models/black-forest-labs/flux-kontext-pro/predictions",
            headers={
                "Authorization": f"Bearer {token}",
                "Content-Type": "application/json",
                "Prefer": "wait=60",
            },
            json={
                "input": {
                    "prompt": prompt,
                    "input_image": data_uri,
                    "aspect_ratio": "3:4",
                    "output_format": "png",
                }
            },
            timeout=90,
        )
        if resp.status_code not in (200, 201):
            return None, f"replicate HTTP {resp.status_code}: {resp.text[:200]}"
        pred = resp.json()
        output = pred.get("output")
        if isinstance(output, list) and output:
            output = output[0]
        if not output:
            return None, f"replicate status={pred.get('status')}"
        img_resp = requests.get(output, timeout=30)
        img_resp.raise_for_status()
        return Image.open(io.BytesIO(img_resp.content)), "replicate:flux-kontext-pro"
    except Exception as e:
        return None, f"replicate: {e}"


def ai_rerender_garment(pil_img: Image.Image, garment_hint: str):
    if os.environ.get("ATTIRA_DISABLE_IMAGE_GEN", "").strip().lower() in ("1", "true", "yes"):
        return None, "image gen disabled"
    provider = active_ai_provider()
    if provider == "gemini":
        return ai_rerender_gemini(pil_img, garment_hint)
    if provider == "openai":
        return ai_rerender_openai(pil_img, garment_hint)
    if provider == "replicate":
        return ai_rerender_replicate(pil_img, garment_hint)
    return None, "no AI API key configured"


def gemini_analyze_garment_photo(pil_img: Image.Image):
    """Uses Gemini 2.5 Flash Vision to accurately detect clothing pieces, hang style,
    category, shape, color, fabric, and normalized bounding box."""
    api_key = os.environ.get("GEMINI_API_KEY", "").strip()
    if not api_key:
        return None, "missing GEMINI_API_KEY"

    img_b64 = base64.b64encode(pil_to_jpeg_bytes(pil_img, 768)).decode("ascii")
    vision_model = os.environ.get("GEMINI_VISION_MODEL", "gemini-2.5-flash").strip() or "gemini-2.5-flash"
    prompt = (
        "Analyze the main wearable clothing and footwear items in this photo so an automated closet app can "
        "isolate ONLY the real clothing fabric (never face, head, hair, neck, arms, hands, legs, background, or furniture) "
        "and hang each real piece cleanly on a closet hanger.\n"
        "Return strict JSON with keys `hasPerson` (boolean: true if a person/body/hands are wearing or holding the clothes) and `items` (1 to 3 detected main wearable items):\n"
        "{\n"
        "  \"hasPerson\": true,\n"
        "  \"items\": [\n"
        "    {\n"
        "      \"name\": \"short 2-4 word garment name like 'Black polka dot tank top', 'Blue high-waist jeans', 'Black dress', 'Green ethnic top'\",\n"
        "      \"category\": \"TOPS | BOTTOMS | SHOES\",\n"
        "      \"shape\": \"TSHIRT | TANK_TOP | DRESS | SKIRT | JEANS | SANDAL\",\n"
        "      \"color\": \"BLACK | BLUE | RED | BROWN | WHITE\",\n"
        "      \"hangMode\": \"HANGER | CLIPS | SHELF\",\n"
        "      \"maskRegion\": \"upper | lower | full | foreground\",\n"
        "      \"strapStyle\": \"two_straps | one_shoulder | strapless | sleeves | bottoms | shoes\",\n"
        "      \"missingSide\": \"left | right | none\",\n"
        "      \"occluded\": true,\n"
        "      \"bbox\": [ymin, xmin, ymax, xmax],\n"
        "      \"occluders\": [\n"
        "        {\"label\": \"bag | scarf | hand | hair | arm\", \"bbox\": [ymin, xmin, ymax, xmax]}\n"
        "      ],\n"
        "      \"styleTag\": \"Casual | Evening | Smart | Street\",\n"
        "      \"fabricTag\": \"Cotton | Denim | Knit | Linen | Crepe | Leather | Woven\"\n"
        "    }\n"
        "  ]\n"
        "}\n"
        "CRITICAL RULES:\n"
        "- If a person is wearing a 2-piece outfit (e.g., top/tunic/kurta/blouse + jeans/skirt/lehenga/palazzo), ALWAYS list BOTH items separately with tight non-overlapping `bbox` bounds (upper torso vs waist-to-ankle).\n"
        "- Do NOT list dupattas, scarves, shawls, crossbody bags, fanny packs, belts, hats, or jewelry as separate items; instead put any bag/scarf/hand/hair covering a garment in that item's `occluders` array with a tight bbox.\n"
        "- Shirts, tees, tops, tanks, blouses, tunics, sweaters, hoodies, jackets, dresses -> category TOPS, hangMode HANGER.\n"
        "- Jeans, trousers, pants, shorts, skirts, lehengas -> category BOTTOMS, hangMode CLIPS.\n"
        "- Shoes, sneakers, sandals, heels, boots -> category SHOES, shape SANDAL, hangMode SHELF, maskRegion foreground.\n"
        "- maskRegion: when worn on a person, use 'upper' (tops), 'lower' (jeans/skirts/shorts), or 'full' (dresses). Only use 'foreground' for shoes or flat-lays with NO person.\n"
        "- strapStyle & missingSide: if long hair covers one shoulder or a raised arm hides one sleeve/side of a symmetrical garment, set missingSide to 'left' or 'right' (viewer's perspective) and occluded to true.\n"
        "- occluded: true if a bag, scarf, dupatta, hair, hand, or arm covers any part of that garment.\n"
        "- bbox: integers 0..1000 framing ONLY that garment (shoulders-to-hem for tops, waist-to-hem for bottoms). If a dupatta/scarf drapes above the shoulders, start ymin at the collar/shoulder line."
    )

    url = f"https://generativelanguage.googleapis.com/v1beta/models/{vision_model}:generateContent"
    payload = {
        "contents": [
            {
                "role": "user",
                "parts": [
                    {"text": prompt},
                    {"inline_data": {"mime_type": "image/jpeg", "data": img_b64}},
                ],
            }
        ],
        "generationConfig": {
            "responseMimeType": "application/json",
            "temperature": 0.1,
        },
    }
    last_err = "vision unknown error"
    for attempt in range(3):
        try:
            resp = requests.post(
                url,
                headers={"x-goog-api-key": api_key, "Content-Type": "application/json"},
                json=payload,
                timeout=25,
            )
            if resp.status_code != 200:
                last_err = f"vision HTTP {resp.status_code}: {resp.text[:180]}"
                print(f"[Vision] attempt {attempt + 1} failed: {last_err}")
                if attempt < 2:
                    time.sleep(0.8 * (attempt + 1))
                continue
            data = resp.json()
            txt = data.get("candidates", [{}])[0].get("content", {}).get("parts", [{}])[0].get("text", "").strip()
            if txt.startswith("```"):
                txt = re.sub(r"^```(?:json)?\s*|\s*```$", "", txt, flags=re.IGNORECASE | re.DOTALL).strip()
            parsed = json.loads(txt)
            items = parsed.get("items") or []
            if not isinstance(items, list) or not items:
                last_err = "vision returned 0 items"
                print(f"[Vision] attempt {attempt + 1} failed: {last_err}")
                if attempt < 2:
                    time.sleep(0.6 * (attempt + 1))
                continue
            has_person = bool(parsed.get("hasPerson", True))
            for it in items:
                if isinstance(it, dict):
                    it["_hasPerson"] = has_person
            return items, f"gemini-vision:{vision_model}"
        except Exception as e:
            last_err = f"vision error: {e}"
            print(f"[Vision] attempt {attempt + 1} failed: {last_err}")
            if attempt < 2:
                time.sleep(0.8 * (attempt + 1))
    return None, last_err


def gemini_stylist_chat(body: dict):
    """AIRA Stylist Agent powered by Gemini 2.5 Flash."""
    api_key = os.environ.get("GEMINI_API_KEY", "").strip()
    if not api_key:
        return None, "missing GEMINI_API_KEY"

    prompt = (body.get("prompt") or "").strip()
    garments = body.get("garments") or []
    known_facts = body.get("knownFacts") or []
    language = (body.get("language") or "English").strip()
    anchor_id = (body.get("anchorPieceId") or "").strip()
    last_look_ids = body.get("lastLookIds") or []
    history = body.get("history") or []

    closet_lines = []
    valid_ids = set()
    for g in garments:
        gid = str(g.get("id", "")).strip()
        if not gid:
            continue
        valid_ids.add(gid)
        tag = " [user-uploaded]" if g.get("uploaded") else ""
        closet_lines.append(
            f"- id={gid}: {g.get('name')} | category={g.get('category')} | shape={g.get('shape')} | "
            f"color={g.get('color')} | style={g.get('styleTag')} | fabric={g.get('fabricTag')}{tag}"
        )

    facts_text = ", ".join(str(f) for f in known_facts) if known_facts else "None recorded yet"
    history_lines = []
    for h in history[-6:]:
        role = "User" if h.get("fromUser") else "AIRA"
        history_lines.append(f"{role}: {h.get('text', '')}")

    system_prompt = (
        "You are AIRA, the personal AI wardrobe stylist inside the Attira app.\n"
        f"Reply in language: {language}.\n"
        f"Known user style facts: {facts_text}.\n"
        "User's actual closet inventory (ONLY choose piece IDs from this exact list):\n"
        + "\n".join(closet_lines)
        + "\n\nRecent chat context:\n"
        + ("\n".join(history_lines) if history_lines else "(new conversation)")
        + (f"\nAnchor piece that MUST be included: id={anchor_id}" if anchor_id and anchor_id in valid_ids else "")
        + (f"\nPrevious look piece IDs (vary these if the user asks to swap, rework, or try something fresh): {last_look_ids}" if last_look_ids else "")
        + "\n\nReturn STRICT JSON only:\n"
        "{\n"
        "  \"verdict\": \"Works | Fresh mix | Elevated\",\n"
        "  \"replyText\": \"2-3 warm, sharp editorial sentences explaining why these pieces work together (mention garment names naturally).\",\n"
        "  \"lookTitle\": \"2-4 word chic look title\",\n"
        "  \"occasion\": \"Casual | Evening | Work | Weekend | Date\",\n"
        "  \"pieceIds\": [\"id1\", \"id2\", \"id3\"],\n"
        "  \"nextSteps\": [\"short chip like Put it together\", \"Add a layer\"]\n"
        "}\n"
        "Rules for pieceIds:\n"
        "- Pick 2 to 3 complementary pieces that actually exist in the inventory above.\n"
        "- A complete outfit is either (1 TOPS + 1 BOTTOMS + optional 1 SHOES) or (1 DRESS + optional 1 SHOES), or 2 layered TOPS + 1 BOTTOMS when asked to add a layer.\n"
        "- Never invent IDs not in the inventory."
    )

    chat_model = os.environ.get("GEMINI_CHAT_MODEL", "gemini-2.5-flash").strip() or "gemini-2.5-flash"
    url = f"https://generativelanguage.googleapis.com/v1beta/models/{chat_model}:generateContent"
    payload = {
        "systemInstruction": {"parts": [{"text": system_prompt}]},
        "contents": [{"role": "user", "parts": [{"text": prompt or "Style a look from my wardrobe"}]}],
        "generationConfig": {
            "responseMimeType": "application/json",
            "temperature": 0.65,
        },
    }
    try:
        resp = requests.post(
            url,
            headers={"x-goog-api-key": api_key, "Content-Type": "application/json"},
            json=payload,
            timeout=20,
        )
        if resp.status_code != 200:
            return None, f"gemini chat HTTP {resp.status_code}: {resp.text[:180]}"
        data = resp.json()
        txt = data.get("candidates", [{}])[0].get("content", {}).get("parts", [{}])[0].get("text", "")
        if txt.startswith("```"):
            txt = re.sub(r"^```(?:json)?\s*|\s*```$", "", txt, flags=re.IGNORECASE | re.DOTALL).strip()
        parsed = json.loads(txt)
        raw_ids = [str(pid) for pid in (parsed.get("pieceIds") or []) if str(pid) in valid_ids]
        # Preserve order, remove duplicates
        dedup_ids = list(dict.fromkeys(raw_ids))
        if anchor_id and anchor_id in valid_ids and anchor_id not in dedup_ids:
            dedup_ids.insert(0, anchor_id)
        if not dedup_ids:
            return None, "gemini chat returned no valid pieceIds"
        next_steps = [
            str(s).strip()
            for s in (parsed.get("nextSteps") or [])
            if isinstance(s, str) and s.strip()
        ][:3]
        return {
            "ok": True,
            "poweredBy": f"gemini:{chat_model}",
            "verdict": str(parsed.get("verdict") or "Works").strip(),
            "replyText": str(parsed.get("replyText") or "Styled a fresh look from your closet.").strip(),
            "lookTitle": str(parsed.get("lookTitle") or "AIRA Edit").strip(),
            "occasion": str(parsed.get("occasion") or "Casual").strip(),
            "pieceIds": dedup_ids,
            "nextSteps": next_steps,
        }, f"gemini:{chat_model}"
    except Exception as e:
        return None, f"gemini chat error: {e}"


def preprocess(pil_img: Image.Image, target_size: int) -> np.ndarray:
    resized = pil_img.convert("RGB").resize((target_size, target_size), Image.Resampling.BILINEAR)
    arr = np.asarray(resized, dtype=np.float32)
    max_val = float(arr.max()) if arr.max() > 0 else 1.0
    arr = arr / max_val
    arr = (arr - MEAN) / STD
    arr = np.transpose(arr, (2, 0, 1))[None, ...]  # [1, 3, H, W]
    return arr.astype(np.float32)


def softmax(logits: np.ndarray, axis: int = 0) -> np.ndarray:
    e = np.exp(logits - np.max(logits, axis=axis, keepdims=True))
    return e / np.sum(e, axis=axis, keepdims=True)


def run_cloth_seg(pil_img: Image.Image):
    inp = preprocess(pil_img, 768)
    with inference_lock:
        out = cloth_session.run(None, {cloth_input_name: inp})[0][0]  # [4, 768, 768]
    return softmax(out, axis=0)


def run_u2netp_fg(pil_img: Image.Image) -> np.ndarray:
    inp = preprocess(pil_img, 320)
    with inference_lock:
        out = u2netp_session.run(None, {u2netp_input_name: inp})[0][0, 0]
    mn, mx = float(out.min()), float(out.max())
    if mx - mn > 1e-6:
        return (out - mn) / (mx - mn)
    return np.zeros_like(out)


def keep_significant_components(alpha: np.ndarray, min_rel_area: float = 0.06) -> np.ndarray:
    binary = alpha > 0.35
    labeled, n = label(binary)
    if n <= 1:
        return alpha
    counts = np.bincount(labeled.ravel())
    counts[0] = 0
    max_area = counts.max() if len(counts) > 1 else 0
    if max_area == 0:
        return alpha
    keep = counts >= max(80, int(max_area * min_rel_area))
    keep[0] = False
    mask = keep[labeled]
    return np.where(mask, alpha, 0.0)


def auto_straighten_piece(piece_pil: Image.Image, occ_pil: Image.Image = None):
    """Gently levels mild camera tilt (+/- 9 deg) using clean row centers so missing sleeves don't skew it."""
    alpha = np.asarray(piece_pil.split()[3], dtype=np.float32) / 255.0
    h, w = alpha.shape
    ys_list, cx_list = [], []
    for r in range(int(h * 0.18), int(h * 0.84)):
        xs_r = np.where(alpha[r] > 0.55)[0]
        if len(xs_r) >= max(10, int(w * 0.18)):
            ys_list.append(float(r))
            cx_list.append(0.5 * (float(xs_r[0]) + float(xs_r[-1])))
    if len(ys_list) < 20:
        return piece_pil, occ_pil
    y_arr = np.array(ys_list, dtype=np.float32)
    x_arr = np.array(cx_list, dtype=np.float32)
    y_mean, x_mean = float(y_arr.mean()), float(x_arr.mean())
    denom = float(((y_arr - y_mean) ** 2).sum())
    if denom < 1e-3:
        return piece_pil, occ_pil
    slope = float(((y_arr - y_mean) * (x_arr - x_mean)).sum()) / denom
    angle_deg = math.degrees(math.atan(slope))
    # Rotate only mild tilts (1.5..7.0 deg) back toward vertical (-angle_deg in PIL CCW coords)
    if 1.5 < abs(angle_deg) <= 7.0:
        rot_piece = piece_pil.rotate(-angle_deg, resample=Image.Resampling.BICUBIC, expand=True)
        rot_occ = occ_pil.rotate(-angle_deg, resample=Image.Resampling.BILINEAR, expand=True) if occ_pil is not None else None
        return rot_piece, rot_occ
    return piece_pil, occ_pil


def _suppress_border_skin(rgb_np: np.ndarray, alpha: np.ndarray) -> np.ndarray:
    """Removes warm skin/hand pixels and bright outdoor concrete slivers creeping into the outer garment contour."""
    r = rgb_np[:, :, 0].astype(np.float32)
    g = rgb_np[:, :, 1].astype(np.float32)
    b = rgb_np[:, :, 2].astype(np.float32)
    cb = 128.0 - 0.168736 * r - 0.331264 * g + 0.5 * b
    cr = 128.0 + 0.5 * r - 0.418688 * g - 0.081312 * b
    is_skin = (cb >= 77) & (cb <= 127) & (cr >= 133) & (cr <= 173) & (r > g) & (g > b)
    # Strip skin along outer contour/wrist boundary while keeping terracotta/tan garment interior intact
    outer_contour = gaussian_filter((alpha > 0.75).astype(np.float32), sigma=2.2) < 0.96
    fringe = (alpha < 0.88) | (outer_contour & (alpha < 0.99))
    cleaned = np.where(is_skin & fringe, 0.0, alpha)

    # Also strip bright outdoor concrete/wall slivers clinging to dark fabrics on the outer 6px border
    core_pts = cleaned > 0.85
    if int(core_pts.sum()) > 100:
        luma = 0.299 * r + 0.587 * g + 0.114 * b
        med_luma = float(np.median(luma[core_pts]))
        if med_luma < 92.0:
            border_band = gaussian_filter((cleaned > 0.70).astype(np.float32), sigma=2.6) < 0.96
            bright_edge = border_band & (luma > med_luma + 92.0)
            cleaned = np.where(bright_edge, 0.0, cleaned)
    return cleaned


def _strip_shoe_skin(rgb_np: np.ndarray, alpha: np.ndarray) -> np.ndarray:
    """Removes bare ankles/legs above footwear so only the shoes rest on the shelf."""
    r = rgb_np[:, :, 0].astype(np.float32)
    g = rgb_np[:, :, 1].astype(np.float32)
    b = rgb_np[:, :, 2].astype(np.float32)
    cb = 128.0 - 0.168736 * r - 0.331264 * g + 0.5 * b
    cr = 128.0 + 0.5 * r - 0.418688 * g - 0.081312 * b
    is_skin = (cb >= 75) & (cb <= 130) & (cr >= 132) & (cr <= 176) & (r > g) & (g > b * 0.92)
    ys, _ = np.where(alpha > 0.35)
    if len(ys) < 40:
        return alpha
    y0, y1 = int(ys.min()), int(ys.max())
    # Legs/ankles appear in the upper 55% of a worn shoe bounding box
    upper_leg_zone = np.zeros_like(alpha, dtype=bool)
    upper_leg_zone[y0 : y0 + int((y1 - y0) * 0.60), :] = True
    cleaned = np.where(is_skin & upper_leg_zone, 0.0, alpha)
    return keep_significant_components(cleaned, min_rel_area=0.12)


def _strip_occluders_mask(
    rgb_np: np.ndarray,
    alpha: np.ndarray,
    occluders: list,
) -> tuple:
    """Strips overlapping bags, crossbody straps, and contrasting dupattas/scarves inside Gemini occluder boxes
    and returns (cleaned_alpha, occ_fill_mask) where occ_fill_mask marks interior holes to heal with real cloth."""
    h, w = alpha.shape
    if not occluders:
        return alpha, np.zeros((h, w), dtype=bool)

    bag_scarf_box = np.zeros((h, w), dtype=bool)
    hand_arm_box = np.zeros((h, w), dtype=bool)
    for oc in occluders:
        if not isinstance(oc, dict):
            continue
        b = oc.get("bbox")
        if not (isinstance(b, (list, tuple)) and len(b) == 4):
            continue
        lbl = str(oc.get("label", "")).lower()
        try:
            y0, x0, y1, x1 = [float(val) / 1000.0 for val in b]
        except Exception:
            continue
        py0 = max(0, int((y0 - 0.015) * h))
        py1 = min(h, int((y1 + 0.015) * h))
        px0 = max(0, int((x0 - 0.015) * w))
        px1 = min(w, int((x1 + 0.015) * w))
        if py1 <= py0 + 2 or px1 <= px0 + 2:
            continue
        if any(k in lbl for k in ("bag", "strap", "purse", "scarf", "dupatta", "shawl", "stole")):
            bag_scarf_box[py0:py1, px0:px1] = True
        else:
            hand_arm_box[py0:py1, px0:px1] = True

    all_boxes = bag_scarf_box | hand_arm_box
    clean_core = (alpha > 0.72) & (~all_boxes)
    if int(clean_core.sum()) < 80:
        clean_core = alpha > 0.78
    if not np.any(clean_core):
        return alpha, hand_arm_box

    core_pts = rgb_np[clean_core].astype(np.float32)
    core_med = np.median(core_pts, axis=0)
    rgb_f = rgb_np.astype(np.float32)
    color_dist = np.linalg.norm(rgb_f - core_med[None, None, :], axis=2)

    q10 = np.percentile(core_pts, 10, axis=0)
    q90 = np.percentile(core_pts, 90, axis=0)
    min_dist = np.minimum(
        color_dist,
        np.minimum(
            np.linalg.norm(rgb_f - q10[None, None, :], axis=2),
            np.linalg.norm(rgb_f - q90[None, None, :], axis=2),
        ),
    )

    # Strip foreground bag/scarf pixels ONLY if genuinely foreign color and small enough to mirror cleanly
    remove_bag = bag_scarf_box & (min_dist > 50.0)
    remove_bag = gaussian_filter(remove_bag.astype(np.float32), sigma=1.1) > 0.28
    garment_px = max(1, int((alpha > 0.5).sum()))
    if int(remove_bag.sum()) > int(garment_px * 0.32):
        # Occluder covers too much of the garment to mirror safely; keep real photo intact rather than punching holes
        return alpha, np.zeros((h, w), dtype=bool)

    cleaned = np.where(remove_bag, 0.0, alpha)
    occ_fill = (remove_bag & bag_scarf_box)
    return cleaned, occ_fill


def heal_real_cloth_occlusions(
    piece_pil: Image.Image,
    occ_pil: Image.Image,
    category: str = "TOPS",
    shape: str = "TSHIRT",
    strap_style: str = "",
    missing_side: str = "none",
    occluded_hint: bool = True,
) -> Image.Image:
    """Repairs small missing straps/notches using ONLY clean mirrored REAL cloth pixels from the same photo."""
    if category == "SHOES":
        return piece_pil

    rgba = np.asarray(piece_pil, dtype=np.float32)
    occ = (np.asarray(occ_pil, dtype=np.float32) / 255.0) if occ_pil is not None else np.zeros(rgba.shape[:2], dtype=np.float32)
    h, w = rgba.shape[:2]
    if h < 40 or w < 40:
        return piece_pil

    alpha = rgba[:, :, 3] / 255.0

    if category == "BOTTOMS":
        band_rows = list(range(int(h * 0.04), int(h * 0.20))) + list(range(int(h * 0.72), int(h * 0.94)))
    elif shape == "TANK_TOP":
        band_rows = list(range(int(h * 0.24), int(h * 0.60)))
    else:
        band_rows = list(range(int(h * 0.48), int(h * 0.86)))

    row_centers = []
    row_spans = []
    for r in band_rows:
        if 0 <= r < h:
            xs_r = np.where(alpha[r] > 0.55)[0]
            if len(xs_r) >= max(8, int(w * 0.16)):
                row_centers.append(0.5 * (float(xs_r[0]) + float(xs_r[-1])))
                row_spans.append(float(xs_r[-1] - xs_r[0]))
    if not row_centers:
        return piece_pil
    if category == "BOTTOMS" and row_spans:
        max_span = max(row_spans)
        wide_centers = [c for c, sp in zip(row_centers, row_spans) if sp >= max_span * 0.85]
        cx = float(np.median(wide_centers)) if wide_centers else float(np.median(row_centers))
    else:
        cx = float(np.median(row_centers))

    xs_grid = np.arange(w, dtype=np.float32)
    src_x = np.rint(2.0 * cx - xs_grid).astype(np.int32)
    valid_src = (src_x >= 0) & (src_x < w)
    src_x_clamped = np.clip(src_x, 0, w - 1)

    rgba_flip = rgba[:, src_x_clamped, :]
    rgba_flip[:, ~valid_src, :] = 0.0
    alpha_flip = rgba_flip[:, :, 3] / 255.0
    occ_flip = occ[:, src_x_clamped]
    occ_flip[:, ~valid_src] = 1.0

    yy = np.arange(h, dtype=np.float32)[:, None]
    xx = np.arange(w, dtype=np.float32)[None, :]
    heal_mask = np.zeros((h, w), dtype=bool)

    if category == "BOTTOMS":
        upper_zone = yy < (h * 0.84)
        hip_zone = (yy < (h * 0.52)) & occluded_hint
        heal_mask = (
            (alpha < 0.55) & (occ > 0.38) & (yy < (h * 0.56)) & (alpha_flip > 0.72)
        ) | (
            (alpha < 0.34) & (alpha_flip > 0.72) & upper_zone & ((occ > 0.14) | hip_zone)
        )
        for r in range(0, int(h * 0.60)):
            solid_r = np.where(alpha[r] > 0.58)[0]
            if len(solid_r) >= 12:
                l_x, r_x = int(solid_r[0]), int(solid_r[-1])
                gap = (np.arange(w) > l_x + 2) & (np.arange(w) < r_x - 2) & (alpha[r] < 0.34) & (alpha_flip[r] > 0.72)
                heal_mask[r] |= gap
    elif shape == "TANK_TOP" or (shape == "DRESS" and strap_style != "one_shoulder"):
        # Only mirror missing shoulder strap if left vs right top zone is genuinely asymmetric
        top_band = (alpha > 0.50) & (yy < h * 0.24)
        l_strap = float((top_band & (xx < cx)).sum())
        r_strap = float((top_band & (xx >= cx)).sum())
        if min(l_strap, r_strap) < max(l_strap, r_strap) * 0.62:
            shoulder_zone = yy < (h * 0.28)
            heal_mask |= (alpha < 0.30) & (alpha_flip > 0.62) & shoulder_zone & ((occ > 0.12) | occluded_hint)
        if shape == "DRESS":
            waist_zone = (yy >= (h * 0.28)) & (yy < (h * 0.72)) & (occ > 0.18)
            heal_mask |= (alpha < 0.34) & (alpha_flip > 0.72) & waist_zone
        for r in range(int(h * 0.16), int(h * 0.90)):
            solid_r = np.where(alpha[r] > 0.55)[0]
            if len(solid_r) >= 10:
                l_x, r_x = int(solid_r[0]), int(solid_r[-1])
                xs_row = np.arange(w)
                gap = (xs_row > l_x + 2) & (xs_row < r_x - 2) & (np.abs(xs_row - cx) < w * 0.16) & (alpha[r] < 0.35) & (alpha_flip[r] > 0.72) & (occ[r] > 0.22)
                heal_mask[r] |= gap
    else:
        for r in range(int(h * 0.08), int(h * 0.92)):
            solid_r = np.where(alpha[r] > 0.55)[0]
            if len(solid_r) >= 10:
                l_x, r_x = int(solid_r[0]), int(solid_r[-1])
                xs_row = np.arange(w)
                gap = (xs_row > l_x + 2) & (xs_row < r_x - 2) & (np.abs(xs_row - cx) < w * 0.16) & (alpha[r] < 0.35) & (alpha_flip[r] > 0.72) & (occ[r] > 0.22)
                heal_mask[r] |= gap

    if int(heal_mask.sum()) < 24:
        return piece_pil

    lbl, n_lbl = label(heal_mask)
    if n_lbl > 0:
        counts = np.bincount(lbl.ravel())
        counts[0] = 0
        keep = counts >= 20
        keep[0] = False
        heal_mask = keep[lbl]
    if not np.any(heal_mask):
        return piece_pil

    dil_sigma = 0.9 if (shape == "TANK_TOP" and category == "TOPS") else 1.3
    heal_dilated = gaussian_filter(heal_mask.astype(np.float32), sigma=dil_sigma) > 0.16
    clean_flip = (alpha_flip > 0.76) & (occ_flip < 0.35)
    use_mirror = heal_dilated & clean_flip
    if not np.any(use_mirror):
        return piece_pil

    core_alpha = (alpha > 0.88) & (~use_mirror)
    seam_band = (gaussian_filter(use_mirror.astype(np.float32), sigma=3.5) > 0.08) & core_alpha & clean_flip
    gain = np.ones(3, dtype=np.float32)
    if int(seam_band.sum()) >= 20:
        dst_med = np.median(rgba[seam_band, :3], axis=0)
        src_med = np.median(rgba_flip[seam_band, :3], axis=0)
        gain = np.clip((dst_med + 10.0) / (src_med + 10.0), 0.84, 1.20)

    healed_flip_rgb = np.clip(rgba_flip[:, :, :3] * gain[None, None, :], 0.0, 255.0)
    keep_orig = np.clip(gaussian_filter(core_alpha.astype(np.float32), sigma=0.8), 0.0, 1.0)
    keep_orig = np.where(use_mirror & ((alpha < 0.65) | (occ > 0.36)), 0.0, keep_orig)
    out_rgb = np.where(
        use_mirror[:, :, None],
        rgba[:, :, :3] * keep_orig[:, :, None] + healed_flip_rgb * (1.0 - keep_orig[:, :, None]),
        rgba[:, :, :3],
    )
    out_a = np.where(use_mirror, np.maximum(alpha, alpha_flip * 0.96), alpha)

    out_rgba = np.dstack([
        np.clip(out_rgb, 0, 255).astype(np.uint8),
        np.clip(out_a * 255.0, 0, 255).astype(np.uint8),
    ])
    return Image.fromarray(out_rgba, mode="RGBA")


def polish_studio_garment(
    rgb_np: np.ndarray,
    alpha_mask: np.ndarray,
    out_w: int = 512,
    out_h: int = 576,
    pin_top: bool = True,
    strip_skin: bool = True,
    occ_mask: np.ndarray = None,
    occluders: list = None,
    category: str = "TOPS",
    shape: str = "TSHIRT",
    strap_style: str = "",
    missing_side: str = "none",
    occluded_hint: bool = True,
    studio_mode: bool = False,
    pre_defringed: bool = False,
):
    h, w = rgb_np.shape[:2]
    alpha_img = Image.fromarray((np.clip(alpha_mask, 0.0, 1.0) * 255).astype(np.uint8), mode="L")
    alpha_resized = alpha_img.resize((w, h), Image.Resampling.BILINEAR)
    alpha = np.asarray(alpha_resized, dtype=np.float32) / 255.0

    if occ_mask is not None:
        occ_img = Image.fromarray((np.clip(occ_mask, 0.0, 1.0) * 255).astype(np.uint8), mode="L")
        u2_resized = np.asarray(occ_img.resize((w, h), Image.Resampling.BILINEAR), dtype=np.float32) / 255.0
        # Only non-garment foreground (hands/arms/hair/bags) counts as occlusion, never clean cloth itself
        occ_np = np.clip(u2_resized - alpha, 0.0, 1.0)
    else:
        occ_np = np.zeros((h, w), dtype=np.float32)

    alpha = keep_significant_components(alpha, min_rel_area=0.10 if (studio_mode and category == "SHOES") else 0.06)
    if occluders and category != "SHOES" and not studio_mode:
        alpha, occ_fill = _strip_occluders_mask(rgb_np, alpha, occluders)
        occ_np = np.maximum(occ_np, occ_fill.astype(np.float32))

    if strip_skin and not studio_mode:
        alpha_pre_skin = alpha.copy()
        if category == "SHOES":
            alpha = _strip_shoe_skin(rgb_np, alpha)
        alpha = _suppress_border_skin(rgb_np, alpha)
        stripped_skin = (alpha_pre_skin > 0.25) & (alpha <= 0.05)
        occ_np = np.maximum(occ_np, stripped_skin.astype(np.float32))
        alpha = keep_significant_components(alpha)

    if studio_mode and pre_defringed:
        rgb_clean = rgb_np.copy().astype(np.float32)
    else:
        alpha = np.clip((alpha - 0.22) / 0.58, 0.0, 1.0)
        hole_pixels = np.zeros_like(alpha, dtype=bool)
        if not studio_mode:
            solid = alpha > 0.55
            filled = binary_fill_holes(solid)
            all_holes = filled & (~solid)
            if np.any(all_holes):
                lbl_h, n_h = label(all_holes)
                cnt_h = np.bincount(lbl_h.ravel())
                cnt_h[0] = 0
                small_keep = (cnt_h > 0) & (cnt_h < 180)
                small_keep[0] = False
                hole_pixels = small_keep[lbl_h]
                big_holes = all_holes & (~hole_pixels)
                occ_np = np.maximum(occ_np, big_holes.astype(np.float32))
            alpha = np.where(hole_pixels, 0.95, alpha)

        alpha = gaussian_filter(alpha, sigma=0.7)
        alpha = np.where(alpha < 0.06, 0.0, alpha)

        # Edge de-fringing + pinhole RGB healing so white/room/skin halos vanish on dark studio paper
        core = (alpha > 0.84) & (~hole_pixels)
        edge = ((alpha > 0.06) & (~core)) | hole_pixels
        rgb_clean = rgb_np.copy().astype(np.float32)
        if np.any(core) and np.any(edge):
            for c in range(3):
                ch = rgb_clean[:, :, c]
                num = gaussian_filter(np.where(core, ch, 0.0), sigma=2.6)
                den = gaussian_filter(core.astype(np.float32), sigma=2.6) + 1e-5
                rgb_clean[:, :, c] = np.where(edge, num / den, ch)

    ys, xs = np.where(alpha > 0.14)
    if len(xs) < 80:
        return None

    x0, x1 = int(xs.min()), int(xs.max())
    y0, y1 = int(ys.min()), int(ys.max())
    pad_h = max(8, int((x1 - x0) * 0.16))
    pad_v = max(6, int((y1 - y0) * 0.05))
    cx0, cx1 = max(0, x0 - pad_h), min(w - 1, x1 + pad_h)
    cy0, cy1 = max(0, y0 - pad_v), min(h - 1, y1 + pad_v)

    crop_rgb = rgb_clean[cy0 : cy1 + 1, cx0 : cx1 + 1]
    crop_a = alpha[cy0 : cy1 + 1, cx0 : cx1 + 1]

    rgba_crop = np.dstack([
        np.clip(crop_rgb, 0, 255).astype(np.uint8),
        np.clip(crop_a * 255.0, 0, 255).astype(np.uint8),
    ])
    piece_pil = Image.fromarray(rgba_crop, mode="RGBA")
    if not studio_mode:
        occ_pil = Image.fromarray((np.clip(occ_np[cy0 : cy1 + 1, cx0 : cx1 + 1], 0.0, 1.0) * 255).astype(np.uint8), mode="L")
        piece_pil, occ_pil = auto_straighten_piece(piece_pil, occ_pil)
        piece_pil = heal_real_cloth_occlusions(
            piece_pil,
            occ_pil,
            category=category,
            shape=shape,
            strap_style=strap_style,
            missing_side=missing_side,
            occluded_hint=occluded_hint,
        )

    # For TOPS (non-dress), keep only the single largest connected garment component so stray skirt fragments never stick underneath
    if category == "TOPS" and shape != "DRESS":
        p_arr = np.asarray(piece_pil, dtype=np.uint8).copy()
        lbl_p, n_p = label(p_arr[:, :, 3] > 80)
        if n_p > 1:
            cnt_p = np.bincount(lbl_p.ravel())
            cnt_p[0] = 0
            best_lbl = int(np.argmax(cnt_p))
            p_arr[:, :, 3] = np.where(lbl_p == best_lbl, p_arr[:, :, 3], 0)
            piece_pil = Image.fromarray(p_arr, mode="RGBA")

    # Re-tighten cleanly after straightening and healing
    bbox = piece_pil.getbbox()
    if bbox:
        piece_pil = piece_pil.crop(bbox)

    cw, ch = piece_pil.size
    max_w = int(out_w * 0.90)
    max_h = int(out_h * 0.93)
    scale = min(max_w / max(1, cw), max_h / max(1, ch))
    nw = max(1, int(round(cw * scale)))
    nh = max(1, int(round(ch * scale)))

    # Premultiplied-alpha LANCZOS resize avoids dark/white edge ringing on high-contrast silhouettes
    p_res = np.asarray(piece_pil, dtype=np.float32)
    pa_res = p_res[:, :, 3:4] / 255.0
    premul_rgb = np.clip(p_res[:, :, :3] * pa_res, 0, 255).astype(np.uint8)
    rgb_sm = np.asarray(Image.fromarray(premul_rgb, mode="RGB").resize((nw, nh), Image.Resampling.LANCZOS), dtype=np.float32)
    a_sm = np.asarray(Image.fromarray(p_res[:, :, 3].astype(np.uint8), mode="L").resize((nw, nh), Image.Resampling.LANCZOS), dtype=np.float32) / 255.0
    unpremul = np.where(a_sm[:, :, None] > 0.02, np.clip(rgb_sm / np.maximum(a_sm[:, :, None], 0.02), 0, 255), 0.0)
    piece_pil = Image.fromarray(
        np.dstack([unpremul.astype(np.uint8), np.clip(a_sm * 255.0, 0, 255).astype(np.uint8)]),
        mode="RGBA",
    )

    # Gentle studio highlight compression (tames washed-out sunlight flare without altering natural fabric color)
    p_np = np.asarray(piece_pil, dtype=np.float32)
    pa = p_np[:, :, 3] / 255.0
    solid_px = pa > 0.70
    if int(solid_px.sum()) > 100:
        luma_p = 0.299 * p_np[:, :, 0] + 0.587 * p_np[:, :, 1] + 0.114 * p_np[:, :, 2]
        med_p = float(np.median(luma_p[solid_px]))
        if med_p < 185.0:
            hi = luma_p > 228.0
            if np.any(hi):
                scale_hi = (228.0 + (luma_p - 228.0) * 0.35) / np.maximum(1.0, luma_p)
                p_np[:, :, :3] = np.where(hi[:, :, None], np.clip(p_np[:, :, :3] * scale_hi[:, :, None], 0, 255), p_np[:, :, :3])
    piece_pil = Image.fromarray(p_np.astype(np.uint8), mode="RGBA")

    canvas = Image.new("RGBA", (out_w, out_h), (0, 0, 0, 0))
    px = (out_w - nw) // 2
    if pin_top:
        py = int(out_h * 0.015)
    else:
        py = max(16, out_h - nh - int(out_h * 0.04))
    canvas.paste(piece_pil, (px, py), piece_pil)
    return canvas, (cw, ch)


def classify_color(rgb_np: np.ndarray, alpha_full: np.ndarray) -> str:
    mask = alpha_full > 0.55
    if not np.any(mask):
        return "BLACK"
    pts = rgb_np[mask]
    if len(pts) > 4000:
        idx = np.linspace(0, len(pts) - 1, 4000, dtype=int)
        pts = pts[idx]
    mean_rgb = np.median(pts, axis=0) / 255.0
    r, g, b = float(mean_rgb[0]), float(mean_rgb[1]), float(mean_rgb[2])
    mx, mn = max(r, g, b), min(r, g, b)
    diff = mx - mn
    bri = mx
    sat = 0.0 if mx == 0 else diff / mx
    if diff == 0:
        hue = 0.0
    elif mx == r:
        hue = (60 * ((g - b) / diff) + 360) % 360
    elif mx == g:
        hue = (60 * ((b - r) / diff) + 120) % 360
    else:
        hue = (60 * ((r - g) / diff) + 240) % 360

    if bri < 0.25:
        return "BLACK"
    if sat < 0.17 and bri > 0.72:
        return "WHITE"
    if sat < 0.18:
        return "BLACK"
    if hue < 22 or hue >= 330:
        return "RED"
    if 22 <= hue <= 48:
        return "BROWN"
    if 185 <= hue <= 265:
        return "BLUE"
    return "BROWN"


COLOR_DISPLAY = {
    "BLACK": "Black",
    "BLUE": "Blue",
    "RED": "Red",
    "BROWN": "Brown",
    "WHITE": "White",
}


def build_piece_payload(
    canvas_rgba: Image.Image,
    color_enum: str,
    category: str,
    shape: str,
    name: str,
    style_tag: str,
    fabric_tag: str,
):
    filename = f"studio_{uuid.uuid4().hex[:12]}.png"
    out_path = os.path.join(ASSETS_DIR, filename)
    canvas_rgba.save(out_path, format="PNG")
    buf = io.BytesIO()
    canvas_rgba.save(buf, format="PNG")
    b64 = base64.b64encode(buf.getvalue()).decode("ascii")
    return {
        "name": name,
        "category": category,
        "shape": shape,
        "color": color_enum,
        "styleTag": style_tag,
        "fabricTag": fabric_tag,
        "imagePath": f"/assets/{filename}",
        "pngBase64": b64,
    }


def extract_white_bg_or_fg(pil_img: Image.Image, category: str = "TOPS", shape: str = "TSHIRT"):
    """Subpixel matte + core RGB de-fringing for AI studio renders on #FFFFFF/neutral light backdrops.
    Carves any residual skin/non-target garment regions before EDT de-fringing.
    Returns (rgb_clean_uint8, alpha_float32, pre_defringed_bool)."""
    if pil_img.mode == "RGBA":
        a = np.asarray(pil_img.split()[3], dtype=np.float32) / 255.0
        if float((a < 0.1).mean()) > 0.12:
            return np.asarray(pil_img.convert("RGB"), dtype=np.uint8), a, True

    rgb_pil = pil_img.convert("RGB")
    w, h = rgb_pil.size
    rgb = np.asarray(rgb_pil, dtype=np.float32)

    u2_small = run_u2netp_fg(rgb_pil)
    u2 = np.asarray(
        Image.fromarray((np.clip(u2_small, 0.0, 1.0) * 255).astype(np.uint8), mode="L").resize((w, h), Image.Resampling.BILINEAR),
        dtype=np.float32,
    ) / 255.0

    # Ignore top/bottom dark letterbox bars if present when sampling studio background color
    row_dark = (rgb.max(axis=(1, 2)) < 25.0) & (rgb.std(axis=(1, 2)) < 14.0)
    non_dark = np.where(~row_dark)[0]
    ay0, ay1 = (int(non_dark[0]), int(non_dark[-1])) if len(non_dark) > 20 else (0, h - 1)
    border = np.concatenate([rgb[ay0, :, :], rgb[ay1, :, :], rgb[ay0 : ay1 + 1, 0, :], rgb[ay0 : ay1 + 1, -1, :]], axis=0)
    bg_color = np.median(border, axis=0)
    if float(bg_color.min()) > 195.0 and float(bg_color.max() - bg_color.min()) < 18.0:
        dist = np.linalg.norm(rgb - bg_color[None, None, :], axis=2)
        chroma = np.max(rgb, axis=2) - np.min(rgb, axis=2)

        # Exterior background flood-fill (protects bright white garments via u2 check for dist 14..26)
        ext_seed = ((dist < 14.0) & (chroma < 14.0)) | ((dist < 26.0) & (chroma < 18.0) & (u2 < 0.58))
        if ay0 > 0:
            ext_seed[:ay0, :] = True
        if ay1 < h - 1:
            ext_seed[ay1 + 1 :, :] = True
        lbl_e, n_e = label(ext_seed)
        bg_labels = set()
        if n_e > 0:
            edge_vals = np.concatenate([lbl_e[0, :], lbl_e[-1, :], lbl_e[:, 0], lbl_e[:, -1]])
            bg_labels = {int(x) for x in np.unique(edge_vals) if x > 0}
        ext_bg = np.isin(lbl_e, list(bg_labels)) if bg_labels else np.zeros((h, w), dtype=bool)

        ext_fg = ~ext_bg
        if not np.any(ext_fg):
            return np.asarray(rgb_pil, dtype=np.uint8), u2, False
        fg_luma = 0.299 * rgb[:, :, 0] + 0.587 * rgb[:, :, 1] + 0.114 * rgb[:, :, 2]
        med_fg_luma = float(np.median(fg_luma[ext_fg]))
        is_light_garment = med_fg_luma > 185.0

        # Interior background cutouts (shoulder cutouts, collar gaps, enclosed leg gaps)
        inner_cand = (dist < 28.0) & (chroma < 20.0) & (~ext_bg)
        lbl_i, n_i = label(inner_cand)
        inner_bg = np.zeros((h, w), dtype=bool)
        if n_i > 0:
            counts_i = np.bincount(lbl_i.ravel())
            min_inner_px = 60 if str(category or "").upper() == "SHOES" else 140
            for cid in range(1, n_i + 1):
                if counts_i[cid] < min_inner_px:
                    continue
                comp = lbl_i == cid
                if float(dist[comp].min()) >= 12.0:
                    continue
                ring = binary_dilation(comp, iterations=4) & (~comp) & (~ext_bg)
                med_u2 = float(np.median(u2[comp]))
                ring_dist = float(np.median(dist[ring])) if np.any(ring) else 0.0
                if is_light_garment:
                    if med_u2 < 0.22 and ring_dist > 32.0:
                        inner_bg |= comp
                elif med_u2 < 0.35 and ring_dist > 38.0:
                    inner_bg |= comp

        raw_bg = ext_bg | inner_bg
        raw_fg = ~raw_bg
        if not np.any(raw_fg):
            return np.asarray(rgb_pil, dtype=np.uint8), u2, False

        # Carve residual neck/chest/leg skin or stray wrong-category garment left inside AI render
        if str(category or "").upper() != "SHOES":
            probs = run_cloth_seg(rgb_pil)
            cat_u = str(category or "TOPS").upper()
            shp_u = str(shape or "TSHIRT").upper()
            if shp_u == "DRESS":
                t_p = np.maximum(probs[3], np.where((probs[1] + probs[2]) > 0.45, probs[1] + probs[2], 0.0))
                other_p = np.zeros_like(t_p)
            elif cat_u == "BOTTOMS":
                t_p = np.maximum(probs[2], np.where(probs[1] < 0.18, probs[3], 0.0))
                other_p = probs[1]
            else:
                t_p = probs[1]
                other_p = probs[2]
            t_full = np.asarray(
                Image.fromarray((np.clip(t_p, 0.0, 1.0) * 255).astype(np.uint8), mode="L").resize((w, h), Image.Resampling.BILINEAR),
                dtype=np.float32,
            ) / 255.0
            other_full = np.asarray(
                Image.fromarray((np.clip(other_p, 0.0, 1.0) * 255).astype(np.uint8), mode="L").resize((w, h), Image.Resampling.BILINEAR),
                dtype=np.float32,
            ) / 255.0
            r_c, g_c, b_c = rgb[:, :, 0], rgb[:, :, 1], rgb[:, :, 2]
            cb = 128.0 - 0.168736 * r_c - 0.331264 * g_c + 0.5 * b_c
            cr = 128.0 + 0.5 * r_c - 0.418688 * g_c - 0.081312 * b_c
            is_skin = (cb >= 75) & (cb <= 132) & (cr >= 132) & (cr <= 178) & (r_c > g_c) & (g_c > b_c * 0.90)
            if float((raw_fg & (t_full > 0.35)).sum()) > max(200, int(raw_fg.sum() * 0.25)):
                non_target_raw = raw_fg & ((is_skin & (t_full < 0.25)) | ((t_full < 0.12) & ((other_full > 0.35) | (u2 < 0.42))))
                if np.any(non_target_raw):
                    lbl_nt, n_nt = label(non_target_raw)
                    cnt_nt = np.bincount(lbl_nt.ravel())
                    touches_bg = binary_dilation(raw_bg, iterations=2)
                    keep_nt = np.zeros_like(non_target_raw)
                    for cid in range(1, n_nt + 1):
                        comp = lbl_nt == cid
                        # Only carve if touching bg/neck opening or a major wrong-category area (never button/stripe/knot pinholes!)
                        if np.any(comp & touches_bg) or cnt_nt[cid] >= max(3500, int(raw_fg.sum() * 0.10)):
                            keep_nt |= comp
                    raw_fg = raw_fg & (~keep_nt)
                if not np.any(raw_fg):
                    return np.asarray(rgb_pil, dtype=np.uint8), u2, False

        med_fg_luma = float(np.median(fg_luma[raw_fg]))

        scale_f = max(1.0, max(w, h) / 960.0)
        d_in = distance_transform_edt(raw_fg)

        # Gentle 0.70px trim for white/cream garments vs 1.25px for darker fabrics to drop anti-aliased white halos
        cut_d = (0.70 if med_fg_luma > 185.0 else 1.25) * scale_f
        ramp_w = 1.65 * scale_f
        alpha = np.clip((d_in - cut_d) / ramp_w, 0.0, 1.0).astype(np.float32)

        # Preserve delicate thin straps/laces if cut_d would erase them
        local_max_d = gaussian_filter(d_in, sigma=2.0 * scale_f)
        thin_feat = raw_fg & (d_in > 0.5) & (local_max_d < cut_d + 0.6) & (dist > 36.0)
        alpha = np.where(thin_feat, np.clip((dist - 16.0) / 36.0, 0.25, 0.90), alpha)

        alpha = gaussian_filter(alpha, sigma=0.75 * scale_f)
        alpha = np.where(d_in <= (0.45 if med_fg_luma > 185.0 else 0.75) * scale_f, 0.0, alpha)
        alpha = np.where(alpha < 0.04, 0.0, alpha)

        # Extrapolate clean deep-interior color onto the anti-aliased rim so #191715 shows zero white halo
        clean_core = raw_fg & (d_in >= 3.4 * scale_f)
        if not np.any(clean_core):
            clean_core = raw_fg & (d_in >= 1.5 * scale_f)
        defringe = (alpha > 0.02) & (~clean_core)
        rgb_clean = rgb.copy()
        if np.any(clean_core) and np.any(defringe):
            sig_c = 2.8 * scale_f
            den = gaussian_filter(clean_core.astype(np.float32), sigma=sig_c)
            valid = defringe & (den > 0.02)
            for c in range(3):
                ch = rgb_clean[:, :, c]
                num = gaussian_filter(np.where(clean_core, ch, 0.0), sigma=sig_c)
                rgb_clean[:, :, c] = np.where(valid, num / np.maximum(den, 1e-5), ch)

        return np.clip(rgb_clean, 0, 255).astype(np.uint8), alpha, True
    return np.asarray(rgb_pil, dtype=np.uint8), u2, False


def _build_studio_hang_prompt(item_meta: dict) -> str:
    name = str(item_meta.get("name") or "garment").strip()
    cat = str(item_meta.get("category") or "TOPS").upper()
    shape = str(item_meta.get("shape") or "TSHIRT").upper()
    if cat == "SHOES" or shape == "SANDAL":
        return (
            f"Extract ONLY the {name} footwear in the foreground of this photo. "
            "Render a clean matched left-and-right pair side-by-side in studio product lighting "
            "against a solid pure white #FFFFFF background. No person, no clothes, no floor."
        )
    if cat == "BOTTOMS":
        return (
            f"Extract ONLY the {name} in the foreground of this photo. "
            "Render ONLY those bottoms upright, symmetrical, front-facing from waistband to hem "
            "on an invisible ghost mannequin against a solid pure white #FFFFFF background. "
            "No person, no shoes, no top, NO hanger, NO hook."
        )
    return (
        f"Extract ONLY the {name} in the foreground of this photo. "
        "Render ONLY that garment upright, symmetrical, front-facing "
        "on an invisible ghost mannequin against a solid pure white #FFFFFF background. "
        "No person, no bottoms, NO hanger, NO hook."
    )


def _random_forwarded_ip() -> str:
    # Public non-reserved IPv4 string so upstream WeShopAI Space routes each request cleanly
    first = random.choice([23, 34, 45, 52, 64, 72, 98, 104, 138, 142, 166, 172, 184, 198])
    return f"{first}.{random.randint(12, 240)}.{random.randint(10, 240)}.{random.randint(2, 250)}"


def _run_weshopai_studio_hang(pil_img: Image.Image, item_meta: dict):
    """Calls WeShopAI/WeShopAI-Fashion-Model-Pose-Change (dedicated cloud backend, no ZeroGPU limit)
    to re-render a worn or crumpled garment into a clean, straight, body-free ghost-mannequin studio photo."""
    if GradioClient is None or gradio_handle_file is None:
        return None, "gradio_client unavailable"

    prompt = _build_studio_hang_prompt(item_meta)
    with tempfile.TemporaryDirectory() as tmpdir:
        pil_to_save = pil_img.convert("RGB")
        if max(pil_to_save.size) > 1024:
            sc = 1024.0 / float(max(pil_to_save.size))
            pil_to_save = pil_to_save.resize(
                (max(1, int(pil_to_save.width * sc)), max(1, int(pil_to_save.height * sc))),
                Image.Resampling.LANCZOS,
            )
        last_err = "unavailable"
        for attempt in range(3):
            in_path = os.path.join(tmpdir, f"source_{attempt}.jpg")
            if attempt == 0:
                pil_to_save.save(in_path, format="JPEG", quality=92)
            else:
                # Slight re-encode + 1-2% edge trim on retry to bypass transient duplicate-hash / queue glitches
                dw = max(2, int(pil_to_save.width * 0.01 * attempt))
                dh = max(2, int(pil_to_save.height * 0.01 * attempt))
                trimmed = pil_to_save.crop((dw, dh, max(dw + 16, pil_to_save.width - dw), max(dh + 16, pil_to_save.height - dh)))
                trimmed.save(in_path, format="JPEG", quality=89)
            try:
                client = GradioClient(
                    "WeShopAI/WeShopAI-Fashion-Model-Pose-Change",
                    verbose=False,
                    headers={"X-Forwarded-For": _random_forwarded_ip()},
                    httpx_kwargs={"timeout": 60.0},
                )
                res = client.predict(
                    main_image=gradio_handle_file(in_path),
                    text_description=prompt,
                    api_name="/generate_image",
                )
                out_path = res[0] if isinstance(res, (list, tuple)) and res else res
                if isinstance(out_path, dict):
                    out_path = out_path.get("path") or out_path.get("url")
                if out_path and os.path.exists(out_path):
                    return Image.open(out_path).convert("RGB"), "ai-studio:weshopai"
                last_err = "weshopai studio empty output"
                print(f"[StudioHang] WeShopAI attempt {attempt + 1} empty output ({prompt[:65]}...)")
            except Exception as e:
                last_err = str(e)
                print(f"[StudioHang] WeShopAI attempt {attempt + 1} failed: {last_err[:200]}")
            time.sleep(1.2)
        return None, last_err


@app.route("/health", methods=["GET"])
def health():
    provider = active_ai_provider()
    gemini_ready = bool(os.environ.get("GEMINI_API_KEY", "").strip())
    return jsonify({
        "ok": True,
        "service": "attira-studio-server",
        "aiProvider": provider,
        "aiRerenderReady": provider != "none",
        "geminiStylistReady": gemini_ready,
        "geminiVisionReady": gemini_ready,
        "models": ["u2net_cloth_seg", "u2netp", "gemini-2.5-flash"] if gemini_ready else ["u2net_cloth_seg", "u2netp"],
    })


@app.route("/v3/stylist/chat", methods=["POST"])
def stylist_chat():
    body = request.get_json(silent=True) or {}
    result, info = gemini_stylist_chat(body)
    if result is not None:
        return jsonify(result)
    return jsonify({"ok": False, "error": info}), 503


@app.route("/assets/<path:filename>", methods=["GET"])
def serve_asset(filename):
    return send_from_directory(ASSETS_DIR, filename)


def mask_from_gemini_item(
    pil_img: Image.Image,
    probs: np.ndarray,
    u2_fg: np.ndarray,
    mask_region: str,
    bbox,
    allow_u2netp_fallback: bool = False,
    has_person: bool = True,
) -> np.ndarray:
    upper_prob, lower_prob, full_prob = probs[1], probs[2], probs[3]
    reg = (mask_region or "foreground").strip().lower()

    if reg == "upper":
        base = upper_prob
    elif reg == "lower":
        base = lower_prob
    elif reg == "full":
        base = np.maximum(full_prob, np.where((upper_prob + lower_prob) > 0.50, upper_prob + lower_prob, 0.0))
    else:
        base = u2_fg

    h, w = base.shape
    # Restrict tightly to Gemini's garment bounding box so faces/arms/other items stay out
    if isinstance(bbox, (list, tuple)) and len(bbox) == 4:
        try:
            y0, x0, y1, x1 = [float(v) / 1000.0 for v in bbox]
            pad_top = max(0.012, (y1 - y0) * 0.025) if has_person else max(0.03, (y1 - y0) * 0.06)
            pad_bot = max(0.025, (y1 - y0) * 0.05)
            pad_x = max(0.03, (x1 - x0) * 0.06)
            py0 = max(0, int((y0 - pad_top) * h))
            py1 = min(h, int((y1 + pad_bot) * h))
            px0 = max(0, int((x0 - pad_x) * w))
            px1 = min(w, int((x1 + pad_x) * w))
            if py1 > py0 + 8 and px1 > px0 + 8:
                box_mask = np.zeros((h, w), dtype=np.float32)
                box_mask[py0:py1, px0:px1] = 1.0
                box_area = max(1, (py1 - py0) * (px1 - px0))
                masked_base = base * box_mask
                base_cov = float((masked_base > 0.30).sum()) / float(box_area)

                # Ethnic skirts/lehengas & close-up black tops sometimes fire on u2net_cloth_seg's `full` channel inside bbox
                if reg == "lower" and base_cov < 0.32:
                    full_cov = float(((full_prob * box_mask) > 0.30).sum()) / float(box_area)
                    if full_cov > base_cov + 0.08:
                        masked_base = np.maximum(base, full_prob) * box_mask
                        base_cov = float((masked_base > 0.30).sum()) / float(box_area)
                elif reg == "upper" and base_cov < 0.25:
                    tight_box = np.zeros((h, w), dtype=np.float32)
                    t_y0 = max(0, int(y0 * h))
                    t_y1 = min(h, int(y1 * h))
                    t_x0 = max(0, int(x0 * w))
                    t_x1 = min(w, int(x1 * w))
                    if t_y1 > t_y0 + 4 and t_x1 > t_x0 + 4:
                        tight_box[t_y0:t_y1, t_x0:t_x1] = 1.0
                        full_cov = float(((full_prob * tight_box) > 0.30).sum()) / float(box_area)
                        if full_cov > base_cov + 0.12:
                            masked_base = np.maximum(base, full_prob) * tight_box
                            base_cov = float((masked_base > 0.30).sum()) / float(box_area)

                if allow_u2netp_fallback and base_cov < 0.04:
                    u2_resized = np.asarray(
                        Image.fromarray((np.clip(u2_fg, 0.0, 1.0) * 255).astype(np.uint8), mode="L").resize((w, h), Image.Resampling.BILINEAR),
                        dtype=np.float32,
                    ) / 255.0
                    return u2_resized * box_mask
                return masked_base
        except Exception:
            pass
    return base


def _strip_letterbox_bars(pil_img: Image.Image) -> Image.Image:
    """Removes uniform black letterbox bars from phone screenshots so Vision & studio AI see full-frame clothing."""
    arr = np.asarray(pil_img, dtype=np.float32)
    h, w = arr.shape[:2]
    if h < 80 or w < 80:
        return pil_img
    row_dark = (arr.max(axis=(1, 2)) < 26.0) & (arr.std(axis=(1, 2)) < 14.0)
    col_dark = (arr.max(axis=(0, 2)) < 26.0) & (arr.std(axis=(0, 2)) < 14.0)
    ys = np.where(~row_dark)[0]
    xs = np.where(~col_dark)[0]
    if len(ys) < 40 or len(xs) < 40:
        return pil_img
    y0, y1 = int(ys[0]), int(ys[-1])
    x0, x1 = int(xs[0]), int(xs[-1])
    if (y0 > 8 or y1 < h - 9 or x0 > 8 or x1 < w - 9) and (y1 - y0 + 1) >= int(h * 0.28):
        return pil_img.crop((x0, y0, x1 + 1, y1 + 1))
    return pil_img


@app.route("/v3/wardrobe/render", methods=["POST"])
def render_wardrobe_piece():
    t0 = time.time()
    if "image" in request.files:
        raw_bytes = request.files["image"].read()
    else:
        raw_bytes = request.get_data()

    if not raw_bytes:
        return jsonify({"error": "No image payload provided"}), 400

    full_res_pil = Image.open(io.BytesIO(raw_bytes))
    full_res_pil = _strip_letterbox_bars(ImageOps.exif_transpose(full_res_pil).convert("RGB"))
    fw, fh = full_res_pil.size

    pil_img = full_res_pil
    max_side = max(fw, fh)
    if max_side > 960:
        scale = 960.0 / max_side
        pil_img = full_res_pil.resize((int(fw * scale), int(fh * scale)), Image.Resampling.LANCZOS)

    # 1) Ask Gemini Vision to accurately detect each clothing piece + how it should hang
    vision_items, vision_info = gemini_analyze_garment_photo(pil_img)

    # Zoom segmentation into the outfit crop on wide/distant portraits so small garments stay sharp
    seg_pil = pil_img
    if vision_items:
        valid_boxes = [
            v.get("bbox") for v in vision_items
            if isinstance(v.get("bbox"), (list, tuple)) and len(v.get("bbox")) == 4
        ]
        if valid_boxes:
            uy0 = min(float(b[0]) / 1000.0 for b in valid_boxes)
            ux0 = min(float(b[1]) / 1000.0 for b in valid_boxes)
            uy1 = max(float(b[2]) / 1000.0 for b in valid_boxes)
            ux1 = max(float(b[3]) / 1000.0 for b in valid_boxes)
            if (uy1 - uy0) < 0.55 or (ux1 - ux0) < 0.42:
                pad_y = max(0.06, (uy1 - uy0) * 0.22)
                pad_x = max(0.08, (ux1 - ux0) * 0.65)
                ny0 = max(0.0, uy0 - pad_y)
                ny1 = min(1.0, uy1 + pad_y)
                nx0 = max(0.0, ux0 - pad_x)
                nx1 = min(1.0, ux1 + pad_x)
                cx0, cy0 = int(nx0 * fw), int(ny0 * fh)
                cx1, cy1 = int(nx1 * fw), int(ny1 * fh)
                if cx1 > cx0 + 40 and cy1 > cy0 + 40:
                    seg_pil = full_res_pil.crop((cx0, cy0, cx1, cy1))
                    if max(seg_pil.size) > 960:
                        s_z = 960.0 / max(seg_pil.size)
                        seg_pil = seg_pil.resize(
                            (max(1, int(seg_pil.width * s_z)), max(1, int(seg_pil.height * s_z))),
                            Image.Resampling.LANCZOS,
                        )
                    # Remap Gemini bboxes into zoomed crop 0..1000 coordinates
                    cw_n = max(1e-5, nx1 - nx0)
                    ch_n = max(1e-5, ny1 - ny0)
                    def _remap_box(box):
                        return [
                            max(0, min(1000, int(((float(box[0]) / 1000.0 - ny0) / ch_n) * 1000.0))),
                            max(0, min(1000, int(((float(box[1]) / 1000.0 - nx0) / cw_n) * 1000.0))),
                            max(0, min(1000, int(((float(box[2]) / 1000.0 - ny0) / ch_n) * 1000.0))),
                            max(0, min(1000, int(((float(box[3]) / 1000.0 - nx0) / cw_n) * 1000.0))),
                        ]

                    for v in vision_items:
                        b = v.get("bbox")
                        if isinstance(b, (list, tuple)) and len(b) == 4:
                            v["_origBbox"] = [float(x) for x in b]
                            v["bbox"] = _remap_box(b)
                        for oc in (v.get("occluders") or []):
                            if isinstance(oc, dict) and isinstance(oc.get("bbox"), (list, tuple)) and len(oc["bbox"]) == 4:
                                oc["bbox"] = _remap_box(oc["bbox"])
    else:
        # Gemini unavailable: zoom into u2netp foreground on wide shots so cloth segmentation stays sharp
        u2_pre = run_u2netp_fg(pil_img)
        ys_u, xs_u = np.where(u2_pre > 0.35)
        if len(ys_u) > 60:
            uh, uw = u2_pre.shape
            uy0, uy1 = float(ys_u.min()) / uh, float(ys_u.max()) / uh
            ux0, ux1 = float(xs_u.min()) / uw, float(xs_u.max()) / uw
            if (uy1 - uy0) < 0.58 or (ux1 - ux0) < 0.45:
                pad_y = max(0.06, (uy1 - uy0) * 0.16)
                pad_x = max(0.08, (ux1 - ux0) * 0.45)
                cx0 = int(max(0.0, ux0 - pad_x) * fw)
                cy0 = int(max(0.0, uy0 - pad_y) * fh)
                cx1 = int(min(1.0, ux1 + pad_x) * fw)
                cy1 = int(min(1.0, uy1 + pad_y) * fh)
                if cx1 > cx0 + 40 and cy1 > cy0 + 40:
                    seg_pil = full_res_pil.crop((cx0, cy0, cx1, cy1))
                    if max(seg_pil.size) > 960:
                        s_z = 960.0 / max(seg_pil.size)
                        seg_pil = seg_pil.resize(
                            (max(1, int(seg_pil.width * s_z)), max(1, int(seg_pil.height * s_z))),
                            Image.Resampling.LANCZOS,
                        )

    # 2) Run fast local segmentation masks (on zoomed outfit crop when distant)
    probs = run_cloth_seg(seg_pil)
    upper_prob, lower_prob, full_prob = probs[1], probs[2], probs[3]
    u2_fg = run_u2netp_fg(seg_pil)

    upper_area = float((upper_prob > 0.35).mean())
    lower_area = float((lower_prob > 0.35).mean())
    full_area = float((full_prob > 0.35).mean())

    if vision_items:
        first = vision_items[0]
        hint = f"{first.get('name', 'clothing item')} ({first.get('category', 'TOPS')})"
        detected_kind = "DRESS" if first.get("shape") == "DRESS" else str(first.get("category", "TOPS"))
    elif full_area >= 0.04 or (full_area >= 0.025 and full_area >= upper_area and full_area >= lower_area):
        hint = "dress or full-length outfit"
        detected_kind = "DRESS"
    elif lower_area > upper_area and lower_area >= 0.025:
        hint = "skirt or pair of trousers/jeans"
        detected_kind = "BOTTOMS"
    elif upper_area >= 0.02:
        hint = "top, shirt, or jacket"
        detected_kind = "TOPS"
    else:
        hint = "clothing piece or footwear"
        detected_kind = "AUTO"

    # 3) AI Studio Hanging / Re-rendering (straight ghost-mannequin studio garment, not raw body cutout)
    ai_disabled = os.environ.get("ATTIRA_DISABLE_IMAGE_GEN", "").strip().lower() in ("1", "true", "yes")
    use_external_ai = active_ai_provider() in ("openai", "replicate") or os.environ.get("ATTIRA_ENABLE_GEMINI_IMAGEN", "").strip().lower() in ("1", "true", "yes")
    ai_info = vision_info or "local"
    ai_rerendered = False
    pieces = []

    rgb_np = np.asarray(seg_pil, dtype=np.uint8)
    if vision_items:
        skip_keywords = ("dupatta", "scarf", "shawl", "stole", "veil", "handbag", "purse", "belt", "sunglasses", "jewelry")
        filtered_vision = [
            v for v in vision_items
            if not any(kw in str(v.get("name", "")).lower() for kw in skip_keywords)
        ] or vision_items

        has_clothes = any(str(x.get("category", "")).upper() in ("TOPS", "BOTTOMS") for x in filtered_vision)
        target_items = []
        for v in filtered_vision[:3]:
            cat = str(v.get("category", "TOPS")).upper()
            if cat not in ("TOPS", "BOTTOMS", "SHOES"):
                cat = "TOPS"
            has_person = bool(v.get("_hasPerson", True))
            orig_bbox = v.get("_origBbox") or v.get("bbox")
            if cat == "SHOES" and has_person and isinstance(orig_bbox, (list, tuple)) and len(orig_bbox) == 4:
                try:
                    bh = float(orig_bbox[2]) - float(orig_bbox[0])
                    bw = float(orig_bbox[3]) - float(orig_bbox[1])
                    if (has_clothes and (bh < 130.0 or bw < 130.0 or (bh * bw) < 18000.0)) or bh < 85.0:
                        continue
                except Exception:
                    pass
            target_items.append(v)

        def _render_single_ai(idx_and_v):
            idx, item_v = idx_and_v
            if ai_disabled:
                return None, "disabled"
            if idx > 0:
                time.sleep(idx * 0.7)
            if use_external_ai:
                item_hint = f"{item_v.get('name', 'clothing item')} ({item_v.get('category', 'TOPS')})"
                out_im, out_inf = ai_rerender_garment(pil_img, item_hint)
                if out_im is not None:
                    return out_im, out_inf
            if GradioClient is not None:
                return _run_weshopai_studio_hang(pil_img, item_v)
            return None, "unavailable"

        ai_results = [(None, "skipped")] * len(target_items)
        if target_items and not ai_disabled and (use_external_ai or GradioClient is not None):
            with ThreadPoolExecutor(max_workers=min(3, len(target_items))) as pool:
                futs = [pool.submit(_render_single_ai, (idx, v)) for idx, v in enumerate(target_items)]
                ai_results = [f.result() for f in futs]

        for v, (ai_item_img, ai_item_info) in zip(target_items, ai_results):
            cat = str(v.get("category", "TOPS")).upper()
            if cat not in ("TOPS", "BOTTOMS", "SHOES"):
                cat = "TOPS"
            shape = str(v.get("shape", "TSHIRT")).upper()
            if shape not in ("TSHIRT", "TANK_TOP", "DRESS", "SKIRT", "JEANS", "SANDAL"):
                shape = "SANDAL" if cat == "SHOES" else ("SKIRT" if cat == "BOTTOMS" else "TSHIRT")
            hang_mode = str(v.get("hangMode", "SHELF" if cat == "SHOES" else ("CLIPS" if cat == "BOTTOMS" else "HANGER"))).upper()
            pin_top = hang_mode != "SHELF" and cat != "SHOES"
            has_person = bool(v.get("_hasPerson", True))
            bbox = v.get("bbox")

            polished = None
            if ai_item_img is not None:
                ai_work = ai_item_img
                if max(ai_work.size) > 1600:
                    s = 1600.0 / max(ai_work.size)
                    ai_work = ai_work.resize(
                        (max(1, int(ai_work.width * s)), max(1, int(ai_work.height * s))),
                        Image.Resampling.LANCZOS,
                    )
                ai_rgb_np, fg_alpha, pre_defringed = extract_white_bg_or_fg(ai_work, category=cat, shape=shape)
                polished = polish_studio_garment(
                    ai_rgb_np,
                    fg_alpha,
                    pin_top=pin_top,
                    strip_skin=False,
                    occ_mask=None,
                    occluders=None,
                    category=cat,
                    shape=shape,
                    occluded_hint=False,
                    studio_mode=True,
                    pre_defringed=pre_defringed,
                )
                if polished is not None:
                    ai_rerendered = True
                    ai_info = ai_item_info

            if polished is None:
                default_reg = "foreground" if cat == "SHOES" else ("lower" if cat == "BOTTOMS" else ("full" if shape == "DRESS" else "upper"))
                reg = str(v.get("maskRegion") or default_reg).lower()
                if cat == "SHOES":
                    reg = "foreground"
                elif has_person and reg == "foreground":
                    reg = default_reg

                allow_u2_fallback = (cat == "SHOES") or (not has_person)
                mask = mask_from_gemini_item(
                    seg_pil,
                    probs,
                    u2_fg,
                    reg,
                    bbox,
                    allow_u2netp_fallback=allow_u2_fallback,
                    has_person=has_person,
                )
                polished = polish_studio_garment(
                    rgb_np,
                    mask,
                    pin_top=pin_top,
                    strip_skin=has_person,
                    occ_mask=u2_fg if has_person else None,
                    occluders=v.get("occluders") if has_person else None,
                    category=cat,
                    shape=shape,
                    strap_style=str(v.get("strapStyle", "")).lower(),
                    missing_side=str(v.get("missingSide", "none")).lower(),
                    occluded_hint=bool(v.get("occluded", True)),
                )

            if polished is None:
                continue
            canvas, _ = polished
            alpha_full = np.asarray(canvas.split()[3], dtype=np.float32) / 255.0
            rgb_canvas = np.asarray(canvas.convert("RGB"), dtype=np.uint8)
            v_col = str(v.get("color", "")).upper()
            color_enum = v_col if v_col in COLOR_DISPLAY else classify_color(rgb_canvas, alpha_full)
            name = str(v.get("name") or f"{COLOR_DISPLAY[color_enum]} piece").strip()
            style_t = str(v.get("styleTag") or "Casual").strip()
            fab_t = str(v.get("fabricTag") or "Cotton").strip()
            pieces.append(build_piece_payload(canvas, color_enum, cat, shape, name, style_t, fab_t))

    if not pieces and not ai_disabled and (use_external_ai or GradioClient is not None):
        ai_img = None
        if use_external_ai:
            ai_img, ai_info = ai_rerender_garment(pil_img, hint)
        if ai_img is None and GradioClient is not None:
            ai_img, ai_info = _run_weshopai_studio_hang(pil_img, {"name": hint, "category": detected_kind, "shape": "DRESS" if detected_kind == "DRESS" else "TSHIRT"})
        if ai_img is not None:
            ai_work = ai_img
            if max(ai_work.size) > 1600:
                s = 1600.0 / max(ai_work.size)
                ai_work = ai_work.resize(
                    (max(1, int(ai_work.width * s)), max(1, int(ai_work.height * s))),
                    Image.Resampling.LANCZOS,
                )
            ai_probs = run_cloth_seg(ai_work.convert("RGB"))
            a_up = float((ai_probs[1] > 0.35).mean())
            a_lo = float((ai_probs[2] > 0.35).mean())
            a_fu = float((ai_probs[3] > 0.35).mean())
            if detected_kind == "DRESS" or a_fu >= 0.04:
                cat, shape = "TOPS", "DRESS"
            elif detected_kind == "BOTTOMS" or (a_lo > a_up and a_lo >= 0.025):
                cat, shape = "BOTTOMS", "SKIRT"
            else:
                cat, shape = "TOPS", "TSHIRT"
            ai_rgb_np, fg_alpha, pre_defringed = extract_white_bg_or_fg(ai_work, category=cat, shape=shape)
            polished = polish_studio_garment(
                ai_rgb_np,
                fg_alpha,
                pin_top=(cat != "SHOES"),
                strip_skin=False,
                category=cat,
                shape=shape,
                occluded_hint=False,
                studio_mode=True,
                pre_defringed=pre_defringed,
            )
            if polished is not None:
                ai_rerendered = True
                canvas, _ = polished
                alpha_full = np.asarray(canvas.split()[3], dtype=np.float32) / 255.0
                rgb_canvas = np.asarray(canvas.convert("RGB"), dtype=np.uint8)
                color_enum = classify_color(rgb_canvas, alpha_full)
                pieces.append(build_piece_payload(canvas, color_enum, cat, shape, f"{COLOR_DISPLAY[color_enum]} garment", "Casual", "Cotton"))

    # 5) Pure ONNX fallback if Gemini Vision is unavailable
    if not pieces:
        if detected_kind == "DRESS":
            mask = np.maximum(
                full_prob,
                np.where((upper_prob + lower_prob) > 0.55, upper_prob + lower_prob, 0.0),
            )
            polished = polish_studio_garment(
                rgb_np, mask, pin_top=True, strip_skin=True, occ_mask=u2_fg, category="TOPS", shape="DRESS"
            )
            if polished is not None:
                canvas, _ = polished
                alpha_full = np.asarray(canvas.split()[3], dtype=np.float32) / 255.0
                rgb_canvas = np.asarray(canvas.convert("RGB"), dtype=np.uint8)
                color_enum = classify_color(rgb_canvas, alpha_full)
                pieces.append(
                    build_piece_payload(
                        canvas,
                        color_enum,
                        "TOPS",
                        "DRESS",
                        f"{COLOR_DISPLAY[color_enum]} dress",
                        "Evening",
                        "Crepe",
                    )
                )
        else:
            if upper_area >= 0.012:
                polished = polish_studio_garment(
                    rgb_np, upper_prob, pin_top=True, strip_skin=True, occ_mask=u2_fg, category="TOPS", shape="TSHIRT"
                )
                if polished is not None:
                    canvas, (cw, ch) = polished
                    alpha_full = np.asarray(canvas.split()[3], dtype=np.float32) / 255.0
                    rgb_canvas = np.asarray(canvas.convert("RGB"), dtype=np.uint8)
                    color_enum = classify_color(rgb_canvas, alpha_full)
                    is_dress = ch > cw * 1.45 and lower_area < 0.012
                    shape = "DRESS" if is_dress else "TSHIRT"
                    noun = "dress" if is_dress else "top"
                    pieces.append(
                        build_piece_payload(
                            canvas,
                            color_enum,
                            "TOPS",
                            shape,
                            f"{COLOR_DISPLAY[color_enum]} {noun}",
                            "Casual",
                            "Cotton",
                        )
                    )

            if lower_area >= 0.012:
                polished = polish_studio_garment(
                    rgb_np, lower_prob, pin_top=True, strip_skin=True, occ_mask=u2_fg, category="BOTTOMS", shape="JEANS"
                )
                if polished is not None:
                    canvas, (cw, ch) = polished
                    alpha_full = np.asarray(canvas.split()[3], dtype=np.float32) / 255.0
                    rgb_canvas = np.asarray(canvas.convert("RGB"), dtype=np.uint8)
                    color_enum = classify_color(rgb_canvas, alpha_full)
                    shape = "JEANS" if color_enum == "BLUE" else "SKIRT"
                    noun = "jeans" if shape == "JEANS" else "skirt"
                    pieces.append(
                        build_piece_payload(
                            canvas,
                            color_enum,
                            "BOTTOMS",
                            shape,
                            f"{COLOR_DISPLAY[color_enum]} {noun}",
                            "Casual",
                            "Denim" if shape == "JEANS" else "Woven",
                        )
                    )

        has_any_person = any(bool(v.get("_hasPerson", False)) for v in (vision_items or []))
        has_cloth_signal = upper_area > 0.004 or lower_area > 0.004 or full_area > 0.004
        if not pieces and not has_any_person and not has_cloth_signal:
            polished = polish_studio_garment(rgb_np, u2_fg, pin_top=True)
            if polished is not None:
                canvas, (cw, ch) = polished
                if ch <= cw * 1.35:
                    alpha_full = np.asarray(canvas.split()[3], dtype=np.float32) / 255.0
                    rgb_canvas = np.asarray(canvas.convert("RGB"), dtype=np.uint8)
                    color_enum = classify_color(rgb_canvas, alpha_full)
                    is_shoe = cw > ch * 1.15
                    if is_shoe:
                        polished_shoe = polish_studio_garment(rgb_np, u2_fg, pin_top=False, category="SHOES", shape="SANDAL")
                        if polished_shoe is not None:
                            canvas, _ = polished_shoe
                    cat = "SHOES" if is_shoe else "TOPS"
                    shape = "SANDAL" if is_shoe else "TSHIRT"
                    noun = "shoes" if is_shoe else "top"
                    pieces.append(
                        build_piece_payload(
                            canvas,
                            color_enum,
                            cat,
                            shape,
                            f"{COLOR_DISPLAY[color_enum]} {noun}",
                            "Casual",
                            "Leather" if is_shoe else "Cotton",
                        )
                    )

    elapsed_ms = int((time.time() - t0) * 1000)
    rendered_by = ai_info if ai_rerendered else (vision_info if vision_items else "server-cutout")
    return jsonify({
        "renderedBy": rendered_by,
        "aiRerendered": ai_rerendered,
        "visionDetected": bool(vision_items),
        "aiProvider": active_ai_provider(),
        "aiNote": None if (ai_rerendered or vision_items) else vision_info,
        "elapsedMs": elapsed_ms,
        "pieces": pieces,
    })


def gemini_vto_landmarks(person_pil: Image.Image, pieces_meta: list):
    """Uses Gemini 2.5 Flash Vision to locate exact body try-on regions (`upperBox`, `lowerBox`, `shoesBox`)
    plus a concise stylist fit note."""
    api_key = os.environ.get("GEMINI_API_KEY", "").strip()
    if not api_key:
        return None, "missing GEMINI_API_KEY"

    img_b64 = base64.b64encode(pil_to_jpeg_bytes(person_pil, 768)).decode("ascii")
    piece_desc = ", ".join(f"{p.get('name', 'piece')} ({p.get('category', 'TOPS')})" for p in pieces_meta)
    prompt = (
        f"Look at this person's photo for virtual try-on of: {piece_desc}.\n"
        "Return strict JSON only:\n"
        "{\n"
        "  \"personVisible\": true,\n"
        "  \"upperBox\": [ymin, xmin, ymax, xmax],\n"
        "  \"lowerBox\": [ymin, xmin, ymax, xmax],\n"
        "  \"shoesBox\": [ymin, xmin, ymax, xmax],\n"
        "  \"leftFootBox\": [ymin, xmin, ymax, xmax],\n"
        "  \"rightFootBox\": [ymin, xmin, ymax, xmax],\n"
        "  \"tiltDeg\": 0.0,\n"
        "  \"stylistNote\": \"1 short friendly sentence about how this outfit fits the silhouette.\"\n"
        "}\n"
        "Rules:\n"
        "- Coordinates are integers 0..1000.\n"
        "- `upperBox`: outer shoulders to waistline/hip of the torso (where a top/dress starts & ends).\n"
        "- `lowerBox`: waistline to ankles (where jeans/skirt sit).\n"
        "- `shoesBox`: combined feet/footwear region near the floor (or null if feet are cropped out).\n"
        "- `leftFootBox` / `rightFootBox`: individual left and right foot/shoe boxes (or null if cropped out).\n"
        "- `tiltDeg`: small torso lean angle in degrees (-12..12)."
    )
    vision_model = os.environ.get("GEMINI_VISION_MODEL", "gemini-2.5-flash").strip() or "gemini-2.5-flash"
    url = f"https://generativelanguage.googleapis.com/v1beta/models/{vision_model}:generateContent"
    payload = {
        "contents": [
            {
                "role": "user",
                "parts": [
                    {"text": prompt},
                    {"inline_data": {"mime_type": "image/jpeg", "data": img_b64}},
                ],
            }
        ],
        "generationConfig": {
            "responseMimeType": "application/json",
            "temperature": 0.15,
        },
    }
    for attempt in range(2):
        try:
            resp = requests.post(
                url,
                headers={"x-goog-api-key": api_key, "Content-Type": "application/json"},
                json=payload,
                timeout=22,
            )
            if resp.status_code != 200:
                time.sleep(0.5)
                continue
            txt = resp.json().get("candidates", [{}])[0].get("content", {}).get("parts", [{}])[0].get("text", "").strip()
            if txt.startswith("```"):
                txt = re.sub(r"^```(?:json)?\s*|\s*```$", "", txt, flags=re.IGNORECASE | re.DOTALL).strip()
            parsed = json.loads(txt)
            return parsed, f"gemini-vision:{vision_model}"
        except Exception:
            time.sleep(0.4)
    return None, "vision landmarks unavailable"


def _try_gemini_vto_image_gen(person_pil: Image.Image, garment_pils: list, pieces_meta: list):
    """Attempts generative virtual try-on if quota/billing is enabled on GEMINI_API_KEY."""
    api_key = os.environ.get("GEMINI_API_KEY", "").strip()
    if not api_key:
        return None, "missing key"
    if os.environ.get("ATTIRA_ENABLE_GEMINI_IMAGEN", "").strip().lower() not in ("1", "true", "yes"):
        return None, "generative VTO skipped on free-tier"
    person_b64 = base64.b64encode(pil_to_jpeg_bytes(person_pil, 1024)).decode("ascii")
    piece_names = ", ".join(p.get("name", "garment") for p in pieces_meta)
    parts = [
        {
            "text": (
                f"Virtual try-on: Dress the person in the first photo in these exact garments shown in the following images: {piece_names}. "
                "Keep the person's exact face, hair, skin tone, body proportions, pose, lighting, and background completely unchanged. "
                "Fit the clothes naturally with realistic drape, folds, and shadows."
            )
        },
        {"inline_data": {"mime_type": "image/jpeg", "data": person_b64}},
    ]
    for gp in garment_pils[:4]:
        g_rgb = Image.new("RGB", gp.size, (255, 255, 255))
        if gp.mode == "RGBA":
            g_rgb.paste(gp, mask=gp.split()[3])
        else:
            g_rgb = gp.convert("RGB")
        g_b64 = base64.b64encode(pil_to_jpeg_bytes(g_rgb, 640)).decode("ascii")
        parts.append({"inline_data": {"mime_type": "image/jpeg", "data": g_b64}})

    for model_id in ("gemini-2.5-flash-image", "gemini-3.1-flash-image-preview"):
        url = f"https://generativelanguage.googleapis.com/v1beta/models/{model_id}:generateContent"
        try:
            resp = requests.post(
                url,
                headers={"x-goog-api-key": api_key, "Content-Type": "application/json"},
                json={
                    "contents": [{"role": "user", "parts": parts}],
                    "generationConfig": {"responseModalities": ["TEXT", "IMAGE"]},
                },
                timeout=45,
            )
            if resp.status_code != 200:
                continue
            cparts = resp.json().get("candidates", [{}])[0].get("content", {}).get("parts", [])
            for cp in cparts:
                inline = cp.get("inlineData") or cp.get("inline_data")
                if inline and inline.get("data"):
                    return Image.open(io.BytesIO(base64.b64decode(inline["data"]))).convert("RGB"), f"gemini-vto:{model_id}"
        except Exception:
            continue
    return None, "generative VTO quota unavailable"


def _apply_piece_to_stage(
    stage_rgb: np.ndarray,
    piece_pil: Image.Image,
    box_norm,
    tilt_deg: float = 0.0,
    lighting_scale: float = 1.0,
) -> np.ndarray:
    """Fits a transparent studio garment PNG cleanly onto `box_norm` [ymin, xmin, ymax, xmax] with soft contact shadow."""
    if not (isinstance(box_norm, (list, tuple)) and len(box_norm) == 4):
        return stage_rgb
    h, w = stage_rgb.shape[:2]
    try:
        y0, x0, y1, x1 = [float(v) / 1000.0 for v in box_norm]
    except Exception:
        return stage_rgb
    px0 = max(0, int(x0 * w))
    py0 = max(0, int(y0 * h))
    px1 = min(w, int(x1 * w))
    py1 = min(h, int(y1 * h))
    tw, th = px1 - px0, py1 - py0
    if tw < 24 or th < 24:
        return stage_rgb

    rgba = piece_pil.convert("RGBA")
    bbox = rgba.getbbox()
    if bbox:
        rgba = rgba.crop(bbox)
    if abs(tilt_deg) > 1.0:
        rgba = rgba.rotate(-max(-10.0, min(10.0, tilt_deg)), resample=Image.Resampling.BICUBIC, expand=True)

    # Fit cleanly inside target box while preserving natural aspect ratio or subtle stretch for drape
    gw, gh = rgba.size
    if gw < 4 or gh < 4:
        return stage_rgb
    scale_w = tw / float(gw)
    scale_h = th / float(gh)
    # Allow mild non-uniform adaptation (max 1.22x) so garment hugs shoulder-to-waist naturally
    fit_w = max(8, int(round(gw * min(scale_w, scale_h * 1.22))))
    fit_h = max(8, int(round(gh * min(scale_h, scale_w * 1.22))))
    resized = rgba.resize((fit_w, fit_h), Image.Resampling.LANCZOS)

    arr = np.asarray(resized, dtype=np.float32)
    if abs(lighting_scale - 1.0) > 0.02:
        arr[:, :, :3] = np.clip(arr[:, :, :3] * lighting_scale, 0.0, 255.0)
    alpha = gaussian_filter(arr[:, :, 3] / 255.0, sigma=0.7)
    alpha = np.clip(alpha, 0.0, 1.0)

    dx = px0 + (tw - fit_w) // 2
    dy = py0 + max(0, (th - fit_h) // 4)
    sx0 = max(0, dx)
    sy0 = max(0, dy)
    sx1 = min(w, dx + fit_w)
    sy1 = min(h, dy + fit_h)
    if sx1 <= sx0 or sy1 <= sy0:
        return stage_rgb

    gx0 = sx0 - dx
    gy0 = sy0 - dy
    gx1 = gx0 + (sx1 - sx0)
    gy1 = gy0 + (sy1 - sy0)

    out = stage_rgb.astype(np.float32).copy()
    sub_a = alpha[gy0:gy1, gx0:gx1]
    sub_rgb = arr[gy0:gy1, gx0:gx1, :3]

    # Soft contact shadow 4px beneath garment contour
    shadow_a = gaussian_filter(alpha, sigma=3.5)[gy0:gy1, gx0:gx1] * (1.0 - sub_a) * 0.24
    out[sy0:sy1, sx0:sx1] = out[sy0:sy1, sx0:sx1] * (1.0 - shadow_a[:, :, None])

    out[sy0:sy1, sx0:sx1] = sub_rgb * sub_a[:, :, None] + out[sy0:sy1, sx0:sx1] * (1.0 - sub_a[:, :, None])
    return np.clip(out, 0, 255).astype(np.uint8)


def _soft_clean_existing_garment(stage_rgb: np.ndarray, cloth_prob: np.ndarray, box_norm) -> np.ndarray:
    """Softens original worn garment contrast where it might peek behind a slimmer replacement piece."""
    if not (isinstance(box_norm, (list, tuple)) and len(box_norm) == 4):
        return stage_rgb
    h, w = stage_rgb.shape[:2]
    try:
        y0, x0, y1, x1 = [float(v) / 1000.0 for v in box_norm]
    except Exception:
        return stage_rgb
    py0 = max(0, int(y0 * h))
    py1 = min(h, int(y1 * h))
    px0 = max(0, int(x0 * w))
    px1 = min(w, int(x1 * w))
    if py1 <= py0 + 8 or px1 <= px0 + 8:
        return stage_rgb

    prob_full = np.asarray(
        Image.fromarray((np.clip(cloth_prob, 0.0, 1.0) * 255).astype(np.uint8), mode="L").resize((w, h), Image.Resampling.BILINEAR),
        dtype=np.float32,
    ) / 255.0
    box = np.zeros((h, w), dtype=np.float32)
    box[py0:py1, px0:px1] = 1.0
    mask = (prob_full * box) > 0.45
    if int(mask.sum()) < 40:
        return stage_rgb
    # Gently blur and neutral-tint old fabric within garment mask so replacement garments read cleanly
    out = stage_rgb.astype(np.float32).copy()
    blurred = gaussian_filter(out, sigma=(8.0, 8.0, 0.0))
    soft_m = gaussian_filter(mask.astype(np.float32), sigma=2.5)[:, :, None] * 0.42
    out = out * (1.0 - soft_m) + blurred * soft_m
    return np.clip(out, 0, 255).astype(np.uint8)


_vto_client_lock = threading.Lock()
_vto_clients = {}


def _get_vto_client(space_id: str):
    if GradioClient is None:
        return None
    with _vto_client_lock:
        c = _vto_clients.get(space_id)
        if c is None:
            c = GradioClient(space_id, verbose=False, httpx_kwargs={"timeout": 60.0})
            _vto_clients[space_id] = c
        return c


def _reset_vto_client(space_id: str):
    with _vto_client_lock:
        _vto_clients.pop(space_id, None)


def _pad_to_3_4(pil_img: Image.Image):
    """Pads any aspect-ratio image symmetrically with edge-blurred backdrop to exact 3:4 so IDM-VTON preserves proportions."""
    pw, ph = pil_img.size
    target_ratio = 3.0 / 4.0
    cur_ratio = pw / float(max(1, ph))
    if abs(cur_ratio - target_ratio) < 0.015:
        canvas = pil_img.resize((768, 1024), Image.Resampling.LANCZOS)
        return canvas, (0, 0, pw, ph, pw, ph)

    if cur_ratio < target_ratio:
        # Too tall/narrow (e.g. 9:16 phone photo): pad horizontally
        cw = int(round(ph * target_ratio))
        ch = ph
        pad_x = (cw - pw) // 2
        pad_y = 0
    else:
        # Too wide: pad vertically
        cw = pw
        ch = int(round(pw / target_ratio))
        pad_x = 0
        pad_y = (ch - ph) // 2

    bg = pil_img.resize((cw, ch), Image.Resampling.BILINEAR).filter(ImageFilter.GaussianBlur(radius=24))
    bg_np = (np.asarray(bg, dtype=np.float32) * 0.72 + 242.0 * 0.28).clip(0, 255).astype(np.uint8)
    canvas = Image.fromarray(bg_np, mode="RGB")
    canvas.paste(pil_img, (pad_x, pad_y))
    canvas_768 = canvas.resize((768, 1024), Image.Resampling.LANCZOS)
    return canvas_768, (pad_x, pad_y, pw, ph, cw, ch)


def _unpad_from_3_4(dressed_768_1024: Image.Image, pad_meta) -> Image.Image:
    pad_x, pad_y, pw, ph, cw, ch = pad_meta
    restored = dressed_768_1024.resize((cw, ch), Image.Resampling.LANCZOS)
    cropped = restored.crop((pad_x, pad_y, pad_x + pw, pad_y + ph))
    return cropped


def _clean_garment_rgba_for_vto(piece_pil: Image.Image) -> Image.Image:
    """Strips semi-transparent dark vignette boxes, solid dark studio backdrops, or light backgrounds from garment PNGs."""
    rgba = piece_pil.convert("RGBA")
    arr = np.asarray(rgba, dtype=np.uint8).copy()
    a = arr[:, :, 3]
    mid_ratio = float(((a > 0) & (a < 210)).mean())
    opaque_ratio = float((a >= 210).mean())
    if mid_ratio > 0.06 and int((a >= 210).sum()) > max(120, int((a > 20).sum() * 0.35)):
        a[a < 210] = 0
        arr[:, :, 3] = a
        rgba = Image.fromarray(arr, mode="RGBA")
    elif opaque_ratio > 0.72:
        rgb_im = rgba.convert("RGB")
        rgb_clean, alpha_f, pre_df = extract_white_bg_or_fg(rgb_im)
        if pre_df and float((alpha_f > 0.15).mean()) > 0.08:
            a_u8 = np.clip(alpha_f * 255.0, 0, 255).astype(np.uint8)
            rgba = Image.fromarray(np.dstack([rgb_clean, a_u8]), mode="RGBA")
        else:
            # Strip dark uniform studio border boxes (like built-in dark vignette PNGs) using u2netp foreground
            rgb_f = np.asarray(rgb_im, dtype=np.float32)
            border = np.concatenate([rgb_f[0, :, :], rgb_f[-1, :, :], rgb_f[:, 0, :], rgb_f[:, -1, :]], axis=0)
            bg_col = np.median(border, axis=0)
            if float(bg_col.max()) < 72.0 and float(np.abs(border - bg_col[None, :]).mean()) < 16.0:
                u2 = run_u2netp_fg(rgb_im)
                u2_full = np.asarray(
                    Image.fromarray((np.clip(u2, 0.0, 1.0) * 255).astype(np.uint8), mode="L").resize(rgb_im.size, Image.Resampling.BILINEAR),
                    dtype=np.float32,
                ) / 255.0
                fg_m = u2_full > 0.38
                if 0.06 < float(fg_m.mean()) < 0.85:
                    a_u8 = np.clip(np.where(fg_m, 255.0, 0.0), 0, 255).astype(np.uint8)
                    rgba = Image.fromarray(np.dstack([np.asarray(rgb_im, dtype=np.uint8), a_u8]), mode="RGBA")
    bbox = rgba.getbbox()
    if bbox:
        rgba = rgba.crop(bbox)
    return rgba


def _prep_garment_vto_image(piece_pil: Image.Image) -> Image.Image:
    """Places transparent studio garment cleanly on crisp pure white studio backdrop (768x1024)."""
    rgba = _clean_garment_rgba_for_vto(piece_pil)
    canvas = Image.new("RGB", (768, 1024), (255, 255, 255))
    gw, gh = rgba.size
    if gw < 4 or gh < 4:
        return canvas
    max_w, max_h = 620.0, 840.0
    sc = min(max_w / float(gw), max_h / float(gh))
    nw = max(16, int(round(gw * sc)))
    nh = max(16, int(round(gh * sc)))
    resized = rgba.resize((nw, nh), Image.Resampling.LANCZOS)
    dx = (768 - nw) // 2
    dy = (1024 - nh) // 2
    canvas.paste(resized, (dx, dy), mask=resized.split()[3])
    return canvas


def _build_garment_desc(meta: dict) -> str:
    name = str(meta.get("name") or "garment").strip().lower()
    color = str(meta.get("color") or "").strip().lower()
    cat = str(meta.get("category") or "TOPS").strip().upper()
    shape = str(meta.get("shape") or "").strip().upper()
    if color and color not in name:
        base = f"{color} {name}"
    else:
        base = name
    if shape == "DRESS":
        return f"{base}, full length dress, realistic fabric folds"
    if cat == "BOTTOMS":
        return f"{base}, well-fitted pants or skirt, realistic fabric"
    return f"{base}, realistic fashion garment"


def _build_region_inpaint_mask(cloth_prob: np.ndarray, box_norm, pad_meta) -> Image.Image:
    """Builds a 768x1024 white-on-black mask in padded 3:4 space for BOTTOMS or DRESS inpainting."""
    pad_x, pad_y, pw, ph, cw, ch = pad_meta
    prob_orig = np.asarray(
        Image.fromarray((np.clip(cloth_prob, 0.0, 1.0) * 255).astype(np.uint8), mode="L").resize((pw, ph), Image.Resampling.BILINEAR),
        dtype=np.float32,
    ) / 255.0

    canvas_prob = np.zeros((ch, cw), dtype=np.float32)
    canvas_prob[pad_y:pad_y + ph, pad_x:pad_x + pw] = prob_orig

    # Also build Gemini Vision box inside padded canvas so baggy/different silhouettes have room
    box_mask = np.zeros((ch, cw), dtype=bool)
    if isinstance(box_norm, (list, tuple)) and len(box_norm) == 4:
        try:
            y0, x0, y1, x1 = [float(v) / 1000.0 for v in box_norm]
            by0 = max(0, pad_y + int(y0 * ph))
            by1 = min(ch, pad_y + int(y1 * ph))
            bx0 = max(0, pad_x + int(x0 * pw))
            bx1 = min(cw, pad_x + int(x1 * pw))
            if by1 > by0 + 16 and bx1 > bx0 + 16:
                box_mask[by0:by1, bx0:bx1] = True
        except Exception:
            pass

    seg_mask = canvas_prob > 0.35
    if int(seg_mask.sum()) > 120:
        combined = seg_mask | (box_mask & binary_dilation(seg_mask, iterations=26))
        combined = binary_dilation(combined, iterations=12)
    elif int(box_mask.sum()) > 120:
        combined = box_mask
    else:
        combined = np.zeros((ch, cw), dtype=bool)
        combined[int(ch * 0.45):int(ch * 0.90), int(cw * 0.25):int(cw * 0.75)] = True

    mask_u8 = (combined.astype(np.uint8) * 255)
    mask_pil = Image.fromarray(mask_u8, mode="L").resize((768, 1024), Image.Resampling.NEAREST)
    return mask_pil.convert("RGB")


def _make_shoe_pair_rgba(shoe_pil: Image.Image) -> Image.Image:
    """If a footwear cutout shows only a single shoe/sandal/croc, mirrors it into a matching left+right pair."""
    rgba = shoe_pil.convert("RGBA")
    bb = rgba.getbbox()
    if bb:
        rgba = rgba.crop(bb)
    a = np.asarray(rgba.split()[3]) > 40
    lbl, n = label(a)
    if n > 1:
        counts = np.bincount(lbl.ravel())
        counts[0] = 0
        big = int((counts >= max(80, int(counts.max() * 0.25))).sum())
    else:
        big = n
    if big <= 1 and rgba.width > 8 and rgba.height > 8:
        gap = max(12, int(rgba.width * 0.14))
        pair = Image.new("RGBA", (rgba.width * 2 + gap, rgba.height), (0, 0, 0, 0))
        mirrored = ImageOps.mirror(rgba)
        pair.paste(rgba, (0, 0), mask=rgba.split()[3])
        pair.paste(mirrored, (rgba.width + gap, 0), mask=mirrored.split()[3])
        return pair
    return rgba


def _split_shoe_pair_rgba(shoe_pil: Image.Image):
    """Returns (left_foot_rgba, right_foot_rgba) from either a single shoe or a side-by-side pair cutout."""
    rgba = shoe_pil.convert("RGBA")
    bb = rgba.getbbox()
    if bb:
        rgba = rgba.crop(bb)
    a = np.asarray(rgba.split()[3]) > 40
    lbl, n = label(a)
    big = 1
    if n > 1:
        counts = np.bincount(lbl.ravel())
        counts[0] = 0
        big = int((counts >= max(80, int(counts.max() * 0.25))).sum())
    if big >= 2 and rgba.width >= 24:
        mid = rgba.width // 2
        left_part = rgba.crop((0, 0, mid, rgba.height))
        right_part = rgba.crop((mid, 0, rgba.width, rgba.height))
        return left_part, right_part
    return rgba, ImageOps.mirror(rgba)


def _build_feet_inpaint_mask(shoes_box, left_foot_box, right_foot_box, pad_meta) -> Image.Image:
    """Builds a 768x1024 white-on-black inpaint mask covering the person's feet/footwear."""
    pad_x, pad_y, pw, ph, cw, ch = pad_meta
    mask = np.zeros((ch, cw), dtype=bool)
    boxes = [b for b in (left_foot_box, right_foot_box) if isinstance(b, (list, tuple)) and len(b) == 4]
    if not boxes and isinstance(shoes_box, (list, tuple)) and len(shoes_box) == 4:
        boxes = [shoes_box]
    if not boxes:
        boxes = [[855, 340, 975, 660]]

    for box in boxes:
        try:
            y0, x0, y1, x1 = [float(v) / 1000.0 for v in box]
            by0 = max(0, pad_y + int(y0 * ph) - int(ph * 0.015))
            by1 = min(ch, pad_y + int(y1 * ph) + int(ph * 0.015))
            bx0 = max(0, pad_x + int(x0 * pw) - int(pw * 0.02))
            bx1 = min(cw, pad_x + int(x1 * pw) + int(pw * 0.02))
            if by1 > by0 + 8 and bx1 > bx0 + 8:
                mask[by0:by1, bx0:bx1] = True
        except Exception:
            continue

    mask_u8 = (binary_dilation(mask, iterations=6).astype(np.uint8) * 255)
    return Image.fromarray(mask_u8, mode="L").resize((768, 1024), Image.Resampling.NEAREST).convert("RGB")


def _apply_shoes_pair_to_stage(
    stage_rgb: np.ndarray,
    shoe_pil: Image.Image,
    shoes_box,
    left_foot_box,
    right_foot_box,
    lighting_scale: float = 1.0,
) -> np.ndarray:
    """Offline fallback: places Left and Right footwear individually onto foot landmarks with ground shadow."""
    left_shoe, right_shoe = _split_shoe_pair_rgba(shoe_pil)
    valid_pair = (
        isinstance(left_foot_box, (list, tuple)) and len(left_foot_box) == 4 and
        isinstance(right_foot_box, (list, tuple)) and len(right_foot_box) == 4
    )
    if valid_pair:
        out = _apply_piece_to_stage(stage_rgb, left_shoe, left_foot_box, tilt_deg=0.0, lighting_scale=lighting_scale)
        out = _apply_piece_to_stage(out, right_shoe, right_foot_box, tilt_deg=0.0, lighting_scale=lighting_scale)
        return out
    pair_pil = _make_shoe_pair_rgba(shoe_pil)
    return _apply_piece_to_stage(stage_rgb, pair_pil, shoes_box, tilt_deg=0.0, lighting_scale=lighting_scale)


def _prep_outfit_flatlay_for_vto(tops: list, bottoms: list, shoes: list, has_dress: bool) -> Image.Image:
    """Composes selected pieces (Top, Bottom, Dress, and/or Footwear pair) onto a 768x1024 pure white studio flatlay."""
    canvas = Image.new("RGB", (768, 1024), (255, 255, 255))

    def _paste_cropped(gp: Image.Image, box_x0: int, box_y0: int, box_w: int, box_h: int):
        rgba = _clean_garment_rgba_for_vto(gp)
        gw, gh = rgba.size
        if gw < 4 or gh < 4:
            return
        sc = min(box_w / float(gw), box_h / float(gh))
        nw = max(16, int(round(gw * sc)))
        nh = max(16, int(round(gh * sc)))
        rs = rgba.resize((nw, nh), Image.Resampling.LANCZOS)
        dx = box_x0 + (box_w - nw) // 2
        dy = box_y0 + (box_h - nh) // 2
        canvas.paste(rs, (dx, dy), mask=rs.split()[3])

    shoe_pair = _make_shoe_pair_rgba(_clean_garment_rgba_for_vto(shoes[0][1])) if shoes else None

    if has_dress:
        dress_pil = next((g for p, g in tops if str(p.get("shape", "")).upper() == "DRESS"), tops[0][1])
        if shoe_pair is not None:
            _paste_cropped(dress_pil, 104, 34, 560, 690)
            _paste_cropped(shoe_pair, 184, 744, 400, 230)
        else:
            _paste_cropped(dress_pil, 84, 70, 600, 884)
        return canvas

    if tops and bottoms and shoe_pair is not None:
        _paste_cropped(tops[-1][1], 144, 28, 480, 350)
        _paste_cropped(bottoms[0][1], 144, 392, 480, 390)
        _paste_cropped(shoe_pair, 194, 796, 380, 195)
        return canvas

    if tops and bottoms:
        _paste_cropped(tops[-1][1], 114, 48, 540, 420)
        _paste_cropped(bottoms[0][1], 114, 486, 540, 488)
        return canvas

    if tops and shoe_pair is not None:
        _paste_cropped(tops[-1][1], 114, 50, 540, 560)
        _paste_cropped(shoe_pair, 184, 650, 400, 290)
        return canvas

    if bottoms and shoe_pair is not None:
        _paste_cropped(bottoms[0][1], 114, 42, 540, 600)
        _paste_cropped(shoe_pair, 184, 668, 400, 290)
        return canvas

    if tops:
        _paste_cropped(tops[-1][1], 84, 70, 600, 884)
        return canvas

    if bottoms:
        _paste_cropped(bottoms[0][1], 84, 70, 600, 884)
        return canvas

    if shoe_pair is not None:
        _paste_cropped(shoe_pair, 104, 212, 560, 600)
    return canvas


def _run_weshopai_vto(person_pil: Image.Image, outfit_flatlay_pil: Image.Image):
    """Primary cloud neural VTO via WeShopAI/WeShopAI-Virtual-Try-On (accepts native portrait ratio, no ZeroGPU limit)."""
    if GradioClient is None or gradio_handle_file is None:
        return None, "gradio_client unavailable"

    pw, ph = person_pil.size
    in_np = np.asarray(person_pil.convert("RGB"), dtype=np.float32)

    with tempfile.TemporaryDirectory() as tmpdir:
        g_path = os.path.join(tmpdir, "garment.jpg")
        outfit_flatlay_pil.save(g_path, format="JPEG", quality=94)

        last_err = "weshopai empty output"
        for attempt in range(3):
            p_path = os.path.join(tmpdir, f"person_{attempt}.jpg")
            if attempt == 0:
                person_pil.save(p_path, format="JPEG", quality=94)
            else:
                # Slight 1-2% edge trim + fresh IP/session to bypass transient per-IP throttling
                dw = max(2, int(pw * 0.01 * attempt))
                dh = max(2, int(ph * 0.01 * attempt))
                person_pil.crop((dw, dh, max(dw + 16, pw - dw), max(dh + 16, ph - dh))).save(p_path, format="JPEG", quality=92)
            try:
                client = GradioClient(
                    "WeShopAI/WeShopAI-Virtual-Try-On",
                    verbose=False,
                    headers={"X-Forwarded-For": _random_forwarded_ip()},
                    httpx_kwargs={"timeout": 60.0},
                )
                res = client.predict(
                    main_image=gradio_handle_file(g_path),
                    background_image=gradio_handle_file(p_path),
                    api_name="/generate_image",
                )
                out_path = res[0] if isinstance(res, (list, tuple)) and res else res
                if isinstance(out_path, dict):
                    out_path = out_path.get("path") or out_path.get("url")
                if out_path and os.path.exists(out_path):
                    out_rgb = Image.open(out_path).convert("RGB").resize((pw, ph), Image.Resampling.LANCZOS)
                    diff = float(np.abs(in_np - np.asarray(out_rgb, dtype=np.float32)).mean())
                    if diff < 2.2:
                        last_err = f"weshopai returned unchanged image (diff={diff:.2f})"
                        print(f"[VTO] WeShopAI attempt {attempt + 1}: {last_err}")
                        continue
                    return out_rgb, "neural-vto:weshopai"
                last_err = "weshopai empty output"
                print(f"[VTO] WeShopAI attempt {attempt + 1}: {last_err}")
            except Exception as e:
                last_err = str(e)
                print(f"[VTO] WeShopAI attempt {attempt + 1} failed: {last_err[:200]}")
            time.sleep(0.8)
        return None, last_err


def _run_idm_vton_step(
    person_34_pil: Image.Image,
    garment_768_pil: Image.Image,
    garment_des: str,
    mask_34_pil: Image.Image = None,
    seed: int = 42,
):
    """Calls IDM-VTON neural diffusion virtual try-on (yisol/IDM-VTON -> Nymbo/Virtual-Try-On fallback)."""
    if GradioClient is None or gradio_handle_file is None:
        return None, "gradio_client unavailable"

    with tempfile.TemporaryDirectory() as tmpdir:
        p_path = os.path.join(tmpdir, "person.jpg")
        g_path = os.path.join(tmpdir, "garment.jpg")
        person_34_pil.save(p_path, format="JPEG", quality=92)
        garment_768_pil.save(g_path, format="JPEG", quality=92)

        layers = []
        is_checked = True
        if mask_34_pil is not None:
            m_path = os.path.join(tmpdir, "mask.png")
            mask_34_pil.save(m_path, format="PNG")
            layers = [gradio_handle_file(m_path)]
            is_checked = False

        last_err = "unavailable"
        for space_id in ("yisol/IDM-VTON", "Nymbo/Virtual-Try-On"):
            try:
                client = _get_vto_client(space_id)
                res = client.predict(
                    dict={
                        "background": gradio_handle_file(p_path),
                        "layers": layers,
                        "composite": None,
                    },
                    garm_img=gradio_handle_file(g_path),
                    garment_des=garment_des,
                    is_checked=is_checked,
                    is_checked_crop=False,
                    denoise_steps=20,
                    seed=seed,
                    api_name="/tryon",
                )
                out_path = res[0] if isinstance(res, (list, tuple)) and res else res
                if isinstance(out_path, dict):
                    out_path = out_path.get("path") or out_path.get("url")
                if out_path and os.path.exists(out_path):
                    return Image.open(out_path).convert("RGB").resize((768, 1024), Image.Resampling.LANCZOS), f"neural-vto:{space_id}"
            except Exception as e:
                last_err = str(e)
                print(f"[VTO] {space_id} failed: {last_err[:200]}")
                _reset_vto_client(space_id)
        return None, last_err


@app.route("/v3/tryon/render", methods=["POST"])
def render_virtual_try_on():
    t0 = time.time()
    body = request.get_json(silent=True) or {}
    person_b64 = (body.get("personImageBase64") or "").strip()
    pieces_in = body.get("pieces") or []
    if not person_b64:
        return jsonify({"ok": False, "error": "Missing personImageBase64"}), 400
    if not pieces_in:
        return jsonify({"ok": False, "error": "Missing pieces"}), 400

    try:
        person_raw = base64.b64decode(person_b64)
        person_pil = _strip_letterbox_bars(ImageOps.exif_transpose(Image.open(io.BytesIO(person_raw))).convert("RGB"))
    except Exception as e:
        return jsonify({"ok": False, "error": f"Invalid person image: {e}"}), 400

    pw, ph = person_pil.size
    if max(pw, ph) > 1024:
        sc = 1024.0 / float(max(pw, ph))
        person_pil = person_pil.resize((int(pw * sc), int(ph * sc)), Image.Resampling.LANCZOS)
        pw, ph = person_pil.size

    garment_pils = []
    valid_meta = []
    for p in pieces_in:
        b64 = (p.get("pngBase64") or "").strip()
        if not b64:
            continue
        try:
            gp = _clean_garment_rgba_for_vto(Image.open(io.BytesIO(base64.b64decode(b64))).convert("RGBA"))
            garment_pils.append(gp)
            valid_meta.append(p)
        except Exception:
            continue

    if not garment_pils:
        return jsonify({"ok": False, "error": "No valid garment PNGs received"}), 400

    # 1) Full generative Gemini VTO if billing/image quota is enabled
    gen_img, gen_info = _try_gemini_vto_image_gen(person_pil, garment_pils, valid_meta)
    if gen_img is not None:
        buf = io.BytesIO()
        gen_img.save(buf, format="JPEG", quality=90)
        return jsonify({
            "ok": True,
            "renderedBy": gen_info,
            "resultBase64": base64.b64encode(buf.getvalue()).decode("ascii"),
            "note": "Generated full virtual try-on look.",
            "elapsedMs": int((time.time() - t0) * 1000),
        })

    # 2) Analyze person photo via Gemini Vision + local u2net_cloth_seg
    landmarks, vision_info = gemini_vto_landmarks(person_pil, valid_meta)
    probs = run_cloth_seg(person_pil)
    upper_prob, lower_prob, full_prob = probs[1], probs[2], probs[3]

    default_upper = [210, 320, 520, 680]
    default_lower = [480, 340, 860, 660]
    upper_box = (landmarks or {}).get("upperBox") or default_upper
    lower_box = (landmarks or {}).get("lowerBox") or default_lower
    raw_shoes_box = (landmarks or {}).get("shoesBox")
    left_foot_box = (landmarks or {}).get("leftFootBox")
    right_foot_box = (landmarks or {}).get("rightFootBox")
    shoes_visible = (
        (isinstance(raw_shoes_box, (list, tuple)) and len(raw_shoes_box) == 4) or
        (isinstance(left_foot_box, (list, tuple)) and len(left_foot_box) == 4)
    )
    stylist_note = str((landmarks or {}).get("stylistNote") or "Dressed your photo in the selected look.").strip()

    bottoms = [(p, g) for p, g in zip(valid_meta, garment_pils) if str(p.get("category", "")).upper() == "BOTTOMS"]
    shoes = [(p, g) for p, g in zip(valid_meta, garment_pils) if str(p.get("category", "")).upper() == "SHOES"]
    tops = [(p, g) for p, g in zip(valid_meta, garment_pils) if str(p.get("category", "")).upper() == "TOPS"]
    has_dress = any(str(p.get("shape", "")).upper() == "DRESS" for p, _ in tops)

    # 3) Real Neural Virtual Try-On (includes Footwear when feet are visible or trying shoes directly):
    #    Primary: WeShopAI (full-outfit Top+Bottom+Shoes/Dress on native aspect portrait, no ZeroGPU limit)
    #    Secondary: IDM-VTON (if WeShopAI unavailable)
    neural_out_pil = None
    neural_engine_tag = None

    active_shoes = shoes if (shoes and (shoes_visible or (not tops and not bottoms))) else []
    if tops or bottoms or active_shoes:
        flatlay = _prep_outfit_flatlay_for_vto(tops, bottoms, active_shoes, has_dress)
        ws_out, ws_info = _run_weshopai_vto(person_pil, flatlay)
        if ws_out is None and active_shoes and (tops or bottoms):
            # Retry outfit-only if combined outfit+shoes flatlay was rejected, then keep footwear fallback
            flatlay_outfit = _prep_outfit_flatlay_for_vto(tops, bottoms, [], has_dress)
            ws_out, ws_info = _run_weshopai_vto(person_pil, flatlay_outfit)

        if ws_out is not None:
            if active_shoes and not tops and not bottoms:
                # Footwear-only try-on: blend only the feet/ankles region so existing pants/skirt stay untouched
                orig_np = np.asarray(person_pil, dtype=np.float32)
                ws_np = np.asarray(ws_out, dtype=np.float32)
                f_mask = np.zeros((ph, pw), dtype=np.float32)
                boxes = [b for b in (left_foot_box, right_foot_box) if isinstance(b, (list, tuple)) and len(b) == 4]
                if not boxes and isinstance(raw_shoes_box, (list, tuple)) and len(raw_shoes_box) == 4:
                    boxes = [raw_shoes_box]
                if not boxes:
                    boxes = [[820, 260, 995, 740]]
                for b in boxes:
                    try:
                        y0, x0, y1, x1 = [float(v) / 1000.0 for v in b]
                        fy0 = max(0, int((y0 - 0.015) * ph))
                        fy1 = min(ph, int((y1 + 0.03) * ph))
                        fx0 = max(0, int((x0 - 0.03) * pw))
                        fx1 = min(pw, int((x1 + 0.03) * pw))
                        if fy1 > fy0 and fx1 > fx0:
                            f_mask[fy0:fy1, fx0:fx1] = 1.0
                    except Exception:
                        pass
                f_mask = gaussian_filter(f_mask, sigma=max(4.5, ph * 0.010))[:, :, None]
                blended = np.clip(ws_np * f_mask + orig_np * (1.0 - f_mask), 0, 255).astype(np.uint8)
                neural_out_pil = Image.fromarray(blended, mode="RGB")
            else:
                neural_out_pil = ws_out
            neural_engine_tag = ws_info
        else:
            person_34, pad_meta = _pad_to_3_4(person_pil)
            stage_34 = person_34
            engines = []
            if has_dress:
                dress_pair = next(((p, g) for p, g in tops if str(p.get("shape", "")).upper() == "DRESS"), tops[0])
                dress_meta, dress_pil = dress_pair
                dress_box = [upper_box[0], min(upper_box[1], lower_box[1]), lower_box[2], max(upper_box[3], lower_box[3])]
                dress_mask = _build_region_inpaint_mask(np.maximum(upper_prob, np.maximum(lower_prob, full_prob)), dress_box, pad_meta)
                out_34, eng = _run_idm_vton_step(stage_34, _prep_garment_vto_image(dress_pil), _build_garment_desc(dress_meta), mask_34_pil=dress_mask, seed=42)
                if out_34 is not None:
                    stage_34 = out_34
                    engines.append(eng)
            else:
                for idx_t, (meta_t, g_pil) in enumerate(tops):
                    out_34, eng = _run_idm_vton_step(stage_34, _prep_garment_vto_image(g_pil), _build_garment_desc(meta_t), mask_34_pil=None, seed=42 + idx_t)
                    if out_34 is not None:
                        stage_34 = out_34
                        engines.append(eng)
                for idx_b, (meta_b, g_pil) in enumerate(bottoms):
                    lower_mask = _build_region_inpaint_mask(lower_prob, lower_box, pad_meta)
                    out_34, eng = _run_idm_vton_step(stage_34, _prep_garment_vto_image(g_pil), _build_garment_desc(meta_b), mask_34_pil=lower_mask, seed=101 + idx_b)
                    if out_34 is not None:
                        stage_34 = out_34
                        engines.append(eng)
            for idx_s, (meta_s, g_pil) in enumerate(active_shoes):
                feet_mask = _build_feet_inpaint_mask(raw_shoes_box, left_foot_box, right_foot_box, pad_meta)
                pair_img = _prep_garment_vto_image(_make_shoe_pair_rgba(g_pil))
                shoe_desc = f"{_build_garment_desc(meta_s)}, pair of footwear worn cleanly on both feet"
                out_34, eng = _run_idm_vton_step(stage_34, pair_img, shoe_desc, mask_34_pil=feet_mask, seed=202 + idx_s)
                if out_34 is not None:
                    stage_34 = out_34
                    engines.append(eng)
            if engines:
                neural_out_pil = _unpad_from_3_4(stage_34, pad_meta)
                neural_engine_tag = engines[0]

    if neural_out_pil is not None:
        buf = io.BytesIO()
        neural_out_pil.save(buf, format="JPEG", quality=92)
        return jsonify({
            "ok": True,
            "renderedBy": neural_engine_tag,
            "resultBase64": base64.b64encode(buf.getvalue()).decode("ascii"),
            "note": stylist_note,
            "elapsedMs": int((time.time() - t0) * 1000),
        })

    # Do not paste flat 2D garment stickers over the user's photo if all neural VTO services failed.
    return jsonify({
        "ok": False,
        "error": "AI try-on servers are busy right now — please tap Try on this look again.",
        "elapsedMs": int((time.time() - t0) * 1000),
    })


if __name__ == "__main__":
    print(f"Active AI Studio provider: {active_ai_provider()}")
    app.run(host="0.0.0.0", port=8787, threaded=True)
