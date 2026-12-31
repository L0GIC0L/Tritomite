# Tritomite

One home for the heavy things that apps otherwise each carry for themselves: AI models and the engines that run them. A model
is on the phone once, and every app with the same signature can have it work. For Android, written in Kotlin with Jetpack
Compose and Material 3 Expressive, in the look of [Classy Calc](https://github.com/L0GIC0L/Classy_Calc) and
[Squall](https://github.com/L0GIC0L/material-radar).

<p align="center">
  <img src="docs/pictures/models.webp" width="24%" alt="The list of models, with both sizes of Gemma 4">
  <img src="docs/pictures/models_asked_dark.webp" width="24%" alt="An app has asked for two models, in the dark theme">
  <img src="docs/pictures/apps.webp" width="24%" alt="The apps that have used Tritomite">
</p>
<p align="center">
  <img src="docs/pictures/wide_models.webp" width="60%" alt="The models on an unfolded phone">
</p>

## What it can do

| Job | Model | Download |
| --- | --- | --- |
| Write and answer | Gemma 4 E2B on LiteRT-LM, or a `.litertlm` file of your own | 2.6 GB |
| Write and answer, for phones with 12 GB of memory | Gemma 4 E4B on LiteRT-LM | 3.7 GB |
| Write down speech | Parakeet, English | 104 MB |
| Write down speech | Parakeet, 25 languages | 488 MB |
| Take voices out of music | Spleeter | 49 MB |
| Tell who speaks when | pyannote and CAM++ | 37 MB |
| Notice laughs, animals and other sounds | CED | 29 MB |

Everything runs on the phone. The internet is only used to download models, which come from Hugging Face and from the
releases of [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx).

## For apps

The folder `client` is a small library. An app copies it, adds it as a module, and asks:

```kotlin
val tritomite = Tritomite(context)                      // one for the whole app
if (tritomite.refresh().writes) {
    val ask = Bundle().apply { putString(Jobs.PROMPT, "What is GV WHL MLK?") }
    val answer = tritomite.work(Jobs.WRITE, ask) { piece -> print(piece) }.getString(Jobs.TEXT)
} else startActivity(tritomite.opening(Jobs.PART_TEXT) ?: tritomite.getting())
```

What comes next is in the [roadmap](ROADMAP.md).

`Jobs.kt` lists the jobs with their settings and results. What an app has to know:

- **Tritomite may not be there.** Every app has to work without it, with less.
- **Work crosses over, not code.** The model stays in the memory of Tritomite, which does the jobs of all apps one after
  another and lets go of the memory a few minutes after the last, or as soon as no app is connected.
- **Only apps signed with the same key get in.** The service looks at the signature of the caller at each call.
- **A model that an app already has can be handed over** with `give`, so that nobody downloads it twice.
- **Say what can wait.** `Jobs.LATER` marks work in the background, and it lets questions that somebody waits for go ahead.
- **There is an end to it.** `state.room` tells how many tokens a question and its answer have together.
- **A picture is a job of its own.** `Jobs.LOOK` is `Jobs.WRITE` with a JPEG or PNG through the input, where `state.looks`.
- **An answer can have a form.** `Jobs.FORM` takes a JSON schema. Read the answer with care all the same.
- The ids of jobs and parts never change. New ones raise `Jobs.VERSION`, and an older Tritomite answers that it needs an update.

## Building

It needs JDK 21 and the Android SDK 37.

```
./gradlew :app:testDebugUnitTest            # the tests, with stand-ins for the engines
./gradlew assembleRelease -PdebugSigned     # an APK for each kind of processor, with a debug key
```

`-PidSuffix=.test` makes a copy that installs beside the released one. Test builds of the apps, made with the same debug key,
find that one. `scripts/phone-test.sh` has an app of its own ask Tritomite on a connected phone or emulator, with the real
engines and models. The emulator has to run Android with 64 bits.

A new version is published when `versionCode` and `versionName` in `app/build.gradle.kts` are raised on main, with its news in
`fastlane/metadata/android/en-US/changelogs`.
