// Builds site/cases/index.json from eval/cases.tsv and eval/results, and trims each showcase report to at
// most 25 locations per rule so the page stays light (the totals are kept).
import { readFileSync, writeFileSync, existsSync } from 'node:fs';

const root = process.argv[2];
const showcase = {
  'petclinic': 'Spring PetClinic: the reference Spring Boot app, Boot 2.7 and Java 8 on the day before "Migrate to Spring Boot 3".',
  'petclinic-microservices': 'Eight Spring Cloud services on Boot 2.6, Hoxton-era Sleuth and Java 8.',
  'mall-swarm': 'A large e-commerce microservice system: MyBatis, Elasticsearch, OAuth2, Knife4j. 86,000 lines.',
  'fineract': 'Apache Fineract, core banking for financial inclusion: 4,300 source files, Gradle. Held out.',
};
const lines = readFileSync(root + '/eval/cases.tsv', 'utf8').split('\n').filter((l) => l && !l.startsWith('#'));
const out = [];
for (const l of lines) {
  const [name, repo, before, after, set, notes] = l.split('\t');
  const res = root + '/eval/results/' + name + '.txt';
  let ev = null;
  if (existsSync(res)) {
    const m = readFileSync(res, 'utf8').split('\n')[0].match(/predicted (\d+)\s+actual (\d+)\s+correct (\d+)\s+precision (\S+)\s+recall (\S+)/);
    if (m) ev = { named: +m[1], changed: +m[2], correct: +m[3], precision: m[4], recall: m[5], set };
  }
  const entry = { id: name, name: repo.split('/').pop(), repo, description: showcase[name] || notes, eval: ev,
    compare: `${repo}/compare/${encodeURIComponent(before)}...${after}`,
    commitNote: `Snapshot: ${repo.replace('https://github.com/', '')} at ${before}; migration: ${after}.` };
  if (before === after + '^' || before === after + '^1') entry.compare = `${repo}/commit/${after}`;
  const full = root + '/site/cases/' + name + '.full.json';
  if (showcase[name] && existsSync(full)) {
    const r = JSON.parse(readFileSync(full, 'utf8'));
    const seen = {};
    r.findingsTotal = r.findings.length;
    r.findings = r.findings.filter((f) => { const k = f.rule + '|' + f.phase; seen[k] = (seen[k] || 0) + 1; return seen[k] <= 25; });
    writeFileSync(root + '/site/cases/' + name + '.json', JSON.stringify(r));
    entry.file = name + '.json';
  }
  out.push(entry);
}
// showcase order first
out.sort((a, b) => (a.file ? 0 : 1) - (b.file ? 0 : 1));
writeFileSync(root + '/site/cases/index.json', JSON.stringify(out, null, 1) + '\n');
console.log('cases:', out.filter((c) => c.file).map((c) => c.id).join(', '));
