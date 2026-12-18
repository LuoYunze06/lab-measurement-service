# Branching model

`main` is the only long-lived branch and it is protected. Every change reaches it through a pull
request that has one approving review and a green pipeline; nothing is committed to `main`
directly, including by the repository owner.

## Branches

| Kind | Pattern | Lifetime |
|---|---|---|
| Feature | `feature/<topic>-<initial>` | one day, deleted after merge |
| Fix | `fix/<topic>-<initial>` | until merged, deleted after merge |
| Docs | `docs/<topic>-<initial>` | until merged, deleted after merge |
| Test | `test/<topic>-<initial>` | until merged, deleted after merge |
| Chore | `chore/<topic>-<initial>` | until merged, deleted after merge |

One branch per piece of work, deleted when it merges. A branch that lives for a week becomes a
branch nobody can review. "One per day" is the intent, not the record: Day 2 had C open three
(#20, #24, #25) because the record and the test count were separate pieces of work, and the
Lifetime column is the rule that actually held.
`test/` and `chore/` were added on Day 3: a branch that is only tests or only build configuration
does not fit "feature", and pretending it does makes the history harder to read, not easier.

## Rules on `main`

| Rule | Setting |
|---|---|
| Pull request required | yes |
| Approving reviews | 1 |
| Dismiss stale approvals on new commits | yes |
| Require conversation resolution | yes |
| Require status checks | `quality-gate` (required since Day 5) |
| Include administrators | yes |
| Allow force push / deletion | no |

The rule that *requires* `quality-gate` landed on Day 5, after the pipeline had run green and the
coverage gate had stopped its first real regression; it was switched on in front of that evidence
rather than in advance of it.

## Review rotation

With three members, one approval is the requirement, but the reviewer rotates so that every member
leaves approving reviews in the history. The cycle runs C → A → B → C: no pull request is reviewed
by the person who wrote it, and the cycle holds **for every pull request**, not once a day — Day 2
had B review three, Day 1 had C review two. Twenty-four merges through Day 5, twenty-four approvals
from somebody other than the author.

- a pull request opened by A is reviewed by C
- one opened by B is reviewed by A
- one opened by C is reviewed by B

Nobody approves their own pull request. A review is a question about a real decision, not "LGTM";
the comment says what could go wrong or what is missing.

## Merge

Merge commit, not squash: the history has to show both the work and the point where it joined
`main`. The branch is deleted after the merge. The run on `main` after the merge is checked, not
only the run on the branch — Day 2 produced a red `main` from a green pull request, and the reason
is in `PROJECT_RECORD.md`.

## Branches used

Filled in as the work lands, so the table can be read against `git log --first-parent`.

| Branch | PR | Day | What it did | Merge commit |
|---|---|---|---|---|
| — | — | 1 | bootstrap: repository init | `1ff11ef` |
| scaffold-workflow | — | 1 | ignore rules, README, this model, the record | `f1977b5` (direct, before protection) |
| docs/team-members-c | #17 | 1 | name the team, why Write, the eighth endpoint, the board as built, review rotation | `088584e` |
| feature/cli-contract-b | #18 | 1 | `docs/cli.md`: nine commands, exit codes, degradation | `53af6b0` |
| feature/api-contract-a | #19 | 1 | `docs/api.md`: eight endpoints, one error shape, validation table | `68f14ca` |
| feature/build-baseline-c | #20 | 2 | three modules, one toolchain, `quality-gate` | `12073c7` |
| feature/cli-skeleton-b | #21 | 2 | parser, `help`, `health`, eight data commands registered | `0b28131` |
| feature/domain-model-a | #22 | 2 | domain model, DTOs, schema with three indexes, two repositories | `1b60ec6` |
| fix/tag-order-test-a | #23 | 2 | the tag-filter test that turned on UUID ordering — red `main` | `4b1a1e2` |
| docs/day2-record-c | #24 | 2 | Day 2 in the record, including the red `main` | `d0224df` |
| docs/test-count-c | #25 | 2 | corrected the Day 2 test count to 49 | `be19854` |
| feature/http-api-a | #26 | 3 | the eight endpoints over the H2 repositories | `2da35cc` |
| chore/detekt-gate-c | #28 | 3 | detekt in `check`, with a classpath so type-resolution rules run | `07bb202` |
| test/contract-suite-b | #29 | 3 | 41 contract tests through `testApplication` | `5b80b37` |
| docs/day3-record-c | #30 | 3 | Day 3 in the record | `9124d2e` |
| docs/readme-branching-c | #31 | 3 | the README and this table brought up to date | `0a9823a` |
| feature/port-from-environment-a | #32 | 4 | `PORT` from the environment, five cases tested | `e30724d` |
| feature/cli-commands-b | #33 | 4 | all nine commands implemented, `e2e` module added | `a0aa978` |
| test/client-refusals-b | #34 | 4 | 21 tests for `--file` and for both spellings of an option | `8d9bca4` |
| chore/coverage-report-c | #35 | 4 | one merged coverage report, generated serializers excluded | `2d2a230` |
| feature/benchmark-scaffold-a | #36 | 4 | benchmark module: three scenarios, a null result for the index | `39436cc` |
| docs/day4-record-c | #37 | 4 | Day 4 in the record | `de058a7` |
| chore/coverage-gate-c | #38 | 5 | the 0.75 / 0.75 gate, on the same number the report prints | `8d2f2af` |
| feature/order-statistics-a | #39 | 5 | `OrderStatistics`, red without tests, green after 18 | `45ed6f0` |
| change/unreachable-exit-0-b | #40 | 5 | exit 2 → 0, stopped by `DegradationTest`, reverted to 2 | `9132986` |
| docs/day5-record-c | #41 | 5 | Day 5 in the record | `70f9209` |
| feature/benchmark-day6-a | #42 | 6 | 20k rows, three write variants, full-history range, SQL-vs-Kotlin aggregate | `d8e0db5` |
| feature/shadow-jars-b | #43 | 6 | shadow fat jars for service and client | `2b1fd55` |
| feature/release-job-c | #44 | 6 | a release job on `v*` tags | `87819cc` |
| feature/release-job-fix-c | #45 | 6 | build the jars in the gate, hand them to the release job | `d2bf9ff` |
| feature/benchmark-wiring-day6-a | #46 | 6 | wire benchmark into the build; it had shipped source-only | `20cd48a` |
| docs/day6-record-c | #47 | 6 | Day 6 in the record (benchmark numbers, fat jars, v1.0) | `6b30630` |
| release/v1.1.0-c | #48 | 7 | version 1.0.0 → 1.1.0: root build + `SERVICE_VERSION` + two assertions | `18a946b` |
| docs/day7-record-c | #49 | 7 | Day 7 in the record; README and docs brought to v1.1 | — |

A merge column of `—` is the record pull request's own row: its merge commit did not exist when the
row was written.

Two rows deserve a note. `fix/tag-order-test-a` is the only branch that exists because `main` went
red: the fix is test-only, and it is recorded rather than hidden. `test/contract-suite-b` is the
only branch where the pull request was changed after review — A asked for the missing `experimentId`
filter test, B added it in `0021742`, and the approval came after that commit.

`feature/benchmark-scaffold-a` is the second. C's review of #36 found that the top-up began at minute
2,000 when the writes had only reached minute 999, so the 24-hour window scanned a series with a
thousand-minute hole in it while the comment claimed 1,440 rows; the same review found a second copy
of the DDL that nothing read. Both were fixed in `faabee1` and the approval came after that commit.
The rotation is what made it visible: the person who wrote the harness was the least likely to notice
that its own output contradicted its own comment.

Day 5's two red rows are the point of the required check. `feature/order-statistics-a` (#39) dropped
branch coverage to 74.2% with no tests and `quality-gate` failed with the counter sentence; the tests
arrived in a second commit. `change/unreachable-exit-0-b` (#40) changed the degradation exit code to 0,
`DegradationTest` failed on `expected <2> but was <0>`, and the branch merged with no net diff after a
revert — the history keeps the red and the green as two commits, which is what Day 7's demo points at.
