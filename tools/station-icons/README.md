# Station icon builder

Regenerates the BenchIcons.kt glyphs. Each icon is built from exact shapes (shapely), and the free sizes
are fitted to a 16x upscale of docs/reference/ingame-station-icons.png by maximising overlap (fit.py).
Tracing the game chip directly gave soft, wobbly edges, because the in-game picture is small and blurry.

Run with a Python venv that has numpy, opencv-python, pillow, shapely and potracer:
`python gear.py; python gren.py; python refi.py; python roo.py` (refits, writes the *.json),
then `python build.py` (paths.json + overlay.png) and `python emit.py` (writes BenchIcons.kt).
Paths inside the scripts are absolute to the dev container; adjust them before running elsewhere.
