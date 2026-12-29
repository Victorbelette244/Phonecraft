# PhoneCraft

NeoForge 1.21.1 mod. `./gradlew build` makes the jar in `build/libs`. `./gradlew runGameTestServer` runs the tests.

The light of flashlights is in `client/light` and `shaders/core/flashlight_*`: it is added to the finished picture, so it does not depend on what draws the world.

`python3 tools/make_art.py` redraws the textures and font sheet (needs Pillow; run it from this folder).
