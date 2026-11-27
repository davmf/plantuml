'use strict';
// Functional check that the SVG of a SysML view names the elements it draws, in
// the browser (TeaVM) engine with the elkjs layout that hosts such as StrictDoc use.
//
// usage: node check-sysml-names.js target=<dir-or-js>
//   target   a directory containing plantuml.js, elk.bundled.js and viz-global.js,
//            or a path to the engine .js file itself (plantuml-mit.js...)
//
// !include_sysml writes `!pragma sysml_name <alias> <reference>` for each element
// it draws, and the SVG has the reference as data-sysml-name on the element's
// group (see SysmlNames). The JVM side is checked by SysmlNamesTest with
// Smetana; this pins the elkjs path, where clusters are drawn by MyElkCluster:
//
// - the boxes of a requirements view, the states and composite state of a state
//   view, and the packages of a packages view carry their references;
// - each named group draws something;
// - a diagram that is not from !include_sysml has no data-sysml-name.
const fs = require('fs');
const path = require('path');
const { pathToFileURL } = require('url');
const { createCheckReporter, isErrorImage } = require('../lib/browser-check');
const { parseTargetArg } = require('../lib/browser-cli');
const { createMountedServer, startServer } = require('../lib/browser-http');
const { createModulePageHtml, loadPlaywright, makeRenderModuleBody, openReadyPage, renderOn } = require('../lib/browser-page');

const scriptName = path.basename(__filename, '.js');
const { dir, file } = parseTargetArg(process.argv, `node ${scriptName}.js target=<dir-or-js>`);
const pw = loadPlaywright();

for (const needed of ['viz-global.js', 'elk.bundled.js'])
  if (!fs.existsSync(path.join(dir, needed))) {
    console.error(needed + ' not found next to the engine in ' + dir);
    process.exit(2);
  }

const WORKSPACE = path.resolve(__dirname, '..', '..', 'src', 'test', 'resources', 'vega', 'sysml', 'workspace');
const KETTLE = ['MODEL', 'StrictDocWorkspace', 'TRK-STK', 'STK-001', 'TRK-SYS', 'SYS-F-HEATING', 'SYS-001', 'SYS-002',
  'TRK-BEH', 'BEH-001', 'VIEW-001', 'VIEW-002', 'VIEW-003'];
const names = KETTLE.map(id => id + '.sysml');
const texts = KETTLE.map(id => fs.readFileSync(path.join(WORKSPACE, id + '.sysml'), 'utf8'));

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
const RENDER = { includeShapeCounts: true, maxTextLength: 400, timeoutMs: 60000 };

// The names of the groups of an SVG, and whether each group draws something
const namedGroups = page => page.evaluate(() => [...document.querySelectorAll('#out svg g[data-sysml-name]')]
  .map(g => ({ name: g.getAttribute('data-sysml-name'), drawn: g.querySelectorAll('path,polygon,rect,ellipse,circle,line,text').length > 0 })));

const sameSet = (a, b) => a.length === b.length && a.every(x => b.includes(x));

(async () => {
  // The PlantUML text of the views, from the engine itself (no DOM needed)
  globalThis.window = globalThis;
  globalThis.self = globalThis;
  const engine = await import(pathToFileURL(path.join(dir, file)).href);
  const view = options => new Promise((resolve, reject) =>
    engine.sysmlToPlantUml(names, texts, options, resolve, e => reject(new Error(String(e)))))
    .then(lines => ['@startuml', ...[].concat(lines).join('\n').split('\n'), '@enduml']);

  const port = await startServer(server);
  const browser = await pw.chromium.launch({ headless: true });
  const { page, errors } = await openReadyPage(browser, `http://127.0.0.1:${port}/index.html`, { polling: 200 });

  const cases = [
    ['requirements view (VIEW-003)', ['diagram=VIEW-003'], ["'STK-001'", "'SYS-001'", "'SYS-002'"]],
    ['state view (VIEW-001)', ['diagram=VIEW-001'], ["'BEH-001'::top::heating", "'BEH-001'::top::heating::regions::start",
      "'BEH-001'::top::heating::regions::ramp", "'BEH-001'::top::heating::regions::hold"]],
    ['packages view (VIEW-002)', ['diagram=VIEW-002'], ["'TRK-STK'", "'TRK-SYS'", "'SYS-F-HEATING'", "'STK-001'",
      "'SYS-001'", "'SYS-002'"]],
  ];
  for (const [label, options, expected] of cases) {
    const lines = await view(options);
    check(`${label}: the text lays out with elkjs`, lines.includes('!pragma layout elk'), 'no ELK pragma');
    const r = await renderOn(page, lines, RENDER);
    if (r.thrown || !r.svg || isErrorImage(r.svg)) {
      check(`${label} renders`, false, r.thrown || r.text.slice(0, 160));
      continue;
    }
    const groups = await namedGroups(page);
    const got = groups.map(g => g.name);
    check(`${label}: the SVG names its elements`, sameSet(got, expected), 'got ' + JSON.stringify(got));
    const empty = groups.filter(g => !g.drawn).map(g => g.name);
    check(`${label}: each named group draws something`, empty.length === 0, 'empty: ' + JSON.stringify(empty));
  }

  const plain = await renderOn(page, ['@startuml', '!pragma layout elk', 'package P {', '  class A', '}', 'class B', 'A --> B', '@enduml'], RENDER);
  check('a diagram not from !include_sysml has no data-sysml-name', !!plain.svg && !plain.svg.includes('data-sysml-name'),
    plain.svg ? 'found one' : 'no svg');

  check('no unhandled page errors', errors.length === 0, errors.join(' | '));
  await page.close();
  await browser.close();
  server.close();
  finish();
})().catch(e => {
  console.error(e);
  process.exit(1);
});
