# Third-party notices

PUB itself is released by LTTL LLC under the BSD Zero Clause License (0BSD), in the file `LICENSE` of its source repository,
https://github.com/zeniazenin/PUB. That license does not cover the works below. They are included in the PUB app, or in the
`pub-kit` tool where noted, and stay under their own licenses. The license texts named here are beside this file.

PUB uses these works as published, without changes to their source. The release app is shrunk and optimized by Android's R8.

## Mozilla Public License 2.0 (`Rhino-LICENSE.txt`)

- **Rhino 1.7.15.1** (`org.mozilla:rhino`), the JavaScript engine that runs apps, in PUB and in `pub-kit`. Source code:
  https://github.com/mozilla/rhino, and `rhino-1.7.15.1-sources.jar` at
  https://repo1.maven.org/maven2/org/mozilla/rhino/1.7.15.1/. Rhino contains code of the V8 project authors, Raffaello Giulietti
  and Sun Microsystems under the terms in `Rhino-NOTICE.txt` and `Rhino-NOTICE-tools.txt`.
- **The Public Suffix List** (https://publicsuffix.org/list/public_suffix_list.dat), in compiled form inside OkHttp. The license
  text is also at https://mozilla.org/MPL/2.0/.

## Apache License 2.0 (`Apache-2.0.txt`)

| Work | Version | From |
|---|---|---|
| AndroidX: Jetpack Compose with Material 3, Activity, Lifecycle, CameraX, ExifInterface and the AndroidX libraries they need | Compose BOM 2025.04.01, Activity 1.10.1, Lifecycle 2.8.7, CameraX 1.4.2, ExifInterface 1.3.7 | The Android Open Source Project |
| Kotlin standard library | 2.1.20 | JetBrains |
| kotlinx.coroutines | 1.7.3 | JetBrains |
| JetBrains annotations | 23.0.0 | JetBrains |
| OkHttp, Okio | 4.12.0, 3.6.0 | Square, Inc. |
| Nimbus JOSE + JWT, with the shaded Gson and JCIP annotations it contains | 10.10 | Connect2id and contributors |
| Gson (also in `pub-kit`) | 2.11.0 | Google |
| Error Prone annotations (also in `pub-kit`), AutoValue annotations, ListenableFuture | 2.27.0, 1.6.3, 1.0 | Google |
| JSpecify | 1.0.0 | The JSpecify Authors |

The source repository also holds the Gradle wrapper (`gradlew`, `gradlew.bat`, `gradle/wrapper/`), which belongs to Gradle and
is under the Apache License 2.0. It is not part of the app.

## SIL Open Font License 1.1

| Font | Copyright | License text |
|---|---|---|
| Pixelify Sans | 2021 The Pixelify Sans Project Authors | `PixelifySans-OFL.txt` |
| Silkscreen | 2001 The Silkscreen Project Authors | `Silkscreen-OFL.txt` |
| Doto | 2024 The Doto Project Authors | `Doto-OFL.txt` |
| VT323 | 2011 The VT323 Project Authors | `VT323-OFL.txt` |

## Services and names

PUB works with the user's own ChatGPT account, under OpenAI's terms. PUB is an independent app: it is not affiliated with or
endorsed by OpenAI. ChatGPT and OpenAI are names of OpenAI; Android and Google Play are names of Google.
