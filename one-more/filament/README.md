# ONE MORE — Google Filament + Jetpack Compose (Native Android)

Native Android port of **ONE MORE** powered by **Google Filament 1.70.0** (PBR 3D engine with ACES Filmic tone mapping, HDR Bloom, PCF soft shadows, 3-band SH IBL, SSAO, FXAA/MSAA, glTF 2.0 instancing & skeletal animation) and **Jetpack Compose** tactical UI.

## Build (Local or GitHub Actions, no licenses required)

1. Generate all 60 GLB PBR models (10 heroes with skeletal rigs, enemies, bosses, 4 vehicles, 5 Blender biome arenas, displaced textured grounds, HDR VFX):
   ```bash
   bash tools/build_assets.sh
   ```
2. Assemble the signed 16 KiB-aligned `arm64-v8a` APK:
   ```bash
   gradle :app:assembleRelease --no-daemon
   ```
   (On ARM64 Linux hosts, add `-Pandroid.aapt2FromMavenOverride=$ANDROID_HOME/build-tools/35.0.0/aapt2`.)

## Features
- Package ID: `com.onemore.arcade.filament` (`minSdk 31`, `targetSdk 35`, `arm64-v8a`, 16 KiB aligned)
- Full Profile v4 (`records.cfg`) compatibility, 10 heroes, 16 abilities, 10 synthesis recipes, 5 biome arenas, 7 gate ranks, Endless / Sprint / Gate modes, Route Echo, Awakening & Quests
- Live 3-tier Filament graphics presets (`Низкая`, `Высокая`, `Максимум`), FPS cap (`30`/`60`/`120`), music (`vega-signal.ogg`) and SFX toggles
