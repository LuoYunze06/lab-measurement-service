# API contract

**Status: to be written on Day 1 by member A.** Nothing in this file is agreed until the three
members have reviewed the pull request that fills it in.

This file is the contract the service is built against and the client is written for. It must state,
for each endpoint: method, path, request body, success response, and every error response with its
status code and body shape.

## What has to be in it

1. **The endpoint table** — seven endpoints: record one measurement, record a batch, query by
   experiment / time window / tag, per-experiment statistics, delete one measurement, list
   experiments, health check.
2. **The error contract** — one body shape for every failure, for example
   `{ "error": "...", "message": "...", "field": "..." }`, and which status code each failure maps
   to: 400 for a value the client can fix, 404 for a reference that does not exist, 500 for a fault
   the client cannot fix.
3. **The batch response** — what a batch returns when some items are rejected. The agreed shape is
   `200` with a per-item result list, not `207` (which is WebDAV's Multi-Status and means something
   else).
4. **Validation rules** — the accepted range of `value`, the units allowed, the maximum identifiers'
   format, the batch size limit, the accepted timestamp format.
5. **Examples** — one real request and one real response per endpoint, so the client can be written
   and the contract tests written against the same text.

## Endpoints (to be confirmed)

| Method | Path | Purpose |
|---|---|---|
| POST | `/measurements` | record one reading |
| POST | `/measurements/batch` | record many, per-item results |
| GET | `/measurements?experimentId=&from=&to=&tag=` | query |
| GET | `/experiments/{id}/stats` | aggregation |
| DELETE | `/measurements/{id}` | remove one |
| GET | `/experiments` | list experiments |
| GET | `/health` | liveness, used by the client to degrade |
