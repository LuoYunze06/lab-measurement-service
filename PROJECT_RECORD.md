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
start-up, reflection and configuration surface buy nothing here: the API is seven endpoints and the
grading looks at whether the pipeline works, not at the framework's features. Ktor starts in
milliseconds, which also keeps the integration tests honest — they run the real application rather
than a mock of it.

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
- Project board: created, four columns
- CI: not wired yet — Day 2
- Build: no Gradle wrapper yet — Day 2

### A note on the first two commits

The repository was initialised by GitHub (`1ff11ef`, a README), and the workflow files were pushed
directly to `main` in one commit before branch protection was enabled. Both are scaffolding: there
was no reviewer to ask, because the people who would review had not been invited yet, and protection
cannot be applied to a branch that does not exist. Every commit after this entry goes through a pull
request. The order is recorded here so that a reader of the history does not have to guess why the
first two commits are un-reviewed.
