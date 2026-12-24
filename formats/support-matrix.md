# Support Matrix

This file is the public truth for conversion support. Do not advertise a format
as supported until it has a tested path, sample files, and failure behavior.

## Status Labels

- `Stable`: tested on real files and large inputs where relevant.
- `Beta`: usable, but edge cases are expected.
- `Experimental`: hidden or clearly labeled.
- `Planned`: not implemented.
- `Unsupported`: intentionally unsupported, with a reason.

## Current Matrix

| Input | Output | Status | Engine | Notes |
| --- | --- | --- | --- | --- |
| Any | Any | Planned | None | Do not imply universal support. |
| MP4 / MKV / MOV / WEBM / AVI / 3GP / 3GPP / TS / MTS video audio tracks | MP3 / M4A / WAV / FLAC / WMA / OPUS | Stable | FFmpeg compatible | Extracts the first audio stream and encodes the selected audio target. M4A is AAC re-encode, not stream copy. Start/end-second trimming can limit the exported range. The app probes encoders before export where possible. Bitrate, sample-rate, and channel options are passed when the target supports them. Global tags, supported audio-stream tags, and chapters are copied when the output timeline is unchanged; supported attached-picture streams are copied without video re-encoding. Real video, subtitle, data, and extra audio streams are not copied. |
| MP4 | MP4 | Stable | FFmpeg compatible | Re-encodes the first video track to H.264 or H.265 and audio to AAC in MP4. Manual mode exposes codec, bitrate, short-side resolution cap, max frame-rate, audio options, trim range, and advanced filters. Fixed compression presets own the video codec/CRF/preset/resolution/frame-rate strategy and AAC audio bitrate, while trim range still applies. Subtitles, attachments, and extra tracks are not copied. |
| MP4 | MKV | Stable | FFmpeg compatible | Re-encodes the first video track to H.264 or H.265 and audio to AAC in Matroska. Manual mode exposes codec, bitrate, short-side resolution cap, max frame-rate, audio options, and advanced filters. Fixed compression presets own the video codec/CRF/preset/resolution/frame-rate strategy and AAC audio bitrate. Subtitles, attachments, and extra tracks are not copied. |
| MP4 / MKV / MOV / WEBM / AVI / 3GP / 3GPP / TS / MTS | MOV | Stable | FFmpeg compatible | Re-encodes the first video track to H.264 or H.265 and audio to AAC in QuickTime MOV. Manual mode exposes codec, bitrate, short-side resolution cap, max frame-rate, audio options, and advanced filters. Fixed compression presets own the video codec/CRF/preset/resolution/frame-rate strategy and AAC audio bitrate. Subtitles, attachments, and extra tracks are not copied. |
| MP4 / MKV / MOV / WEBM / AVI / 3GP / 3GPP / TS / MTS | WEBM | Stable | FFmpeg compatible | Re-encodes the first video track to VP9 (`libvpx-vp9`, default) or VP8 (`libvpx`) and audio to Opus (`libopus`) in WebM. Manual mode exposes codec, bitrate, short-side resolution cap, max frame-rate, audio options (Opus sample rates), trim range, and advanced filters. Fixed compression presets own the video codec/CRF/resolution/frame-rate strategy with mobile tuning (`-deadline realtime -cpu-used 4`, `-b:v 0`, multi-threaded) and Opus audio bitrate. Subtitles, attachments, and extra tracks are not copied. |
| MP4 / MKV / MOV / WEBM / AVI / 3GP / 3GPP / TS / MTS | GIF | Stable | FFmpeg compatible | Creates an animated GIF from the first video track with palettegen/paletteuse (`diff_mode=rectangle` and `-gifflags +transdiff`). Standard mode preserves lower source frame rates (capped at 30 fps), defaults to Original resolution with 1080 px, 720 px, and 480 px options, and supports start/end-second trimming and multi-point splitting into a subfolder (each output is limited to the first 30 seconds and 900 frames). Optional `Sticker (≤ 5 MB · best effort)` mode runs up to 4 adaptive passes lowering resolution, frame rate, and palette size (`stats_mode=diff`, Bayer dithering), and exports the smallest pass with a notice if a long/busy clip still exceeds 5 MB. Audio, subtitles, data streams, timing metadata, and container metadata are not copied. |
| MP4 / MKV / MOV / WEBM / AVI / 3GP / 3GPP / TS / MTS | WEBP (animated) | Beta | FFmpeg compatible / Native Bitmap | Streams trimmed, optionally downscaled RGBA PAM frames (up to 30 fps, preserving lower source fps) from FFmpeg through a FIFO pipe into Android's native WebP encoder (lossy Q75) and a pure-Kotlin RFC 9649 animated WebP muxer. Supports start/end-second trimming and multi-point splitting into a subfolder; each output is capped at 30 seconds and 900 frames, loops infinitely, defaults to Original resolution (with 1080 px, 720 px, and 480 px short-side options), drops audio/subtitles/data streams, and writes full-frame `ANMF` chunks without inter-frame delta optimization. |
| MP4 / MKV / MOV / WEBM / AVI / 3GP / 3GPP / TS / MTS video | Contact sheet (JPG / PNG) | Stable | Native Bitmap / FFprobe | Generates a video overview contact sheet with evenly spaced frame sampling across the duration or trim range. Presets remain available, while the designer supports 1-10 rows and columns, canvas or cell width, aspect-ratio or fixed cell height, gaps, margins, alignment, crop/contain/stretch fitting, dark/light/transparent backgrounds, metadata header height, watermark, and timestamps. Output is capped at 100 frames, 8192px per dimension, and approximately 32MP. Transparent backgrounds are preserved only for PNG and become white for JPG. |
| MKV / MOV / WEBM / AVI / 3GP / 3GPP / TS / MTS | MP4 | Stable | FFmpeg compatible | Re-encodes the first video track to H.264 or H.265 and audio to AAC in MP4. Manual mode exposes codec, bitrate, short-side resolution cap, max frame-rate, audio options, and advanced filters. Fixed compression presets own the video codec/CRF/preset/resolution/frame-rate strategy and AAC audio bitrate. Subtitles, attachments, and extra tracks are not copied. |
| Multiple Videos (MP4 / MKV / MOV / WEBM / AVI / etc.) | MP4 / MKV / MOV / WEBM | Stable | FFmpeg compatible | Video merge path. Concatenates multiple selected video files in order using FFmpeg `filter_complex concat`. Normalizes varying resolutions with aspect-ratio letterboxing/pillarboxing (`scale+pad`) to the reference video size (or chosen resolution limit), normalizes audio (48kHz stereo Opus for WebM, 44.1kHz stereo AAC for MP4/MKV/MOV), and handles audio-less source clips with silent audio tracks. Supports compression presets and resolution/codec options. |
| MP3 / M4A / AAC / FLAC / WAV / WMA / OGG / OPUS | MP3 / M4A / WAV / FLAC / WMA / OPUS | Stable | FFmpeg compatibility + container metadata verification | Common audio conversion path. MP3 uses `libmp3lame`; M4A uses AAC; WAV uses PCM; FLAC uses FLAC; WMA uses WMA v2 in ASF/WMA; OPUS uses `libopus` in Ogg. Start/end-second trimming can limit the exported range. MP3 offers CBR bitrate choices or VBR quality presets V0/V2/V4/V6; M4A/WMA/OPUS use selected bitrate when supported. Sample-rate, channel, reverse, fade, volume/mute, echo, and audio noise-reduction controls are applied when selected. For MP3, Opus, and FLAC, the first JPEG/PNG cover and common music fields plus ordinary embedded lyrics are verified in the native output container; MP3 lyrics are repaired to a real ID3 `USLT` frame, while Opus/FLAC may use one metadata-only `-c:a copy` remux if the first mux is incomplete. If supported metadata is present but cannot be verified, the task fails and retains a diagnostic. Multiple covers, private tags, external `.lrc`, timed lyric semantics, and WAV/WMA/M4A parity are outside this guarantee. Chapters are dropped for trims/splits. OPUS natively operates at 48 kHz (RFC 6716 / RFC 7845) and supports {48k, 24k, 16k, 12k, 8k}; non-Opus rates like 44.1 kHz are automatically resampled to 48 kHz. WAV/FLAC ignore bitrate. |
| JPG / JPEG / JFIF / JPE / PNG / WEBP | JPG / JFIF / PNG / WEBP / ICO | Stable | Native Bitmap / Tencent NCNN Vulkan | Static image conversion through Android platform bitmap APIs. JFIF output is JPEG-encoded pixels with a `.jfif` extension. JPG/JFIF/WEBP quality presets are Original 100, High 95, Balanced 85, Small 60; WEBP also offers Android 11+ lossless output. ICO output is a multi-size PNG-in-ICO file. PNG is written as lossless output. Transparency is preserved for PNG/WEBP/ICO and flattened to white for JPG/JFIF. Optional EXIF and XMP transfer applies to JPG/JFIF/PNG/WEBP. Animated WEBP is decoded as a still image. Optional super-resolution upscales raster outputs (JPG/JFIF/PNG/WEBP) before encoding: bilinear 2×/3×/4× (`createScaledBitmap`) and Real-ESRGAN 4× AI models (`realesr-general-x4v3` 4.65 MB compact and `RealESRGAN_x4plus` 63.9 MB high-quality) through Tencent NCNN with Vulkan GPU acceleration. The AI models are downloaded at runtime from an R2 direct link and SHA-256 verified; they are slower and do not preserve transparency. While a scale is active it forces original quality and hides GIF frame splitting. Output pixel budget scales with device RAM (32 MP per GiB, 64 MP minimum, 512 MP maximum). |
| JPG / JPEG / JFIF / JPE | Inspect / clean / restore metadata | Stable | Native JPEG segment tool | Separate privacy tool, not a conversion task. It inspects common EXIF values and removable JPEG metadata segments, then can remove EXIF/XMP, IPTC/Photoshop, and comment segments in place without re-encoding pixels. JFIF, ICC, and Adobe display-related segments are preserved. Removed metadata is backed up in app-private data and can be restored only when the selected image's metadata-stripped core SHA-256 and dimensions match. |
| HEIC / HEIF | Inspect metadata | Stable | ExifInterface / Platform decode | Separate privacy tool can inspect EXIF values (GPS coordinates, capture time, camera make/model, orientation, etc.) through Android platform ExifInterface. In-place metadata cleanup is not supported due to ISOBMFF container complexity and lack of platform writeback APIs. |
| Video files | Inspect metadata | Stable | MediaMetadataRetriever | Separate privacy tool can display basic duration, size, resolution, frame-rate, and container bitrate metadata where Android exposes it. Video metadata cleanup is intentionally not connected in this milestone. |
| ICO | JPG / JFIF / PNG / WEBP / ICO / PDF | Stable | Native Bitmap / Android PdfDocument | Reads the largest ICO layer only when that layer is PNG-in-ICO. Old BMP/DIB icon payloads are not decoded in this milestone. |
| GIF | JPG / JFIF / PNG / WEBP / ICO / PDF | Stable | Native Bitmap / FFmpeg compatible / Android PdfDocument | User can choose first-frame conversion or split-frame output. GIF split uses the FFmpeg compatibility path to decode a raw RGBA frame stream, then reuses the native image/PDF writers. Split image outputs and one-PDF-per-frame outputs are saved inside a subfolder. Animation timing, loop count, frame delay, and metadata are not preserved. |
| HEIC / HEIF | JPG / JFIF / PNG / WEBP / ICO / PDF | Beta | Native Bitmap / Android PdfDocument | Attempts platform decode through Android image APIs. Support depends on the device and Android image codec availability; failures should be clear. |
| JPG / JPEG / JFIF / JPE / PNG / WEBP | PDF | Stable | Android PdfDocument | Creates one PDF page per image. A4-fit and original-ratio page modes preserve image ratio and use a white page background. Multiple selected images can become one multi-page PDF or one PDF per image. |
| PDF | JPG / PNG / WEBP | Stable | Android PdfRenderer | Renders each PDF page to one image file. This is page rasterization, not OCR, text extraction, or embedded-image extraction. Multi-page outputs use one task and same-sized page images. |
| Multiple PDFs | PDF | Stable | PDFBox-Android | Merges selected PDFs as page objects instead of rasterizing them. Normal text layers and vector content are preserved best-effort; complex forms, bookmarks, attachments, and metadata are not guaranteed. |
| PDF | TXT / MD | Stable | PDFBox-Android | Extracts selectable text with page separators. Markdown output is lightweight: a document title plus per-page headings and extracted text. This is not OCR; scanned PDFs without a text layer fail clearly. |
| PDF | Encrypt PDF / Decrypt PDF | Stable | PDFBox-Android | Encrypt applies one open password to the output PDF. Decrypt removes security only after the source PDF opens normally or with the user-provided password. This is not password cracking; passwords are kept in memory only and are not logged or persisted. |
| PDF | Compress PDF | Stable | PDFBox-Android | Compresses PDF files by downsampling and re-encoding embedded images (High Quality 85%/2160px, Balanced 70%/1440px, Small File 50%/1080px) and stripping redundant thumbnail metadata through PDFBox-Android. Preserves selectable text, vectors, and page layouts. |
| PDF | Split PDF | Beta | PDFBox-Android | Splits a multi-page PDF by selectable start/end pages and custom split points (up to 24 cuts) or exports every page as its own PDF inside a subfolder. Preserves page objects and text layers without rasterizing; password-protected sources can open with transient passwords. |
| MD / MARKDOWN / MDOWN / MKD | PDF | Beta | commonmark-java + Android PdfDocument + PDFBox-Android | Converts Markdown (up to 16 MiB) into formatted A4 or US Letter PDFs with clickable links and H1–H3 outline bookmarks. Handles GFM tables, task lists, strikethrough, frontmatter, callouts, `<details>`, footnotes, common inline HTML/CSS sizes/weights/colors, basic Unicode math symbols, syntax-highlighted code blocks, local SAF folder or `data:` images, local video first-frame extraction, and opt-in (off by default) remote media fetching. |
| DOCX / PPTX / XLSX | PDF / TXT / MD | Beta | office2pdf native / PDFBox-Android | Converts OOXML Office files to PDF through the bundled `arm64-v8a` `libzen_office2pdf.so`. TXT/MD outputs reuse that intermediate PDF and extract its selectable text with PDFBox-Android. The current rebuilt library receives bundled Noto Sans and Noto Serif CJK directories through the explicit font-path JNI entry, and Simplified Chinese text rendering has been verified on an arm64 physical device. This path reads each whole input into memory, caps source files at 64 MiB, and does not promise Microsoft Office layout fidelity; overlapping text, shifted shapes, and degraded slide/spreadsheet layout remain expected on complex files. |
| TTF / OTF | WOFF2 | Beta | woff2 native | Compresses a TrueType (glyf) or OpenType CFF font to WOFF2 through the bundled `arm64-v8a` `libzen_woff2.so` (Google woff2). Whole-file byte-level container conversion with no options; font metadata is not re-written. arm64-v8a only. |
| TTF / OTF | WOFF | Beta | Pure Kotlin zlib | Compresses a TrueType or OpenType CFF font to WOFF 1.0 using `java.util.zip` in pure Kotlin, with no native dependency. Whole-file byte-level container conversion; WOFF metadata and private blocks are not preserved. |
| WOFF2 | TTF / OTF | Beta | woff2 native | Decompresses WOFF2 back to its original SFNT flavor through `libzen_woff2.so`. The output extension (`.ttf` vs `.otf`) is chosen from the font flavor. arm64-v8a only. |
| WOFF | TTF / OTF | Beta | Pure Kotlin zlib | Decompresses WOFF 1.0 back to SFNT in pure Kotlin. The output extension (`.ttf` vs `.otf`) is chosen from the font flavor. |
| SRT | VTT / ASS | Beta | FFmpeg compatible | Text subtitle conversion through FFmpeg's `subrip`, `webvtt`, and `ass` demuxers/muxers. Timing is preserved best-effort. SRT carries no styling, so VTT/ASS outputs use FFmpeg defaults. Same-format conversion is not offered. |
| SRT | LRC | Beta | Pure Kotlin | SRT cues are parsed in pure Kotlin and written as LRC timestamp lines. Multi-line SRT text is collapsed to one line; end times are discarded. Same-format conversion is not offered. |
| VTT | SRT / ASS / LRC | Beta | FFmpeg compatible / Pure Kotlin | SRT/ASS use FFmpeg directly; LRC converts through a temporary SRT file in pure Kotlin. WebVTT cue settings and inline markup are dropped. Same-format conversion is not offered. |
| LRC | SRT / VTT / ASS | Beta | Pure Kotlin / FFmpeg compatible | LRC is parsed in pure Kotlin (multi-timestamp lines and `[offset:]` supported) and written as SRT, then VTT/ASS go through FFmpeg. Same-format conversion is not offered. |
| ASS | SRT / VTT / LRC | Beta | FFmpeg compatible / Pure Kotlin | SRT/VTT use FFmpeg directly; LRC converts through a temporary SRT file in pure Kotlin. ASS styling, positioning, and formatting are dropped. Same-format conversion is not offered. |

