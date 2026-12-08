// Java Upgrade Radar page. The analysis itself is the Java code compiled to radar.js (window.javaUpgradeRadar).
'use strict';

const $ = (s) => document.querySelector(s);
const el = (tag, attrs, ...kids) => {
  const e = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs || {})) {
    if (k === 'class') e.className = v; else if (k === 'text') e.textContent = v; else e.setAttribute(k, v);
  }
  for (const k of kids) if (k != null) e.append(k);
  return e;
};
const fmt = (n) => (Math.round(n * 10) / 10).toLocaleString('en');
const whole = (n) => Math.round(n).toLocaleString('en');
const plural = (n, w) => `${n.toLocaleString('en')} ${w}${n === 1 ? '' : 's'}`;
const SEV = { BLOCKER: 'Blocker', REQUIRED: 'Required', ADVISED: 'Advised' };
const MAX_FILE = 2000000;

let current = null; // {report, title, packed, target, caseInfo}
let started = false;

function radar() {
  if (!started) { main([]); started = true; }
  return window.javaUpgradeRadar;
}

// ---------------------------------------------------------------- theme
(function theme() {
  const root = document.documentElement;
  try { const t = localStorage.getItem('radar-theme'); if (t) root.dataset.theme = t; } catch (e) { /* private mode */ }
  $('#theme').addEventListener('click', () => {
    const dark = root.dataset.theme ? root.dataset.theme === 'dark' : matchMedia('(prefers-color-scheme: dark)').matches;
    root.dataset.theme = dark ? 'light' : 'dark';
    try { localStorage.setItem('radar-theme', root.dataset.theme); } catch (e) { /* ignore */ }
  });
})();

// ---------------------------------------------------------------- tabs
for (const b of document.querySelectorAll('.tabs button')) {
  b.addEventListener('click', () => {
    for (const o of document.querySelectorAll('.tabs button')) o.setAttribute('aria-selected', String(o === b));
    for (const p of document.querySelectorAll('[data-pane]')) p.hidden = p.dataset.pane !== b.dataset.tab;
  });
}

// ---------------------------------------------------------------- case studies
let cases = [];
async function loadCases() {
  cases = await (await fetch('cases/index.json')).json();
  const list = $('#case-list');
  for (const c of cases.filter((x) => x.file)) {
    const b = el('button', { class: 'case', type: 'button', 'aria-pressed': 'false' },
      el('strong', { text: c.name }), el('span', { text: c.description }),
      c.eval ? el('span', { text: `Predicted ${c.eval.correct} of ${c.eval.changed} changed files · precision ${c.eval.precision}` }) : null);
    b.addEventListener('click', () => openCase(c, b));
    list.append(b);
  }
  renderEval();
  const first = cases.find((x) => x.file);
  if (first) openCase(first, list.firstChild, true);
}

async function openCase(c, button, quiet) {
  for (const b of document.querySelectorAll('.case')) b.setAttribute('aria-pressed', String(b === button));
  const report = await (await fetch('cases/' + c.file)).json();
  show(report, c.name, null, c);
  if (!quiet) $('#report').scrollIntoView({ behavior: 'smooth', block: 'start' });
}

function renderEval() {
  const body = $('#eval tbody');
  for (const c of cases.filter((x) => x.eval)) {
    const e = c.eval;
    body.append(el('tr', {},
      el('td', {}, el('a', { href: c.repo, text: c.name })),
      el('td', { text: e.set }),
      el('td', { class: 'num', text: e.named }), el('td', { class: 'num', text: e.changed }),
      el('td', {}, meter(e.precision)), el('td', {}, meter(e.recall))));
  }
}
function meter(pct) {
  const v = parseFloat(pct);
  const fill = el('i'); fill.style.width = v + '%';
  return el('div', { class: 'meter' }, el('span', { class: 'rest' }, fill), el('span', { text: pct }));
}

