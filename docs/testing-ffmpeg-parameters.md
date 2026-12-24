# Custom FFmpeg commands

## Switching modes

Open **Options** on an audio or video task. Choose the target, trim and
preset under **Default options**, then select **Custom command**. The app
fills in a command with the active settings. Edit it in place or use the
full-screen icon. Press the usual **Start** button to run it.

- Return to **Default options** to run the original settings. With no changes
  to those settings, returning to **Custom command** restores your edits.
  A change that affects the generated command produces fresh text on re-entry.
  Save edits you want to reuse before changing the preset.
- **Save template** stores the exact text locally, including times, names and
  tags. **Templates** loads a command into the same editable field. Keep its
  name to update it or change the name to save a copy. Removing a template
  keeps the current draft. The app does not store document grants in templates.
- A command belongs to one queue item. Batch changes skip active commands.
  Editing an item clears its old result actions without deleting saved files.
  Merge groups, multi-point splits, RIFE, contact sheets and dedicated animated
  GIF/WebP workflows keep their own controls.

## Examples

Remux every compatible stream from the selected file into Matroska. No
audio or video is re-encoded by this example.

```sh
ffmpeg -i {input} -map 0 -c copy -f matroska {output}
```

Make a 20-second H.264 clip starting at five seconds. Include the first
audio stream if present. A pasted source filename acts as an alias for the
selected document.

```sh
ffmpeg -ss 5 -t 20 -i "source video.mp4" \
  -map 0:v:0 -map "0:a:0?" -vf "scale=1280:-2" \
  -c:v libx264 -preset medium -crf 19 -c:a aac -b:a 192k \
  -movflags +faststart clip.mp4
```

For a short version, paste just the output options. This extracts a mono
Opus track into an Ogg file.

```text
-vn -c:a libopus -ar 48000 -ac 1 -b:a 96k -f ogg
```

Create a mirrored side-by-side view using a labeled graph.

```sh
ffmpeg -i {input} \
  -filter_complex "[0:v]split[l][r];[l]hflip[m];[m][r]hstack=inputs=2[v]" \
  -map "[v]" -map "0:a?" -c:v libx264 -crf 19 -c:a copy comparison.mkv
```

Replace the soundtrack and export an audio copy in a different format.
Tap the row for `voice.m4a` to select the second document. Each output has
its own options.

```sh
ffmpeg -i {input} -i voice.m4a \
  -map 0:v:0 -map 1:a:0 -c copy "new mix.mkv" \
  -map 1:a:0 -c:a libmp3lame -q:a 3 voice.mp3
```

To inspect the actual engine, enter one of these commands. Results are
selectable on the task card. Text-only runs create no media files. For very
long reports the card keeps the final 65,536 characters.

```text
ffmpeg -hide_banner -encoders
ffmpeg -hide_banner -filters
ffmpeg -hide_banner -muxers
ffmpeg -hide_banner -h encoder=libx264
ffmpeg -hide_banner -i {input} -vn -af volumedetect -f null -
```

## How commands run

- The `ffmpeg` prefix is optional. Text is split into arguments with support
  for quoted values, escaped spaces, line continuations and multiline input.
  Repeated options, stream specifiers and relative positions survive. Use
  explicit `-i` for input-side options. With no `-i`, options apply after
  the implicitly selected input. FFmpeg interprets timestamps and filter syntax.
- `{input}` refers to the task's file. Without that token, the first local
  input name is the alias for the task's file. Repeated reads get independent
  handles. Each different local name needs a picked document. Virtual `-f lavfi`
  sources can be mixed with selected files.
- `{output}` uses the source basename. A named output keeps its filename
  inside the chosen destination, subject to filename cleanup and provider
  collision handling. Directory components are ignored. An explicit `-f`
  takes priority over the extension. Common aliases include `mkv` for
  `matroska`, `m4a` for `ipod`, `ts` for `mpegts` and `aac` for `adts`.
  With no output operand the app supplies one. With neither format nor
  suffix it uses the preset's extension.
- The untouched command retains the normal audio metadata, chapter and cover
  checks. After editing, the exact options you supply control encoding,
  mapping, filters and tags. The app will not add preset maps or rerun a
  failed command with different settings. Progress estimates can be
  approximate for complex graphs. Video `reverse` retains the duration and
  buffer checks.
- The bundled arm64 FFmpegKitNext 7.1.0 build decides codec, filter and muxer
  availability. For example, `-c:v libaom-av1` reaches FFmpeg but this binary
  has no AV1 encoder. A native failure shows the FFmpeg diagnostic on the task.
- This is an in-process file converter. It does not run shell programs, expand
  environment variables, execute pipes, open network input/output URLs, or
  manage separate script files, segmented manifests and numbered image
  sequences. Use explicit local outputs and inline graphs. Review third-party
  commands before running them.

## Standalone checks

