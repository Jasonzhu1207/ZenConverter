# 0007 Self-Built FFmpegKitNext Android Core

## Status

Accepted.

## Context

The first FFmpeg compatibility path used a prebuilt AAR from
`ffmpegkit-maintained/ffmpeg`. That removed early integration risk, but it left
two problems:

- the Free AAR did not include `libmp3lame`, so MP3 output failed with
  `Unknown encoder 'libmp3lame'`;
- the binary came from an unofficial low-signal fork, which is not acceptable as
  a default trust anchor for a local-first converter.

The original `arthenica/ffmpeg-kit` project is archived. The
`arthenica/ffmpeg-kit-next` repository provides the current Nix-based Android
build scripts and is a better source base for a recorded self-build.

## Decision

Build and ship a local FFmpegKitNext AAR from source instead of resolving a
third-party FFmpegKit Maven coordinate.

Recorded source and build:

- Source repo: `https://github.com/arthenica/ffmpeg-kit-next`.
- Tag: `v9.1.0` (FFmpeg `n9.1`).
- Commit: `6eb6061ca3b4c7b1d20402709f58a65679b0925a`.
- Build toolchain: Android NDK `27.3.13750724` (r27d), Android API level 24, JDK 21 on Debian 13 x86_64.
- Build command: `./android.sh --arch=arm64-v8a --api-level=24 --enable-gpl --enable-lib-lame --enable-lib-libiconv --enable-lib-libvpx --enable-lib-x264 --enable-lib-x265 --enable-lib-opus --enable-lib-dav1d`.
- Output AAR:
  `app/libs/ffmpeg-kit-next-9.1.0.aar`.
- SHA-256:
  `5884e3f78a0f66c20a59f53e53c740c41e31b0e0c0361a4cd0609d15878b5e37`.
- Build targets: `arm64-v8a`.
- Android ABIs: `arm64-v8a`.
- FFmpegKit package namespace remains `com.arthenica.ffmpegkit`.
- Package note: the `v9.1.0` AAR contains `classes.jar`, only `jni/arm64-v8a`
  16 KB-aligned native libraries, and packaged notices for dav1d (BSD-2-Clause),
  LAME, libiconv, libvpx, Opus, x264, x265, and cpu-features.

Gradle must fail if the recorded AAR is missing. The release workflow must not
download `ffmpegkit-maintained/ffmpeg` assets as a fallback.

## Consequences

- MP3 export can move from "package missing encoder" to physical-device sample
  verification.
- Clean checkouts include the recorded AAR, and release CI verifies its SHA-256
  before Gradle builds.
- The current AAR includes `arm64-v8a` only; 32-bit ARM and emulator/x86
  support remain out of scope.
- The AAR packages LGPLv3 plus GPL-family and codec license texts including
  dav1d (BSD-2-Clause), LAME, libiconv, libvpx, Opus, x264, x265, and Apache-2.0 cpu-features. This
  is compatible with the project's `AGPL-3.0-or-later` license, but must be
  revisited before any non-GPL-family distribution.
- Broader codec support should be added by another recorded self-build, not by
  silently swapping in a prebuilt fork artifact.
