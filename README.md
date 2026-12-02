# Structure Atlas
A minecraft mod made to show structures in your world. You can make Xaero's Minimap waypoints directly from the menu, standard binding id `Shift+M`.
## Map generation
When you enter a world seed, the mod samples Minecraft's built-in NormalNoise climate channels (temperature, vegetation, continentalness, erosion, and ridge noise) across the visible map area at 2×2-pixel resolution (switching to 5×5 while dragging so panning stays smooth) to determine each tile's biome, rivers, oceans, and elevation.

It then runs a quick cartographic post-pass to add subtle coastline outlines and NW-to-SE topographic hill-shading, caches those colors in memory, and draws them inside a clipped map viewport using horizontal run-length batched graphics.fill calls—so the terrain is only recalculated when you pan, zoom, or change seeds. Finally, it layers the adaptive grid, directional player pointer, scaled Vanilla item structure pins, compass/coordinate/scale-bar HUD, and hover tooltip card on top.
## Structure location
The mod calculates structure locations entirely client-side from your world seed—it never reads chunks from the server or requires a server-side mod.

For most structures, it runs Minecraft's standard region-grid formula (spacing, separation, salt, and linear vs. triangular spread) around your current map viewport to find candidate chunks, then filters each candidate against the seed's climate noise (temperature, vegetation, continentalness, and erosion) so biomes like deserts, deep oceans, or mountains only keep matching structures. For Strongholds, it computes Minecraft's 128 concentric-ring positions directly from the seed, and for the Nether and End it uses the vanilla Nether complex split (2/5 Fortress, 3/5 Bastion) and outer-island End City spread.
## FAQ

#### Was this mod made with generative AI?

Yes, mostly by Gemini but I gave instructions and changed a few things by hand. Everything you can see outside the mod was made by me, also translations.

#### Can I use code from this project in my own mod? 

Yes, if you release your entire mod under GPL-3.0 too.
