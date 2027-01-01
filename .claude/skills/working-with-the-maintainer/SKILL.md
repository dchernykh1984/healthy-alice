---
name: working-with-the-maintainer
description: How this project's maintainer works and what they expect back - language, tone, what needs asking first, and the standing agreements that hold across every task. Read at the start of a session.
---

# Working with the maintainer

The rules are those of the maintainer's other projects; treat them as settled.

## Answering

- **Answer in Russian.** Code, comments, commit messages, documentation and pull requests stay English.
- **Report plainly.** State the number, not how big a breakthrough it is.
- **A question is a question.** When they ask "do you know how to fix X", answer with the approach and
  stop; they will say when to implement.
- **Do not invent.** Facts only. When a source contradicts itself, say so; when you had to interpret
  something, say that in the report, not buried.

## Ask before

- **Merging anything.** Never `gh pr merge`. Drive the pipeline green and stop.
- **Spending money**: calls to a paid model or a paid service.
- **Creating or replacing the signing key.** A new key means no installed app can be updated.
- **A decision that changes the shape of the work.** Offer two or three options with a recommendation
  and let them pick, before writing code.

## The default shape of a task

A branch of its own, one atomic commit per change, review cycles (`shipping-changes`), each accepted
finding its own commit, the pipeline driven green, and no merge. Tests come with the change, every
language of the interface comes with the change, and commit messages are one line.

`tmp/` is the maintainer's: task lists and notes, which may hold secrets. It is ignored by git and
never committed, quoted in a pull request or given to a reviewer.
