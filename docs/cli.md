# Command-line client contract

**Status: filled in on Day 1 by member B.** Nothing here is agreed until the pull request that
fills it in has been reviewed; after that this file is the specification the client is written
against and the integration tests are written from.

The client is a single command that talks to the service described in `docs/api.md`. This file says
what a user types and what comes back. It is deliberately specific enough that the integration tests
can be written from this text alone, without reading the client's source.

---

## 1. Invocation

```
client <command> [options]
```

There is exactly one command per invocation and no positional arguments. The executable name in the
packaged jar is `client`; during development it is `./gradlew :client:run --args="<command> ..."`.

The base address is resolved in this order, first match wins:

1. `--base <url>`
2. the environment variable `LAB_BASE_URL`
3. `http://127.0.0.1:8080`

A trailing slash is stripped if present, so both spellings work.

---

## 2. Commands

Eight commands reach the service, one does not.

| Command | Calls | Purpose |
|---|---|---|
| `new-experiment` | `POST /experiments` | create an experiment, print its id |
| `experiments` | `GET /experiments` | list experiments |
| `record` | `POST /measurements` | record one reading |
| `batch` | `POST /measurements/batch` | record many readings from a JSON file |
| `list` | `GET /measurements` | query readings |
| `stats` | `GET /experiments/{id}/stats` | per-experiment aggregate |
| `remove` | `DELETE /measurements/{id}` | delete one reading |
| `health` | `GET /health` | liveness check |
| `help` | none | print usage locally |

### 2.1 `new-experiment`

| Option | Required | Meaning |
|---|---|---|
| `--name <text>` | yes | experiment name, 1–120 characters |
| `--desc <text>` | no | free text, up to 500 characters |

Prints the new id, then the name:

```
$ client new-experiment --name "Tensile run 4" --desc "strain to failure"
3f9a1c2e-8b47-4d19-9a55-0c6b1f2d7e44  Tensile run 4
```

### 2.2 `experiments`

No options. One line per experiment, columns in this order, separated by two spaces:
`<id>  <name>  <createdAt>`.

```
$ client experiments
3f9a1c2e-8b47-4d19-9a55-0c6b1f2d7e44  Tensile run 4  2026-12-13T09:02:11Z
7b2d4f10-11a3-4c8e-bd21-5e9f0a3c6d18  Calibration    2026-12-13T08:44:03Z
```

An empty result prints `no experiments` and exits 0. An empty list is not an error.

### 2.3 `record`

| Option | Required | Meaning |
|---|---|---|
| `--experiment <uuid>` | yes | experiment the reading belongs to |
| `--value <decimal>` | yes | the reading, `-1000000` to `1000000` |
| `--unit <unit>` | yes | `CELSIUS`, `PASCAL`, `VOLT` or `COUNT` |
| `--sensor <text>` | no | sensor identifier, 1–64 characters |
| `--operator <text>` | no | who took the reading, 1–64 characters |
| `--tags <a,b,c>` | no | comma separated, at most 10, each at most 32 characters |
| `--at <timestamp>` | no | ISO-8601 instant; when omitted the client sends nothing and the service stamps it |

Prints `<id>  <recordedAt>`.

```
$ client record --experiment 3f9a1c2e-8b47-4d19-9a55-0c6b1f2d7e44 --value 12.5 --unit CELSIUS --sensor t1 --tags run1,batch2
d0a4e2b7-5c16-4f83-8e2a-91b7c4d5f603  2026-12-13T09:15:00Z
```

### 2.4 `batch`

| Option | Required | Meaning |
|---|---|---|
| `--file <path>` | yes | JSON file, either an array of readings or an object with a `measurements` array |

The client checks that the file parses and holds no more than 1000 readings; beyond that it exits 1
without sending anything. Individual item failures are the service's answer, not the client's.

Prints a summary line, then one line per rejected item:

```
$ client batch --file readings.json
accepted 998  rejected 2
  index 17   400  value out of range
  index 402  400  unknown unit "KELVIN"
```

When every item is accepted the second part is omitted:

```
$ client batch --file small.json
accepted 3  rejected 0
```

A batch with some items rejected is **not** a failure: exit code 0. The user asked for many writes
and got a per-item answer.

### 2.5 `list`

| Option | Required | Meaning |
|---|---|---|
| `--experiment <uuid>` | no | restrict to one experiment |
| `--from <timestamp>` | no | inclusive lower bound on `recordedAt` |
| `--to <timestamp>` | no | exclusive upper bound on `recordedAt` |
| `--tag <text>` | no | restrict to readings carrying this tag |
| `--limit <n>` | no | 1–1000, default 100 |

One line per reading, columns in this order, separated by two spaces:

`<id>  <recordedAt>  <value> <unit>  <sensor>  <tags>`

`<sensor>` prints `-` when absent, `<tags>` prints comma separated or `-` when absent. The value is
printed as the service returned it, without padding or rounding.

Tags are printed in the order the service returns them, which is lexicographic — `run1,batch2` comes
back as `batch2,run1` because the service keeps tags in a set. The contract fixes which tags a reading
carries, not the order they come back in, and the integration test compares them as a set so that a
future change of storage does not fail a test about display. (Found by the Day 4 integration test.)

