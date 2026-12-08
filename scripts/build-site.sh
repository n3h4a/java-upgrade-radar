#!/usr/bin/env bash
# Builds the live demo into target/site: the page, the case studies, the example app, and the analysis
# compiled to JavaScript. Fails if the browser build ever reports differently from the Java analysis.
set -euo pipefail
cd "$(dirname "$0")/.."

mvn -B -q install -DskipTests
rm -rf target/site
mkdir -p target/site
cp -r site/* target/site/
cp web/target/js/radar.js target/site/

# The example app, packed the way the page passes files to the analysis (path NUL content NUL ...).
node -e '
const fs = require("fs"), path = require("path");
const root = "examples/legacy-shop"; let out = "";
const walk = (d) => fs.readdirSync(d, { withFileTypes: true }).sort((a, b) => a.name < b.name ? -1 : 1).forEach((e) => {
  const p = path.join(d, e.name);
  if (e.isDirectory()) walk(p); else out += path.relative(root, p).split(path.sep).join("/") + "\0" + fs.readFileSync(p, "utf8") + "\0";
});
walk(root); fs.writeFileSync("target/site/example.txt", out);'

# Parity: the JavaScript build must produce the same report as Java, byte for byte.
java -cp core/target/classes:web/target/classes com.n3h4a.radar.web.ParityFixtures target/parity.json examples/legacy-shop
node scripts/check-js-parity.mjs target/site/radar.js target/parity.json
