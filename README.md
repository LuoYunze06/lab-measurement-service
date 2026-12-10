# Laboratory Measurement Service

Assignment 2 (team) for Software Development Tools. A REST service records measurements produced
by laboratory experiments, and a command-line client records, lists and summarises them through
the API.

The graded subject is the team process around the code: review before merge, a pipeline that
blocks a bad change, and a release somebody else could deploy. The domain is kept small on purpose.

**Status: Day 1 of 7 — repository and workflow only.** No application code is present yet; the
Gradle build, the service and the client arrive on Day 2.

## Team

| Member | GitHub | Responsibility |
|---|---|---|
| Luo Yunze | [@LuoYunze06](https://github.com/LuoYunze06) | repository, pipeline, quality gate, release |
| Han Wentao | [@Han-Wentao](https://github.com/Han-Wentao) | domain model, persistence, REST API |
| Chen Liyi | [@chenliyi-cly](https://github.com/chenliyi-cly) | command-line client, contract and integration tests |

All three hold Write access, deliberately not Admin: with Write, nobody can edit the protection
rule they are themselves subject to. In the issues and in `PROJECT_RECORD.md`, **A is Han Wentao**
and **B is Chen Liyi**.

## Where the work is described

- `docs/api.md` — endpoints, request validation, error contract
- `docs/cli.md` — commands, output format, exit codes
- `BRANCHING_MODEL.md` — branch naming, review rule, merge method
- `PROJECT_RECORD.md` — the decision log, appended every day

## Build

Not wired yet. `./gradlew clean build` becomes the contract on Day 2; until then this section
describes an intention rather than a fact.

## Use of assistance

The scaffolding in the first commit (ignore rules, this file, the records' structure) was drafted
with AI assistance and checked before it was committed. The full disclosure of how assistance was
used across the assignment is in the final report.
