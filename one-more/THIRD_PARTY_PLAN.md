# ONE MORE — external dependencies

Candidates (not installed):
- https://github.com/mackron/miniaudio — evaluate offline decoding and Android ARM64 native build.
- https://github.com/godotengine/godot-cpp — match exact Godot version before native extension work.
- https://github.com/MikeSchulze/gdUnit4 — evaluate development-only tests.

Excluded for now: aubio (GPL-3.0 obligations); Phantom Camera (upstream AI policy).

Before importing: verify upstream license at pinned commit, Android ABI compatibility, build reproducibility and actual performance benefit. Preserve existing gameplay and limit changes to one-more. Keep third-party notices and do not bundle development-only testing tools in APK. Establish a successful baseline APK before replacing the audio backend.
