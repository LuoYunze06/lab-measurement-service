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

One branch per day per person. A branch that lives for a week becomes a branch nobody can review.

## Rules on `main`

| Rule | Setting |
|---|---|
| Pull request required | yes |
| Approving reviews | 1 |
| Dismiss stale approvals on new commits | yes |
| Require conversation resolution | yes |
| Require status checks | `quality-gate`, added on Day 5 |
| Include administrators | yes |
| Allow force push / deletion | no |

## Review rotation

With three members, one approval is the requirement, but the reviewer rotates so that every member
leaves approving reviews in the history:
The cycle runs C → A → B → C: each member reviews one pull request a day, and no pull request is
reviewed by the person who wrote it.

- a pull request opened by A is reviewed by C
- one opened by B is reviewed by A
- one opened by C is reviewed by B

Nobody approves their own pull request. A review is a question about a real decision, not "LGTM";
the comment says what could go wrong or what is missing.

## Merge

Merge commit, not squash: the history has to show both the work and the point where it joined
`main`. The branch is deleted after the merge.

## Branches used

Filled in as the work lands, so the table can be read against `git log --first-parent`.

| Branch | PR | Day | What it did | Merge commit |
|---|---|---|---|---|
| — | — | — | bootstrap commit (no branch): repository init | `1ff11ef` |
| scaffold-workflow | — | 1 | ignore rules, README, this model, the record | (direct, before protection) |
