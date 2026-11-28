'use strict';
// Functional check that the layout of a saved SysML view (DiagramView.layout,
// see SysmlLayout) is followed by the browser (TeaVM) engine with elkjs.
//
// usage: node check-sysml-layout.js target=<dir-or-js> [explore]
//   target   a directory containing plantuml.js, elk.bundled.js and viz-global.js,
//            or a path to the engine .js file itself (plantuml-mit.js...)
//   explore  print where the elements are drawn instead of checking
//
// Each case draws a view of the kettle workspace (vega/sysml/workspace) with
// and without hints and compares where the elements named by data-sysml-name
// are drawn (the boxes of the SVG groups):
//
// - along the flow (above/below going down, left of/right of going right) an
//   element is drawn in a layer after the other;
// - across the flow, elements of one layer are drawn in the order of the hints;
// - first and last put an element in the first or last layer;
// - on <side> puts a port on that side of its owner;
// - order puts the lifelines of a sequence view in that order;
// - at (x, y) moves an element, with what it holds, the others staying, and
//   the edges that join it follow it;
// - a hint for an element the diagram does not draw changes nothing.
const fs = require('fs');
const path = require('path');
const { pathToFileURL } = require('url');
const { createCheckReporter, isErrorImage } = require('../lib/browser-check');
const { createMountedServer, startServer } = require('../lib/browser-http');
const { resolveEngineSpec } = require('../lib/browser-cli');
const { createModulePageHtml, loadPlaywright, makeRenderModuleBody, openReadyPage, renderOn } = require('../lib/browser-page');

const args = process.argv.slice(2);
const targetArg = args.find(a => a.startsWith('target='));
if (!targetArg) {
  console.error('usage: node check-sysml-layout.js target=<dir-or-js> [explore]');
  process.exit(2);
}
const { dir, file } = resolveEngineSpec(targetArg.slice('target='.length));
const explore = args.includes('explore');
const pw = loadPlaywright();

for (const needed of ['viz-global.js', 'elk.bundled.js'])
  if (!fs.existsSync(path.join(dir, needed))) {
    console.error(needed + ' not found next to the engine in ' + dir);
    process.exit(2);
  }

const WORKSPACE = path.resolve(__dirname, '..', '..', 'src', 'test', 'resources', 'vega', 'sysml', 'workspace');
const KETTLE = ['MODEL', 'StrictDocWorkspace', 'TRK-STK', 'STK-001', 'TRK-SYS', 'SYS-F-HEATING', 'SYS-001', 'SYS-002',
  'TRK-BEH', 'BEH-001'];
const read = id => fs.readFileSync(path.join(WORKSPACE, id + '.sysml'), 'utf8');

// A view of the kettle, with these exposes, options and layout lines
const viewText = (type, exposes, options, layout) => `package 'VIEW-T' {
    view <'VIEW-T'> 'Test'${type ? ' : ' + type : ''} {
        @StrictDocWorkspace::DiagramView { options = "${options}"; plantuml = ""; layout = "${layout.join('\\n').replace(/"/g, '\\"')}"; }
${exposes.map(e => '        expose ' + e + ';').join('\n')}
    }
}
`;

const server = createMountedServer({
  routes: {
    '/index.html': {
      contentType: 'text/html',
      body: createModulePageHtml({
        bodyHtml: '<script src="/viz-global.js"></script>',
        modulePath: `/${file}`,
        moduleBody: makeRenderModuleBody({}),
      }),
    },
  },
  mounts: [{ prefix: '/', dir }],
});

const { check, finish } = createCheckReporter();
const RENDER = { maxTextLength: 400, timeoutMs: 60000 };

// Where each named element is drawn: its box in the SVG
const boxes = page => page.evaluate(() => {
  const result = {};
  // The ends of the drawn edges
  // The ends of the drawn edges: the paths with no fill outside the elements
  result.links = [...document.querySelectorAll('#out svg path[fill="#00000000"]')]
    .filter(p => !p.closest('g[data-sysml-name]')).map(p => {
    const n = (p.getAttribute('d') || '').match(/-?[0-9.]+/g) || [];
    return n.length < 4 ? null : [[+n[0], +n[1]], [+n[n.length - 2], +n[n.length - 1]]];
  }).filter(e => e);
  for (const g of document.querySelectorAll('#out svg g[data-sysml-name]')) {
    const b = g.getBBox();
    result[g.getAttribute('data-sysml-name')] = { x: Math.round(b.x), y: Math.round(b.y), w: Math.round(b.width), h: Math.round(b.height) };
  }
  return result;
});

