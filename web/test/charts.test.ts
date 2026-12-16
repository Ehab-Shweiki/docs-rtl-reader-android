import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createRenderer } from '../src/core/renderer';
import { renderDiff } from '../src/core/diff';
import { chartBuild, chartConfig, chartLayout, parseChart, PLOTLY_2D, PLOTLY_3D, traceTypes } from '../src/viewer/charts';

// P4.31: الرسوم البيانية داخل Markdown، كتلة ```plotly

const page = { color: 'rgb(30, 30, 30)', font: 'Noto Sans Arabic, sans-serif' };

test('a plotly block is a chart block with its lines, its JSON kept as text until it is drawn', () => {
  const src = '# رسم\n\n```plotly\n{"data": [{"type": "box", "y": [1, 2, 3]}]}\n```\n';
  const html = createRenderer({ allowHtml: true }).render(src);
  assert.match(html, /<div class="[^"]*chart-block[^"]*" dir="ltr" data-line="2" data-line-end="5"/);
  assert.match(html, /<pre class="chart-src">\{&quot;data&quot;: \[\{&quot;type&quot;: &quot;box&quot;/);
  assert.doesNotMatch(html, /hljs/, 'not drawn as code');
});

test('the JSON is read with a sentence for each mistake', () => {
  assert.deepEqual(parseChart('{"data": [{"y": [1, 2]}]}'), { data: [{ y: [1, 2] }], layout: {}, config: {} });
  // قائمة وحدها هي البيانات
  assert.deepEqual(parseChart('[{"type": "pie", "values": [1, 2]}]').data, [{ type: 'pie', values: [1, 2] }]);
  assert.throws(() => parseChart('{"data": [1, 2'), /^Error: JSON: /);
  assert.throws(() => parseChart('{"layout": {}}'), /"data" must be a list of traces/);
  assert.throws(() => parseChart('{"data": []}'), /"data" must be a list of traces/);
  assert.throws(() => parseChart('{"data": [{}], "layout": [1]}'), /"layout" must be an object/);
  assert.throws(() => parseChart('{"data": [{}], "config": "x"}'), /"config" must be an object/);
  assert.throws(() => parseChart('"text"'), /expected an object with "data"/);
});

test('a chart with a third dimension needs the 3D part of the library; every other chart the flat part', () => {
  const flat = parseChart('{"data": [{"type": "box", "y": [1]}, {"y": [2]}, {"type": "heatmap", "z": [[1]]}]}');
  assert.deepEqual(traceTypes(flat), ['box', 'scatter', 'heatmap'], 'no type is a scatter');
  assert.equal(chartBuild(flat), PLOTLY_2D);
  for (const t of ['scatter3d', 'surface', 'mesh3d', 'cone', 'streamtube', 'volume', 'isosurface']) {
    assert.equal(chartBuild(parseChart(`{"data": [{"type": "${t}"}]}`)), PLOTLY_3D, t);
  }
});

test("the page's colours fill what the file did not write, and the file's own layout wins", () => {
  const spec = parseChart('{"data": [{"y": [1]}], "layout": {"title": {"text": "عنوان"}, "height": 300}}');
  const light = chartLayout(spec, 'light', page, false);
  const t = light.template as { layout: Record<string, any> };
  assert.equal(t.layout.paper_bgcolor, 'rgba(0,0,0,0)');
  assert.deepEqual(t.layout.font, { color: page.color, family: page.font });
  assert.equal(light.height, 300);
  assert.deepEqual(light.title, { text: 'عنوان' });
  assert.equal(light.dragmode, undefined, 'a mouse drags to zoom, as Plotly does');
  const dark = chartLayout(spec, 'dark', page, false).template as { layout: Record<string, any> };
  assert.notEqual(dark.layout.xaxis.gridcolor, t.layout.xaxis.gridcolor, 'grid lines seen on a dark page');
  // قالب الملف يغلب
  const own = chartLayout(parseChart('{"data": [{"y": [1]}], "layout": {"template": {"layout": {}}}}'), 'dark', page, false);
  assert.deepEqual(own.template, { layout: {} });
});

test('on a touch screen a flat chart leaves a finger drag to the page, unless the file chose', () => {
  assert.equal(chartLayout(parseChart('{"data": [{"y": [1]}]}'), 'light', page, true).dragmode, false);
  assert.equal(chartLayout(parseChart('{"data": [{"y": [1]}], "layout": {"dragmode": "pan"}}'), 'light', page, true).dragmode, 'pan');
  // الثلاثي الأبعاد يغطّيه غطاء يُلمس ليُطلق؛ لا يُغيَّر سحبه
  assert.equal(chartLayout(parseChart('{"data": [{"type": "surface", "z": [[1]]}]}'), 'light', page, true).dragmode, undefined);
});

test('the chart resizes with the page, has no wheel zoom and no image download, unless the file says so', () => {
  const c = chartConfig(parseChart('{"data": [{"y": [1]}]}'));
  assert.equal(c.responsive, true);
  assert.equal(c.scrollZoom, false);
  assert.equal(c.displaylogo, false);
  assert.ok((c.modeBarButtonsToRemove as string[]).includes('toImage'));
  assert.equal(chartConfig(parseChart('{"data": [{"y": [1]}], "config": {"scrollZoom": true}}')).scrollZoom, true);
});

test('nothing in the file can turn on sending the chart to Plotly on the network', () => {
  const c = chartConfig(parseChart('{"data": [{"y": [1]}], "config": {"showSendToCloud": true, "showEditInChartStudio": true, "plotlyServerURL": "https://example.com", "modeBarButtonsToRemove": ["zoom2d"]}}'));
  assert.equal(c.showSendToCloud, false);
  assert.equal(c.showEditInChartStudio, false);
  assert.equal(c.plotlyServerURL, '');
  const removed = c.modeBarButtonsToRemove as string[];
  for (const b of ['sendChartToCloud', 'sendDataToCloud', 'editInChartStudio']) assert.ok(removed.includes(b), b);
  assert.ok(removed.includes('zoom2d'), "the file's own choice is kept");
  assert.ok(!removed.includes('toImage'), 'the file chose its own list');
});

test('a changed chart is compared whole: the old chart and the new one, not word by word in its JSON', () => {
  const oldText = '# رسم\n\n```plotly\n{"data": [{"type": "bar", "y": [1, 2]}]}\n```\n';
  const newText = '# رسم\n\n```plotly\n{"data": [{"type": "bar", "y": [1, 3]}]}\n```\n';
  const html = renderDiff(createRenderer({ allowHtml: true }), oldText, newText, { direction: 'rtl' }, 'word', 'inline').html;
  const blocks = html.match(/class="[^"]*chart-block/g) ?? [];
  assert.equal(blocks.length, 2, 'the old chart and the new one');
  assert.doesNotMatch(html, /<ins|<del/, 'no word marks inside the JSON');
});