// ---------------------------------------------------------------- your project
$('#example').addEventListener('click', async () => {
  status('Reading the example app...');
  const packed = await (await fetch('example.txt')).text();
  analyse(packed, 'legacy-shop (example)');
});
$('#target').addEventListener('change', () => {
  if (current && current.packed) analyse(current.packed, current.title);
});
$('#folder').addEventListener('change', async (ev) => {
  const files = [...ev.target.files];
  if (!files.length) return;
  status(`Reading ${plural(files.length, 'file')}...`);
  const map = {};
  let skipped = 0;
  for (const f of files) {
    const path = stripFirst(f.webkitRelativePath || f.name);
    if (!radar().wanted(path)) continue;
    if (f.size > MAX_FILE) { skipped++; continue; }
    map[path] = await f.text();
  }
  const name = (files[0].webkitRelativePath || '').split('/')[0] || 'project';
  done(map, name, skipped);
  ev.target.value = '';
});
$('#zip').addEventListener('change', async (ev) => {
  const f = ev.target.files[0];
  if (!f) return;
  status('Unzipping ' + f.name + '...');
  try {
    const map = stripCommonRoot(await unzip(await f.arrayBuffer(), (p) => radar().wanted(p)));
    done(map, f.name.replace(/\.zip$/i, ''), 0);
  } catch (e) {
    status('Could not read the zip: ' + e.message, true);
  }
  ev.target.value = '';
});

function stripFirst(p) { const i = p.indexOf('/'); return i < 0 ? p : p.slice(i + 1); }
function stripCommonRoot(map) {
  const keys = Object.keys(map);
  if (!keys.length || 'pom.xml' in map || 'build.gradle' in map || 'build.gradle.kts' in map) return map;
  const root = keys[0].split('/')[0] + '/';
  if (!keys.every((k) => k.startsWith(root))) return map;
  const out = {};
  for (const k of keys) out[k.slice(root.length)] = map[k];
  return out;
}

function done(map, name, skipped) {
  const n = Object.keys(map).length;
  if (!n) { status('No Java, Maven or Gradle files found there.', true); return; }
  let packed = '';
  for (const [p, text] of Object.entries(map)) packed += p + '\0' + text.replace(/\0/g, '') + '\0';
  status(`Read ${plural(n, 'file')}${skipped ? `, skipped ${skipped} larger than 2 MB` : ''}. Analysing...`);
  setTimeout(() => analyse(packed, name), 20);
}

function analyse(packed, title) {
  const target = Number($('#target').value);
  const t0 = performance.now();
  const report = JSON.parse(radar().analyze(packed, target));
  if (report.error) { status('Analysis failed: ' + report.error, true); return; }
  status(`Analysed in ${whole(performance.now() - t0)} ms, in this tab.`);
  show(report, title, packed, null);
  $('#report').scrollIntoView({ behavior: 'smooth', block: 'start' });
}

function status(text, error) {
  const s = $('#status');
  s.textContent = text;
  s.classList.toggle('error', !!error);
}

// Minimal zip reader: central directory + stored/deflated entries (DecompressionStream does the inflating).
async function unzip(buf, want) {
  const v = new DataView(buf);
  let eocd = -1;
  for (let i = buf.byteLength - 22; i >= Math.max(0, buf.byteLength - 65557); i--) {
    if (v.getUint32(i, true) === 0x06054b50) { eocd = i; break; }
  }
  if (eocd < 0) throw new Error('not a zip file');
  let count = v.getUint16(eocd + 10, true);
  let p = v.getUint32(eocd + 16, true);
  const dec = new TextDecoder('utf-8');
  const out = {};
  while (count-- > 0) {
    if (v.getUint32(p, true) !== 0x02014b50) throw new Error('damaged zip');
    const method = v.getUint16(p + 10, true);
    const size = v.getUint32(p + 20, true);
    const usize = v.getUint32(p + 24, true);
    const nlen = v.getUint16(p + 28, true), xlen = v.getUint16(p + 30, true), clen = v.getUint16(p + 32, true);
    const local = v.getUint32(p + 42, true);
    const name = dec.decode(new Uint8Array(buf, p + 46, nlen));
    p += 46 + nlen + xlen + clen;
    if (name.endsWith('/') || usize > MAX_FILE) continue;
    const path = name.replace(/\\/g, '/');
    if (!want(stripFirst(path)) && !want(path)) continue;
    const start = local + 30 + v.getUint16(local + 26, true) + v.getUint16(local + 28, true);
    const data = new Uint8Array(buf, start, size);
    let bytes;
    if (method === 0) bytes = data;
    else if (method === 8) bytes = new Uint8Array(await new Response(new Blob([data]).stream().pipeThrough(new DecompressionStream('deflate-raw'))).arrayBuffer());
    else continue;
    let text = dec.decode(bytes);
    if (text.charCodeAt(0) === 0xfeff) text = text.slice(1);
    out[path] = text;
  }
  return out;
}