(async () => {
  globalThis.window = globalThis;
  globalThis.self = globalThis;
  const engine = await import(pathToFileURL(path.join(dir, file)).href);
  const port = await startServer(server);
  const browser = await pw.chromium.launch({ headless: true });
  const { page, errors } = await openReadyPage(browser, `http://127.0.0.1:${port}/index.html`, { polling: 200 });

  const SEQUENCE_DIR = path.resolve(WORKSPACE, '..', 'profiles');
  const kettle = view => ({ names: [...KETTLE.map(id => id + '.sysml'), 'VIEW-T.sysml'], texts: [...KETTLE.map(read), view] });
  const sequence = view => ({
    names: ['StrictDocWorkspace.sysml', 'sequence.sysml', 'VIEW-T.sysml'],
    texts: [read('StrictDocWorkspace'), fs.readFileSync(path.join(SEQUENCE_DIR, 'sequence.sysml'), 'utf8'), view],
  });
  const pump = view => ({
    names: ['StrictDocWorkspace.sysml', 'pump.sysml', 'VIEW-T.sysml'],
    texts: [read('StrictDocWorkspace'), fs.readFileSync(path.join(WORKSPACE, '..', 'pump.sysml'), 'utf8'), view],
  });
  const lines = f => new Promise((resolve, reject) =>
    engine.sysmlToPlantUml(f.names, f.texts, ['diagram=VIEW-T'], resolve, e => reject(new Error(String(e)))))
    .then(l => ['@startuml', ...[].concat(l).join('\n').split('\n'), '@enduml']);

  // Draws the view and gives the boxes of its elements, or the error
  async function draw([files, type, exposes, options], layout) {
    let text;
    try {
      text = await lines(files(viewText(type, exposes, options, layout || [])));
    } catch (e) {
      return { error: e.message };
    }
    const r = await renderOn(page, text, RENDER);
    if (r.thrown || !r.svg || isErrorImage(r.svg))
      return { error: r.thrown || r.text.slice(0, 200) };
    const b = await boxes(page);
    const links = b.links;
    delete b.links;
    return { boxes: b, links };
  }

  const REQS = [kettle, null, ["'SYS-001'"], 'depth=2'];
  const REQS_H = [kettle, null, ["'SYS-001'"], 'depth=2 orientation=horizontal'];
  const PACKAGES = [kettle, null, ["'TRK-STK'", "'TRK-SYS'"], 'packages=true'];
  const STATES = [kettle, 'StateTransitionView', ["'BEH-001'"], ''];
  const SEQUENCE = [sequence, 'SequenceView', ["'TestSequence3'"], ''];
  const PUMP = [pump, 'InterconnectionView', ["'TestInterconnect1'"], ''];
  const CASES = { REQS, REQS_H, PACKAGES, STATES, SEQUENCE, PUMP };

  if (explore && args.includes('svg')) {
    const shot = args.find(a => a.startsWith('png='));
    const layout = (args.find(a => a.startsWith('layout=')) || 'layout=').slice(7).split('|').filter(l => l);
    const which = { REQS, PACKAGES, STATES, PUMP }[(args.find(a => a.startsWith('case=')) || 'case=REQS').slice(5)];
    const text = await lines(which[0](viewText(which[1], which[2], which[3], layout)));
    const r = await renderOn(page, text, RENDER);
    if (shot) {
      await page.locator('#out svg').screenshot({ path: shot.slice(4) });
      console.log('wrote', shot.slice(4));
    } else {
      console.log(r.svg.replace(/<text[^>]*>[^<]*<\/text>/g, '').slice(0, 6000));
    }
  } else if (explore) {
    for (const [label, c] of Object.entries(CASES)) {
      const r = await draw(c);
      console.log(label, r.error || JSON.stringify(r.boxes));
    }
  } else {
    const S1 = "'SYS-001'", S2 = "'SYS-002'", K1 = "'STK-001'";
    const box = (r, name) => (r.boxes && r.boxes[name]) || null;
    const why = r => r.error || JSON.stringify(r.boxes);
    // a check of the boxes of a drawing with this layout
    async function expect(label, c, layout, test) {
      const r = await draw(c, layout);
      let ok = false;
      try {
        ok = !r.error && test(r);
      } catch (e) {
        ok = false;
      }
      check(label, ok, why(r));
      return r;
    }

    const base = await draw(REQS);
    check('requirements view: SYS-001 is left of SYS-002 without hints',
      box(base, S1) && box(base, S2) && box(base, S1).x < box(base, S2).x && box(base, S1).y === box(base, S2).y, why(base));
    await expect('across the flow (down): SYS-002 left of SYS-001', REQS, [`${S2} left of ${S1}`],
      r => box(r, S2).x < box(r, S1).x);
    await expect('across the flow (down): SYS-001 right of SYS-002', REQS, [`${S1} right of ${S2}`],
      r => box(r, S2).x < box(r, S1).x);
    await expect('along the flow (down): SYS-001 above SYS-002', REQS, [`${S1} above ${S2}`],
      r => box(r, S1).y + box(r, S1).h <= box(r, S2).y);
    await expect('along the flow (down): SYS-002 below SYS-001', REQS, [`${S2} below ${S1}`],
      r => box(r, S1).y + box(r, S1).h <= box(r, S2).y);
    await expect('first: SYS-002 in the first layer', REQS, [`${S2} first`],
      r => Object.values(r.boxes).every(b => box(r, S2).y <= b.y) && box(r, K1).y > box(r, S2).y);
    await expect('last: STK-001 in the last layer', REQS, [`${K1} last`],
      r => Object.values(r.boxes).every(b => box(r, K1).y >= b.y));
    const stale = await draw(REQS, ["'SYS-999' left of 'SYS-001'"]);
    check('a hint for an element not drawn changes nothing', JSON.stringify(stale.boxes) === JSON.stringify(base.boxes), why(stale));

    const baseH = await draw(REQS_H);
    check('horizontal requirements view: SYS-001 is above SYS-002 without hints',
      box(baseH, S1) && box(baseH, S2) && box(baseH, S1).y < box(baseH, S2).y && box(baseH, S1).x === box(baseH, S2).x, why(baseH));
    await expect('across the flow (right): SYS-002 above SYS-001', REQS_H, [`${S2} above ${S1}`],
      r => box(r, S2).y < box(r, S1).y);
    await expect('along the flow (right): SYS-001 left of SYS-002', REQS_H, [`${S1} left of ${S2}`],
      r => box(r, S1).x + box(r, S1).w <= box(r, S2).x);

    const T1 = "'TRK-STK'", T2 = "'TRK-SYS'";
    const baseP = await draw(PACKAGES);
    check('packages view: the trackers are drawn', box(baseP, T1) && box(baseP, T2), why(baseP));
    check('packages view: TRK-STK is above TRK-SYS without hints', box(baseP, T1).y + box(baseP, T1).h <= box(baseP, T2).y, why(baseP));
    await expect('packages along the flow: TRK-SYS above TRK-STK', PACKAGES, [`${T2} above ${T1}`],
      r => box(r, T2).y + box(r, T2).h <= box(r, T1).y);

    const IDLE = "'BEH-001'::top::idle", HEATING = "'BEH-001'::top::heating", INIT = "'BEH-001'::top::init";
    const RAMP = "'BEH-001'::top::heating::regions::ramp", HOLD = "'BEH-001'::top::heating::regions::hold";
    const baseS = await draw(STATES);
    check('state view: the states are drawn', box(baseS, IDLE) && box(baseS, HEATING) && box(baseS, RAMP), why(baseS));
    await expect('state view: idle above heating', STATES, [`${IDLE} above ${HEATING}`],
      r => box(r, IDLE).y + box(r, IDLE).h <= box(r, HEATING).y);
    check('state view: init is left of heating, idle below it, without hints',
      box(baseS, INIT).x + box(baseS, INIT).w <= box(baseS, HEATING).x && box(baseS, IDLE).y >= box(baseS, HEATING).y + box(baseS, HEATING).h, why(baseS));
    await expect('state view: idle first, in the layer of heating', STATES, [`${IDLE} first`],
      r => box(r, IDLE).y < box(r, HEATING).y + box(r, HEATING).h);
    await expect('state view, top level across the flow: heating left of init', STATES, [`${HEATING} left of ${INIT}`],
      r => box(r, HEATING).x + box(r, HEATING).w <= box(r, INIT).x);
    const nested = await draw(STATES, [`${HOLD} left of ${RAMP}`]);
    check('state view: a hint across the flow inside a composite state is left out', JSON.stringify(nested.boxes) === JSON.stringify(baseS.boxes), why(nested));

    const L = n => `TestSequence3::interaction::lifelines::${n}`;
    const order = r => Object.entries(r.boxes).filter(([k]) => k.startsWith(L(''))).sort((a, b) => a[1].x - b[1].x).map(([k]) => k.slice(L('').length));
    const baseQ = await draw(SEQUENCE);
    check('sequence view: the lifelines are drawn', !baseQ.error && order(baseQ).length >= 4, why(baseQ));
    const wanted = [...order(baseQ)].reverse();
    await expect('sequence view: order reverses the lifelines', SEQUENCE, ['order ' + wanted.map(L).join(', ')],
      r => JSON.stringify(order(r)) === JSON.stringify(wanted));
    const two = order(baseQ);
    await expect('sequence view: order of two keeps the others in place', SEQUENCE, [`order ${L(two[2])}, ${L(two[0])}`],
      r => JSON.stringify(order(r)) === JSON.stringify([two[2], two[1], two[0], ...two.slice(3)]));

    const wrong = await draw(SEQUENCE, [`${L(two[0])} left of ${L(two[1])}`]);
    check('a sequence view refuses hints other than order', !!wrong.error && wrong.error.includes('takes only order hints'), why(wrong));
    const wrong2 = await draw(REQS, [`order ${S1}, ${S2}`]);
    check('order is refused outside a sequence view', !!wrong2.error && wrong2.error.includes('order is for the lifelines'), why(wrong2));

    const A1 = 'TestInterconnect1::pumpSystem::A1';
    const centre = (r, n) => box(r, n).x + box(r, n).w / 2;
    const baseI = await draw(PUMP);
    check('interconnection view: J1 is on the left of A1, J2 on its right, without hints',
      centre(baseI, A1 + '::J1') < centre(baseI, A1) && centre(baseI, A1 + '::J2') > centre(baseI, A1), why(baseI));
    await expect('interconnection view: J1 on right, J2 on left', PUMP, [`${A1}::J1 on right`, `${A1}::J2 on left`],
      r => centre(r, A1 + '::J1') > centre(r, A1) && centre(r, A1 + '::J2') < centre(r, A1));

    // Pins: a pinned element moves by as much as its pin, the others stay
    const same = (a, b, names) => names.every(n => JSON.stringify(box(a, n)) === JSON.stringify(box(b, n)));
    // measured from an element that does not move: the drawing starts at its top left element
    const moved = (a, b, n, dx, dy, ref) => {
      const ox = ref ? box(b, ref).x - box(a, ref).x : 0, oy = ref ? box(b, ref).y - box(a, ref).y : 0;
      return Math.abs(box(b, n).x - box(a, n).x - ox - dx) <= 1 && Math.abs(box(b, n).y - box(a, n).y - oy - dy) <= 1;
    };
    // every edge ends on (or next to) a box: the edges of a moved node follow it
    const ends = r => r.links.every(l => l.every(([x, y]) => Object.values(r.boxes).some(b =>
      x >= b.x - 12 && x <= b.x + b.w + 12 && y >= b.y - 12 && y <= b.y + b.h + 12)));
    const p1 = await draw(REQS, [`${S2} at (600, 400)`]);
    const p2 = await draw(REQS, [`${S2} at (700, 450)`]);
    check('at: a pinned element moves by as much as its pin', !p1.error && !p2.error && moved(p1, p2, S2, 100, 50), why(p2));
    check('at: the other elements stay where the layout put them', !p1.error && same(base, p1, [K1, S1]), why(p1));
    check('at: the edges of the pinned element follow it', !p1.error && p1.links.length > 0 && ends(p1), JSON.stringify(p1.links));
    check('at: the edges end on the elements without pins too', ends(base), JSON.stringify(base.links));
    const pStale = await draw(REQS, ["'SYS-999' at (600, 400)"]);
    check('at: a pin for an element not drawn changes nothing', JSON.stringify(pStale.boxes) === JSON.stringify(base.boxes), why(pStale));

    const c1 = await draw(PACKAGES, [`${T1} at (700, 20)`]);
    const c2 = await draw(PACKAGES, [`${T1} at (760, 60)`]);
    check('at: a pinned package moves with what it holds', !c1.error && !c2.error && moved(c1, c2, T1, 60, 40, T2) && moved(c1, c2, K1, 60, 40, T2), why(c2));
    check('at: the edges into a pinned package follow it', !c1.error && ends(c1), JSON.stringify(c1.links));
    const H = "'SYS-F-HEATING'";
    const n1 = await draw(PACKAGES, [`${S1} at (20, 40)`]);
    const n2 = await draw(PACKAGES, [`${S1} at (60, 70)`]);
    check('at: an element inside a package is pinned in the frame of the package', !n1.error && !n2.error && moved(n1, n2, S1, 40, 30) && same(n1, n2, [T1, K1]), why(n2));
    const n3 = await draw(PACKAGES, [`${S1} at (500, 40)`]);
    check('at: the package grows to hold an element pinned past its side',
      !n3.error && box(n3, H).w > box(baseP, H).w && box(n3, S1).x + box(n3, S1).w <= box(n3, H).x + box(n3, H).w, why(n3));

    check('no unhandled page errors', errors.length === 0, errors.join(' | '));
  }

  await page.close();
  await browser.close();
  server.close();
  if (!explore)
    finish();
})().catch(e => {
  console.error(e);
  process.exit(1);
});
