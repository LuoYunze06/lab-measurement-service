# Project record

The module brief asks for a record kept in the repository and updated weekly — decisions and their
reasons, meetings, task allocation and the state of each piece of the toolchain — and says a record
written after the work was finished does not satisfy it. This assignment runs over seven days, so
the record is appended every working day, and each entry is committed on the day it describes.

---

## Day 1 — 2026-12-10

### Decisions

**The team built an experiment-measurement service.** A laboratory produces readings that need to be
entered once, queried by experiment and time window, summarised, and exported. The choice was made
on three grounds: it has three honestly measurable performance scenarios (bulk insert, range query,
aggregation), which is the evidence item the brief asks for; it does not overlap the three domains
offered in Assignment 1, so the work cannot read as the individual assignment repackaged as a
service; and its invariants are simple enough to divide cleanly between three people without one
person becoming a bottleneck.

**Ktor 2.3.12 rather than Spring Boot.** Seven days is the whole schedule, and Spring Boot's
start-up, reflection and configuration surface buy nothing here: the API is eight endpoints and the
grading looks at whether the pipeline works, not at the framework's features. Ktor starts in
milliseconds, which also keeps the integration tests honest — they run the real application rather
than a mock of it.

**Eight endpoints, not seven.** The first draft of the contract listed seven and had no way to
create an experiment, so every recording would have answered 404 — the data path had no entry. A
`POST /experiments` endpoint was added before any code existed, together with a matching
`new-experiment` command in the client, so the demonstration does not need `curl`. Changing the
contract at this point costs one paragraph; changing it after two people have written code against
it costs a rewrite.

**H2 in file mode rather than a flat JSON file.** The domain needs range queries and aggregation;
doing either over a JSON array means loading everything and filtering in memory, which is exactly
the design the brief's "persistence layer appropriate to the problem" is asking us not to submit.
H2 keeps the release a single jar with no server to install, and its in-memory mode makes the tests
fast.

**Three indexes, each answering a query.** `TreeMap<Instant, List<MeasurementId>>` for time windows
(a `subMap` rather than a scan), `Map<ExperimentId, List<MeasurementId>>` for per-experiment
aggregation, `Map<Tag, Set<MeasurementId>>` as a tag inverted index. Each one has to justify itself
with a test or a measurement, or it is decoration.

**The repository is public.** The brief says assessors read the commit history, the pull request
discussions and the project board. A private repository would be a submission nobody can open.

### Division of work

| Member | Owns |
|---|---|
| Luo Yunze (C) | repository settings, pipeline, quality gate, packaging and release |
| A | domain model, persistence, REST API |
| B | command-line client, contract and integration tests |

