---
name: local-gate
description: Running the same checks CI runs, and the ktlint/detekt/pre-commit rules that bite most often. Use before pushing any Kotlin change.
---

# The local gate

`ANDROID_HOME` must be set (`$HOME/Library/Android/sdk` on macOS), or `local.properties` must name the SDK.

## What CI runs

```
./gradlew ktlintCheck detekt lintDebug testDebugUnitTest :core:test koverVerify assembleDebug assembleRelease
```

Per module while iterating, which is much faster:

```
./gradlew :core:test :core:detekt :core:ktlintCheck :core:koverVerify
./gradlew :mobile:testDebugUnitTest :mobile:detekt :mobile:ktlintCheck :mobile:lintDebug
```

`./gradlew ktlintFormat` fixes most formatting complaints. Detekt findings are fixed or suppressed by hand.

A change to `harness/` is checked by `:core:test` alone: a harness that does not load fails there, before
any app is built from it.

## Confirm the tests actually ran

A green `:core:test` can mean "up to date". The result files do not lie:

```
grep -ho 'tests="[0-9]*" skipped="[0-9]*" failures="[0-9]*"' core/build/test-results/test/*.xml
```

## Detekt rules that bite

| Rule | Limit | What to do |
|---|---|---|
| `ReturnCount` | 3 | Combine guards. |
| `TooManyFunctions` | 15 in a class | Split by concern. |
| `LongParameterList` | 7 | Group related parameters into a data class. |
| `CyclomaticComplexMethod` | 15 | Split the `when` into two functions by concern. |
| `MaxLineLength` | 120 | Wrap. |

## Dependencies

Each module has a `gradle.lockfile`. After changing a version run
`./gradlew :core:dependencies :mobile:dependencies :wear:dependencies --write-locks` and commit the files.

## pre-commit

`no-non-ascii` rejects any non-ASCII byte in Kotlin, YAML, Markdown, TOML, shell and JSON, except under
`harness/`, which is written in the owner's language. Translations go to `res/values-<lang>/strings.xml`.