```
$ client list --experiment 3f9a1c2e-8b47-4d19-9a55-0c6b1f2d7e44 --from 2026-12-13T09:00:00Z --limit 2
d0a4e2b7-5c16-4f83-8e2a-91b7c4d5f603  2026-12-13T09:15:00Z  12.5 CELSIUS  t1  run1,batch2
d1b6f3c8-6d27-4a94-9f3b-a2c8d5e6a714  2026-12-13T09:16:30Z  13.0 CELSIUS  t1  run1
```

An empty result prints `no measurements` and exits 0.

### 2.6 `stats`

| Option | Required | Meaning |
|---|---|---|
| `--experiment <uuid>` | yes | experiment to aggregate |

Printed as `key  value` lines, in this order, nothing else:

```
$ client stats --experiment 3f9a1c2e-8b47-4d19-9a55-0c6b1f2d7e44
count   42
min     11.8
max     14.6
mean    13.02
stdDev  0.71
```

An experiment with no readings prints `count   0` and the other four as `-`, and exits 0.

### 2.7 `remove`

| Option | Required | Meaning |
|---|---|---|
| `--id <uuid>` | yes | reading to delete |

Prints `removed <id>` on success. Removing something already gone is exit 3, not 0 — the client does
not hide the difference between "it was there" and "it was not".

```
$ client remove --id d0a4e2b7-5c16-4f83-8e2a-91b7c4d5f603
removed d0a4e2b7-5c16-4f83-8e2a-91b7c4d5f603
```

### 2.8 `health`

No options. Prints `ok <version>` and exits 0 when the service is up.

```
$ client health
ok 1.1.0
```

### 2.9 `help`

Prints the command table and the exit codes, needs no service, exits 0. `client` with no arguments
prints the same text and exits 1 — asking for nothing is a mistake, asking for help is not.

---

## 3. Exit codes

| Code | Meaning | Where it comes from |
|---|---|---|
| 0 | success | — |
| 1 | the user typed something wrong | rejected locally, nothing sent |
| 2 | the service could not be reached | connection refused, timeout, `/health` not answering |
| 3 | the service answered with an error | its 4xx or 5xx, message printed |

A script can therefore tell "I called it wrong" (1) from "the service is down" (2) from "the service
told me no" (3). That distinction is the reason the codes exist; collapsing them into one non-zero
value would make the client useless in a pipeline.

The decision is made in one place in the code, never in scattered `exit` calls, so the four cases
cannot drift apart as commands are added.

---

## 4. Degradation

Before any command that reaches the service, the client sends `GET /health` with a **2 second**
timeout. If it fails for any reason, the client prints exactly one line

```
service unavailable at http://127.0.0.1:8080
```

to **stderr**, exits **2**, and prints no stack trace. The address printed is the one actually tried,
so a wrong `--base` is visible instead of guessed at.

`help` never probes — it has nothing to ask the service.

Requests themselves time out after **5 seconds**. There are no retries: a retry would make the
integration tests non-deterministic and would hide a service that is genuinely unwell.

---

## 5. Argument grammar

- `--key value` and `--key=value` are both accepted; `--key=` with an empty value counts as missing.
- An unknown option, a repeated option, or a missing value is exit 1 with
  `error: unknown option --foo`, `error: --value given twice`, `error: --value needs a value`.
- `--help` after any command prints that command's options and exits 0.

---

## 6. Output

- Results go to **stdout**; errors go to **stderr** as `error: <message>`.
- No colour when stdout is not a terminal, which is what the integration tests see.
- No prompts. The client never waits for input; anything interactive would deadlock in CI.
- Nothing is cached between invocations — every command is a fresh process reading the service.

---

## 7. Mapping service answers to exit codes

| Service answer | Client |
|---|---|
| 2xx | 0, body rendered per §2 |
| 400 `{"error":"validation_failed","message":"..."}` | 3, print `message` |
| 404 `{"error":"not_found",...}` | 3, print `message` |
| 500, or a body that does not parse | 3, print `error: service error <status>` |
| connection refused / timeout / DNS failure | 2 |

The client does not re-implement the service's validation. It checks only what it must to avoid
sending nonsense — required options present, unit is one of the four, numbers parse — and leaves
every domain rule (value range, tag limits, whether the experiment exists) to the service, which
owns it. One copy of a rule cannot disagree with itself.

---

## 8. Assumptions taken from `docs/api.md`

The field and route names above come from the Day 1 revision of `docs/api.md`. If A renames any of
them while filling that file in, this document changes in the same pull request — a client written
against a different spelling of the contract is a bug the contract tests find on Day 3. Depended on
specifically:

- readings: `id`, `experimentId`, `value`, `unit`, `sensorId`, `operator`, `tags`, `recordedAt`
- experiments: `id`, `name`, `description`, `createdAt`
- stats: `count`, `min`, `max`, `mean`, `stdDev`
- batch answer: `accepted`, `rejected`, `results[].index`, `results[].status`, `results[].error`
- health answer: `status`, `version`

---

## 9. Out of scope

Exporting to CSV, editing a reading in place, interactive mode, configuration files, authentication.
The brief asks for a client that exercises the API and degrades honestly; each item above would be a
feature nobody grades, bought with days the schedule does not have.