## Subtitle / Lyrics Limits

- The subtitle lane supports exactly four formats: SRT, VTT, LRC, and ASS.
  TXT is intentionally not an input or an output. Same-format conversion is not
  offered.
- SRT/VTT/ASS directions use the FFmpeg compatibility path. The checked-in
  FFmpegKitNext build is probed at runtime for the `srt`, `webvtt`, and `ass`
  demuxers/muxers and `subrip`/`webvtt`/`ass` codecs; a missing feature fails
  with a clear message.
- LRC is not supported by FFmpeg, so it is parsed and written in pure Kotlin,
  with SRT as the interchange format. Parsing supports `[mm:ss.xx]`,
  `[mm:ss.xxx]`, and `[mm:ss]` timestamps, multiple timestamps per line, the
  `[ti:] [ar:] [al:] [by:]` metadata tags (title is kept), and applies a signed
  `[offset:...]` to all timestamps. Timestamp-less lines are ignored.
- Subtitle/lyrics files are read whole into memory with an 8 MiB input cap.
  Text is decoded as UTF-8 (with BOM stripped) and falls back to GB18030 when
  invalid UTF-8 is detected, covering common GBK-encoded Chinese lyrics.
- Styling and formatting are best-effort across formats: ASS styles/positioning,
  WebVTT cue settings/inline markup, and any rich formatting are dropped when
  converting to SRT or LRC. Timing precision is limited to what each format
  expresses (LRC has no end time; SRT output synthesizes end times from the next
  cue start or a 2-second default for the final cue).

