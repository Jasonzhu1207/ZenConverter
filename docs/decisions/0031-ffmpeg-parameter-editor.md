# 0031 — Custom FFmpeg commands on the conversion queue

## Status

Implemented for the local Compatibility engine. See [usage and verification](../testing-ffmpeg-parameters.md).

## Context

[Issue #46](https://github.com/Jasonzhu1207/ZenConverter/issues/46) asks for
editable FFmpeg commands, including formats unavailable on the preset screen,
and reusable local templates. A table of permitted options cannot represent
stream specifiers, duplicate keys, filter graphs or per-file option order.

## Decision

Share the preset builder between ordinary audio/video exports and the initial
command. Keep a separate draft on each queued file. Switching to the default
controls preserves that draft. Re-entering with unchanged effective settings
restores it. Changing the effective settings regenerates the baseline on entry.
There is no reverse translation of arbitrary commands into GUI fields.

An unchanged generated command retains the normal export pipeline, including
source-dependent decisions about metadata, cover art and audio verification.
An edited command owns its maps, trim, codecs, metadata and muxers. Pass an
argument array to the checked-in FFmpegKitNext engine. Keep FFmpeg options in
order and delegate codec, filter and muxer validation to FFmpeg. Parse enough
syntax to identify switches, file operands, approximate timing and the existing
video reverse budget. Never run a shell.

Bind the selected document at the primary input positions. Resolve distinct
extra inputs with the Android document picker and open an independent handle
for each read. Bind each output to an app-owned temporary path. Save through
the normal destination and share APIs, with an output profile per file.
Use stable `TargetId` keys for known profiles and `CustomFfmpeg` for other
extensions. Display native diagnostics separately from localized messages.
Keep custom arguments and native error tails out of application logs.
Information queries and null-muxer runs display selectable FFmpeg text
directly on the task, with no saved file.

Store named templates as versioned JSON in `noBackupFilesDir` with atomic
replacement. Save the exact command and fallback target key. Selected URIs
are held separately in the queue. No additional document grants are stored
in templates.

## Consequences

No new dependency, ABI or FFmpeg binary. Available encoders and filters depend
on the packaged build. A copied command may fail on this build even if it
works on a desktop. Arbitrary graphs can change duration and memory use, so
progress remains an estimate. The app only manages local document inputs and
regular file outputs. Shell pipelines, network endpoints, file sequences and
external scripts need different storage and execution semantics.
