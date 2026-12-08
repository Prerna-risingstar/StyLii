# StyLi — AI Wardrobe & Virtual Try-On

- **Live Website:** https://prerna-risingstar.github.io/StyLii/
- **Direct Android APK Download:** https://prerna-risingstar.github.io/StyLii/downloads/StyLi.apk *(Android 7.0+, 27.5 MB)*

**StyLi** is an Android smart-wardrobe and AI styling app built with **Kotlin + Jetpack Compose**, paired with a **Python Flask** backend for studio garment rendering, neural virtual try-on (outfits + footwear), and conversational outfit styling.

---

## Features

- **Smart Wardrobe Rail:** Upload clothing photos and automatically isolate tops, bottoms, dresses, and footwear cleanly (without background smudges or interior holes) and hang them on a studio rack.
- **Virtual Try-On (Outfits & Footwear):** Try full outfits — tops, bottoms, dresses, and shoes/sandals/crocs — on a full-body photo using neural Virtual Try-On, with a **Try-On / Original** toggle.
- **AIRA AI Stylist:** Chat with AIRA to get personalized outfit recommendations built directly from pieces in your wardrobe.
- **Fitting Room:** Mix and match tops, bottoms, layers, and shoes interactively, shuffle looks, or save outfits for later.
- **Saved Looks & Style Profile:** Manage your saved outfits, favorite color palette, and personal style notes.
- **Smooth & Lag-Free Performance:** Cached image decoding, safe tab transitions, responsive card layouts, and an interactive **What We Fixed** inspector sheet to compare before/after UI fixes live.

---

## Tech Stack

| Layer | Technology | What it does |
|---|---|---|
| **Frontend (UI)** | **Kotlin + Jetpack Compose** (Material 3) | Renders all screens, wardrobe rail, fitting room, try-on stage, AIRA chat, and bottom navigation (`new-project/`) |
| **App-side Backend** | **Kotlin** (`HttpURLConnection`, Coroutines, JSON) | Resizes images, saves local wardrobe/outfits, and talks to the AI server (`GarmentExtractor.kt`, `AttiraLocalStore.kt`) |
| **AI Server Backend** | **Python + Flask + ONNX Runtime** | Runs garment segmentation (`u2net_cloth_seg`, `u2netp`), studio hanging, neural Virtual Try-On, and AIRA chat (`cutout-server/`) |
| **Build System** | **Gradle** (Kotlin DSL, AGP, Compile SDK 36, Min SDK 24) | Manages dependencies, compiles Kotlin/Compose code, and packages the Android APK |

---

## Project Structure

```text
├── new-project/                       # Android app (StyLi)
│   ├── app/
│   │   ├── build.gradle.kts           # App dependencies & SDK config
│   │   └── src/main/
│   │       ├── AndroidManifest.xml
│   │       ├── res/                   # Drawables, strings, themes
│   │       └── java/com/outfits/attira/fixed/
│   │           ├── MainActivity.kt    # Navigation & main app scaffold
│   │           ├── ml/                # GarmentExtractor & studio helpers
│   │           ├── model/             # Models, local store & stylist engine
│   │           └── ui/
│   │               ├── components/    # Bottom tab dock & garment artwork
│   │               ├── screens/       # Wardrobe, Fitting Room, Try-On, Chat, Saved, Profile
│   │               └── theme/         # Colors & typography
│   ├── settings.gradle.kts            # Gradle root project ("StyLi")
│   └── gradlew / gradlew.bat
└── cutout-server/                     # Python Flask AI & image backend
    ├── server.py                      # Main Flask API server (port 8787)
    ├── studio_renderer.py             # Studio hanger & garment cleanup helpers
    └── .env.example                   # Sample environment variables template
```

---

## Getting Started

### 1. Run the Python AI Backend (`cutout-server/`)

1. **Install Python dependencies:**
   ```bash
   pip install flask flask-cors numpy onnxruntime pillow requests scipy gradio_client
   ```
2. **Add ONNX segmentation models** into `cutout-server/models/` (not tracked in Git due to size):
   - `u2net_cloth_seg.onnx`
   - `u2netp.onnx`
3. **Configure environment variables:**
   Copy `cutout-server/.env.example` to `cutout-server/.env` and add your API key (e.g., `GEMINI_API_KEY`, `OPENAI_API_KEY`, or `REPLICATE_API_TOKEN`).
4. **Start the server:**
   ```bash
   python -u cutout-server/server.py
   ```
   The server listens on `0.0.0.0:8787`.

---

### 2. Build & Run the Android App (`new-project/`)

1. Open `new-project/` in **Android Studio**, or build from the terminal:
   ```bash
   cd new-project
   ./gradlew :app:assembleDebug
   ```
   *(On Windows PowerShell, use `.\gradlew.bat :app:assembleDebug`.)*
2. Install the APK onto your connected Android device or emulator:
   ```bash
   ./gradlew :app:installDebug
   ```
3. **If testing on a real phone via USB**, forward port `8787` so the phone can reach your local backend:
   ```bash
   adb reverse tcp:8787 tcp:8787
   ```

---

## Backend API Endpoints

- `POST /v3/wardrobe/render` — Extracts garments from an uploaded photo and returns clean studio-hung PNGs + metadata.
- `POST /v3/tryon/render` — Dresses a full-body user photo in selected wardrobe items (tops, bottoms, dresses, and footwear).
- `POST /v3/stylist/chat` — Generates outfit suggestions and styling advice with AIRA.

---

## Notes

- Secrets (`cutout-server/.env`), large model weights (`*.onnx`), APKs (`*.apk`), and generated build/cache files are excluded via `.gitignore`.
