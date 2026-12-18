# Laboratory Measurement Service

Assignment 2 (team) for Software Development Tools. A REST service records measurements produced
by laboratory experiments, and a command-line client records, lists and summarises them through
the API.

The graded subject is the team process around the code: review before merge, a pipeline that
blocks a bad change, and a release somebody else could deploy. The domain is kept small on purpose.

**Status: all seven days complete.** `main` carries the eight-endpoint service over H2, the shared
domain module, a working CLI with all nine commands, and 182 tests. `quality-gate` runs build, tests
and detekt on every pull request and is a **required** status check on `main`; the merged coverage
gate enforces 0.75 lines / 0.75 branches and has already stopped two bad changes — see
[How changes reach `main`](#how-changes-reach-main). Day 6 shipped **v1.0**; Day 7's demonstration
change bumped the version to **v1.1**, released as
`lab-measurement-service-1.1.0-all.jar` and `lab-measurement-client-1.1.0-all.jar`, both runnable
with `java -jar`.

## Team

| Member | GitHub | Responsibility |
|---|---|---|
| Luo Yunze | [@LuoYunze06](https://github.com/LuoYunze06) | repository, pipeline, quality gate, release |
| Han Wentao | [@Han-Wentao](https://github.com/Han-Wentao) | domain model, persistence, REST API |
| Chen Liyi | [@chenliyi-cly](https://github.com/chenliyi-cly) | command-line client, contract and integration tests |

All three hold Write access, deliberately not Admin: with Write, nobody can edit the protection
rule they are themselves subject to. In the issues and in `PROJECT_RECORD.md`, **A is Han Wentao**
and **B is Chen Liyi**.

## What is in the repository

| Path | What it is |
|---|---|
| `domain/` | Immutable models, validation as `Outcome`, the DTOs both halves share |
| `service/` | Ktor service: eight routes, `StatusPages`, plain JDBC over H2, three query indexes |
| `client/` | The command-line client: nine commands, the four exit codes, the degradation rule |
| `e2e/` | Tests only: starts the installed service and drives the real client against it |
| `benchmark/` | Measurement only: times the same queries with the indexes and without them |
| `docs/api.md` | The contract the service implements and the contract tests assert against |
| `docs/cli.md` | Commands, options, output format, exit codes |
| `config/detekt/` | The analysis configuration, `maxIssues: 0` |
| `BRANCHING_MODEL.md` | Branch naming, review rotation, merge method, the branches used so far |
| `PROJECT_RECORD.md` | The decision log, appended every day |

## Build

JDK 17 is required; the toolchain is pinned, so a newer JDK on the machine does not change the
result.

```bash
export JAVA_HOME=/path/to/jdk-17      # Windows: $env:JAVA_HOME="C:\path\to\jdk-17"
./gradlew clean build                 # compiles, runs 182 tests, runs detekt, checks coverage
```

`build` fails on a detekt finding, because `check` depends on it — the analysis is not a separate
command somebody has to remember. It also produces one **merged** coverage report,
`build/reports/jacoco/jacocoMergedReport/html/index.html`, and `check` depends on the report and on
`jacocoTestCoverageVerification`, so the number exists and is enforced without anybody asking for it.
kotlinx's generated serializers are excluded from both, because they are compiled code with no call
site a test can reach, and including them would measure the library rather than the project. The gate
is 0.75 lines / 0.75 branches on the merged report; it currently reads **89.6% lines, 80.5% branches**.

## Run it

```bash
./gradlew :service:run                # binds 0.0.0.0:8080 unless PORT says otherwise
PORT=9090 ./gradlew :service:run      # Windows: $env:PORT="9090"; ./gradlew :service:run
curl localhost:8080/health            # {"status":"ok","version":"1.1.0"}
./gradlew :client:run --args="health" # ok 1.1.0
```

`PORT` exists for the tests rather than for deployment: the integration tests in `e2e/` start a real
server on a port the machine can spare, which is the difference between a suite that runs on CI and
one that runs only on a laptop with 8080 free. The default is unchanged, so `docs/cli.md`'s
development address is still the truth.

The service keeps its H2 file under `runtime/`, which is ignored by git; deleting that directory is
how you start from an empty database.

## Release

`v1.1` is the release assessed for the submission, published as a
[GitHub Release](https://github.com/LuoYunze06/lab-measurement-service/releases/tag/v1.1) with two
fat jars, each built by CI from the tagged commit and each runnable with `java -jar`:

- `lab-measurement-service-1.1.0-all.jar` — the REST service
- `lab-measurement-client-1.1.0-all.jar` — the command-line client

The release job builds the jars once in `quality-gate`, uploads them as an artifact, and publishes
them with generated release notes; it runs no Gradle of its own, which is what lets it survive Maven
Central rate-limiting the runners. The 429 episode and the retry are in `PROJECT_RECORD.md`.

## Benchmark

`benchmark/` answers a question the service's own tests cannot: are the three query indexes worth
what they cost on insert? It talks to a real H2 file database over plain JDBC — a file, not an
in-memory database, because an in-memory H2 answers a range scan without filling the page cache a
file database has to fill, and that difference is larger than the one being measured — and it
carries its own copy of `schema.sql` so the indexes can be dropped and the same queries run again.

```bash
./gradlew :benchmark:run
```

Three scenarios, timed separately: 1,000 inserts with one statement per transaction against 1,000 in
one transaction; a 24-hour range query over one experiment with the indexes and without them; the
per-experiment aggregate over 10,000 readings split across two experiments. Nothing depends on the
module, it is in no distribution, and `build` does not run it.

The first result is a **null result**, and it is the one worth keeping. At 1,220 rows in a day
window the indexed and unindexed queries read 0.063 ms and 0.064 ms, and across runs the difference
moves in both directions — one run had the index 3.6x *slower*. Ten thousand rows fit in the page
cache, so the scan never reaches the index to be helped by it. The insert comparison does clear the
noise: one transaction is between 2.9x and 3.6x faster than one statement per row, across runs.

Day 6 raised the row count to 20,000 and measured three things: writing 1,000 rows runs 293.0 ms
one-statement-per-transaction, 84.8 ms in one transaction (3.5x), and 75.4 ms with a JDBC batch on
top (1.12x); a full-history range over 10,000 rows reads 2.669 ms with the index and 1.113 ms
without it — the index is 2.4x *slower* at this size, and that is reported rather than hidden; the
aggregate over 10,000 rows is 0.209 ms in SQL against 7.500 ms pulling the whole column into Kotlin
(36x). No number in this repository is copied out of a terminal by hand.

## How changes reach `main`

A branch, a pull request, one approving review from somebody other than the author, a green
`quality-gate`, a merge commit. No squash, no direct pushes, no self-approval. The reviewer rotates
— A's pull requests are reviewed by C, B's by A, C's by B — so every member leaves approving
reviews in the history rather than one person approving everything. `quality-gate` is a required
check, and the merged coverage gate inside it is the same: both have already turned a merge button
grey on Day 5, once for untested code and once for a test-breaking change.

`BRANCHING_MODEL.md` has the rules and the list of branches used so far; `PROJECT_RECORD.md` has
the reasons behind the decisions, written on the day they were made.

## Use of assistance

The scaffolding in the first commit (ignore rules, this file, the records' structure) was drafted
with AI assistance and checked before it was committed. The full disclosure of how assistance was
used across the assignment is in the final report.
