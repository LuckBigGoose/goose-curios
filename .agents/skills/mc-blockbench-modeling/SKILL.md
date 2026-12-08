---
name: mc-blockbench-modeling
description: >-
  Authentic Minecraft vanilla-style 3D modeling and pixel-art texturing workflow
  in Blockbench via MCP (Java Block/Item, headwear/masks, props, and entities).
  Enforces official Blockbench Minecraft Style Guide principles: low element
  count, texture-first detail, strict uniform pixel density (zero mixels),
  alpha-cutout planes/overlays, Jappa hue-shifted shading, and player-head
  scale verification.
---

# Minecraft-Style Blockbench Modeling Skill

Use this skill whenever creating or revising Minecraft-style 3D models (blocks,
items, wearable masks/hats/helmets, weapons, curios, or entities) in Blockbench
via the `blockbench` MCP server.

---

## 1. Official Minecraft Style Guide Rules (Non-Negotiable)

1. **Simplicity & Low Element Count**
   - Let **geometry define the big readable silhouette** and let the **texture carry fine details**.
   - Target **5–12 clean elements** for headwear/masks/items. Never build faces, eyebrows, or patterns out of 20–30 stacked micro-cubes.
2. **No Staircasing & No Cluttered Voxel Spam**
   - Do **not** build diagonal slopes or organic curves from jagged staircases of tiny cubes.
   - Keep coplanar pieces strictly flush on the same plane so seams disappear under a continuous UV region.
   - Avoid floating structural harnesses/frames (e.g., giant hollow back straps) that break silhouette readability in GUI, hand, or side views.
3. **Strict Uniform Pixel Density (Zero Mixels)**
   - Every visible face on every cube and plane MUST share the **exact same pixel-per-unit ratio** (standard vanilla block/item = **1 px per 1 model unit**; e.g., a `16×16` faceplate uses `16×16` pixels on a `32×32` texture atlas, and a `2`-unit thick edge uses exactly `2` pixels).
   - Never stretch a small UV patch across a long or wide face.