// ---------------------------------------------------------------- report
function show(r, title, packed, caseInfo) {
  current = { report: r, title, packed, target: r.target.java, caseInfo };
  $('#report').hidden = false;
  $('#r-title').textContent = title;
  $('#dl-md').hidden = !packed;
  $('#r-stack').textContent = `${r.current.label}  →  ${r.target.label}  ·  ${plural(r.codebase.modules, 'module')}, ${plural(r.codebase.sourceFiles, 'source file')}, ${r.codebase.linesOfCode.toLocaleString('en')} lines`;
  const s = r.summary;
  const kpis = $('#kpis');
  kpis.replaceChildren(
    kpi(`${whole(s.lowDays)}–${whole(s.highDays)}`, 'person-days, testing included'),
    kpi(s.size, 'upgrade'),
    kpi(s.blockers, 'blockers (break build or app)'),
    kpi(s.required, 'required changes'),
    kpi(s.filesToChange, 'files to change'),
    kpi(s.advised, 'advised (not counted)'));
  const proof = $('#proof');
  if (caseInfo && caseInfo.eval) {
    const e = caseInfo.eval;
    proof.hidden = false;
    proof.replaceChildren(el('strong', { text: 'Checked against the real migration. ' }),
      document.createTextNode(`${caseInfo.commitNote} The radar named ${e.named} files for the Boot 3 work; ${e.correct} of them were changed (precision ${e.precision}), covering ${e.correct} of the ${e.changed} source, build and config files the migration touched (recall ${e.recall}). `),
      el('a', { href: caseInfo.compare, text: 'See the commit' }));
  } else proof.hidden = true;

  renderPhases(r);
  renderWaves(r);
  renderEffort(r);
  renderFindings(r);
}
function kpi(value, label) { return el('div', { class: 'kpi' }, el('b', { text: String(value) }), el('span', { text: label })); }

function bars(target, rows, unit) {
  const max = Math.max(1, ...rows.map((x) => x.value));
  target.replaceChildren();
  for (const row of rows) {
    const bar = el('div', { class: 'bar', title: `${row.label}: ${fmt(row.value)} ${unit}` });
    bar.style.width = (row.value / max * 100) + '%';
    target.append(el('span', { class: 'lab', text: row.label, title: row.label }), el('div', { class: 'track' }, bar),
      el('span', { class: 'val', text: `${fmt(row.value)} ${unit}` }));
  }
}

function renderPhases(r) {
  bars($('#phase-chart'), r.phases.map((p) => ({ label: p.title, value: p.hours })), 'h');
  const box = $('#phases');
  box.replaceChildren();
  const byRule = {};
  for (const f of r.findings) (byRule[f.rule + '|' + f.phase] ||= []).push(f);
  for (const p of r.phases) {
    const sec = el('div', { class: 'phase' },
      el('div', { class: 'phase-head' }, el('h3', { text: p.title }), el('span', { class: 'sub', text: fmt(p.hours) + ' h' })),
      el('p', { class: 'hint', text: p.description }));
    for (const rule of p.rules) {
      const fs = byRule[rule.id + '|' + p.id] || [];
      const list = el('ul');
      for (const f of fs.slice(0, 12)) {
        list.append(el('li', {}, el('code', { text: f.file ? f.file + (f.line > 0 ? ':' + f.line : '') : '(project)' }),
          document.createTextNode(' ' + (f.detail || f.evidence || ''))));
      }
      if (rule.hits > fs.slice(0, 12).length) list.append(el('li', { class: 'sub', text: `… ${rule.hits - Math.min(12, fs.length)} more (see Every finding)` }));
      const det = el('details', { class: 'rule' },
        el('summary', {},
          el('span', { class: 'sev ' + rule.severity, text: SEV[rule.severity] }),
          el('span', {}, el('strong', { text: rule.title }), ' ', el('span', { class: 'rid', text: rule.id })),
          el('span', { class: 'meta', text: `${plural(rule.files, 'file')} · ${plural(rule.hits, 'hit')} · ${fmt(rule.hours)} h` })),
        el('div', { class: 'body' },
          el('p', {}, el('strong', { text: 'Why: ' }), rule.why),
          el('p', {}, el('strong', { text: 'Fix: ' }), rule.fix),
          rule.recipe ? el('p', {}, el('strong', { text: 'OpenRewrite: ' }), el('code', { text: rule.recipe.split('.').pop() }),
            ` (${fmt(rule.hoursWithRecipe)} h with it)`) : null,
          list));
      sec.append(det);
    }
    box.append(sec);
  }
}

