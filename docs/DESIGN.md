# Design

## Shape

```
core/   the analyser: reads files, applies rules, builds the assessment and the reports (no dependencies)
cli/    java-upgrade-radar.jar: assess, compare, rules
web/    the same core compiled to JavaScript with TeaVM, for the browser demo
site/   the static demo page (GitHub Pages)
eval/   the evaluation cases and results
```

The core takes a map of `path -> file text` and returns an `Assessment`. It does not touch the file system,
the network or a compiler, so the CLI (directory or zip) and the browser (folder picker, zip, or a prepared
case) feed it the same way, and every result can be reproduced from the files alone.

### Why it must run in the browser

People evaluating a modernisation tool will not upload a client codebase to a stranger's server. The demo
compiles the core to JavaScript with [TeaVM](https://teavm.org) and runs it inside the page: files are read
by the browser and never leave it. A parity check (`scripts/check-js-parity.mjs`) runs the generated
`radar.js` under Node on fixed inputs and compares its JSON byte for byte with the JVM's.

This puts limits on the core: no `String.format`, no `java.util.regex`, no `java.time`, no records, no
reflection. Parsing is written by hand (a small XML reader for poms, a line-level reader for Gradle, Java
sources and YAML/properties).

## Pipeline

1. **Pick the files** (`Analyzer.wanted`): Java, Kotlin, Groovy, poms, Gradle scripts, Spring config
   (`application*.yml|yaml|properties`, `bootstrap*`, `spring.factories`), Dockerfiles, CI workflows,
   `.sdkmanrc`, `.java-version`, `system.properties`, Maven/Gradle wrapper properties. Generated and build
   output folders are skipped.
2. **Build modules.** Maven modules come from `pom.xml` files with parent chains resolved inside the project,
   so `${spring-boot.version}` defined in a parent is found and reported on the line that defines it. Gradle
   modules come from `build.gradle(.kts)`; extra scripts (`apply from:` files, `buildSrc` convention plugins)
   are merged into the module that owns them.
3. **Run the checks.**
   - *Build*: Java target, Spring Boot and Spring Cloud versions, plugins, dependencies that have no Boot 3
     line (with the version that does, where one exists), `javax.*` artifacts with a Jakarta replacement.
   - *Java/Kotlin/Groovy*: imports and type names per rule, plus a few custom checks where a name alone is
     ambiguous (`createCriteria()` only next to Hibernate imports; `PagingAndSortingRepository` only when the
     interface does not also extend a CRUD repository).
   - *Config*: removed and renamed Boot properties, in properties and YAML (YAML keys are flattened; parent
     nodes are skipped so `spring.profiles.active` does not read as the removed `spring.profiles`).
   - *Files*: `spring.factories` auto-configuration, Dockerfile base images and JVM flags, CI Java versions.
4. **Assess**: group findings per rule and phase, estimate effort, order the modules.

## Phases

An upgrade from Boot 2.x on Java 8/11 is safest as a series of releasable steps:

| Phase | Goal |
|---|---|
| `JAVA_17` | Build and run on Java 17, still on Boot 2 (removed JDK APIs, Nashorn, build and image versions) |
| `BOOT_2_7` | Move to the last Boot 2.7 and clear its deprecations, while `javax` still works |
| `BOOT_3` | Boot 3: Jakarta EE, Spring 6, Spring Security 6, Hibernate 6, removed integrations |
| `JAVA_21` | Only with `--target-java 21`: Java 21 removals and the run-time changes it brings |
| `CLEANUP` | Advice that can wait |

Each rule has one phase: the earliest point where the change can and should be made.

### Module waves

Modules are ordered by their dependencies inside the project: a wave is a set of modules whose own
dependencies are already upgraded, so libraries go first and applications last. Within a phase, teams can
take a wave each.

## Effort model

The effort is a range built from stated assumptions. It cannot be checked against commit history (see
[EVALUATION.md](EVALUATION.md)), so every constant is here to argue with.

Per rule that fires (Blocker or Required only):

```
hours = setup x scale + (files x minutesPerFile + hits x minutesPerHit) / 60
```

- `setup`, `minutesPerFile` and `minutesPerHit` are set per rule in `Catalog.java` (`rules` lists them).
- `scale` = `sqrt(linesOfCode / 20,000)`, kept between 0.25 and 3: fixed costs such as learning a change,
  upgrading a version or a regression run grow with a codebase, but not linearly.
- Rules that apply once per project (such as the step to Boot 2.7) scale their per-hit cost too.

With an OpenRewrite recipe for the rule: `setup x 0.5 + work x 0.25`. The recipe does the mechanical part;
review and what it misses remain.

Testing is added on top: `0.4 x change hours + 8 h x scale + 2 h per module with code`.

The range shown is:

- **low**: everything automatable is automated, `x 0.8`;
- **high**: done by hand, `x 1.5`;
- at 6 focused hours a day.

On the cases in this repository this gives 2-4 days for PetClinic, 5-11 for the PetClinic microservices,
28-58 for mall-swarm and 34-79 for Apache Fineract.

## Reports

All five formats are rendered by the core, so the browser and CLI print the same thing:

- `text`: for the terminal, ASCII only.
- `markdown`: for a pull request or a wiki page.
- `json`: the full assessment, for other tools and the demo page.
- `sarif`: SARIF 2.1.0, so findings show up as code-scanning alerts on GitHub.
- the demo page, built from the JSON.

## Known limits

- Source text is read, never compiled: types reached by reflection, generated code that is not checked in,
  and XML Spring configuration are not seen.
- Versions are read from the build files; a version managed by a private BOM outside the repository is not
  seen, so version findings for it are missed.
- YAML list items are not read (Spring keys that matter here never sit inside lists).
