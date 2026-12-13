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
- Every module reports `NO-SOURCE` for tests — no test source exists yet, which is Day 3's work
- `.github/workflows/build.yml` added: `quality-gate` on every push, pull request and `v*` tag;
  first run pending
- detekt: not wired yet — Day 3
- JaCoCo threshold: report only is Day 3, the gate that blocks a merge is Day 4
