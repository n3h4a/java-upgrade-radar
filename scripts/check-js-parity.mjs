// Checks that the browser build (TeaVM output) assesses projects exactly like the Java analysis: the same JSON
// report, byte for byte.  Usage: node scripts/check-js-parity.mjs <radar.js> <parity.json>
import { readFileSync } from 'node:fs';
import vm from 'node:vm';

const [jsPath, expectedPath] = process.argv.slice(2);
const context = { window: {}, console };
context.globalThis = context;
context.self = context; // the UMD wrapper attaches main() to `self`, as in a browser
vm.createContext(context);
vm.runInContext(readFileSync(jsPath, 'utf8') + '\nmain([]);', context);
const radar = context.window.javaUpgradeRadar;

const cases = JSON.parse(readFileSync(expectedPath, 'utf8'));
const failures = [];
for (const c of cases) {
  const js = radar.analyze(c.packed, c.target);
  if (js !== c.json) {
    let i = 0;
    while (i < js.length && js[i] === c.json[i]) i++;
    failures.push(`${c.name}: differs at ${i}: java ${JSON.stringify(c.json.slice(i, i + 60))} js ${JSON.stringify(js.slice(i, i + 60))}`);
  } else {
    JSON.parse(js); // and it must be valid JSON
  }
}
if (!radar.wanted('src/main/java/A.java') || radar.wanted('README.md')) failures.push('wanted()');
console.log(`${cases.length + 1 - failures.length}/${cases.length + 1} checks: browser build output identical to Java`);
for (const f of failures) console.log('  MISMATCH', f);
process.exit(failures.length ? 1 : 0);