## Current Font Limits

- Font conversion is whole-file byte-level container conversion with no options.
  It does not subset, re-hint, re-encode outlines, edit variable-font axes,
  split TrueType Collections, or generate CSS.
- TTF/OTF to WOFF2 and WOFF2 to TTF/OTF use the bundled `arm64-v8a`
  `libzen_woff2.so` (Google woff2). These directions require an arm64-v8a device
  and fail with a clear message on other ABIs.
- TTF/OTF to WOFF and WOFF to TTF/OTF are pure-Kotlin zlib and would work on any
  ABI, but the release APK remains arm64-v8a only.
- WOFF 1.0 metadata and private blocks are not preserved. WOFF2 metadata is
  carried through the codec, but the app does not add or rewrite it.
- For WOFF2/WOFF inputs the output extension is `.ttf` for TrueType (glyf)
  outlines and `.otf` for CFF/PostScript outlines, chosen from the font flavor.
- Fonts are read whole into memory with a 32 MiB input cap.

## Current Native Media Limits

- Video targets are intentionally limited to MP4, MKV, MOV, WEBM, GIF, and animated WEBP. GIF and animated WEBP are
  output-only for video sources in this milestone (separate from static image WEBP).
- Audio targets are connected for MP3, M4A, WAV, FLAC, WMA, and OPUS. Audio category
  tasks always use the FFmpeg compatibility path and true audio re-encoding.
  M4A output is AAC encoding, not audio-track copy. The compatibility path
  explicitly copies global tags and unchanged chapters. MP3, Opus, and FLAC
  targets use the native metadata path described below; Opus writes an RFC 7845
  `METADATA_BLOCK_PICTURE` comment instead of mapping a video stream. MP3,
  M4A, and FLAC may map a supported `attached_pic` with `-c:v copy`. WAV and
  WMA retain tags only where their output muxers support them and do not
  promise portable embedded cover art.
