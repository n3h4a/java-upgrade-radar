# Evaluation: predictions against real migrations

A tool that says "these files must change" can be checked: open-source projects have already done their
Spring Boot 3 migrations, in public. For each project the radar ran on the commit **before** the migration,
and the files it named were compared with the files the migration commit(s) **actually changed**.

Reproduce it with:

```bash
mvn -q package -DskipTests
scripts/evaluate.sh            # clones nine repositories (blobless) into $TMPDIR/radar-eval
```

The cases are listed in [`eval/cases.tsv`](../eval/cases.tsv); per-project output, including every missed and
extra file with the reason, is in [`eval/results/`](../eval/results).

## What is compared

- **Named**: files with at least one *blocker* or *required* finding in the phases up to `BOOT_3`, with target
  Java 17 (the projects moved to 17, not 21). Advice is not counted.
- **Changed**: files the migration changed, limited to the kinds the radar reads (Java, Kotlin and Groovy
  sources, Maven and Gradle builds, Spring configuration, Dockerfiles, CI, scripts). Docs, front-end code and
  SQL are left out of both sides.
- **Precision** = correct / named. **Recall** = correct / changed. The last column only counts changed files
  that existed before the migration: no tool can name a file that does not exist yet.

## Results

| Project | Set | Named | Changed | Correct | Precision | Recall | Recall (files that existed) |
|---|---|---:|---:|---:|---:|---:|---:|
| [spring-petclinic](https://github.com/spring-projects/spring-petclinic/commit/1315cf6) | tuning | 17 | 15 | 15 | 88.2% | 100.0% | 100.0% |
| [spring-petclinic-microservices](https://github.com/spring-petclinic/spring-petclinic-microservices/commit/5786d53) | tuning | 19 | 23 | 19 | 100.0% | 82.6% | 90.5% |
| [spring-petclinic-rest](https://github.com/spring-petclinic/spring-petclinic-rest/commit/b3c928e) | tuning | 36 | 36 | 35 | 97.2% | 97.2% | 97.2% |
| [spring-boot-admin](https://github.com/codecentric/spring-boot-admin/commit/0705d47a) | tuning | 35 | 131 | 34 | 97.1% | 26.0% | 31.5% |
| [mall-swarm](https://github.com/macrozheng/mall-swarm/commit/9ed1453) | tuning | 196 | 327 | 196 | 100.0% | 59.9% | 62.6% |
| [spring-petclinic-kotlin](https://github.com/spring-petclinic/spring-petclinic-kotlin/commit/7b45ce8) | held-out | 19 | 18 | 18 | 94.7% | 100.0% | 100.0% |
| [spring-petclinic-graphql](https://github.com/spring-petclinic/spring-petclinic-graphql/commit/594bc99) | held-out | 31 | 31 | 30 | 96.8% | 96.8% | 96.8% |
| [chaos-monkey-spring-boot](https://github.com/codecentric/chaos-monkey-spring-boot/commit/d1dd8bc) | held-out | 23 | 29 | 22 | 95.7% | 75.9% | 78.6% |
| [Apache Fineract](https://github.com/apache/fineract/compare/84abf365c%5E...bc4b70764) | held-out | 736 | 738 | 717 | 97.4% | 97.2% | 97.3% |
| **All nine** | | 1,112 | 1,348 | 1,086 | **97.7%** | **80.6%** | |
| **Held-out four** | | 809 | 816 | 787 | **97.3%** | **96.4%** | |

## Tuning and held-out

The first five projects were used to **improve** the rules: every miss and every extra file was read, and
real gaps were fixed. Their numbers are therefore optimistic. What changed because of them:

- third-party Boot integrations without a Boot 3 line (Spring Boot Admin 2, MyBatis starter 2, Druid,
  Knife4j, Jolokia, Keycloak adapters...), and the legacy Spring Security OAuth project;
- the project's own modules are no longer mistaken for third-party libraries;
- `createCriteria()` only counts next to Hibernate imports (MyBatis Generator has a method of the same name:
  this one fix removed 32 wrong files in mall-swarm);
- YAML parent keys (`spring.profiles:` above `active: dev`) are no longer read as the removed `spring.profiles`;
- a version written as `${property}` is reported where the property is defined, not where it is used;
- Spring Data Elasticsearch's old client API, and `io.swagger.models`.

The last four projects were **held out** and run once with the rules as they were. First-run results:

| Project | Precision | Recall | Note |
|---|---:|---:|---|
| spring-petclinic-kotlin | 18/19 | 18/18 | unchanged since |
| spring-petclinic-graphql | 30/31 | 30/31 | unchanged since |
| chaos-monkey-spring-boot | 19/20 | 19/31 | earlier file filter (counted `.gitpod.yml`, `dependency-reduced-pom.xml`) |
| Apache Fineract | 671/690 | 671/740 | |

Fineract's migration spans two commits (the Boot version bump, then the Jakarta change); the first run of the
harness pointed at only the second commit, which was a harness error and was corrected before any rule change.

Reading the held-out misses then found four more gaps, fixed afterwards, which is why the table above is
higher than the first run: Spring Batch 5's removed builder factories, dependencies declared in extra Gradle
scripts (`apply from: 'dependencies.gradle'`, `buildSrc` convention plugins), `PagingAndSortingRepository`
no longer extending `CrudRepository`, and Spring 6's removal of `AbstractClientHttpResponse`. **The honest
held-out figure is the first run: 97% precision, 91% recall on Fineract; 95-97% precision and 61-100% recall on
the three small projects.**

## Why recall is low on two projects

Most of what a migration pull request changes is not required by the upgrade:

- **mall-swarm** (131 missed files): 152 changed files are MyBatis Generator output regenerated with a new
  generator version (`record` renamed to `row`), 10 belong to replacing OAuth2 with Sa-Token (a redesign the
  radar does flag, but in the files that existed before), 13 are deployment and Nacos config, 14 are new files.
- **spring-boot-admin** (97 missed files): 44 files swapped JSR-305 `javax.annotation.Nullable` for Spring's
  `@Nullable`, a clean-up the project chose to make (JSR-305 is *not* part of the Jakarta move, and the radar
  deliberately does not flag it); 19 were new sample configuration; the rest were unrelated refactoring that
  was squashed into the same 670-file pull request.

None of the missed files in either project contained a `javax` import or API use that the radar should have
caught.

## Why precision is not 100%

Every "extra" file was checked. Almost all are real problems that the migration commit did not fix:

- PetClinic's `build.gradle` was still on Java 11 and its CI matrix still tested Java 8: Boot 3 needs 17.
  Both were fixed in later commits.
- spring-boot-admin's eureka sample builds `FROM java:9`.
- Fineract kept `getEngineByName("JavaScript")` on Java 17 without a Nashorn dependency (returns `null` at
  runtime), JUnit 4 tests with the vintage engine excluded (they silently do not run), and three example
  starters that only register through `spring.factories` (Boot 3 does not load them).

## What this does not show

- **Effort.** Commits show which files changed, not how long it took. The effort model (per rule: setup +
  minutes per file + minutes per hit, plus a regression-testing share, scaled by codebase size) is a set of
  stated assumptions, documented in [DESIGN.md](DESIGN.md). Treat its output as a range for planning, not a
  quote.
- **Line-level accuracy.** The comparison is per file.
- **Private codebases.** Open-source projects are cleaner than most enterprise code. The radar reads source
  text and never compiles it, so reflection, generated code and XML Spring configuration are blind spots.
