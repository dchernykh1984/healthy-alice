# healthy-alice

A voice assistant for Android that each owner builds for themselves. The owner keeps a private copy
of this public repository, describes the assistant in `harness/`, and GitHub Actions builds a signed
app from it. The phone listens for the assistant's name, recognises speech by itself and asks a
language model what to do; a Wear OS watch is a microphone and a loudspeaker for the phone.

## Modules

| Module | What it is | Notes |
| --- | --- | --- |
| `harness/` | What makes one assistant differ from another: its name, language, model, instructions, tools | Data, never code. Packed into the app as it is, so it holds no secret. |
| `:core` | Plain JVM Kotlin, no Android | Every decision that can be made without a device is made here. Kover gate at 80%. |
| `:mobile` | The phone app | minSdk 31. Microphones, speech, memory, reminders, sound, updates. |
| `:wear` | The watch app | minSdk 30. Sends sound to the phone and plays what comes back. Decides nothing. |

## Rules that are not negotiable

- **Never merge a pull request** unless the maintainer asks for it in the message you are answering.
  Drive the pipeline green and stop.
- **A review series ends at its exit.** Check the exit after every cycle, its findings checked,
  before anything else (`shipping-changes`).
- **Every pull request shows its review.** The table of its cycles stands in its body from the day it
  is opened, in each one of a stack, and grows by a row after every cycle (`shipping-changes`).
- **No secret in the repository or in the harness.** A harness that holds a key does not build. The
  signing key lives only in the secrets of GitHub Actions. The model's key may live there too, in a
  private copy: its releases are then built with the key inside, and those of a public repository
  never are. Every other key is typed into the app and stays on that phone.
- **A passing question is never written to disk.** Only what the owner would want known next month is
  kept: people, dates, preferences, reminders. The conversation itself lives in memory and is dropped.
- **Nothing personal or local is written into the code**: not a name, a language, a city, a model or a
  service. It goes into `harness/`, where the owner of a copy changes it without touching code. The
  code knows how to speak to the services of `ModelService`; which one is asked, the harness says.
- **The harness is a contract.** Copies pull this repository's changes into their own harness: a field
  is added with a default and never renamed or removed without a word in the README.
- Commit messages are **one line**, no body, and never mention an assistant or co-authorship.
- Source files are **ASCII only** (a pre-commit hook enforces it). The owner's language belongs in
  `harness/` and in `res/values-<lang>/`.

## Where the details live

| Skill | What it covers |
| --- | --- |
| `working-with-the-maintainer` | how they work, what to ask first, the default shape of a task |
| `shipping-changes` | branches, commits, review cycles and when they stop, the pipeline |
| `local-gate` | running what CI runs, and the lint rules that bite |

The skills are files: `.claude/skills/<name>/SKILL.md`, which `.agents/skills` links to. Read the one
that covers the task before starting it. `CLAUDE.md` only points here, so there is one guide to keep.
