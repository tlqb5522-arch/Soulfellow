# Soulfellow Crop Season HUD + Almanac Texture Fix 0.2

## Changes
- Adds `CropSeasonDisplay` as a client-only HUD layer using Fabric `HudElementRegistry`.
- Registers it from `SoulfellowClient`.
- Shows crop name, current season, and seasonal status when the crosshair targets a known vanilla `CropBlock`.
- Reads live values from the existing `SeasonManager` and `CropSeasonRegistry`.
- Adds the HUD localization key to Vietnamese and English language files.
- Adds explicit UV coordinates to the existing almanac block model.

## Apply
Copy the included `src/` contents into the project's `src/` directory.
Do not replace crop tags. Keep `data/soulfellow/tags/block/crops/year_round.json` unchanged.

## Validation
Prepared against the supplied source archive. That archive has no Gradle build files/wrapper, so compilation has not been verified here. Build in the full local project on Minecraft 26.3 / Fabric API 0.167.0+26.3.

## Expected HUD behavior
Aim at a tagged crop block (wheat, carrots, potatoes, beetroot, melon stem, or pumpkin stem). A compact two-line panel appears below the crosshair. Untagged/non-crop blocks do not show the panel.
