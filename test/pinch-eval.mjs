/* How well pinches are told from pointing, on recordings from Settings → Record my pinches:
     node test/pinch-eval.mjs recording1.json recording2.json …
   Exits non-zero unless precision is at least 97 % and recall at least 95 % over all of them. */
import fs from 'node:fs';
import {score, rates, RULE, OLD} from '../js/pinch.js';
const files = process.argv.slice(2);
if (!files.length) { console.log('Which recordings? node test/pinch-eval.mjs file.json …'); process.exit(1); }
const pc = v => (v * 100).toFixed(1) + ' %', sum = {};
for (const f of files) {
  const rec = JSON.parse(fs.readFileSync(f, 'utf8'));
  console.log(`${f}: ${rec.frames.length} camera results`);
  for (const [name, rule] of [['before', OLD], ['now', RULE]]) {
    const s = score(rec, rule), r = rates(s), t = sum[name] ||= {hit: 0, cues: 0, wrong: 0};
    for (const k in t) t[k] += s[k];
    console.log(`  ${name.padEnd(6)} precision ${pc(r.precision)}, recall ${pc(r.recall)} (${s.hit} of ${s.cues} pinches, ${s.wrong} by mistake ${JSON.stringify(s.where)}${s.unseen ? `, ${s.unseen} not judged: hand not seen` : ''})`);
  }
}
const r = rates(sum.now), good = r.precision >= 0.97 && r.recall >= 0.95;
console.log(`${good ? 'PASS' : 'FAIL'} HND-01 all together: precision ${pc(r.precision)} (want 97), recall ${pc(r.recall)} (want 95), over ${sum.now.cues} pinches`);
process.exitCode = good ? 0 : 1;
