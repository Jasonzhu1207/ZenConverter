# Preserving metadata during conversion

Add a photo, video or audio file. **Preserve metadata when possible** appears
once below the conversion queue heading. It starts off and remembers the last
choice. Pressing Start applies the choice to that batch. No additional permissions
or prompts are required. Originals are opened for reading only.

The option can copy location, camera and author details. Off keeps the original
conversion behavior, including automatic tags and the existing music metadata
checks. The separate JPEG privacy tool in Settings handles intentional removal.

## What to check

| Export | Expected result with preservation on |
| --- | --- |
| MP4, MOV, MKV, WebM | Transfer supported tags and a usable creation time. Keep ordinary MP4 titles readable by Android where possible. Use extended tags for additional fields such as QuickTime camera keys. |
| Trims, splits and interpolation | The date comes from the original video. Each segment gets the same source metadata. Temporary RIFE frames supply no dates. |
| Video merge | The first clip in the selected order supplies the tags and modification time. |
| Static JPG, JFIF, PNG and WebP | Transfer available EXIF and compatible XMP, including original date, offset, subseconds, GPS, camera, exposure, lens, description, author and copyright. Apply orientation once and record actual output dimensions. |
| Music and audio extraction | Retain normal tag mapping. The existing MP3, Opus and FLAC verification still applies to common tags, a primary cover and ordinary embedded lyrics. |
| Other media outputs | Attempt the source file modification time where supported, including split frames and contact sheets. No new embedded metadata support for ICO, PDF or animation timing. |
| Edited FFmpeg commands | Respect the command's own metadata mapping without adding arguments or a timestamp override. |

If the embedded date is missing, a valid source capture time reported by the
provider can fill the gap. Modification time is independent. Neither the current
clock nor the encoding cache file supplies a missing capture date. Android or
a provider may redact GPS. Old thumbnails, stale orientation, private MakerNotes,
motion-photo payloads and original color profiles are outside this transfer.
A field that does not fit may be omitted. Gallery order and file creation time
depend on the storage provider and viewer.

## Repeatable checks

1. Run the [standalone preset tests](testing-ffmpeg-parameters.md) and
   `python scripts/check_translations.py`. The JVM checks include UTC offsets,
   invalid dates, stream and index fallback, metadata arguments, RIFE and the
   unchanged default preset under a non-English locale.
2. Use Android Studio Run on an arm64 device. With no saved choice, add a tagged
   video and photo. Verify one unchecked switch. Enable it, start, reopen the
   app, confirm the switch is on, then repeat with it off. Check source hashes
   and modification times before and after. Include a normal audio export and
   a command with `-map_metadata -1 -metadata title=Manual`.
3. Use two short videos with different dates, a location, a Unicode title and
   different camera models. For example use 2018-03-14 07:09:26 UTC and
   2021-07-09 23:14:59 UTC. Set each file modification time to a third date.
   Exercise ordinary encoding, the three compression presets, a trim, split,
   reverse-order merge and both interpolation modes. Compare input and output
   with `ffprobe -v error -show_format -show_streams -of json FILE`.
4. Use a non-square JPEG with orientation 6, camera and GPS tags and an original
   time of 2017-09-16 03:04:05.345 +08:00. A 128 × 80 input should become
   80 × 128 or 160 × 256 at 2×. Decode the on and off outputs at the same
   quality and compare pixels. Test a transparent PNG, HEIC, a negative offset,
   XMP-only dates, mixed XMP with an old preview, malformed tags, a PNG with a
   65,000-character EXIF comment exported to JPG and an untagged photo.
   Inspect the saved files with AndroidX ExifInterface or ExifTool.
5. Query the published output URI for `datetaken` in milliseconds and
   `date_modified` in seconds. Inspect the file separately. A custom document
   provider may report `last_modified` in milliseconds or support only a write
   pipe. Confirm export still completes in both cases. Cancel during processing
   and check that the temporary exports are removed.

## Device results

Android Studio Run installed the debug build on a Huawei MatePad BAH3-AL00
(Android 10, API 29, arm64). Tests used synthetic local files and a temporary
instrumentation driver. The device display stayed off. The actual Compose
switch and Start actions were exercised on a virtual display on that device.
The four translations loaded correctly. The original inputs were unchanged.
Host checks matched the hashes of 69 saved results against the device copies
and decoded all 33 images and 36 audio/video files using Pillow and FFmpeg.

- MP4, MOV, JPG and JFIF samples produced the expected MediaStore capture
  dates. The rotated JPEG indexed as `1505502245345`. The two videos indexed
  as `1521011366000` and `1625872499000`. MP4 and MOV indexing rounded the
  tested fractional timestamp to whole seconds.
- PNG, WebP, MKV and WebM contained the expected embedded dates and retained
  the original modification times in default public storage. This scanner did
  not populate `datetaken` for those samples. No vendor gallery UI was tested.
- HEIC to JPG, PNG and WebP retained the tested date, offset, GPS and camera
  fields. Rotated JPEG and transparent WebP pixels matched the corresponding
  exports with preservation off. A malformed XMP packet did not remove valid
  EXIF. The oversized JPEG comment was omitted while the other tags survived.
- A custom document provider accepted both regular and pipe-backed output.
  Embedded tags survived even when the provider kept its own modification time.
  Reading that provider's modification time for a later public export worked.
  For an untagged photo and video, the provider supplied a 2014 capture time
  and a 2022 modification time. Both outputs kept the two dates distinct.
- MP3, Opus and FLAC retained the test cover and lyric field. The system
  retriever could not open WMA on this device. FFprobe read the output tags
  and a separate FFmpeg decoder read the complete stream.
- Cancelling RIFE produced no published output or leftover temporary export.
