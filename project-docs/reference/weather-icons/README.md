# Weather icons — static revision 03

42 conditions × 2 phases = 84 distinct SVG files per palette. Three palettes: light, dark, monochrome (currentColor). 252 SVGs total. The 28 Open-Meteo codes map exactly to `manifest.json`; the 13 extensions are provider-specific, and unavailable is the fallback. Use the forecast timestamp’s is_day flag to select day/night. Do not infer dust, hail, or tornado merely from other weather variables.

## Design
24×24 viewBox, 1.55-unit primary cloud strokes, slightly lighter secondary strokes. Same geometry at widget and status-bar sizes. Transparent backgrounds. The small celestial phase cue on opaque weather indicates time, not actual sky visibility. Four-point stars, crescent moon, faceted hail, branched snow crystals, separate rain and ice symbols.

## Usage
Open preview.html in a browser. Sample temperatures are illustrative. Suggested sizes: 18–24 dp status bar and 48–80 dp widget; test in the actual launcher. The light and dark palettes describe UI surface color, independent of weather phase. Monochrome uses currentColor; when loaded as an external image, browser currentColor normally resolves to black. Inline SVG or native tinting allows theme color.

## Animation preparation
Each semantic element is a named SVG group (`cloud`, `sun`, `moon`, `star`, `phase`, `rain`, `snow`, `hail`, `ice`, `lightning`, `fog`, `wind`, etc.). Animate group transforms around their own centers and retain the static geometry when reduced motion is requested. No motion is implemented. Compound sky icons use explicitly drawn visible celestial arcs rather than background fills or raster masks. When converting to Android VectorDrawable, verify group transforms and color substitution. IDs are scoped to individual SVG files; prefix them if inlining multiple icons into one DOM.

## Mapping
See manifest.json. Open-Meteo weather_code codes use the WMO interpretation documented at https://open-meteo.com/en/docs. Extensions have null wmo_code and require explicit provider condition data. Wind, blizzard and tornado are not inferred from basic weather_code.
