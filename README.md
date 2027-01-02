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

**3. Choose its language model.** The app knows three services. Make an account with one of them, top it up and make an
API key:

| `LLM_SERVICE` | `LLM_MODEL` to begin with | Where its keys are made |
| --- | --- | --- |
| `deepseek` | `deepseek-flash` | [platform.deepseek.com](https://platform.deepseek.com) |
| `claude` | `claude-haiku-5-5` | [platform.claude.com](https://platform.claude.com/keys/api-keys) |
| `openai` | `gpt-6-luna` | [platform.openai.com](https://platform.openai.com/api-keys) |

Then tell your copy. The last command asks for the key and does not show it:

```bash
gh variable set LLM_SERVICE --repo <you>/my-alice --body deepseek
gh variable set LLM_MODEL --repo <you>/my-alice --body deepseek-flash
gh secret set LLM_API_KEY --repo <you>/my-alice
```

Git Bash on Windows cannot ask for it. Use the page of your copy there: **Settings, Secrets and variables, Actions**. The
key is a secret; the other two are variables, and work as secrets too.

[How the three differ](docs/providers.md), what else can be set, and how to ask a service that is none of them.

The key is then inside every app your copy builds, so **give the app file to nobody and never make the copy public**. A
key typed into the app's **Settings** goes before it: that is the quickest way to replace it, and all you need if you
would rather leave the key out here.

**The services would rather have it typed.** DeepSeek's
[terms](https://cdn.deepseek.com/policies/en-US/deepseek-open-platform-terms-of-service.html) say not to expose a key in
client-side code (2.2) and let it close an account that breaks them (7.2); OpenAI advises
[never to put one into a mobile app](https://help.openai.com/en/articles/5112595-best-practices-for-api-key-safety).
Your app is for you alone, but whether that is exposing is theirs to judge.

DeepSeek keeps what you say to it: [here is what that means](docs/providers.md).

**What you change here later** reaches the phone with the next release. GitHub starts none for it, so start one by hand,
as in step 5.

**4. Describe your assistant** in `harness/`: see [what each file does](harness/README.md). Editing in the
browser is enough.

**5. Build it.** Every change on `main` becomes a release by itself in a few minutes, and so does the one you made in
step 4. If you have made none yet, or have changed what you set in step 3, start a release by hand:

```bash
gh workflow run release.yml --repo <you>/my-alice
```

The apps are then on the **Releases** page of your copy: `healthy-alice-mobile.apk` for the phone and
`healthy-alice-wear.apk` for the watch.

**6. Put it on the phone.** Open the Releases page in the phone's browser, signed in to GitHub, and install
`healthy-alice-mobile.apk`. The app opens with a list of what is still missing, and a button next to each:

- the key of your language model, unless it came with the app;
- a voice for your language, notifications, and leave to work while the screen is off;
- leave to install apps, so that it puts its own new versions in place without asking;
- **being the phone's assistant**. Without it Android silences the microphone after every restart and every
  update, and the app has to ask you for a tap.

Then press **Listen**. The network that recognises speech, some 50 MB, is downloaded the first time.

Some makers, such as Xiaomi and Huawei, close what works in the background whatever Android allows. If the assistant
stops hearing you after a while, [find your phone here](https://dontkillmyapp.com) and allow the app to start by
itself.

**7. Let it update itself.** A private copy needs a key to its releases: make a
[fine-grained token](https://github.com/settings/personal-access-tokens/new) for this one repository with the
permission **Contents: Read-only** and nothing else, and type it into **Settings**. The phone looks for a new
version once a day on Wi-Fi, or when you press **Look for a new version** there, and says on its first screen when
the token has expired.

**8. Put it on the watch**, if you have one with Wear OS 3 or later. Connect the watch to your computer
([how](https://developer.android.com/training/wearables/get-started/debugging)) and run:

```bash
adb install healthy-alice-wear.apk
adb shell appops set com.dchernykh.healthyalice REQUEST_INSTALL_PACKAGES allow
```

The second line lets the watch app take its updates from the phone without asking; if you have changed
`applicationId`, write yours there. Wear OS 3 asks all the same, and shows the question only while the app is open on the
watch.

**What Google is about to change.** In 2027 it means to let phones all over the world install and update only the
apps [whose developer has registered them](https://developer.android.com/developer-verification). Yours is not. Once
your phone refuses it, do one of these:

- switch on the [advanced flow](https://developer.android.com/developer-verification/guides/faq) in the phone's
  settings, for good. It is done once, and takes a restart and a day of waiting;
- or register the app with a free
  [limited distribution account](https://developer.android.com/developer-verification/guides/limited-distribution),
  which covers 50 devices. The name it has now is taken, so give it your own **before the first build**:
  `applicationId` in `gradle.properties`.

What is installed with `adb`, as on the watch above, is not checked.

**Later, to take what is new here:**

```bash
git pull --no-rebase --no-edit origin main &&
  git pull --no-rebase --no-edit https://github.com/dchernykh1984/healthy-alice.git main &&
  git push
```

Commit what you have changed in the folder first. If git reports a conflict, you have changed the same lines as this
repository: open the file it names, keep the lines you want, `git commit -a --no-edit`, and run the command again.

## Talking to it

- Say the name and what you want in one breath, or the name alone, and go on after the beep.
- When it asks you something back, answer without the name.
- While it thinks or speaks, it listens for one thing: its name and "stop".
- **Settings, Microphones it listens to** is where you tick the sources: the phone, a Bluetooth speaker or headset, the
  watch. Pair the speaker with the phone as usual; answers and music go to it by themselves. Its microphone works
  only while no music plays, from this app or another: Bluetooth cannot do both well.
- On the watch, open the app and speak. Everything is done by the phone, so it has to be near.

## What leaves the phone

| What | Where it goes |
| --- | --- |
| Sound | Nowhere. It is turned into words on the phone. From the watch it goes to the phone |
| Words not meant for the assistant | Nowhere. They are forgotten at once |
| What you said after the name, the last few minutes of the conversation, your instructions, and **all it remembers about you** | To the language model you chose, with every question |
| What a tool needs: a place for the weather, a name to search for | To the service named in that tool's file in `harness/tools/` |
| The words of every answer | To the app that reads them aloud, the one chosen in Android's settings for text-to-speech. Pick a voice that works without the network, and they stay on the phone |

It remembers only what you would want known next month, such as a birthday. **Memory** in the app shows all of it
and deletes what you choose. A passing question is never written down.

## What is kept secret, and where

| Secret | Where it lives | Who can read it |
| --- | --- | --- |
| The signing key | `~/.healthy-alice` on your computer, and the secrets of GitHub Actions in your copy | You. GitHub never shows a secret again, and a workflow gets it only on `main` |
| Your harness | Your private copy, and inside the app file built from it | You, and whoever you give the app file to |
| The language model's key, if you handed it to your copy | The secrets of GitHub Actions there, and inside the app file | You, whoever you give the app file to, and any other app on the phone that goes looking for it. A public repository builds its apps without it |
| The keys you type into the app: of the language model, of the tools, and the token for updates | On the phone, sealed with a key of its own key store | Only the app on that phone. They are in no backup, never reach the watch and are never shown again |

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
