# Java Upgrade Radar

**Point it at a Java / Spring codebase and it tells you what breaks on the way to Java 17/21 and Spring Boot 3,
how much work that is, and in what order to do it.** It reads Maven and Gradle builds, Java, Kotlin and Groovy
sources, Spring configuration, Dockerfiles and CI files. Nothing is compiled or run, and nothing leaves your
machine.

**[Live demo](https://n3h4a.github.io/java-upgrade-radar/)**: open a real open-source project, or your own folder
or zip. The analyser runs inside the page (compiled to JavaScript with TeaVM), so your code is never uploaded.

![Assessment of Apache Fineract before its Boot 3 migration](docs/img/case.png)

## Checked against real migrations

Nine open-source projects have done their Spring Boot 3 migration in public. The radar was run on the commit
**before** each migration, and the files it named were compared with the files the migration **actually
changed**:

| | Precision | Recall |
|---|---:|---:|
| All nine projects (1,348 changed files) | **97.7%** | **80.6%** |
| Four held-out projects, incl. Apache Fineract (816 files) | **97.3%** | **96.4%** |
| Held-out, first run before any fix | 95-97% | 61-100% |

When the radar names a file, it almost always needed to change, and the few "wrong" files were mostly real
problems the projects fixed later. Most of what it misses is work that was not required by the upgrade
(regenerated MyBatis mappers, a switch from OAuth2 to Sa-Token, new features squashed into the same pull
request). Method, every number, and what the tuning set taught: [docs/EVALUATION.md](docs/EVALUATION.md).

## What you get

- **Every blocker and required change**, with file, line and the evidence: `javax` to `jakarta`,
  `WebSecurityConfigurerAdapter`, Hibernate 6 types and criteria, removed Boot properties, `spring.factories`
  auto-configuration, Spring Cloud and third-party libraries that have no Boot 3 line, removed JDK APIs,
  Nashorn, JVM flags in Dockerfiles, CI on an old JDK... [55 rules](docs/RULES.md).
- **An upgrade plan in phases** (Java 17 on Boot 2, then Boot 2.7, then Boot 3, then Java 21), each a
  releasable step, and **module waves**: libraries before the services that use them.
- **An effort range**, by hand and with [OpenRewrite](https://docs.openrewrite.org) recipes, with the testing
  share stated, and the `rewrite-maven-plugin` command for the recipes that apply.
- **Reports** as text, Markdown (for a pull request or wiki), JSON, and SARIF (GitHub code scanning).

## Quick start

Needs Java 21 and Maven.

```bash
mvn -q package -DskipTests
```

```bash
java -jar cli/target/java-upgrade-radar.jar examples/legacy-shop
```

```
java-upgrade-radar - legacy-shop

  Today     Java 8 / Spring Boot 2.3.12.RELEASE / Spring Cloud Hoxton.SR12
  Target    Java 21 / Spring Boot 3
  Codebase  4 modules, 13 source files (1 tests), 398 lines

  Verdict   Medium upgrade: 34 blockers, 46 required changes in 21 files
  Effort    6-13 person-days (50 h by hand, 42 h with OpenRewrite; both include 20 h of testing)

1. Build and run on Java 17                                        3.9 h
  BLOCKER  JDK-NASHORN                       1 file     1 hit     1.2 h
           Nashorn JavaScript engine removed
             orders-api/src/main/java/com/example/shop/orders/config/PricingRules.java:17  engine = new ScriptEngineManager().getEngineByName("nashorn");
  BLOCKER  RUN-JVM-FLAGS                     1 file     1 hit     0.4 h
           JVM option removed
             Dockerfile:3  -XX:UseConcMarkSweepGC: CMS was removed in Java 14
...
```

`examples/legacy-shop` is a small Boot 2.3 / Java 8 shop with the usual suspects, so you can see every kind of
finding without cloning anything.

### Options

```bash
java -jar cli/target/java-upgrade-radar.jar --target-java 17 --format markdown --output UPGRADE.md path/to/project
```

```bash
java -jar cli/target/java-upgrade-radar.jar --format sarif --output radar.sarif --fail-on blocker project.zip
```

| Option | |
|---|---|
| `--target-java 17\|21` | Java version to move to (default 21) |
| `--format text\|json\|markdown\|sarif` | Output format |
| `--output <file>` | Write to a file |
| `--fail-on blocker\|required\|advised\|none` | Exit 1 at that severity, for CI (default none) |
| `--examples <n>`, `--all` | Locations listed per rule |

`compare` checks the radar against any migration you have: list the changed files
(`git diff --no-renames --name-only <before> <after>`), check out `<before>`, and run
`java-upgrade-radar compare --changed changed.txt --list <dir>`. `rules` prints the catalogue.

## How it works

The core takes `path -> text` and returns an assessment: it reads poms (with parent chains and properties
resolved) and Gradle scripts into modules, runs build, source, config and file checks, groups findings by rule
and phase, estimates effort and orders the modules. It has no dependencies and avoids what TeaVM cannot
compile, so the CLI and the browser run the same code; a parity check compares their JSON byte for byte.
[docs/DESIGN.md](docs/DESIGN.md) covers the pipeline, the phases and every constant in the effort model.

![The bundled example in the browser demo](docs/img/example.png)

## Limits

- It reads source text and never compiles it: reflection, generated code that is not checked in, and XML
  Spring configuration are blind spots.
- The effort range is a model with stated assumptions, not a measurement: commit history shows which files
  changed, not how long it took.
- Nine projects are a start. Enterprise code is messier than open source; issues with a failing case are welcome.

## Build and test

```bash
mvn verify
```

```bash
scripts/build-site.sh       # builds the demo into target/site and checks JS/JVM parity
```

```bash
scripts/evaluate.sh         # reruns the evaluation (clones nine repositories)
```

MIT licensed.
