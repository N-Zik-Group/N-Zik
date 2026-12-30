# Framed video previews

Use `convert-framed-preview.py` to place a transparent phone frame over a video
and configure the size, quality and frame rate of its MP4 and optional GIF.
The complete source is preserved at original speed, without cuts. Audio is
omitted. These exports belong in README/site previews, not Fastlane screenshots.

## Requirements

- FFmpeg on PATH with the libx264 encoder and the palette filters for GIFs.
- Python 3.11 or later. The converter uses only the standard library.
- A transparent PNG of up to 16,777,216 pixels. The center must be inside an
  enclosed screen opening. The green-screen variant has an opaque center.

## Usage

From the mobile repository root:

```powershell
python assets/design/preview/convert-framed-preview.py --input "$HOME/Downloads/video.mp4" --frame "assets/design/preview/frames/X17Ultra Frame1.png" --mp4 "../N-Zik-Website/videos/glass-demo.mp4" --gif "assets/design/preview/framed_videos/glass-demo.gif"
```

Use distinct input, frame and output paths for each preview. Omit `--gif` for
MP4 only. For a worktree, adjust the website path to its actual location.
Each export uses the original video timeline. Both conversions finish before
the published previews are replaced. If the GIF cannot be replaced, the
converter restores the previous MP4 or removes the newly created one. If
restoring the previous MP4 also fails, the error gives the path to the saved
copy. Close any app using the MP4, then move that copy back to the requested
MP4 path.

| Option | Default | Effect |
| --- | ---: | --- |
| `--video-height` | 1200 | MP4 height; width follows the frame proportions |
| `--gif-height` | 600 | GIF height; lower values reduce weight and detail |
| `--video-fps` | 30 | MP4 fluidity |
| `--gif-fps` | 20 | GIF fluidity; reducing it does not accelerate playback |
| `--crf` | 20 | H.264 quality: lower is sharper/heavier, higher is smaller |
| `--colors` | 256 | GIF palette size; fewer colors can flatten gradients |

FFmpeg decodes the frame's alpha channel, including indexed transparency.
Starting at the center, the converter follows horizontal and vertical
neighbors with alpha at or below 128. It rejects openings that reach an edge.
The video fits inside the resulting mask without stretching, with padding if
necessary. Rounded corners and camera cutouts remain masked, then the original
frame is overlaid. GIF palette quantization can create color bands.

## Verification

Compare the output duration against the source's video stream, allowing one
output frame for timestamp rounding. Check several moments including the end,
then compare frame margins, corners and camera position against existing
previews at the same size. A different number of frames at a different frame
rate must not change the playback speed.

The Glass exports are approximately 151.67 seconds: MP4 at 574 x 1200/30 fps
(23.35 MB), GIF at 287 x 600/20 fps (60.18 MB). Their frame aligns with the
existing previews. The four Glass store captures are separate opaque PNGs
under `fastlane/metadata/android/en-US/images/phoneScreenshots/`; no video or GIF
is added to Fastlane.


## Still-image transparency

Keep the supplied screenshots at their native dimensions with their original
alpha channel. Do not add a second frame, dark matte or padded canvas.
Fastlane receives RGBA PNGs; website and README previews receive WebP with the
same dimensions and alpha. All supplied Glass captures are 1282 x 2681.
Both mobile previews and Fastlane use 04 (settings), 05 (home), 06 (player)
and 07 (carousel).
PNG output pixels and WebP alpha were compared against their source images.
