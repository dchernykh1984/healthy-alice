# Choosing the services

The assistant needs two things from outside the phone: a language model, and somewhere to take music and
stories from. This page compares what there is, and says what to write into `harness/` for each choice.
Prices and limits were read on the services' own pages on **1 January 2027**; look again before you pay.

## The language model

The app speaks the chat-completions protocol, which nearly every service understands, so the choice is a few
lines in [`harness/harness.json`](../harness/README.md) and a key typed into the app. Changing your mind costs
nothing.

What matters here is not what matters in a chat window:

- **the first words come fast.** The owner stands in the kitchen and waits. Models that think before they
  answer are out, or have to be told not to;
- **it calls tools reliably.** Reminders, memory, music and the weather are all tools;
- **it speaks the owner's language** well enough to be read aloud.

A month below is 50 requests a day, 2,500 tokens in and 150 out for each: 3.75M and 0.225M tokens.

| Model | Price per 1M, in / out | A month | First words | Index | Where |
| --- | --- | --- | --- | --- | --- |
| **DeepSeek V4.1 Flash**, thinking off | $0.15 / $0.60 | $0.70 | 0.7 s | 25 | OpenRouter |
| Gemini Helium, effort low | $1.50 / $7.50 | $7.31 | 2.9 s | 25 | OpenRouter, Google |
| GPT-6 Luna, thinking off | $0.10 / $0.50 | $0.49 | 1.1 s | 9 | OpenAI, OpenRouter |
| Claude Haiku 5.5, effort low | $0.10 / $0.50 | $0.49 | 5.9 s | 17 | Anthropic, OpenRouter |

"First words" and "Index" (general ability, higher is better) are measured by
[Artificial Analysis](https://artificialanalysis.ai/models/deepseek-v4-1-flash) at exactly these settings.

**Start with DeepSeek V4.1 Flash through [OpenRouter](https://openrouter.ai).** It is the quickest of the four
and as able as one ten times its price. One OpenRouter key opens all four, so the next one to try is a change of
one line. `zdr` lets only those companies answer that keep nothing of what you said, and dozens of them serve
this model:

```json
"model": {
  "baseUrl": "https://openrouter.ai/api/v1",
  "name": "deepseek/deepseek-v4.1-flash-1214",
  "extra": {
    "reasoning": { "effort": "none" },
    "provider": { "zdr": true, "sort": "latency" }
  }
}
```

If it misunderstands you, put `google/gemini-helium` there with `"reasoning": { "effort": "low" }`.

What nobody has measured is how well any of them calls tools **in Russian**. Say twenty or thirty of your own
everyday commands to the one you picked before you settle on it.

### Signing in

1. Make an account at [openrouter.ai](https://openrouter.ai) and buy credits: $5 costs $5.80 with a card.
2. Make a key, and **set a limit on it**, such as $3 a month: a key that leaks is then a small loss.
3. Type it into the app: **Settings, Keys, Language model**.

OpenRouter's terms ask for an age of 18 and name no country that it does not serve; a model's maker may still
close a model to some.

### Without a middleman

| Service | `baseUrl` | Mind that |
| --- | --- | --- |
| [OpenAI](https://developers.openai.com/api/docs/pricing) | `https://api.openai.com/v1` | `"reasoning_effort": "none"` is needed in `extra`, or the model refuses tools |
| [Anthropic](https://platform.claude.com/docs/en/cli-sdks-libraries/libraries/openai-sdk) | `https://api.anthropic.com/v1` | It calls this protocol a way to try its models rather than a lasting one, and ignores `reasoning_effort` in it: the model thinks for as long as it likes, which costs seconds |
| A model of your own | `https://` and your server's address | Any server that speaks the protocol, such as Ollama or vLLM, behind a certificate phones trust |

[OpenAI](https://developers.openai.com/api/docs/guides/your-data) and
[Anthropic](https://privacy.claude.com/en/articles/7996866-how-long-do-you-store-my-organization-s-data) keep what
was said for up to 30 days and train nothing on it unless you let them.

## Music and stories

What is packed into the harness now needs no account at all:

| What you ask for | Where it comes from | Limits |
| --- | --- | --- |
| "Play some jazz", "play Radio X" | [Radio Browser](https://www.radio-browser.info), a free community list of internet radio | Stations, not songs |
| "Tell a fairy tale", "play a podcast about space" | Apple's [podcast search](https://performance-partners.apple.com/search-api); the sound comes from whoever publishes it | About 20 searches a minute. Apple wrote its terms for shops and sites that lead people to its store, so it may object one day. [Podcast Index](https://podcastindex.org), free with a key, could take its place, but wants every request signed anew, which takes code and not only a harness |

**A song by its name** is the one thing missing, for the services people pay for do not let a voice assistant in:

| Service | Can it be used here |
| --- | --- |
| Spotify | No. Its [policy](https://developer.spotify.com/policy) forbids controlling it by voice |
| YouTube, YouTube Music | No. Its [policy](https://developers.google.com/youtube/terms/developer-policies) forbids playing in the background, and YouTube Music has no interface for apps |
| Yandex Music, VK Music | No official interface for apps |
| Deezer | No. Its [terms](https://developers.deezer.com/termsofuse) leave only a widget and forbid use with AI |
| Apple Music | Yes, with a subscription and a developer account at $99 a year. It needs code, not only a harness |
| [Jamendo](https://developer.jamendo.com/v3.0) | Yes, free, with a key. Independent artists, not the ones on the radio |
| Your own files | Yes, on a [Navidrome](https://www.navidrome.org) or Jellyfin server of yours |

**Start with radio and podcasts as they are**, and add a source of songs once you miss one. Jamendo and a server
of your own are each [one JSON file](../harness/README.md#tools) in `harness/tools/`; a key it needs is asked for
by the app, under **Settings, Keys**, and never written into the harness.
