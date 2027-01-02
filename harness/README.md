# The harness

What makes this assistant yours. Every change here on `main` becomes a new version of the app. A mistake stops
the build, and its log under **Actions** names the file and what is wrong in it.

**Everything in this folder is packed into the app as it is, so never write a key or a password here.**

## `harness.json`

| Field | What it is |
| --- | --- |
| `name` | What the assistant answers to, as you say it aloud. Speech recognition writes down only the words it knows, and a rare name is not among them: `alsoHeardAs` helps then |
| `alsoHeardAs` | What speech recognition writes instead of the name. If the assistant does not answer to its name, call it with the phone's assistant button or on the watch, say the name alone, and copy here what the screen shows |
| `language` | The assistant's voice, as a tag: `ru-RU`, `en-US`, `kk-KZ` |
| `stopWords` | Said after the name, each of these silences the assistant at once |
| `speech` | The neural network that recognises speech on the phone: the address and the SHA-256 of a model from [alphacephei.com/vosk/models](https://alphacephei.com/vosk/models). Take a `small` one, they are made for phones |
| `model.service` | Who runs the language model: `deepseek`, `claude` or `openai`. Any other is named by its `model.baseUrl` |
| `model.name` | The model, as the service calls it |
| `model.baseUrl` | Where the service is, up to and not including `/chat/completions`. The three above need none |
| `model.extra` | Anything else to send with every request. `null` takes out a field that the app sends by itself |

Which model to choose, and what to write for it: [docs/providers.md](../docs/providers.md). What you have set for your
copy on GitHub, in [step 3](../README.md#your-own-copy), goes before what stands here.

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

## `tools/`

What the assistant can do besides talking, remembering and reminding. Each `.json` file is one thing: an address to
read, and what the model has to fill in. No code is needed.

| Field | What it is |
| --- | --- |
| `name` | Small Latin letters, digits and underscores. The app itself brings `remember`, `forget`, `remind` and `control_music` |
| `description` | What it does and when to use it, in your own language. The model knows nothing else about it |
| `parameters` | What the model fills in: a name, in small Latin letters, digits and underscores, and what it means |
| `url` | The address to read, `https://` only. `{place}` stands for the parameter called `place` |
| `headers` | Anything the service wants besides, such as a key. Latin letters, digits and signs only |
| `play` | For music and stories: the answer is played rather than read |

The model reads the answer and tells you what matters in it, so nearly any service that answers with JSON will do.

**A service that wants a key** gets `{secret:NAME}` where the key belongs: in `url`, `headers` or `sound`. The app then
asks for it under **Settings, Keys**, and sends it nowhere but to the addresses in the files that name it. So read a
tool that somebody else wrote before you add it to yours.

**To play what was found**, say in `play` where the sound is in the answer:

| Field | What it is |
| --- | --- |
| `list` | The way to the list of recordings, such as `response.songs`. Empty if the answer is the list itself |
| `title` | What to call one of them, made of its fields: `{artist}, {name}`. A dot leads deeper: `{artist.name}` |
| `sound` | The address of the sound, `https://` only: a field, such as `{audio}`, or an address made of fields, such as `https://example.com/{id}.mp3` |
| `continues` | Whether the next one starts when one ends. `true` unless you say otherwise |
| `live` | `true` for radio stations: they never end, so one that breaks off is opened again. `false` unless you say otherwise |

Both together, for songs by independent artists from [Jamendo](https://developer.jamendo.com/v3.0/tracks):

```json
{
  "name": "play_song",
  "description": "Play a song by its name or by its artist. Independent artists only.",
  "parameters": { "song": "The name of the song, the artist, or both" },
  "url": "https://api.jamendo.com/v3.0/tracks/?client_id={secret:JAMENDO}&search={song}&limit=10",
  "play": { "list": "results", "title": "{artist_name}, {name}", "sound": "{audio}" }
}
```

To take a tool away, delete its file.
