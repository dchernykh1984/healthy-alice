# Choosing the services

The assistant needs two things from outside the phone: a language model, and somewhere to take music and
stories from. This page compares what there is, and says what to write into `harness/` for each choice.
Prices and limits were read on the services' own pages on **1 and 2 January 2027**; look again before you pay.

## The language model

The app knows three services by name, and any other that speaks the chat-completions protocol, which nearly all do, by
its address. So the choice is a service, a model and a key. Changing your mind costs nothing.

What matters here is not what matters in a chat window:

- **the first words come fast.** The owner stands in the kitchen and waits. Models that think before they
  answer are out, or have to be told not to;
- **it calls tools reliably.** Reminders, memory, music and the weather are all tools;
- **it speaks the owner's language** well enough to be read aloud.

A month below is 50 requests a day, 2,500 tokens in and 150 out for each: 3.75M and 0.225M tokens.

| Model | Price per 1M, in / out | A month | First words | Index | Where |
| --- | --- | --- | --- | --- | --- |
| **DeepSeek V4.1 Flash**, thinking off | $0.15 / $0.60 | $0.70 | 0.7 s | 25 | DeepSeek, OpenRouter |
| Gemini Helium, effort low | $1.50 / $7.50 | $7.31 | 2.9 s | 25 | OpenRouter, Google |
| GPT-6 Luna, thinking off | $0.10 / $0.50 | $0.49 | 1.1 s | 9 | OpenAI, OpenRouter |
| Claude Haiku 5.5, effort low | $0.10 / $0.50 | $0.49 | 5.9 s | 17 | Anthropic, OpenRouter |

"First words" and "Index" (general ability, higher is better) are measured by
[Artificial Analysis](https://artificialanalysis.ai/models/deepseek-v4-1-flash) at exactly these settings.

**The harness starts with DeepSeek V4.1 Flash, asked at DeepSeek itself.** It is the quickest of the four and as
able as one ten times its price. Know two things about it:

- **at peak hours it costs twice as much**: from 01:00 to 04:00 and from 06:00 to 10:00 UTC on working days
  ([prices](https://api-docs.deepseek.com/quick_start/pricing));
- **its [policy](https://cdn.deepseek.com/policies/en-US/deepseek-privacy-policy.html) lets it keep what you say in
  China** for as long as you have an account, and train its models on it unless you write to privacy@deepseek.com that
  you do not want that. The same model [through OpenRouter](#through-openrouter) can be asked without leaving a trace.

What nobody has measured is how well any of them calls tools **in Russian**. Say twenty or thirty of your own
everyday commands to the one you picked before you settle on it.

### How to choose

Five settings of your copy on GitHub say it, as [the guide](../README.md#your-own-copy) shows in step 3, or the same
fields under `model` in [`harness/harness.json`](../harness/README.md). GitHub's go first, and a service or an address
set there takes the place of everything under `model`. They reach the phone with the next release, started by hand.

| On GitHub | In the harness | What it is |
| --- | --- | --- |
| `LLM_SERVICE` | `service` | `deepseek`, `claude` or `openai` |
| `LLM_MODEL` | `name` | The model, as the service calls it |
| `LLM_API_KEY` | Never | The key. Always a secret, or not there at all and typed into the app: **Settings, Keys, Language model** |
| `LLM_BASE_URL` | `baseUrl` | The address of a service that is none of the three, up to and not including `/chat/completions` |
| `LLM_EXTRA` | `extra` | Anything else to send with every question, as JSON |

Make the key for this app alone: it can then be revoked without touching anything else. DeepSeek is paid in advance, so
what lies there is the most that a leaked key can cost you.

[Claude](https://www.anthropic.com/supported-countries) and
[OpenAI](https://developers.openai.com/api/docs/supported-countries) answer only in the countries on their lists.

To make them answer at once rather than after a long thought, the app sends each of the three something by itself. What
you write in `LLM_EXTRA` goes before it, and `null` takes it out:

| Service | What the app sends | Mind that |
| --- | --- | --- |
| `deepseek` | `{"thinking": {"type": "disabled"}}` | |
| `openai` | `{"reasoning_effort": "none"}` | Without it the model refuses tools |
| `claude` | `{"output_config": {"effort": "low"}, "max_tokens": 16000}` | Haiku 5.5 can also be told not to think at all, `{"thinking": {"type": "disabled"}}`; Sonnet 5.6 and Opus 5.6 refuse that. Haiku 4.5 knows no effort: `{"output_config": null}` |

### Through OpenRouter

One key of [OpenRouter](https://openrouter.ai) opens all four models, so trying another takes no new account.
`zdr` lets only those companies answer that keep nothing of what you said, and dozens of them serve this model:

```bash
gh variable set LLM_BASE_URL --repo <you>/my-alice --body https://openrouter.ai/api/v1
gh variable set LLM_MODEL --repo <you>/my-alice --body deepseek/deepseek-v4.1-flash-1214
gh variable set LLM_EXTRA --repo <you>/my-alice --body \
  '{"reasoning": {"effort": "none"}, "provider": {"zdr": true, "sort": "latency"}}'
gh secret set LLM_API_KEY --repo <you>/my-alice
gh variable delete LLM_SERVICE --repo <you>/my-alice
gh workflow run release.yml --repo <you>/my-alice
```

If it misunderstands you, try `google/gemini-helium` as `LLM_MODEL`, with `"low"` in place of `"none"` in `LLM_EXTRA`,
and start a release again.

**On the way back to one of the three**, delete `LLM_BASE_URL` and `LLM_EXTRA` first: an address goes before the one the
app knows, and the new key would be sent to the old place. Then set `LLM_SERVICE`, `LLM_MODEL` and `LLM_API_KEY` as in
[step 3](../README.md#your-own-copy) and start a release.

Credits are bought in advance: $5 costs $5.80 with a card. **Set a limit on the key**, such as $3 a month. The terms
ask for an age of 18 and name no country that is not served; a model's maker may still close a model to some.

### A model of your own

Any server that speaks the chat-completions protocol will do, such as Ollama or vLLM, behind a certificate that phones
trust. Both answer under `/v1`, so `LLM_BASE_URL` is then `https://<your server>/v1`, and `LLM_MODEL` is what the server
calls the model.

### What the others keep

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