Run from the repository root on the documented Windows development machine.
This uses the IDE's Kotlin compiler and the JSON implementation in layoutlib.
The checks do not invoke Gradle or native encoders.

```powershell
$studio = "E:/AndroidDev/android-studio"
$java = "$studio/jbr/bin/java.exe"
$kotlin = "$studio/plugins/Kotlin/kotlinc/lib"
$json = "$studio/plugins/design-tools/lib/layoutlib.jar"
$app = "app/src/main/java/org/zenconverter/app"
$files = "TargetId", "MediaExportOptions", "FfmpegGuiOptions", "FfmpegParameters", "FfmpegParameterParser", "FfmpegDraft", "VideoMetadata" |
    ForEach-Object { "$app/conversion/$_.kt" }
$jar = Join-Path ([IO.Path]::GetTempPath()) "zen-parameter-checks.jar"
& $java -cp "$kotlin/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -jvm-target 17 -classpath $json -d $jar @files "$app/settings/FfmpegTemplateStore.kt" "scripts/FfmpegParametersTest.kt"
if ($LASTEXITCODE -ne 0) { throw "Compilation failed" }
& $java -cp "$jar;$kotlin/kotlin-stdlib.jar;$json" org.zenconverter.app.conversion.FfmpegParametersTestKt
python scripts/check_translations.py
```

## Physical-device verification

Tested on a Huawei MatePad BAH3-AL00 running Android 10 (API 29, arm64).
Android Studio Run installed the debug build. A temporary on-device test
driver used an offscreen activity, Compose actions and the actual conversion
service. A FileProvider supplied synthetic media. The extra-document test
returned a second local URI through the picker callback. No personal media
was used. FFprobe inspected the resulting files.

| Check | Observed result |
| --- | --- |
| Mode switching | MP4, MOV, MKV and audio targets prefilled the selected options. Unchanged settings restored edits after collapsing the card, full-screen editing and mode changes. A new target regenerated the command. |
| Templates | Save, load, edit, update, save under a second name, restart and delete worked. The active draft survived deletion. |
| Stream copy | Remuxed a 4-second H.264/AAC sample to MKV. All 96 video and 189 audio packet SHA-256 values matched per stream. |
| Filter graph and tags | A multiline split, mirror, stack and scale command produced 256×72 H.264 with a Chinese title. Editing it full-screen produced 320×90. A separate 18,792-character command preserved all 18,720 characters of its comment. |
| Local files | A picked MP4 and a second M4A produced a named MKV and MP3 in one run. Another run split video-only MKV and audio-only M4A. A failed second encoder and cancellation left no extra temporary output. |
| Queue | One custom MKV survived applying batch MP3 to the other two files. Editing the MKV cleared only its previous result. |
| Audio and formats | The app exported M4A, MP3, FLAC, Ogg Opus, ADTS AAC, MPEG-TS, NUT, GIF and a single JPEG frame. The Ogg file had one channel at 48 kHz. |
| Reports and errors | Encoder, muxer and filter reports matched native listings. Encoder help and volume analysis returned text. Broken quotes stopped before conversion. Unknown options, filters and AV1 encoding errors surfaced native diagnostics. |
| Large file | A 1,083,344,384-byte MP4 contained 528 seconds of repeated synthetic 1280×720 H.264 at 30 fps. The frame hash report covered 15,840 packets. Full decoding and re-encoding at 2 fps produced 1,056 frames at 320×180 over 528 seconds. Seeking to the final 1.5 seconds and reversing produced 45 frames. |
| Language change | Switched the running app through English, Traditional Chinese, French and back to the original system choice. The long task progressed and the command text survived. |

A separate on-device matrix used the checked-in AAR and the same parser and
preset builder. FFprobe read all 36 expected outputs, including all ten
preset targets, H.265, VP8, optical flow, advanced filters, repeated input
reads, multiple audio tracks, virtual sources, stream maps and bitstream
filters. Four deliberately unsupported cases failed as expected (AV1 and
PNG encoders, an unknown option and an unknown filter). Android's native
image export does not require the FFmpeg PNG encoder.

To repeat the large-file check, use the commands below on a long H.264 input.
A 30 fps input with the duration above should produce the counts in the table.

```sh
ffmpeg -i {input} -map 0:v -c copy -f framehash -hash sha256 {output}
```

```sh
ffmpeg -hide_banner -nostdin -threads:v 3 -i {input} -filter_threads 2 \
  -map 0:v:0 -vf "fps=2,scale=320:-2:flags=bilinear" -c:v libx264 \
  -threads:v 2 -preset ultrafast -crf 29 -an -movflags +faststart -f mp4 {output}
```

The tests used a single API 29 device and the debug build. They did not
cover a signed release, a physical keyboard or IME, the system picker UI,
every third-party SAF provider, or every combination of FFmpeg options.
