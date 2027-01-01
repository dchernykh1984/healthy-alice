---
name: shipping-changes
description: How work reaches main in this repository - branches, atomic commits, the review cycles the maintainer expects and when they stop, and the CI that has to go green. Read before starting any code change.
---

# Shipping a change

## One branch per task

Branch from an up-to-date `main`. Name it after the issue when the work has one (`12-quiet-hours`),
otherwise after the change (`fix/reminder-after-reboot`). Several unrelated tasks may share one pull
request when the maintainer asks for it; each still gets its own commit.

Another agent may be working in the same repository. Work in a worktree of your own
(`tmp/wt-<name>`), never by switching the branch of the shared checkout.

## Commits

- **One commit per atomic change.** A task, a fix, a review finding: each is its own commit.
- **Single line, no body.** No `Co-Authored-By`, no mention of an assistant anywhere.
- Types come from commitizen: `build|bump|chore|ci|docs|feat|fix|perf|refactor|revert|style|test`.
- Write what the change does for the person using it, not what you edited:
  `fix(mobile): a reminder set before a reboot still rings`, not `update ReminderReceiver`.
- pre-commit reformats on commit and then fails; run the same `git commit` again and it passes.

## Review cycles

Every feature gets review cycles. When the maintainer asks for a feature, the first answer also asks
for whatever of these they have not said: the most cycles, how long one agent reviews, how many
independent agents a cycle takes, and when the series stops. "By default" means:

- five cycles at most;
- each cycle one independent agent, reviewing for about ten minutes;
- the series stops when its last finished cycle found nothing above Low and three Low or fewer:
  those are fixed, the pipeline driven green, the series reported;
- five cycles that do not get there stop all the same, with a report: the next step is the
  maintainer's.

### The exit

**It is checked after every cycle, once its findings are checked against the code, before anything
else is done.** A cycle's findings are counted together; only those that hold count, at the severity
they hold at. A cycle that meets the exit ends the series there, whatever cycles are left under the
limit: what it found is fixed, each finding in its own commit with its test, the suite run, the
branch pushed, the pipeline driven green, and the report names those commits as seen by no reviewer.
No cycle follows it, not even "to check the fixes". The limit is a ceiling, never a count of cycles
to reach.

What opens review again is the maintainer's word or new work in the pull request (a feature added, a
rebase onto changed code, a decision of theirs that changes the code), never the series' own fixes.
Such work gets a series of its own, one cycle at least, with the same parameters. For a small fix that
is no feature, ask "a cycle, or none?"; without their word it gets none.

### How a cycle runs

Cycles come once, at the end, when every task of the pull request is done, and cover its whole diff;
for stacked pull requests, the top branch against `main`. They run one after another.

A cycle is run by a fresh agent that did not write the code, never by its author:

- Its brief: the diff range, the working tree, `AGENTS.md` and the skills the change touches, what the
  maintainer asked for and the decisions made on the way, its time, the earlier cycles' notes (naming
  the findings answered on purpose, so that they are not raised again) and what it must not do: read
  `tmp/tasks.txt`, start an emulator, call a paid service, comment on GitHub.
- It edits no code. It writes its progress as it goes to `tmp/tasks-reviews/pr<N>-cycle-<K>.md`:
  "Checked" (each item with its verdict), "Findings" (severity, `file:line`, what goes wrong and when,
  how it was verified) and "Next", so an agent cut off and started again goes on from "Next".
- The author checks every finding against the code and fixes each one that holds in a **separate**
  commit, with a test that fails without the fix where it has behaviour: shown failing, by running it
  once without the fix. One that does not hold is said out loud, with why. One that holds and is kept
  as a known limit says so in a `shortcut:` comment in the code.
- In a stack a fix goes into the pull request that brought the code it mends, and the ones above are rebased
  on it: each part is merged by itself and has to be right by itself.

**A second finding in a place mended already is not mended alone.** List every combination the place can
meet, put them all into one test that holds what the code does against what a person should get, and
mend everything it shows at once, looking first for the one simpler rule under which the cases are no
longer cases.

While a reviewer runs, the files it reads stay as they are. Between two cycles: the fixes committed,
the unit suite run locally, the cycle's row added to the table in the body of the pull request (of each
one in a stack), the branch pushed, then the next agent briefed.

### What a reviewer looks for

- A case the code gets wrong: nulls, ordering, empty input, a list that is long, an answer cut short,
  a file that is large, a service that is down for good.
- A test that asserts the implementation rather than the behaviour.
- A secret that could leave the phone: a log line, a backup, a redirect to another host, the watch.
- What the owner hears or sees when it fails. An action ends in one of three answers: done, not done
  and why, no connection. Silence is taken for not being heard.
- What the owner has to do before a feature works, and whether the app tells them so where they look.
- Android's own rules: what a background start may do, a permission refused, the process killed.

### The report

**Every pull request carries the table of its cycles in its body**, and so does the maintainer's report.
It is there from the opening on: before the first cycle its only row reads `| 1 | not begun yet | | | | |`.
In a stack each pull request has it, for whoever opens one of them does not see the others.

| Cycle | Findings | High | Medium | Low | Most notable |
| --- | --- | --- | --- | --- | --- |
| 1 | 3 | 0 | 1 | 2 | a reminder for 29 February never rang again |
| **All** | 3 | 0 | 1 | 2 | |

One row per cycle, added as soon as its findings are checked against the code, and a last row that adds
them up. Only findings that hold count, at the severity they hold at; a cycle that found nothing is a row
of zeros. High: data lost or exposed, the app or the pipeline broken. Medium: wrong behaviour a person
meets. Low: rough edges, wording, speed.

A sentence under the table says where the series stands: the exit it met, or what comes next, and which
commits no reviewer has seen. In a stack it also says that one series covers all the parts, and how many of
the findings lie in the files of this one.

## Every change carries its tests

A bug fix gets a regression test that fails without the fix. What can be decided without a device is
decided in `:core` and tested there. Name a test after the behaviour. No day is written into a test as
"today": the clock is passed in.

## The pipeline

`ci.yml` runs pre-commit, actionlint, commitizen and the Gradle gate; `instrumented-tests.yml` runs the
tests that need Android on a phone and two watches; `codeql.yml` and `security.yml` look for
vulnerabilities. Every check must be green before you report the work done. Read the verdict from the
rollup, for `gh pr checks` lags:

```bash
gh pr view <n> --json statusCheckRollup \
  --jq '[.statusCheckRollup[] | {name:(.name//.context), s:(.conclusion//.state)}]'
```

## Opening the pull request

`gh pr create --base main` with a body that explains what was wrong, what changed, and what is
deliberately out of scope, and that ends with the review table, still empty. Say what you measured
rather than what you assume. Then **stop**. Merging
is the maintainer's; when they merge, it is `--rebase`, so every commit survives.

Stacked pull requests say their part and the order: the first into `main` by rebase, then the next
one's base becomes `main`, it is rebased on it, and so on. GitHub rebases at most 100 commits, so a
pull request holds at most 99.

## After the merge

Every change on `main` to what the app is made of becomes a release by itself (`release.yml`), and the
phones pick it up. There is no release to cut by hand and no version to bump.
