# The harness

What makes this assistant yours. Every change here on `main` becomes a new version of the app. A mistake stops
the build, and its log under **Actions** names the file and what is wrong in it.

**Everything in this folder is packed into the app as it is, so never write a key or a password here.**

## `harness.json`

| Field | What it is |
| --- | --- |
| `name` | What the assistant answers to, as you say it aloud |
| `alsoHeardAs` | Other ways the speech recogniser may write the name down, if it mishears it |
| `language` | The assistant's voice, as a tag: `ru-RU`, `en-US`, `kk-KZ` |
| `stopWords` | Said after the name, each of these silences the assistant at once |
| `speech` | The neural network that recognises speech on the phone: the address and the SHA-256 of a model from [alphacephei.com/vosk/models](https://alphacephei.com/vosk/models). Take a `small` one, they are made for phones |
| `model.baseUrl` | The language model's service, up to and not including `/chat/completions` |
| `model.name` | The model, as the service calls it |
| `model.extra` | Anything else the service wants in every request |

To get the SHA-256 of a speech model: `curl -L <address> | shasum -a 256`.

An assistant that speaks English differs in three places:

```json
"name": "Jarvis",
"language": "en-US",
"speech": {
  "url": "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip",
  "sha256": "30f26242c4eb449f948e42cb302dd7a686cb29a3423a8367f99ff41780942498"
}
```

and in the language of `stopWords` and of the instructions.

## `instructions/`

Who the assistant is and how it behaves, in your own words. Every `.md` file is read, in the order of the
names, so a new habit can have a file of its own.
