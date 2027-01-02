# healthy-alice

A voice assistant for Android that you build for yourself. Call it by the name you gave it, and it
plays, tells, reminds and answers the way you told it to.

- **Yours to shape.** What the assistant is called, how it talks and what it can do is written in the
  [`harness/`](harness) folder. Change a file there, and the phone updates itself.
- **Speech stays on the phone.** The microphone is listened to by a neural network inside the phone.
  Only the words said after the assistant's name go to the language model you chose.
- **A watch is a second microphone.** The Wear OS app sends your voice to the phone and plays the answer.

## Your own copy

You need a GitHub account, [`git`](https://git-scm.com/downloads), the
[GitHub CLI](https://cli.github.com) signed in (`gh auth login`) and a JDK 17 (for its `keytool`). On Windows, give the
commands below to Git Bash, which comes with `git`: PowerShell does not understand all of them.

**1. Make a private copy.** Use these commands rather than the Fork button: GitHub keeps every fork of a
public repository public, and your harness says who you are and what you care about.

```bash
git clone https://github.com/dchernykh1984/healthy-alice.git my-alice
cd my-alice
git remote rename origin upstream
gh repo create my-alice --private --source . --remote origin --push
```

**2. Give it a signing key.** A phone installs an update only when it is signed with the same key as the
app it replaces. The key is made on your computer and handed to GitHub Actions of your copy alone:

```bash
scripts/signing-key.sh
```

Back up the folder it names.

**3. Describe your assistant** in `harness/`: see [what each file does](harness/README.md). Editing in the
browser is enough.

**4. Build it.** Every change on `main` becomes a release by itself in a few minutes, and so does the one you made in
step 3. If you have made none yet, start the first release by hand:

```bash
gh workflow run release.yml --repo <you>/my-alice
```

The apps are then on the **Releases** page of your copy: `healthy-alice-mobile.apk` for the phone and
`healthy-alice-wear.apk` for the watch.

**Later, to take what is new here:**

```bash
git pull --no-rebase --no-edit origin main &&
  git pull --no-rebase --no-edit https://github.com/dchernykh1984/healthy-alice.git main &&
  git push
```

Commit what you have changed in the folder first. If git reports a conflict, you have changed the same lines as this
repository: open the file it names, keep the lines you want, `git commit -a --no-edit`, and run the command again.

## What is kept secret, and where

| Secret | Where it lives | Who can read it |
| --- | --- | --- |
| The signing key | `~/.healthy-alice` on your computer, and the secrets of GitHub Actions in your copy | You. GitHub never shows a secret again, and a workflow gets it only on `main` |
| Your harness | Your private copy, and inside the app file built from it | You, and whoever you give the app file to |

Never write a key or a password into `harness/`: everything in it is packed into the app as it is. A
harness with a field the app does not know, such as `apiKey`, does not build.

## Working on the code

JDK 17 and the Android SDK (platform 37) are needed. Gradle downloads itself.

```bash
./gradlew :core:test :mobile:assembleDebug :wear:assembleDebug
pre-commit install --hook-type pre-commit --hook-type commit-msg --hook-type pre-push
```

[`AGENTS.md`](AGENTS.md) is the guide to the repository, for people and for coding agents: the modules, the
rules, how a change is reviewed and what the pipeline checks.
