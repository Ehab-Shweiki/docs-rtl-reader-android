[↑ ADRs](README.md) · [Root](../../README.md)

# ADR-0010 - Charts in Markdown: a ```` ```plotly ```` block, drawn by two partial Plotly bundles loaded on demand

Status: accepted (2026-12-16, with [P4.31](../roadmap/phase-4-polish.md#p431); owner: "a light
library, loaded only when needed, for advanced charts such as scatter, box plots, heat maps, 3D
charts and interactive charts, inside the md file itself").

## Context

The viewer drew formulas (KaTeX) and diagrams (Mermaid), but no chart of data. The owner asked for
charts written in the Markdown file itself and drawn by a library loaded only when a document has
one. Several things limit the choice:

| Limit | Why |
| --- | --- |
| No script from the file | A repository's Markdown is untrusted. The page's Content Security Policy allows only the app's own scripts (`script-src 'self'`), and a chart must not need that to change: its source has to be data, not code |
| No network | The viewer reads nothing from the internet but a file's own images. The library ships inside the app, as KaTeX and Mermaid do, and is loaded only when needed |
| The kinds asked for | Scatter, box, heat map, 3D and interactive charts (zoom, pan, hover, toggles), with Arabic titles |
| Size | Every byte is in the APK and the MSI. A document with charts can wait for its library; a document without one must not load it |
| Both apps | Android's WebView and the desktop's Chromium (JCEF) draw the same viewer |
| Touch | On a phone a chart must not trap the page's scrolling |

## Decision

1. **A ```` ```plotly ```` fence holds a JSON object**, `{"data": [...], "layout": {...},
   "config": {...}}`, or a bare list of traces. This is Plotly's own JSON form, so a chart is
   written as Plotly documents it. A broken JSON or a missing `data` shows the source with a line
   saying why, as a broken diagram does.
2. **Plotly.js 4.3.1 in two of its partial bundles** (MIT), copied from npm into the app's files by
   the build:

   | File | Traces | Size | Deflated |
   | --- | --- | --- | --- |
   | `plotly-cartesian.min.js` | scatter, bar, box, violin, heatmap, histogram, histogram2d, histogram2dcontour, contour, image, pie, scatterternary | 1.39 MB | 0.47 MB |
   | `plotly-gl3d.min.js` | scatter, scatter3d, surface, mesh3d, isosurface, volume, cone, streamtube | 1.75 MB | 0.56 MB |

   A document loads the 2D bundle if its charts are all 2D, and the 3D bundle only if one of
   them is 3D. A trace type in neither bundle (`sankey`, `treemap`, maps and others) shows an
   error that names it. Neither bundle evaluates code from the page; the 3D bundle's one
   `new Function` is a fallback for an old global object and is never reached in Chromium.
3. **The app decides what the file cannot:**
   - the chart follows the theme (clear background, the page's font and colour, grid and axis
     colours for light or dark), unless the file brings its own template;
   - a small mode bar: zoom, pan, zoom in and out, reset; a file may choose other buttons;
   - Plotly 4's buttons that send a chart to Plotly's cloud are always removed, with the cloud
     options off, and a file cannot turn them on;
   - on a touch screen a 2D chart does not pan or zoom by dragging unless the file asks for it,
     so the page scrolls over it;
   - a 3D chart takes every drag, so on a touch screen it is covered by a clear layer that says
     *Tap to rotate the chart*. A tap lifts the layer, and the layer comes back when the chart
     leaves the screen.
4. **A chart in a comparison** is compared whole, as a formula or a diagram is: the old and the new
   chart are both drawn. **In an exported page** each chart becomes a picture (SVG for 2D, PNG for
   3D), so the page needs no script.

## Consequences

- The APK grows by about 1 MB, the two bundles compressed. A document without a chart loads
  neither.
- The source of a chart is plain data that GitHub shows as a JSON code block; it is readable and
  can be compared line by line in a text diff.
- Charts are limited to the traces of the two bundles. Another kind would need another bundle
  (Plotly ships `geo`, `finance`, `mapbox` and others) and a decision about its size.
- 3D needs WebGL. Where the WebView has none, Plotly shows its own message (in English) in the
  chart's place; this was not tried.
- On a touch screen a 3D chart needs one tap before it turns.

## Alternatives that were weighed

| Option | Why not |
| --- | --- |
| The full Plotly bundle | Every trace type in about 6.2 MB minified, loaded even for one box plot. The two partial bundles cover every kind asked for at about half its size, and a 2D document loads the smaller one only |
| ECharts 6 with ECharts GL for 3D | Its charts are configured with options that may hold JavaScript functions (formatters), which a JSON fence cannot carry, so many of its examples would not work. 3D is a second library with its own WebGL stack. No smaller for the same kinds |
| Vega-Lite (vega-embed 7) | A declarative JSON grammar that fits a fence well, but it has no 3D charts and no surfaces, which the owner asked for |
| Charts drawn by the app's own code (SVG) | Box plots, contours, 3D and the interaction would mean writing and keeping a charting library |
| A script in the Markdown file | Breaks the Content Security Policy and lets a repository run code in the app |