function renderWaves(r) {
  const ol = $('#waves');
  ol.replaceChildren();
  for (const w of r.waves) ol.append(el('li', {}, ...w.map((m) => el('span', { class: 'mod', text: m }))));
  if (!r.waves.length) ol.append(el('li', { class: 'sub', text: 'One module.' }));
}

function renderEffort(r) {
  const s = r.summary;
  $('#effort-hint').textContent = `${whole(s.totalHours)} h by hand or ${whole(s.totalHoursWithRecipes)} h with OpenRewrite, both including ${whole(s.testHours)} h of regression testing. The range (${whole(s.lowDays)}–${whole(s.highDays)} days at 6 focused hours a day) is wide on purpose: it is estimated from code alone.`;
  bars($('#effort-chart'), [
    { label: 'Changes by hand', value: s.changeHours },
    { label: 'Changes with recipes', value: s.changeHoursWithRecipes },
    { label: 'Regression testing', value: s.testHours },
    { label: 'Advised clean-up', value: s.advisedHours }], 'h');
  const cmd = r.recipes.length
    ? 'mvn -U org.openrewrite.maven:rewrite-maven-plugin:run -Drewrite.recipeArtifactCoordinates=org.openrewrite.recipe:rewrite-spring:RELEASE -Drewrite.activeRecipes=' + r.recipes.join(',')
    : 'No recipe applies to what was found.';
  $('#recipes').textContent = cmd;
}
$('#copy').addEventListener('click', async () => {
  try { await navigator.clipboard.writeText($('#recipes').textContent); $('#copy').textContent = 'Copied'; } catch (e) { $('#copy').textContent = 'Select and copy'; }
  setTimeout(() => { $('#copy').textContent = 'Copy'; }, 1500);
});

function renderFindings(r) {
  const phaseSel = $('#f-phase');
  phaseSel.replaceChildren(el('option', { value: '', text: 'All' }), ...r.phases.map((p) => el('option', { value: p.id, text: p.title })));
  applyFilters();
}
function applyFilters() {
  if (!current) return;
  const r = current.report;
  const sev = $('#f-sev').value, phase = $('#f-phase').value, text = $('#f-text').value.toLowerCase();
  const rows = r.findings.filter((f) => (!sev || f.severity === sev) && (!phase || f.phase === phase)
    && (!text || [f.rule, f.file, f.evidence, f.detail].some((x) => x && x.toLowerCase().includes(text))));
  const body = $('#findings tbody');
  body.replaceChildren(...rows.slice(0, 500).map((f) => el('tr', {},
    el('td', {}, el('span', { class: 'sev ' + f.severity, text: SEV[f.severity] })),
    el('td', { class: 'rid', text: f.rule }),
    el('td', { class: 'where', text: f.file ? f.file + (f.line > 0 ? ':' + f.line : '') : '(project)' }),
    el('td', { text: f.detail || f.evidence || '' }))));
  const total = r.findingsTotal || r.findings.length;
  $('#f-count').textContent = `${rows.length.toLocaleString('en')} shown${rows.length > 500 ? ' (first 500 listed)' : ''}`
    + (total > r.findings.length ? ` · this case study lists ${r.findings.length.toLocaleString('en')} of ${total.toLocaleString('en')} findings; run the CLI for all` : '');
}
for (const id of ['#f-sev', '#f-phase']) $(id).addEventListener('change', applyFilters);
$('#f-text').addEventListener('input', applyFilters);

// ---------------------------------------------------------------- downloads
function download(name, text, type) {
  const a = el('a', { href: URL.createObjectURL(new Blob([text], { type })), download: name });
  document.body.append(a); a.click(); a.remove();
}
const slug = () => (current.title || 'project').replace(/[^a-z0-9]+/gi, '-').toLowerCase();
$('#dl-json').addEventListener('click', () => current && download(slug() + '-upgrade.json', JSON.stringify(current.report, null, 2), 'application/json'));
$('#dl-md').addEventListener('click', () => {
  if (!current) return;
  if (current.packed) download(slug() + '-upgrade.md', radar().markdown(current.packed, Number($('#target').value), current.title), 'text/markdown');
  else download(slug() + '-upgrade.json', JSON.stringify(current.report, null, 2), 'application/json');
});

loadCases().catch((e) => status('Could not load the case studies: ' + e.message, true));