- Video files selected in the Audio lane map only the first audio stream and
  encode the selected audio target. A real video stream is never selected as
  cover art: only the `attached_pic` disposition is eligible. Subtitles, data
  streams, attachments, and extra audio tracks are not copied. Timed lyric
  subtitle/data streams are outside this milestone; common plain lyric tags
  such as `LYRICS`/`UNSYNCEDLYRICS` are normalized to the target's `lyrics` tag
  when present, subject to muxer/player support.
- Video and audio FFmpeg outputs can apply start/end-second trimming and multi-point splitting into multiple segment files.
  Trimming is a re-encode range selection, not byte-exact lossless cutting. If a
  range is set, start must be before the readable source duration and end must
  be greater than start and not exceed the source duration.
- No hidden hardware transcode fallback is active. Current connected video
  outputs stay on FFmpeg so visible options and advanced filters are applied
  consistently.

## Current FFmpeg Compatibility Limits

### Custom commands

- The [command editor](../docs/testing-ffmpeg-parameters.md) starts from the
  options for MP4, MKV, MOV, WebM, MP3, M4A, WAV, FLAC, WMA and Opus, including
  video-to-audio tasks and optical flow. It is experimental. Named templates
  keep the entire command, including trim times. Batch edits skip active drafts.
- An edited command controls its own stream maps, codec options, filters, tags
  and local output formats. Explicit `-c copy`, complex graphs, extra picked
  inputs and multiple outputs are supported. The installed FFmpeg build
  determines which combinations work. Examples tested on arm64 include Ogg,
  ADTS AAC, MPEG-TS, NUT, AVI, a single JPEG frame and a short GIF. These do
  not expand the list of guaranteed preset targets. This AAR has no AV1 encoder.
