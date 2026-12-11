# Third-party notices

EchoCap bundles or downloads the following third-party components. Their licences apply to those
parts; they are not covered by any licence of this repository.

| Component | Use | Licence |
|---|---|---|
| [Vosk](https://alphacephei.com/vosk/) / `com.alphacephei:vosk-android` | On-device speech recognition | Apache License 2.0 |
| Vosk language models (`vosk-model-small-*`) | Downloaded at runtime, never committed | Model-dependent; see the model page on alphacephei.com (most small models are Apache 2.0, some are CC-BY-SA 4.0) |
| [Firebase AI Logic / Firebase SDKs](https://firebase.google.com/) | Cloud verification & translation | Google APIs Terms of Service |
| [OkHttp](https://square.github.io/okhttp/) | Model downloads | Apache License 2.0 |
| [Inter](https://rsms.me/inter/) (`res/font/inter.ttf`) | Body text | SIL Open Font License 1.1 |
| [JetBrains Mono](https://www.jetbrains.com/lp/mono/) (`res/font/jetbrains_mono.ttf`) | Numeric/label text | SIL Open Font License 1.1 |
| [Plus Jakarta Sans](https://github.com/tokotype/PlusJakartaSans) (`res/font/plus_jakarta_sans.ttf`) | Headings | SIL Open Font License 1.1 |
| AndroidX / Jetpack Compose / Material 3 | UI framework | Apache License 2.0 |

## Action required before publishing

The SIL OFL requires the licence text to ship with the fonts. Add the three OFL files under
`app/src/main/assets/licenses/` (download from the font projects above) and reference them from an
"Open source licences" screen or the store listing. Vosk's `NOTICE` should be kept alongside the
Apache 2.0 text.

The repository has **no `LICENSE` file yet** — the project owner must choose one before publishing.
