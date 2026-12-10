# Command-line client contract

**Status: to be written on Day 1 by member B.** Nothing here is agreed until the pull request that
fills it in has been reviewed.

The client is written against `docs/api.md`; this file says what the user types and what comes back.
It must be specific enough that the integration tests can be written from it without reading the
client's source.

## What has to be in it

1. **The command table** — `record`, `batch`, `list`, `stats`, `remove`, `experiments`, `health`,
   `help`, each with its arguments, which endpoint it calls, and its output format.
2. **Exit codes** — the numbers a script can test. Agreed so far: `0` success, `1` the user typed
   something wrong, `2` the service is unreachable, `3` the service refused the request.
3. **The degradation rule** — what happens when the service is not running: the client probes
   `/health` before doing anything, prints one line naming the address it tried, exits `2`, and
   never prints a stack trace.
4. **Output format** — one record per line, stable column order, no colour when output is piped.
5. **Examples** — a short transcript per command, which doubles as the integration test script.

## Commands (to be confirmed)

| Command | Calls |
|---|---|
| `record` | `POST /measurements` |
| `batch` | `POST /measurements/batch` |
| `list` | `GET /measurements` |
| `stats` | `GET /experiments/{id}/stats` |
| `remove` | `DELETE /measurements/{id}` |
| `experiments` | `GET /experiments` |
| `health` | `GET /health` |

## Exit codes (agreed)

| Code | Meaning |
|---|---|
| 0 | success |
| 1 | bad arguments, rejected locally before any request |
| 2 | service unreachable — connection refused, timeout, or `/health` not answering |
| 3 | service answered with an error status; the service's message is printed |