- File operands bind to selected documents and app-managed outputs. Shell
  pipelines, network destinations, manifests and numbered sequences are outside
  this workflow. Merge groups, multi-point splits, RIFE, contact sheets and
  dedicated animated GIF/WebP presets keep their own controls.

### Default options and engine

- The FFmpeg path uses the local self-built
  `app/libs/ffmpeg-kit-next-7.1.0.aar`, built from
  `arthenica/ffmpeg-kit-next` tag `v7.1.0`, commit
  `1e64a8cdda1b045b014c0a54e9d395929c7b6ccc`, with SHA-256
  `d1f2512e806ac3ff99b2f4c3d2e36fcca8c5c0eec548d84da81cf94d054cf406`.
  The AAR contains only `arm64-v8a` native libraries. The exact rebuild command
  for this replacement binary still needs to be recorded before a tagged
  release.
- Default video compatibility output re-encodes the selected streams with
  `-map 0:v:0 -map 0:a:0? -sn -dn -c:v libx264|libx265|libvpx-vp9|libvpx -c:a aac|libopus`.
  MP4 output writes `-f mp4` plus `+faststart`; MKV output writes
  `-f matroska`; MOV output writes `-f mov` plus `+faststart`; WEBM output writes
  `-f webm` with Opus audio (`libopus`) and mobile tuning (`-deadline realtime -cpu-used 4`, `-b:v 0`, multi-threaded).
- Video compression presets are fixed CRF-based visual compression, not mathematical
  lossless compression. The off/manual state keeps the existing fixed-bitrate
  or Auto CRF behavior and exposes manual video/audio controls. Visual lossless,
  balanced compression, and small-file modes force CRF output (calibrated for H.264, H.265, and VP9) and use preset
  `medium` (or realtime deadline for VP9/VP8); they hide/ignore manual video codec, bitrate, resolution,
  frame-rate, audio options, and advanced controls. High-bitrate sources usually
  shrink substantially, but already efficient low-bitrate sources can become
  larger.
- Video frame interpolation provides two 2× frame rate multiplication paths:
  - **Optical Flow 2× (Fast, Offline)**: Built-in in-engine motion compensated interpolation powered by FFmpeg's `minterpolate` filter (EPZS motion estimation + OBMC overlapped block motion compensation). Operates as a streaming pipeline with zero disk I/O, requires zero model downloads, and is 100% offline. The UI explicitly locks 2K (1440p), 4K (2160p), and "Original" (when source > 1080p) with lock indicators, and automatically clamps resolution to 1080p short-side to prevent extreme mobile CPU load and thermal throttling. Downscaling to 720p or 480p is supported for faster processing. Conflicting advanced options (rotation, mirror, aspect ratio, reverse, fade, motion blur) and max frame rate caps are suppressed while video trimming remains available.
  - **RIFE 2× (AI Neural)**: Deep-learning frame interpolation using RIFE optical flow running through Tencent NCNN with Vulkan GPU compute acceleration (`libzen_ncnn.so`). This feature is currently **Experimental**: due to mobile GPU driver, Vulkan compute extensions, and dynamic memory allocator variance across chipsets, inference runs with adaptive 1080p+ downscaling and lightmode memory deallocation. The pipeline decodes frames via FFmpeg, applies sliding-window RIFE inference ($N, N+1 \to N.5$), and re-encodes at 2× fps with high quality CRF 18 libx264 while remuxing original audio. While active, conflicting options (compression presets, manual bitrate, manual codec, manual frame rate, and advanced video filters) are locked/hidden, while video trimming remains available. The paired `.param` and `.bin` RIFE model files are downloaded together from an R2 direct link into app-private storage and SHA-256 verified before use.
- Advanced filters are stable within their documented limits and only apply to MP4/MKV/MOV/WEBM video outputs
  and audio outputs. Video outputs support reverse playback, fade, mirror,
  rotate, fit/crop frame shape, and temporal motion blur. Audio outputs and video-output audio tracks
  support reverse playback, fade, volume/mute, echo, and `afftdn` audio noise
  reduction. Video reverse is capped to inputs with readable duration and size
  metadata, up to 60 seconds, and within a conservative reverse-frame memory
  budget because FFmpeg reverse filters buffer the selected stream. Temporal motion blur
  uses FFmpeg's `tmix` multi-frame weighted averaging (Subtle 3-frame, Standard 5-frame,
  Heavy 7-frame) to simulate physical shutter drag; standard mode is recommended for
  60fps+ sources, whereas low-fps sources may exhibit ghosting. Video mute
  omits the output audio track. Fade-out needs readable duration metadata. GIF
  output does not use these advanced controls.
- Audio noise reduction is non-model `afftdn` only. Model-based `arnndn` and
  video denoise filters are intentionally not connected in this milestone.
- Video-to-GIF uses the FFmpeg compatibility path with an inline
  palettegen/paletteuse filter graph, `diff_mode=rectangle`, and
  `-gifflags +transdiff`. Standard mode writes `image/gif`, defaults to
  Original resolution with 1080 px, 720 px, and 480 px short-side options, caps
  frame rate at 30 fps without upsampling lower-fps sources, applies `-frames:v 900`,
  clips processing to each selected range's first 30 seconds (supporting multi-point
  splitting into a subfolder) or the source's first 30 seconds when no range is set,
  drops audio/subtitle/data streams, and loops by default. Optional
  `Sticker (≤ 5 MB · best effort)` mode estimates a starting preset from clip
  duration and runs up to 4 adaptive FFmpeg passes stepping down short side
  (`480→360→320→240→180 px`), frame rate (`15→12→10→8 fps`), and color palette
  (`256→192→128→96→64` with `stats_mode=diff` and Bayer dithering) targeting
  `≤ 4.9 MB` (`4,900,000` bytes). If the smallest pass still exceeds `5,000,000` bytes,
  it still exports that smallest pass and displays an oversize notice on the task card.
