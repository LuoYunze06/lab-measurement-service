# Laboratory Measurement Service

Assignment 2 (team) for Software Development Tools. A REST service records measurements produced
by laboratory experiments, and a command-line client records, lists and summarises them through
the API.

The graded subject is the team process around the code: review before merge, a pipeline that
blocks a bad change, and a release somebody else could deploy. The domain is kept small on purpose.

**Status: Day 3 of 7 complete.** `main` carries the eight-endpoint service over H2, the shared
domain module, the CLI skeleton and 90 tests; `quality-gate` runs build, tests and detekt on every
pull request. The CLI's data commands and the coverage threshold are Day 4's work, the release is
Day 6's.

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
| `client/` | The command-line client; `help` and `health` work, the data commands arrive on Day 4 |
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
./gradlew clean build                 # compiles, runs 90 tests, runs detekt
```

`build` fails on a detekt finding, because `check` depends on it — the analysis is not a separate
command somebody has to remember. Coverage is reported per module
(`service/build/reports/jacoco/test/html/index.html`); kotlinx's generated serializers are excluded
from the numbers, and the threshold that blocks a merge arrives on Day 4.

## Run it

```bash
./gradlew :service:run                # binds 0.0.0.0:8080, schema applied on start
curl localhost:8080/health            # {"status":"ok","version":"1.0.0"}
./gradlew :client:run --args="health" # ok 1.0.0
```

The port is fixed at 8080 today; Day 4 makes it overridable with `PORT`, which is what lets the
integration tests start a server without fighting over one.

The service keeps its H2 file under `runtime/`, which is ignored by git; deleting that directory is
how you start from an empty database.

## How changes reach `main`

A branch, a pull request, one approving review from somebody other than the author, a green
`quality-gate`, a merge commit. No squash, no direct pushes, no self-approval. The reviewer rotates
— A's pull requests are reviewed by C, B's by A, C's by B — so every member leaves approving
reviews in the history rather than one person approving everything.

`BRANCHING_MODEL.md` has the rules and the list of branches used so far; `PROJECT_RECORD.md` has
the reasons behind the decisions, written on the day they were made.

## Use of assistance

The scaffolding in the first commit (ignore rules, this file, the records' structure) was drafted
with AI assistance and checked before it was committed. The full disclosure of how assistance was
used across the assignment is in the final report.
