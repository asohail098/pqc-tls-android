# pqc-tls

Post-quantum TLS for Android apps, in three lines of code.

The library bundles [Conscrypt](https://github.com/google/conscrypt) and makes it the app's TLS provider, so OkHttp,
Retrofit and `HttpsURLConnection` offer the hybrid key exchange **X25519MLKEM768** on every supported Android
version. It also tells the app, per host, which key exchange its connections actually used.

## Setup

**1. Add the dependency.** The library is published through [JitPack](https://jitpack.io).

```kotlin
// settings.gradle(.kts)
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
    }
}

// app/build.gradle(.kts)
dependencies {
    implementation("com.github.asohail098:pqc-tls-android:0.1.0")
}
```

**2. Install it** as the first line of `Application.onCreate()`, before any network request:

```kotlin
class MyApp : Application() {
    override fun onCreate() {
        PqcTls.install()
        super.onCreate()
    }
}
```

**3. Add the interceptor** wherever the app builds an `OkHttpClient` (Retrofit uses the same client):

```kotlin
val client = OkHttpClient.Builder()
    .addNetworkInterceptor(PqcTls.interceptor())
    // ... the app's existing interceptors and settings
    .build()
```

That is all. No other code changes, and no OkHttp or Retrofit upgrade.

Step 2 alone already makes the connections use PQC. Step 3 is needed only to report OkHttp connections;
`HttpsURLConnection` connections (including Glide's default image loader) are reported without it.

## Showing the result in the app

Each app shows the result in its own UI. The library only provides the data.

```kotlin
// One host, at any time
val status: HostStatus = PqcTls.status("api.example.com")
when (status.compatibility) {
    PqcCompatibility.COMPATIBLE -> { /* "PQC compatible" */ }
    PqcCompatibility.NOT_COMPATIBLE -> { /* "Not compatible" */ }
    PqcCompatibility.UNKNOWN -> { /* "Unknown" */ }
}

// Every host seen so far, updated on each new connection
PqcTls.statuses.collect { byHost: Map<String, HostStatus> -> /* update the UI */ }

// Check a host on demand: TLS handshake only, no request is sent
val probed: HostStatus = PqcTls.probe("api.example.com")
```

`HostStatus` also carries the negotiated group (`keyExchange`), `tlsVersion`, the `source` of the observation
(OkHttp, HttpsURLConnection or probe), the time, a one-line `reason`, and how many connections had each result.
`isMixed` is true when connections to the same host had different results, for example behind mixed load balancers.
Java callers can use the same API; `probeBlocking()` replaces the suspending `probe()`.

## The three states

| State | Meaning | When the library reports it |
| --- | --- | --- |
| **PQC compatible** | The hybrid key exchange was negotiated | Conscrypt reports the group `X25519MLKEM768` on a TLS 1.3 connection |
| **Not compatible** | The connection fell back to classical | Conscrypt reports a classical group (X25519, P-256, …), or the connection used TLS 1.2 or older |
| **Unknown** | It could not be determined | The host was never seen, the connection was made by another TLS stack, the group was missing or unrecognised, or a probe failed |

The rule is never to guess: anything not positively identified is **Unknown**, never compatible. The HTTP status,
TLS version alone, device model and library versions are never used as evidence of PQC.

The result for a host is that of its most recent connection. Each connection is counted once, however many requests
reuse it.

## Minimum Android version

| | Android version |
| --- | --- |
| Library `minSdk` | Android 5 (API 21), the same as Conscrypt, so no app has to raise its minimum |
| PQC verified on | Android 9, 10, 12 and 13 (emulators) and Android 17 (Pixel 6) |
| Not tested yet | Android 5 to 8, 11, and 14 to 16 |

Requirements for the app: Kotlin 2.2 or later, and OkHttp 4.9 or later if the interceptor is used
(tested with 4.12.0 and 5.5.1).

## Known limits

- **Your servers must support X25519MLKEM768.** Otherwise every host shows Not compatible; the app change alone
  is not enough. The PQC ClientHello is about 1.5–2 KB instead of a few hundred bytes, and some servers, load
  balancers and firewalls mishandle it. Test your own backends before rollout.
- **Certificate pinning keeps working.** OkHttp `CertificatePinner` and pins in the network security config are
  both still enforced; the sample app checks both. Certificate validation is still done by the platform's trust
  manager, including the app's network security config.
- **WebViews are not covered.** A WebView uses the phone's own browser engine. Its traffic does not use PQC through
  this library and is never reported: a host loaded only in a WebView is Unknown.
- **Third-party SDK traffic.** An SDK that uses the standard Java TLS stack (its own OkHttp, `HttpsURLConnection`)
  also gets PQC after `install()`. Its connections are reported only if they go through `HttpsURLConnection`, or
  through an OkHttp client that has the interceptor; otherwise they are Unknown.
- **Cronet, Google Play services networking and gRPC with its own TLS** are not covered and are reported as Unknown.
- **`install()` must run first.** A connection opened before it keeps the platform TLS stack and is reported as
  Unknown. If other code replaces the default `HttpsURLConnection` socket factory after `install()`, those
  connections are no longer reported.
- **App-wide effect.** `install()` makes Conscrypt the first security provider for the whole app, so other
  cryptography that asks for the default provider also moves to it. Run your normal regression tests, including
  encrypted storage and payment SDKs.
- **Size and updates.** Conscrypt adds about 1.3 MB to an arm64 download. Its security fixes reach users only
  through your app updates, so keep the dependency current.

## Sample app and tests

The `sample` module shows all three states with real servers, and also checks that an expired certificate and wrong
certificate pins are still rejected. Every screen is in English.

Run it on a connected device or emulator, or run every check from the command line:

```bash
./gradlew :sample:installRelease
adb shell am start -n com.pqctls.sample/.MainActivity --ez autorun true --ei rounds 5
adb logcat -s PqcTlsSample
```

Each check writes one `RESULT|…` line ending in `PASS`, `FAIL` or `INCONCLUSIVE`, then a `DONE|…` summary, to
logcat and to `/sdcard/Android/data/com.pqctls.sample/files/results.txt` (pull it with `adb pull`).
`INCONCLUSIVE` means the request failed for a reason that says nothing about TLS, such as a timeout or a reset.
Unit tests: `./gradlew :pqc-tls:testDebugUnitTest`. Test results per device are in [docs/results.md](docs/results.md).

## Moving the repository

If the repository moves to another GitHub account or organisation, GitHub redirects the old address, but the
JitPack coordinates change to the new owner. Update the dependency line in each app at that point.

## License

Apache License 2.0, the same as Conscrypt. See [LICENSE](LICENSE).