- Video-to-animated-WEBP combines the FFmpeg compatibility path (`-c:v pam -pix_fmt rgba -f image2pipe` over a registered FIFO pipe) with Android's native `Bitmap.compress` WebP encoder (`Q75`) and a pure-Kotlin streaming RFC 9649 container muxer (`AnimatedWebpWriter`), keeping APK size and native dependencies unchanged (the bundled FFmpegKitNext AAR does not include `libwebp`). It defaults to Original resolution with 1080 px, 720 px, and 480 px short-side options, caps frame rate at 30 fps without upsampling lower-fps sources, caps each export or split part at 30 seconds and 900 frames (16 MP frame pixel guard), writes full-frame `ANMF` chunks without inter-frame delta compression, loops infinitely, and drops audio/subtitles/metadata. Manual physical-device testing should cover short/long MP4 clips, 60 fps and 24 fps inputs, Original vs 720p/480p downscale, single trim, multi-point split, cancellation mid-stream, and playback in Android Gallery/Chrome.
- Video compatibility options are wired as follows: codec selects
  `libx264`/`libx265`; off/manual selected bitrate becomes `-b:v`; off/manual
  Auto bitrate uses CRF 23 for H.264 or CRF 28 for H.265 with preset
  `veryfast`. Visual lossless prefers H.265 when available and uses CRF 18 for
  H.264 or CRF 20 for H.265 while keeping original resolution and frame rate.
  Balanced compression prefers H.265, uses CRF 21 for H.264 or CRF 24 for
  H.265, and caps the short side at 1080 px. Small-file mode prefers H.265,
  uses CRF 24 for H.264 or CRF 28 for H.265, caps the short side at 720 px, and
  caps frame rate at 30 fps. The three fixed presets use preset `medium`; their
  resolution caps keep even dimensions and their frame-rate cap uses `-fpsmax`
  rather than forcing low-FPS sources upward. Their AAC audio bitrate is 192k,
  160k, and 128k respectively.
- Video compatibility AAC audio options are wired as follows: selected audio
  bitrate becomes `-b:a`; selected sample-rate becomes `-ar`; selected channel
  count becomes `-ac`; selected audio advanced filters become `-af` unless
  video mute removes audio entirely.
- Subtitles, attachments, extra audio tracks, and unknown streams are not copied
  in this first path.
- MP3, M4A, WAV, FLAC, WMA, and OPUS audio targets use FFmpeg compatibility arguments:
  `libmp3lame`, `aac`, `pcm_s16le`, `flac`, `wmav2`, and `libopus` respectively.
  MP3 CBR uses the selected bitrate; MP3 VBR uses LAME quality presets V0, V2, V4,
  or V6 through `-q:a` and does not pass `-b:a`. VBR is quality-based, so its
  average bitrate varies with the source and it does not guarantee a smaller file.
  M4A/WMA/OPUS pass selected bitrate, sample-rate, channel options, and advanced
  audio filters. WAV/FLAC pass sample-rate, channel options, and advanced audio
  filters, but intentionally do not pass bitrate. OPUS uses `libopus` which natively operates
  at 48 kHz (RFC 6716 / RFC 7845) and strictly supports only {48000, 24000, 16000, 12000, 8000} Hz.
  Non-Opus sample rates (such as 44.1 kHz or 32 kHz) are automatically resampled to 48 kHz.
  The UI restricts Opus sample-rate choices to supported rates, and the conversion engine guards
  against passing unsupported rates to `libopus`.
- Physical-device logs on July 11, 2026 confirmed that the earlier local Free
  AAR returned `Unknown encoder 'libmp3lame'`. The app probes for
  `libmp3lame` before MP3 export and fails with a specific message if the wrong
  FFmpeg package is bundled.
- M4A extraction/conversion is now AAC re-encode through FFmpeg for both audio
  files and video audio tracks. It fails with a specific encoder message if the
  bundled package cannot encode AAC.
- SAF input is passed to FFmpeg through FFmpegKit's SAF parameter when possible,
  with `/proc/self/fd/{fd}` retained as a fallback. Cache fallback for
  non-seekable providers is still future `SafeCache` work.
- Audio metadata mapping is deliberately separate from audio encoding: the
  audio stream is encoded once with the selected codec/options, while global
  tags use `-map_metadata 0` plus an explicit source-audio stream mapping,
  chapters use `-map_chapters 0` only when the source timeline is unchanged,
  and MP3/FLAC cover streams use `-c:v copy` where available. Opus cover art
  is written as `METADATA_BLOCK_PICTURE` in `OpusTags`.
  Trimming or split outputs drop chapters because unshifted chapter timestamps
  would be incorrect. Mapping cover art cannot make a lossy codec lossless:
  MP3/AAC/Opus/WMA remain lossy encodes, while FLAC remains lossless and WAV is
  PCM output. No additional audio re-encode is introduced for metadata.
- No automated audio sample suite exists yet. Physical-device verification has
  covered MP3, M4A, WAV, FLAC, WMA, OPUS, and video audio extraction; an automated
  sample suite remains a future quality improvement.

## Optional media metadata