4. **Planes & Alpha-Cutout Overlays**
   - Use **2nd-layer alpha-cutout overlay cards** (offset `0.25–0.4` units proud of the base surface, like Minecraft's player hat layer) for brows, filigree, glowing trims, and markings.
   - Use **double-sided flat alpha-cutout planes** (`add_planes`) for thin ornate silhouettes: feathers/plumes, crowns, crescent crests, horns, tassels, ribbons, and flames.
5. **Jappa-Style Minecraft Pixel-Art Texturing**
   - Use crisp nearest-neighbor pixel art — never soft airbrush gradients or noisy photographic textures.
   - Build **3–5 step hue-shifted color ramps** per material: shift highlights warmer (toward yellow/gold) and shadows cooler (toward blue/purple/deep crimson) instead of pure brightness scaling.
   - Use **soft dark-tinted outlines** derived from the material's darkest ramp stop; avoid harsh pure-black (`#000000`) boxes around every 3D element.
   - Follow Minecraft's top-front directional lighting convention (top surfaces brightest, side edges slightly shaded, inner/back faces darkest).
6. **Java 1.20.1 (`java_block` 1.9.0) Compatibility**
   - Keep `format: "java_block"`, `format_version: "1.9.0"`.
   - Keep coordinates within `[-16, 32]`.
   - Use single-axis rotations in multiples of `22.5°` (`-45, -22.5, 0, 22.5, 45`).
   - Prevent Z-fighting: never put two textured faces on the exact same plane; maintain `≥ 0.25` unit separation for layered overlays.

---

## 2. Wearable Face Mask / Headwear Proportions (Player Head Fit)

- Standard Minecraft player head is `8×8×8` entity pixels (`0.5×0.5×0.5` blocks; center at `(0, -0.25, 0)`, face at `Z = -0.25`, outer hair/hat layer at `Z = -0.28125`).
- For **high-depth sculpted 3D wearable masks** (inspired by classic vanilla-friendly boss masks):
  - **V-Folded Oval Shell**: Split the 5-tier oval contour (`crown`, `forehead`, `face`, `jaw`, `chin`) along the vertical midline (`X = 8, Z = -2`) and fold the left/right halves back by `∓22.5°` Y so the mask genuinely wraps around the face with zero diagonal clipping.
  - **Chiseled Facial Reliefs**: Add a `45°` Y-rotated `nose_bridge` sealing the V-apex, plus proud `3D` overhanging `brow` ridges and `cheekbone` blocks locked to the same `∓22.5°` Y fold to form real deeply-recessed eye sockets.
  - **3D Ornaments**: Add `45°` Z diamond forehead medallions, solid `2×4×2` two-segment horns (combining `±22.5°/45°` Z flare on base with `±22.5°` X curve on tip for multi-axis 3D curvature while staying 100% single-axis per cube for Java `1.9.0`), 3D protruding fangs/teeth, and angled double-sided alpha-cutout plumes/wings (`±22.5°` / `±45°` Y).
  - **No Boxy Outlines**: Never paint dark 2D outlines on rectangular cube perimeters; let the stepped oval silhouette + Jappa shading carry edges.
  - **Head Alignment**: When rendered on `PlayerModel.head`, apply `translate(0, -0.25, -0.07)` and `scale(-0.625, -0.625, 0.625)` so even the rearmost V-folded cheek corners (`Z ≈ +2.5`) clear the player's `Z = -0.28125` outer hair layer cleanly.

---

## 3. Recommended `64×64` Atlas Layout (1 px = 1 Model Unit)

| Region (px) | UV (`0..16`) | Purpose |
| :--- | :--- | :--- |
| `(0, 0) → (16, 16)` | `[0, 0, 4, 4]` | Continuous front face canvas (`north` across the 5-tier V-folded shell) |
| `(0, 16) → (16, 32)` | `[0, 4, 4, 8]` | Inner lacquer backing (`south`) + harmonious `2px` side rim strips |
| `(16, 0) → (32, 16)` | `[4, 0, 8, 4]` | Sculpted 3D facial reliefs (brows, cheekbones, `45°` nose ridge, diamond clasp, fangs/teeth) |
| `(32, 0) → (64, 32)` | `[8, 0, 16, 8]` | Dedicated style-specific 3D horns, solid crowns, crescent blades & layered alpha-cutout plumes/wings |

> **Blockbench MCP Texture Cache Tip**: When overwriting an existing PNG at the same disk path with a new resolution (e.g., `32×32 → 64×64`), `import_texture` may serve Electron's cached old bitmap until reloaded via `eval_code`:
> `const t = Texture.all[0]; if (t) { t.source = t.path + '?v=' + Date.now(); t.load(); await new Promise(r => setTimeout(r, 200)); }`

---

## 4. Mandatory Blockbench MCP Verification Workflow

1. **Prototype One Hero Model First**: Build the first variant completely before batch-producing siblings.
2. **Verify Scale Against Player Reference**: Enable `preview_models` (`minecraft_player`) positioned/scaled to match the rendered head, and inspect with `capture_screenshot {include_reference_models: true}`.
3. **Inspect All Angles**: Run `capture_multi_view` (`north`, `isometric_right`, `east`, `top`, `south`) and actually visually inspect every rendered image for silhouette cleanliness, zero stretched UVs, zero Z-fighting, and cohesive MC style.
4. **Validate Geometry**: Run `validate_model` and resolve any warnings, detached parts, or unintended intersections before exporting.
5. **Save & Export Cleanly**: Save `.bbmodel` sources and export `java_block` `.json` (`1.9.0`) with proper namespace texture paths (`modid:item/...`), display transforms (`gui`, `head`, `firstperson`, `thirdperson`, `ground`, `fixed`), and `ambientocclusion: false` if flat crisp shading is desired.
