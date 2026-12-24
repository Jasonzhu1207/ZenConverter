# 0032 — Optional metadata preservation during conversion

## Status

Implemented. See [device verification](../testing-metadata-preservation.md).

## Context

Compressing an old recording can move it to today in a gallery. The default
video mapping can lose creation time, and a fresh bitmap encoding loses the
source EXIF. A user sharing an export may also want to avoid copying location
or camera details.

## Decision

Expose one switch on the conversion queue. It starts off and remembers the
last choice. Start snapshots the choice for the batch. Each media task uses
its own input, including the first selected clip in an ordered merge. Keep
edited commands, the existing audio verification and the separate JPEG
privacy tool independent.

Read tags locally on the conversion worker. Use FFmpeg's container mapping
and an explicit source date. Reuse the probed values when encoding RIFE
frames. Prefer standard MP4 atoms where they can represent all the fields.
Use AndroidX ExifInterface on a disposable raster copy, validate the saved
dimensions and atomically replace the encoded temporary file. Restore source
modification time on the open destination descriptor before publication.

## Consequences

The option adds a media probe for video and temporary disk I/O for tagged
photos. Video data stays streamed. Incompatible fields or an unwritable time
are skipped. A re-encoded file keeps its new geometry and encoding, and old
previews are omitted. Storage providers control timestamp support and media
scanners determine how other apps can sort the result. Switching off leaves
the normal encoder behavior in place and cannot guarantee removal of tags.