**Preserve metadata when possible** appears once below the conversion queue
heading for media tasks. It starts off, remembers the last choice and applies
to the next batch when Start is pressed. Turning it off keeps normal behavior,
including automatic FFmpeg mapping and the audio checks above. Use the separate
metadata safety tool for JPEG cleanup.

- MP4, MOV, MKV and WebM carry compatible source tags and creation time where
  available. Splits use their source. A merge uses the first clip in the chosen
  order. RIFE uses the original video. Edited FFmpeg commands control their own
  metadata and outputs.
- Media exports try to restore the original file modification time. A provider
  can decline timestamp changes. File creation time and gallery ordering depend
  on the destination and the app reading the file.
- Missing or incompatible optional tags do not block conversion. GPS and
  device information can travel with the export when the source exposes them.
  See the [device checks](../docs/testing-metadata-preservation.md).

## Current Native Image Limits

- Image targets are intentionally limited to JPG, JFIF, PNG, WEBP, ICO, and PDF.
- Image inputs are limited in the picker to JPG/JPEG/JFIF/JPE where providers
  expose them as JPEG images, PNG, WEBP, GIF, HEIC, HEIF, and ICO where
  providers expose ICO as an image MIME type.
- The image path uses the Android platform bitmap codecs and AndroidX
  ExifInterface for optional metadata transfer.
- JFIF output is JPEG-encoded pixels with a `.jfif` extension. It is not a
  separate codec from JPG/JPEG in this app.
- JPG/JFIF/WEBP `Original` means quality value 100 in a platform re-encode. It
  is not a byte-identical no-recompression copy; same-format FastCopy remains a
  future improvement.
- WEBP lossless output is exposed only on Android 11/API 30 and newer. Older
  devices keep the existing lossy WEBP path.
- ICO output is a modern PNG-in-ICO container with 16, 32, 48, 64, 128, and
  256 px entries. Images are scaled down proportionally and centered on a
  transparent square canvas.
- ICO input reads only the largest ICO layer when that layer is PNG-in-ICO. Old
  BMP/DIB icon payloads are not decoded in this milestone.
- GIF input can be converted as first-frame only, or split into numbered frames
  through the FFmpeg compatibility path. Split image outputs and one-PDF-per-frame
  outputs are saved inside a subfolder. Animation timing, loop count, frame
  delay, and metadata are not preserved.
- HEIC/HEIF input is best-effort platform decode. It may fail on devices whose
  Android image stack cannot decode the selected file.
- Static JPG, JFIF, PNG and WebP exports can carry readable EXIF fields and
  compatible XMP properties, including capture time, offset, GPS, camera,
  exposure, author and copyright. Orientation is applied to the pixels and
  the output stores its new dimensions. Old previews, private MakerNotes,
  embedded motion photos and original color profiles are outside this transfer.
- Extremely large images may be sampled down by the image memory guard before
  encoding to avoid foreground-service crashes.
- Animated WEBP is not preserved as animation; this path should be treated as
  static-image conversion only.

## Current Metadata Safety Limits

- Metadata safety is a separate privacy tool and does not use the conversion
  queue or conversion engines.
- JPG/JPEG/JFIF/JPE images can be inspected and cleaned by removing removable
  JPEG metadata segments without re-encoding image pixels. Cleaned metadata is
  backed up under app-private data before writeback.
- Restore only works when the selected image matches a backup by metadata-
  stripped JPEG core SHA-256 and dimensions. Renaming a file can still match;
  re-encoding, resizing, or editing pixels should not.
- PNG, WEBP, GIF, ICO, and video cleanup are not connected in this
  milestone. HEIC/HEIF images can be inspected for EXIF/GPS metadata through ExifInterface, but in-place cleanup is not supported. Unsupported images may still show basic format/size/dimensions.
- Clearing app data or uninstalling the app removes metadata backups. Backups
  are not uploaded and are not logged.

## Current Native PDF Limits

- Image to PDF uses Android `PdfDocument`; PDF to image uses Android
  `PdfRenderer`. PDF merge, PDF to TXT/MD, and PDF encrypt/decrypt use
  PDFBox-Android because Android platform APIs do not provide broad true PDF
  merge, cross-version text extraction, or PDF security editing.
- Image to PDF decodes one image at a time, caps source decode to a 4096 px long
  side and 16 MP, applies JPEG orientation best-effort, and flattens the page
  onto white.
- PDF to image opens and closes one page at a time. It pre-scans page sizes,
  reuses one `ARGB_8888` bitmap, and renders every page into a common output
  size so multi-page outputs have consistent dimensions.
- PDF render presets are Low resolution, Balanced, and High detail. High detail
  is still rasterization and is not lossless.
- Password-protected PDFs on the `PdfRenderer` image path can be retried with
  an in-memory password only on Android 15 or devices with PDF extension 13.
  Older devices fail clearly for that path.
- Non-seekable PDF providers use SafeCache only when direct `PdfRenderer`
  opening fails, and cache space is checked before copying.
- PDF to image does not do OCR, selectable text extraction, or extraction of
  embedded images.
- PDF merge copies each source PDF to task cache first, then merges with
  PDFBox-Android. The output is not re-encrypted. Advanced structures such as
  complex forms, bookmarks, attachments, and metadata are best-effort only.
- PDF to TXT/MD extracts selectable text with PDFBox-Android. TXT inserts
  stable page separators; MD writes a document title and per-page headings. It
  does not do OCR, table reconstruction, or heading inference, so scanned PDFs
  without a text layer fail with a clear no-selectable-text message.
- PDF encryption applies a single open password using standard PDFBox
  protection. It does not expose separate owner/user passwords or a
  print/copy/modify permissions matrix.
