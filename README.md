# StyLi — AI Wardrobe & Virtual Try-On

**StyLi** is an AI-powered smart wardrobe, outfit stylist, and virtual try-on Android app built with **Kotlin + Jetpack Compose** and backed by a **Python Flask** studio/AI server.

## Project Structure

- `new-project/` — Android application (**Kotlin + Jetpack Compose**, Material 3, Gradle Kotlin DSL)
  - `app/src/main/java/com/outfits/attira/fixed/ui/` — Compose UI screens (Wardrobe rail, Fitting Room, Try-On stage, AIRA Stylist chat, Saved looks, Profile, Bug-Fix Inspector)
  - `app/src/main/java/com/outfits/attira/fixed/ml/` — Garment cutout extraction & Virtual Try-On client
  - `app/src/main/java/com/outfits/attira/fixed/model/` — Local persistence, stylist engine, wardrobe data models
- `cutout-server/` — Python Flask backend (`server.py`, `studio_renderer.py`)
  - `/v3/wardrobe/render` — Clean garment segmentation & studio hanger rendering
  - `/v3/tryon/render` — Neural Virtual Try-On for outfits and footwear
  - `/v3/stylist/chat` — AI wardrobe stylist assistant

## Setup

### 1. Python Backend (`cutout-server/`)
1. Copy `cutout-server/.env.example` to `cutout-server/.env` and add your API key(s).
2. Place required ONNX models in `cutout-server/models/`.
3. Start the server on port `8787`:
   ```bash
   python -u cutout-server/server.py
   ```
4. If testing over USB on a real Android phone:
   ```bash
   adb reverse tcp:8787 tcp:8787
   ```

### 2. Android App (`new-project/`)
Build and install the debug APK with Gradle:
```bash
cd new-project
./gradlew :app:assembleDebug
```