A is Han Wentao ([@Han-Wentao](https://github.com/Han-Wentao)); B is Chen Liyi
([@chenliyi-cly](https://github.com/chenliyi-cly)). Both hold Write access rather than Admin, so
that neither can alter the protection rule that applies to their own merges.

### State of the toolchain

- Repository created, public, default branch `main`
- `main` protected: pull request required, 1 approval, stale approvals dismissed, force push and
  deletion refused, administrators included
- Both teammates hold Write access and have accepted the invitation
- Project board `Lab measurement service 1.0`, four columns (Todo, In Progress, In Review, Done),
  linked to the repository and visible to the assessor
- Sixteen issues, one per day per person, each assigned and carrying its acceptance condition
- Contract documents `docs/api.md` (eight endpoints) and `docs/cli.md` created, to be filled on
  Day 1 by A and B
- CI: not wired yet — Day 2
- Build: no Gradle wrapper yet — Day 2

### A note on the first two commits

The repository was initialised by GitHub (`1ff11ef`, a README), and the workflow files were pushed
directly to `main` in one commit before branch protection was enabled. Both are scaffolding: there
was no reviewer to ask, because the people who would review had not been invited yet, and protection
cannot be applied to a branch that does not exist. Every commit after this entry goes through a pull
request. The order is recorded here so that a reader of the history does not have to guess why the
first two commits are un-reviewed.

---

## Day 2 — 2026-12-13

### Decisions

**Three modules, and the dependency only points one way.** `domain` is depended on by both `service`
and `client`; neither depends on the other. The alternative — one module with a `web` and a `cli`
package — is faster to set up and worse to live with: the moment the client can see server classes,
somebody uses one, and the two halves of the assignment stop being separable at exactly the point
where a reviewer wants to check that they are. With three modules the compiler enforces the split
instead of a paragraph in a document.

**Kotlin 1.9.24, not 2.x.** Ktor 2.3.12 is built against the 1.9 series. A 2.x compiler against it
produces metadata errors that name a plugin, not a cause, and the hour spent reading them buys
nothing this project needs.

**A JDK toolchain, because the machines disagree.** This laptop runs JDK 25, CI installs 17. Without
`jvmToolchain(17)` the build is green locally and red in CI, or — worse — green in CI and subtly
different locally. Pinning the toolchain makes the developer's JDK irrelevant, which is the point.

**The CI job is called `quality-gate` and that name is now part of the contract.** Day 5 makes it a
required status check. Renaming the job later would not fail anything; it would silently remove the
gate, and nobody would notice until a red build merged.

**The three module build files are scaffolding written by C.** `settings.gradle.kts` cannot include a
directory that does not exist, so the baseline is only green if all three modules exist at once.
These files contain plugin application and dependencies only, no logic. From the next commit,
`service/build.gradle.kts` belongs to A and `client/build.gradle.kts` to B; `domain/build.gradle.kts`
follows A, who owns the domain sources. C keeps the root build, the version catalog and the workflow.

**`gradlew` is committed with the executable bit, and `.gitattributes` pins line endings.** Git for
Windows rewrites the shebang line of a text file on checkout; a `gradlew` arriving in CI with CRLF
dies with exit 126, which reads like a missing file. The individual assignment lost time to exactly
this, so the fix is in the first commit rather than in a panic later.

### State of the toolchain

- `./gradlew clean build` green locally on JDK 17: three modules, 15 tasks, 5m24s on the first run
  (dependency download; the incremental build is seconds)
- Every module reported `NO-SOURCE` for tests when the baseline landed. This section
  describes that commit, not the end of the day: A and B filled their modules afterwards, see
  "End of Day 2" below.
- `.github/workflows/build.yml` added: `quality-gate` on every push, pull request and `v*` tag;
  first run pending
- detekt: not wired yet — Day 3
- JaCoCo threshold: report only is Day 3, the gate that blocks a merge is Day 4

### End of Day 2 — what actually landed

Day 2 was three branches, and the order mattered: the build baseline had to exist before the other two
could compile, so C's #20 landed first and A's #22 and B's #21 followed on top of it.

- **C (#20, merged 12073c7)** — three modules, one toolchain, and `quality-gate` on every push. 15 tasks,
  green. The job name is now the thing Day 5 depends on.
- **A (#22, merged 1b60ec6)** — `domain` (value classes, `MeasurementUnit`, `Outcome`/`DomainError`, DTOs,
  one `ApiJson`), `schema.sql` with three indexes, and two repositories in plain JDBC. 36 + 13 tests.
- **B (#21, merged 0b28131)** — the CLI skeleton: one hand-written parser, `help` generated from the
  dispatch table, `health` with a two-second budget, eight data commands registered but exiting 1.

**The review that earned its keep.** C reviewed #22 and found that `Database.transaction` rolled back only
on `SQLException`, while the `finally` restored `autoCommit = true` — which the JDBC spec defines as
committing the open transaction. A non-SQL exception inside the block would therefore have committed a
half-written batch. A fixed it in `e230334` and added a test that was checked against the previous code:
it fails there with the row still present, which is the only evidence that a regression test works.

**main went red, and that is recorded rather than tidied away.** #21 merged at 03:50 and the run on `main`
failed at 03:52: `a tag filter returns one row per reading` expected `[1.0, 2.0]` and got `[2.0, 1.0]`.
The test had inserted three readings at the same `recordedAt`, and ordering breaks ties by random UUID, so
the assertion was on the tie-break rather than on the filter. It passed on Windows twice and failed on the
Linux runner. Fixed in #23 (`4b1a1e2`), test-only, three consecutive local runs green.

The lesson is in the review thread and worth repeating here: a green pull request is not evidence that
`main` is green, because the merged tree is a tree nobody built. From Day 3 the merged run is checked, not
only the branch run.

**State at the end of Day 2**

- `main` = `4b1a1e2`, one branch, no open pull requests
- `quality-gate` green on `main`; branch protection unchanged (1 approval, stale dismiss, conversation
  resolution, admins enforced, no force push, no deletion); required status checks still unset — that is #11
- 49 tests: 36 in `domain`, 13 in `service`
- Issues #1–#6 closed, #7–#16 open; board cards for #1–#6 in Done
- Review rotation held for every merge: B → C, C → A, A → B

### Day 3 — eight endpoints, detekt in the gate, and the contract asserted

Three branches, three reviews, and one thing nobody planned for: the day started by discovering that the
plan for #7 was already out of date.

**#7 had to be rewritten before it could be done.** The issue had been written on Day 1, when the plan was
three in-memory indexes (`TreeMap<Instant, List<MeasurementId>>` walked with `subMap`). Day 2 put the same
three indexes into H2 (`idx_measurement_time`, `idx_measurement_exp`, `idx_tag`), so building the memory
versions would have meant two indexes answering one question and disagreeing eventually. A rewrote the issue
body first — why there will not be a second set, and what the scope now is: eight endpoints over the SQL
indexes — and then implemented it. Rewriting an issue before working on it is cheap; rewriting the code is
not.

- **A (#26, merged `2da35cc`)** — `Application.kt`, `ApiServer.kt`, `RequestProblem.kt`,
  `MeasurementRequests.kt`. Eight routes, one `ApiJson` for requests and responses, `StatusPages` as the
  single exit for every failure, and a tailcard route so a typo in a path answers §3's error object instead
  of Ktor's empty 404.
- **C (#27, #28, merged `07bb202`)** — detekt, with the aggregate task given a classpath (see below).
- **B (#29, merged `5b80b37`)** — 41 contract tests through `testApplication`, one database per test.

**Three bugs that only running the service found.** #7's acceptance was "the eight endpoints answer as
`docs/api.md` says", and the only way to believe that is to start it and call it:

1. `POST /experiments` answered `201` with the stored body and had never inserted anything — the handler
   built the experiment, responded, and dropped it. Two `GET /experiments` returning `[]` found it.
2. `DELETE /measurements/nope` answered `500`: the id went straight into `UUID.fromString`.
3. a 1000-item batch opened 1001 database connections, one per item plus the insert, because `insertAll` was
   a loop of `insert`s and each insert validated against the experiment table on its own connection.

The first two were A's, in #26 (fixed in `cbaaca2`: the `experimentExists` predicate is now passed in and
memoised per request, `DB_CLOSE_DELAY=-1` is on the runtime URL so the pool is not reopened per request, and
a non-UUID id is a 404 before it reaches the parser). The batch of 1000 went from seconds to **109 ms**.

**The detekt finding that mattered was not a detekt finding.** The plugin was applied and `./gradlew detekt`
was green, while `detektMain` reported `UseOrEmpty` and `UseIsNullOrEmpty` in the same tree. The cause:
the aggregate `detekt` task has no classpath, so every type-resolution rule was silently skipped — the gate
looked like a gate and checked half of what it claimed. C fixed it by giving the aggregate task
`setSource(main + test)` and `classpath.setFrom(compileClasspath, testCompileClasspath)`, and `check` depends
on that one task only, so the two commands cannot disagree again. First honest run: 22 issues, five of them
in `client`. All 22 were dealt with rather than suppressed wholesale — `Measurement.create`'s five early
returns became one `?:` chain, three long lines were wrapped, two `bind` helpers got a
`@Suppress("MagicNumber")` with the reason (JDBC parameter positions) and two `catch` blocks got
`@Suppress("TooGenericExceptionCaught")` with theirs. The gate was then checked in both directions: a
deliberate `FunctionOnlyReturningConstant` and a deliberate `MagicNumber` each failed `:service:detekt`, and
removing them restored green. A gate nobody has seen fail is a gate nobody knows is connected.

**B's contract suite asserts the three things that would otherwise rot silently.**

- the stats test uses 1, 2, 3 and asserts `sqrt(2/3)` — the sample formula answers `1.0` and fails, which is
  the only assertion that separates `STDDEV_POP` from `STDDEV_SAMP`;
- the partial-batch test checks the surviving row through `/experiments/{id}/stats` rather than through the
  batch response, because a response saying `accepted: 1` costs nothing if the insert was rolled back;
- the non-UUID id tests assert `404` and not `400`, and `?experimentId=not-a-uuid` asserts `200` with `[]`.

That last one is A's review doing its job: §5.5 lists five filters and B had tested four. The missing one was
`experimentId`, which is the filter the CLI leans on hardest and the one with a documented trap — a
non-UUID id filters to nothing rather than 404. Added in `0021742` with the status asserted before the body.

**State at the end of Day 3**

- `main` = `5b80b37`, one branch, no open pull requests
- `quality-gate` green on `main`; branch protection unchanged, required status checks still unset — that is #11
- 90 tests: 36 `domain`, 13 `service` repository, 41 contract
- Issues #1–#8 and #27 closed; #9–#16 open
- Review rotation held: C → A on #26, B → C on #28, A → B on #29
- detekt: `maxIssues: 0`, aggregate task with a classpath, `check` depends on it

---

## Day 4 — the client, and an instrument that immediately found something

**The seam was where the bugs were, which is the argument for a module that only exists to cross it.**

Everything on Day 4 could be checked from one side: the client's column layout by comparing strings, the
endpoints by the 41 contract tests. What neither side could see is whether the client's JSON is the service's
JSON. `e2e` starts the **installed** service distribution as a separate process on a port the machine can
spare, then drives the real `execute` against it. Within minutes it found two things:

- **tags come back lexicographic.** The service keeps them in a set; `docs/cli.md`'s example
  (`["run1","batch2"]`) implied the order they were sent. The contract never promised an order, so the doc now
  states what happens and the test compares as a set — otherwise a future change of storage would fail a test
  about display.
- **a one-digit batch index has to be padded into the same three-character column as `index 402`.** §2.4's
  example shows 17 and 402 and says nothing about a single digit, which is exactly the case a partial batch
  produces first.

`client` still does not depend on `service`. The rule survives because the exception is a module with no
production code: nothing can depend on `e2e`, so it cannot become a back door for shared server code.

**The port became an environment variable, and the decision is the fallback.** Three lines in
`Application.kt`: `PORT` when it holds a number in 1..65535, 8080 otherwise. Refusing to start on a typo would
be defensible; "did not start because an environment variable had a stray space" is a worse failure than
"started on 8080", and the port Netty prints is where the typo becomes visible. `port()` takes the environment
as a parameter, so the five cases are covered without touching the real process environment and without
starting Netty — a test that launched a server to learn the port would be testing the server.

**Coverage became an instrument, and the first thing it measured was how much had never run.**

`jacocoMergedReport` at the root merges `domain`, `service` and `client`, excludes `**/*$serializer*`, and
every module's `check` depends on it, so `./gradlew clean build` produces the number instead of leaving it to
whoever remembers. One merged report rather than three per-module ones: `domain` has less code and more
generated code than `service`, and a single threshold applied per module would pass one trivially and fail the
other always.

The exclusion is measured, not asserted. Before: `domain` **38% lines / 43% branches**. After: **61% / 72%**.
The same rule changed nothing in `service` (85% / 84%) because its only serializable class is the health
response. The generated `$serializer` objects are compiled code with no call site a test can reach; including
them measures the library, not the project.

First merged printout: **86.3% lines / 73.3% branches.**

**73.3% was 1.7 points short of the number Day 5 intends to enforce, and the gap was code, not the threshold.**
The report named it: `BatchFile` at 19 uncovered branches (the whole of `--file`'s error handling) and
`Options.Companion` at 10 (both spellings of an option). The end-to-end test had only ever fed `batch` a file
with three good readings, so every refusal in §2.4 was unexercised. B's follow-up (#34) added 21 tests and took
the merged number to **89.3% / 79.5%**. Setting a gate at a number the project cannot reach is not a gate, it
is a red build; the right order is measure, then fill the hole, then enforce.

**Writing those tests changed one message in production code, and that is the honest outcome.** `{"readings":[]}`
and `{"measurements":[]}` are the same bytes to the parser — the field defaults and unknown keys are ignored —
so the old message claiming "no `measurements` array" was describing a distinction the code could not make. It
now says "no readings", which is true of both. And an item that is `{}` stays a reading: §7 gives the client no
vote on whether a reading is valid, and a client that guessed would be a second copy of the validation rules.

**A benchmark that measured nothing is the reason to trust the one that measured something.** `benchmark/`
is a module with no dependants and no place in any distribution: plain JDBC against a real H2 file database, its
own copy of `schema.sql` so the three indexes can be dropped and the same query re-run. Three scenarios:
1,000 inserts one statement per transaction against 1,000 in one transaction, a 24-hour range query over one
experiment with and without the indexes, and the aggregate over 10,000 readings split across two experiments.

It lied three times before it was honest, and all three were bugs in the harness rather than in the schema:

- it reported whole milliseconds, so at this size every figure printed `0 ms`;
- it took the best of three runs for the insert scenarios as well, inserting 3,000 rows under a label that said
  1,000 and leaving 14,000 rows for the range query to scan afterwards. Writes run once; reads take the best of
  three, and the two helpers say why;
- the top-up that fills the table began at minute 2,000 when the two insert scenarios had only reached minute
  999, leaving a thousand-minute hole in the middle of the window. C's review of #36 caught it, from the one
  line of the comment that claimed 1,440 rows while the output said 1,000.

Then the index: **0.063 ms with, 0.064 ms without.** A difference of one hundredth of a millisecond, moving in
both directions across runs, with one run reporting the index 3.6x *slower*. Ten thousand readings fit in the
page cache, so a range query never reaches the index to be helped by it; that is a property of the size, not of
the index, and it is exactly what a benchmark that could not print a null result would have hidden. The insert
comparison does clear the noise, at 2.9x to 3.6x across runs, and Day 6 either raises the row count until the index effect does too,
or quotes the transaction figure. The number that goes into the final report is whatever the release commit
prints.

**State at the end of Day 4**

- `main` after this record's merge; the day's six merges are #32 (`e30724d`), #33 (`a0aa978`), #34 (`8d9bca4`),
  #35, the benchmark scaffold #36 and this one (#37)
- 164 tests: 36 `domain`, 59 `service` (13 repository, 41 contract, 5 port), 58 `client`, 11 `e2e`
- five modules: `domain`, `service`, `client`, `e2e`, `benchmark`
- merged coverage **89.3% lines / 79.5% branches**, generated serializers excluded; the blocking threshold is
  still unset — that is Day 5, and #10 stays open until it lands
- review rotation held: C → A on #32 and #36, A → B on #33 and #34, B → C on this one
- 20 merges, 20 approvals from somebody other than the author
- `PORT` overrides the service port; the default is still 8080
- the benchmark prints a null result for the index and a 2.9x-3.6x one for the transaction; neither is written into
  a document by hand

## Day 5 — the gate became real, and it stopped two things in one day

**The threshold was switched on at the number the project had already reached, not at a target.**

#38 wired `jacocoTestCoverageVerification` at the root to the same classes and execution data the merged
report reads, at 0.75 lines / 0.75 branches, and made every module's `check` depend on it. Two decisions are
the whole point. The report and the gate share one file tree, so the printed number and the enforced number
cannot drift apart; and the floor is a floor, not a grade — it sits at the reachable 89.3 / 79.5 measured on
Day 4 rather than at a number the project would have to write `copy`/`equals` tests to reach. `quality-gate`
was then made a required status check on `main`, so a red build now greys the merge button instead of being
a suggestion.

**Red light one was the gate catching an omission in the very author's code, and it did it in the right sentence.**

A's #39 added `OrderStatistics` — median, percentile, interquartile range, median absolute deviation, trimmed
mean — with no tests. Branch coverage fell to 74.2%, and the check failed with "branches covered ratio is
0.74, but expected minimum is 0.75": the exact failure a regression should produce, naming the counter and
the threshold instead of a generic "tests failed". Eighteen tests then covered it, and writing them exposed
a dead `kept.isEmpty()` branch that trimming less than half can never reach, which was removed rather than
left as a guess no test could call.

**Red light two was a change the tests rejected before any human got to argue with it.**

B's #40 changed the unreachable exit code from 2 to 0 on the theory that "the service is down" is not the
caller's fault. `DegradationTest` failed on three cases with `expected <2> but was <0>` — against a genuinely
closed port, not a mock — and the revert message records why 2 is the contract: a shell pipeline that polls
`health` until the service is up cannot tell "down" from "fine" when both are 0. The branch merged with no
net diff, so the history shows the red and the green as two commits.

**Each member saw their own red.**

- A watched the coverage gate fail #39 and read the counter sentence.
- B watched the degradation suite fail #40 and read the exit-code sentence.
- C configured both the gate and the required check, then wrote this record.

**State at the end of Day 5**

- `main` after this record's merge; the day's four merges are #38 (`8d2f2af`), #39 (`45ed6f0`), #40 (`9132986`) and this one (#41, `70f9209`)
- `quality-gate` is a required status check on `main`; 1 approval, dismiss stale, conversation resolution and
  enforce-admins all still hold
- `jacocoTestCoverageVerification` enforces 0.75 lines / 0.75 branches on the merged report, generated code
  excluded
- 182 tests: 54 `domain`, 59 `service`, 58 `client`, 11 `e2e`
- merged coverage **89.6% lines / 80.5% branches**
- review rotation held: B → C on #38, C → A on #39, A → B on #40, B → C on #41
- 24 merges, 24 approvals from somebody other than the author
- two red pull requests, both merged only after the fix: #39 (coverage) and #40 (tests)

---

## Day 6 — the index effect at 20k rows, two fat jars, and a v1.0 release

**The benchmark was raised to a size where the index answer stops being noise.**

Day 4's benchmark printed a null result — at 1,220 rows the indexed range query read 0.063 ms and the
unindexed one 0.064 ms, with the index sometimes 3.6x slower, because ten thousand rows fit in the page
cache and a scan never reaches the index to be helped by it. #42 raised the table to 20,000 rows and
widened the question to three honest measurements. Writing 1,000 rows: one statement per transaction
293.0 ms, one transaction 84.8 ms (3.5x), one transaction plus a JDBC `addBatch`/`executeBatch` 75.4 ms
(1.12x over the plain transaction). A full-history range over 10,000 rows: 2.669 ms with the index,
1.113 ms without — the index is **2.4x slower** at this size, and that is reported rather than buried,
because a benchmark that can only print "the index wins" would be an advertisement, not a measurement.
The aggregate over 10,000 rows is where the SQL claim clears the noise: **0.209 ms** for one
`AVG`/`COUNT`/`STDDEV` round trip against **7.500 ms** for pulling the whole column into Kotlin and
scanning it — 36x.

**The benchmark numbers were almost not reproducible, and the gap was found by the release check.**

C's clean-clone verification of the tag found that `benchmark/` was half-committed: the three source
files were in the tree, but `benchmark/build.gradle.kts` was absent and `settings.gradle.kts` still
listed four modules. `./gradlew :benchmark:run` — the command the module's own comment names as the
reproducibility path — did not exist on a clean clone. #46 wired the module in and added its build
script. The lesson is the same one Day 3 recorded about a green pull request and a red `main`: a
release is the first point where somebody other than the author has to run the tree, and that is
precisely when a missing file shows up.

**Two fat jars, one for each half.** #43 applied the shadow plugin to `service` and `client` so the
release carries `lab-measurement-service-1.0.0-all.jar` (17.8 MB) and
`lab-measurement-client-1.0.0-all.jar` (8.1 MB), each runnable with `java -jar` and no classpath.

**The release job hit an infrastructure wall twice before it was fixed.** #44 added a `release` job on
`v*` tags. Its first run failed downloading dependencies with HTTP 429 from Maven Central: the release
job runs with a cold Gradle cache, re-downloads every plugin and dependency, and Maven Central was
rate-limiting GitHub's runners. #45 moved the jar build into `quality-gate` (which builds only on a tag,
then uploads the jars as an artifact) and made `release` download that artifact and publish it — one
Gradle download instead of two, and no dependency resolution in the release job at all. The same 429
then reddened two `main` runs while GitHub's cache service was also down ("Our services aren't available
right now"); both were re-run green once the throttle cleared. The outage is recorded here because the
report should be able to tell the assessor "the red was external, here is the retry" without a footnote
invented afterwards.

**v1.0 shipped and was exercised from its own release.** The annotated tag was built and moved onto the
green `main`, and the release job published the two jars with generated release notes. The published
jars were then downloaded from the release and run: `health` returned `ok 1.0.0`, and
`new-experiment` → `record` → `stats` completed a round trip against the released service jar. The
release is the artefact somebody else could deploy, which is the last thing the brief asks the toolchain
to prove.

**State at the end of Day 6**

- `main` after this record's merge; the day's six merges are #42 (`d8e0db5`), #43 (`2b1fd55`), #44
  (`87819cc`), #45 (`d2bf9ff`), #46 (`20cd48a`) and this one (#47)
- `v1.0` tag on `main`; release published with `lab-measurement-service-1.0.0-all.jar` and
  `lab-measurement-client-1.0.0-all.jar`
- 182 tests — unchanged, because the day added an instrument, two build scripts and a workflow, not
  production code; merged coverage unchanged at **89.6% lines / 80.5% branches**
- five modules still: `domain`, `service`, `client`, `e2e`, `benchmark`
- review rotation held: C → A on #42 and #46, A → B on #43, B → C on #44, #45 and this one
- 30 merges, 30 approvals from somebody other than the author
- the benchmark's own numbers at 20k rows: write 293.0 → 84.8 → 75.4 ms; full-history range 2.669 ms
  with index vs 1.113 ms without; aggregate SQL 0.209 ms vs Kotlin 7.500 ms

---

## Day 7 — 2026-12-18

**The demonstration change is a version bump, on purpose.**

Day 7's brief is one live change travelling from a commit to a green pipeline to a released
artefact. The change chosen is the smallest one that produces a new artefact: the project version
moves from `1.0.0` to `1.1.0` in the root build, and `SERVICE_VERSION` in the service moves with it,
so the jar name and the `/health` response cannot disagree. The two assertions that read the version
are updated in the same commit (#48, C opened and B reviewed). Nothing else changes — the point of
the demonstration is the pipeline, not the code.

**This record, and the last steps of the submission.** This entry is #49. The remaining steps — the
`v1.1` annotated tag and release, closing the two Day 7 issues, moving the last board cards to Done,
and handing in the final report — are completed immediately after this merge, on the final `main`.
The report is written as Markdown and exported to PDF, and it contains the design, the toolchain
decisions and their justification, the results, the team process, and a contribution statement for
each member.

**State at the end of Day 7**

- 32 merges: #48 (version bump) and #49 (this record) on top of the 30 through Day 6
- `v1.1` tag on the final `main`; release published with `lab-measurement-service-1.1.0-all.jar` and
  `lab-measurement-client-1.1.0-all.jar`
- 182 tests — unchanged, the day changed two strings and two assertions, not production logic;
  merged coverage still **89.6% lines / 80.5% branches**
- review rotation held: B → C on #48 and #49
- issues #15 (clean-clone check) and #16 (demonstration and the three artefacts) closed; the board
  is all Done
- final report delivered in the team folder and referenced from this record