- PDF decryption removes security only after the document can be opened
  normally or with the correct source password. It does not brute-force or
  recover unknown passwords; unencrypted PDFs can still be saved as normal PDF
  copies.
- PDFBox-backed PDF merge, PDF split, PDF compress, PDF to TXT/MD, and PDF encrypt/decrypt can load
  password-protected source PDFs with transient in-memory passwords. Source and
  output passwords are not logged or persisted.
- PDF split requires at least 2 pages. Custom mode splits between 1-based page
  ranges and up to 24 cut points (exporting a single PDF when narrowed to one
  range, or numbered PDFs inside a subfolder for multiple parts). Every-page mode
  exports each page to its own PDF inside a subfolder. Split parts preserve page
  objects without rasterization; output files are unencrypted.

Manual PDF sample coverage should include ordinary multi-PDF merge, PDF split
  (midpoint, multi-cut, single-range trim, and every-page export on 2+ page and
  encrypted sources), single-page split rejection, mixed
  text/scanned/image PDFs, mixed page sizes, large PDFs, cancellation during cache
  or write, password-protected sources, text-layer PDF to TXT/MD, mixed-content PDF
  to TXT/MD, scanned PDF to TXT/MD with the no-selectable-text failure, encrypted
  PDF creation, correct-password decryption, wrong-password failure, and
  unencrypted PDF decryption-as-copy.

## Current Markdown Document Limits

- Markdown inputs accept `.md`, `.markdown`, `.mdown`, and `.mkd` files (read up
  to 16 MiB as UTF-8 with BOM stripped or GB18030 fallback) and output PDF only.
- Uses `commonmark-java` 0.21.0 with GFM tables, strikethrough, autolink, task
  list items, and YAML frontmatter, plus a fence-aware preprocessor and
  inline/block HTML+CSS parser (`<font>`, `<span>`, `style="..."`, `align`,
  `<center>`, `<details>`, `<u>`, `<sub>`, `<sup>`, `<kbd>`, `<table>` with
  `colspan`, `==highlight==`, footnotes, GitHub-style callouts, and code block
  syntax highlighting).
- Complex HTML/CSS layouts (`flexbox`, `grid`, absolute positioning, external
  `<link>` stylesheets, `<script>` execution) and full LaTeX math equation
  typesetting are outside scope; `$math$` / `$$math$$` expressions render using
  Unicode mathematical symbols, Greek letters, fractions, and superscript/subscript
  spans best-effort.
- Text is rendered vectorially via Android `StaticLayout` + `PdfDocument` (A4 or
  US Letter, Compact/Standard/Large scale) using system fonts including CJK and
  color emoji with zero downloaded font assets. A `PDFBox-Android` post-pass adds
  clickable `URI` link annotations and H1–H3 PDF outline bookmarks.
- Local relative images and videos resolve offline from a linked SAF assets
  folder (auto-linked during folder import or manually chosen per file/batch).
  `data:` Base64 raster images always decode offline; raw SVG/shields badges
  fall back to clean inline pill badges.
- Remote HTTP/HTTPS images and video streams remain **disabled by default** to
  preserve the offline-first guarantee. When disabled, remote media links and
  `<video>` tags render cleanly as clickable link cards; when enabled, images are
  bounded to 12 MiB each (40 remote items / 60 MiB total cap), and remote or
  local videos extract their first frame via `MediaMetadataRetriever` with an
  FFmpegKit fallback and `<video poster>` fallback.

## Current Office Document Limits

- Office document inputs are intentionally limited to DOCX, PPTX, and XLSX, with
  PDF, TXT, and MD outputs. Legacy DOC, PPT, XLS, ODT, RTF, and
  encrypted/password-protected Office files are not connected.
- The native library is currently bundled only at
  `app/src/main/jniLibs/arm64-v8a/libzen_office2pdf.so`. Published APKs are
  arm64-only, so 32-bit ARM devices are not supported by the release package.
  Its reproducible source is at `native/office2pdf-jni`. The July 14, 2026
  bundled build exports the explicit
  font-path JNI entry used for CJK fonts; the older legacy conversion entry is
  retained only so older local test binaries can still start.
- The JNI surface accepts and returns byte arrays. The service therefore reads
  the whole OOXML source into memory, rejects files larger than 64 MiB, and then
  writes the returned PDF bytes to the normal output flow or extracts text from
  that intermediate PDF for TXT/MD.
- Before conversion, the Kotlin wrapper discovers available Android system
  font directories (`/system/fonts`, `/apex/...`) and merges any user-downloaded
  high-fidelity Noto CJK fonts from app storage, passing them to the JNI
  `ConvertOptions.font_paths` API. This gives 0-MB download, 100% offline CJK
  text rendering by default while keeping optional high-fidelity Noto Sans and
  Noto Serif CJK typography available on-demand.
- Layout fidelity, fonts, charts, comments, slide effects, spreadsheet print
  areas, and advanced Office features remain Beta compatibility areas. Testing
  showed that Chinese text renders properly using system fonts, but complex pages
  can still show overlapping text, shifted Office shapes, and degraded slide
  layout. Treat this as a local first-pass renderer, not a replacement for
  Microsoft Office export.
- Office TXT/MD output inherits the Office-to-PDF rendering limits and then
  extracts only selectable text from the intermediate PDF. It does not do OCR or
  reconstruct rich document structure.
- Manual sample coverage should include small and large DOCX, PPTX, and XLSX
  files, Simplified Chinese text, missing fonts, embedded images, charts,
  TXT/MD text output, cancellation, unsupported legacy formats, oversized files,
  and an arm32-device startup failure check.
