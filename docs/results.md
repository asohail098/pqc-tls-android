# Test results: pqc-tls 0.1.0

Tested on 21 December 2026 with the minified release build of the sample app, which adopts the library exactly
as an app would: `PqcTls.install()` in `Application.onCreate()` and `PqcTls.interceptor()` on the OkHttp client.

**Result: no check failed on any device.** All 275 checks of the main run either matched the expected result
(267) or were inconclusive because a test server reset the connection (8).

## Main run: 5 rounds per device, OkHttp 5.5.1

Each cell is checks matching the expected result out of checks run. Each round closes pooled connections first,
so every round makes new TLS handshakes.

| Check | Expected | Android 9 | Android 10 | Android 12 | Android 13 | Android 17 (Pixel 6) |
| --- | --- | --- | --- | --- | --- | --- |
| OkHttp request to www.cloudflare.com | PQC compatible | 5/5 | 5/5 | 5/5 | 5/5 | 5/5 |
| OkHttp request to github.com | Not compatible | 5/5 | 5/5 | 5/5 | 5/5 | 5/5 |
| HttpsURLConnection request to one.one.one.one | PQC compatible | 5/5 | 5/5 | 5/5 | 5/5 | 5/5 |
| Probe of www.google.com | PQC compatible | 5/5 | 5/5 | 5/5 | 5/5 | 5/5 |
| Probe of httpbin.org | Not compatible | 5/5 | 5/5 | 5/5 | 5/5 | 5/5 |
| WebView page on example.com | Unknown | 5/5 | 5/5 | 5/5 | 5/5 | 5/5 |
| Host never contacted | Unknown | 5/5 | 5/5 | 5/5 | 5/5 | 5/5 |
| Expired certificate (expired.badssl.com) | Request rejected | 4/5 | 4/5 | 2/5 | 3/5 | 4/5 |
| Wrong OkHttp certificate pin | Request rejected | 5/5 | 5/5 | 5/5 | 5/5 | 5/5 |
| Wrong pin in network security config, OkHttp | Request rejected | 5/5 | 5/5 | 5/5 | 5/5 | 5/5 |
| Wrong pin in network security config, HttpsURLConnection | Request rejected | 5/5 | 5/5 | 5/5 | 5/5 | 5/5 |

Android 17 is a real Pixel 6; the other versions are emulators. Android 11 and 14 to 16 were not tested.

- **The three states are real.** Compatible hosts reported `X25519MLKEM768`, and the two Cloudflare pages confirmed
  it independently in their own `kex=` field. github.com and httpbin.org negotiated classical `X25519` on TLS 1.3,
  although the library offered the hybrid group. Both servers also chose X25519 when tested from a Mac with
  OpenSSL 3.6, so this is the servers' choice, not the phone's.
- **Every missing expired-certificate result was a connection reset** by expired.badssl.com, which says nothing about
  certificate checks. The same host reset connections in the earlier proof of concept. When it answered, the request
  was rejected every time, and no request to it ever succeeded.
- **Certificate checks are unchanged.** On every device the default trust manager after `install()` is Android's
  network security config provider (`AndroidNSSP`), not Conscrypt. Wrong pins were rejected in all 75 attempts.

## Older OkHttp: 2 rounds per device, OkHttp 4.12.0

Our existing apps use OkHttp 4.x, so the same sample was rebuilt against OkHttp 4.12.0.

| Device | Checks matching expected | Failed |
| --- | --- | --- |
| Android 9 (emulator) | 22 of 22 | 0 |
| Android 17 (Pixel 6) | 22 of 22 | 0 |

The library itself is compiled against OkHttp 4.9.3, so it works with OkHttp 4.9 and later, including 5.x.

## Unit tests

13 unit tests cover the classification rules and the per-host store: the hybrid group is the only route to
"PQC compatible"; classical groups and TLS 1.2 are "Not compatible"; missing, unknown and draft Kyber groups are
"Unknown"; host names are normalised; the latest connection wins; and concurrent updates are all counted.

```bash
./gradlew :pqc-tls:testDebugUnitTest
```

## Not tested yet

- Android 5 to 8, 11, and 14 to 16, and real phones other than the Pixel 6.
- Our own backends. They must negotiate X25519MLKEM768 for any app to show "PQC compatible".
- The library inside our existing apps. It has not been added to any app yet.

## Evidence

The raw results are in [`evidence`](evidence), one file per device and run. Each line is
`RESULT|round|check|host|status|key exchange|TLS version|source|server-reported kex|outcome|expected|verdict`.
