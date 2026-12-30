"""Frame a complete video and export configurable MP4/GIF previews with FFmpeg."""

import argparse
from collections import deque
from contextlib import ExitStack
from pathlib import Path
import shutil
import subprocess
import tempfile

MAX_FRAME_PIXELS = 4096 * 4096


def ffmpeg(*args):
    return subprocess.run(
        ["ffmpeg", "-nostdin", "-loglevel", "error", "-xerror", "-abort_on", "empty_output",
         "-threads", "1", "-filter_threads", "1", "-filter_complex_threads", "1", *map(str, args)],
        check=True, stdout=subprocess.PIPE,
    ).stdout


def read_alpha(frame):
    """Decode one PNG as an 8-bit alpha plane, including indexed transparency."""
    data = ffmpeg("-max_pixels", MAX_FRAME_PIXELS, "-f", "png_pipe", "-i", frame,
                  "-frames:v", 1, "-vf", "format=rgba,alphaextract",
                  "-threads", 1, "-c:v", "pgm", "-f", "image2pipe", "pipe:1")
    magic, size, maximum, alpha = data.split(b"\n", 3)
    if magic != b"P5" or maximum != b"255":
        raise ValueError("Expected an 8-bit grayscale frame from FFmpeg")
    width, height = map(int, size.split())
    return width, height, alpha


def frame_opening(width, height, alpha):
    """Return the cropped center-connected mask and its exclusive bounds."""
    if min(width, height) < 3 or width * height > MAX_FRAME_PIXELS or len(alpha) != width * height:
        raise ValueError("Invalid frame dimensions or incomplete alpha plane")
    left = right = width // 2
    top = bottom = height // 2
    center = top * width + left
    if alpha[center] > 128:
        raise ValueError("The frame center must be inside its transparent screen opening")

    mask = bytearray(len(alpha))
    mask[center] = 255
    pending = deque([center])
    while pending:
        index = pending.popleft()
        y, x = divmod(index, width)
        if x == 0 or x == width - 1 or y == 0 or y == height - 1:
            raise ValueError("The transparent screen opening must be enclosed by the frame")
        left, right = min(left, x), max(right, x)
        top, bottom = min(top, y), max(bottom, y)
        for neighbor in (index - 1, index + 1, index - width, index + width):
            if alpha[neighbor] <= 128 and not mask[neighbor]:
                mask[neighbor] = 255
                pending.append(neighbor)

    right += 1
    bottom += 1
    cropped = b"".join(mask[row * width + left:row * width + right] for row in range(top, bottom))
    return cropped, (left, top, right, bottom)


def stage(source, destination, cleanup):
    """Prepare a replacement on the same filesystem as its destination."""
    destination.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=destination.parent, delete=False,
                                     suffix=destination.suffix) as temporary:
        pending = Path(temporary.name)
    cleanup.callback(pending.unlink, missing_ok=True)
    shutil.copyfile(source, pending)
    return pending


def publish(source, destination, gif_source=None, gif_destination=None):
    """Stage both previews and roll back the MP4 if the GIF cannot be replaced."""
    with ExitStack() as cleanup, ExitStack() as backup_cleanup:
        pending = stage(source, destination, cleanup)
        if gif_destination is None:
            pending.replace(destination)
            return

        animation = stage(gif_source, gif_destination, cleanup)
        previous = stage(destination, destination, backup_cleanup) if destination.exists() else None
        pending.replace(destination)
        try:
            animation.replace(gif_destination)
        except OSError as publish_error:
            if previous is None:
                destination.unlink(missing_ok=True)
                raise
            try:
                previous.replace(destination)
            except OSError as restore_error:
                backup_cleanup.pop_all()
                raise OSError(
                    f"GIF publication failed ({publish_error}). Could not restore {destination} "
                    f"({restore_error}). Recover the previous MP4 from {previous}"
                ) from restore_error
            raise


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=Path, required=True)
    parser.add_argument("--frame", type=Path, required=True)
    parser.add_argument("--mp4", type=Path, required=True)
    parser.add_argument("--gif", type=Path)
    parser.add_argument("--video-height", type=int, default=1200)
    parser.add_argument("--gif-height", type=int, default=600)
    parser.add_argument("--video-fps", type=int, default=30)
    parser.add_argument("--gif-fps", type=int, default=20)
    parser.add_argument("--crf", type=int, default=20)
    parser.add_argument("--colors", type=int, default=256)
    args = parser.parse_args()
    if min(args.video_height, args.gif_height, args.video_fps, args.gif_fps) <= 0:
        parser.error("Dimensions and frame rates must be positive")
    if args.video_height % 2 or not 0 <= args.crf <= 51 or not 4 <= args.colors <= 256:
        parser.error("Video height must be even; CRF must be 0-51; colors must be 4-256")

    try:
        paths = [path.resolve() for path in (args.input, args.frame, args.mp4, args.gif) if path]
        if len(set(paths)) != len(paths):
            parser.error("Use distinct paths for the source, frame and preview outputs")
        convert(args)
    except subprocess.CalledProcessError as error:
        parser.exit(1, f"FFmpeg failed with exit code {error.returncode}\n")
    except (OSError, ValueError) as error:
        parser.error(str(error))


def convert(args):
    frame_width, frame_height, alpha = read_alpha(args.frame.resolve())
    opening, (x, y, right, bottom) = frame_opening(frame_width, frame_height, alpha)
    width, height = right - x, bottom - y
    video_width = max(2, 2 * round(frame_width * args.video_height / frame_height / 2))
    gif_width = max(1, round(frame_width * args.gif_height / frame_height))

    def framed(fps, out_width, out_height):
        # Compose in RGB so chroma subsampling cannot round odd sizes or offsets.
        return (
            f"[0:v]setpts=PTS-STARTPTS,fps={fps},"
            f"scale={width}:{height}:force_original_aspect_ratio=decrease,format=rgba,"
            f"pad={width}:{height}:(ow-iw)/2:(oh-ih)/2:black[v];"
            "[1:v]format=gray[m];[v][m]alphamerge=shortest=1[screen];"
            f"color=c=0x0b0d19:s={frame_width}x{frame_height}:r={fps},format=rgba[bg];"
            f"[bg][screen]overlay={x}:{y}:shortest=1:format=rgb[phone];"
            "[phone][2:v]overlay=0:0:shortest=1:format=rgb,"
            f"scale={out_width}:{out_height}:flags=lanczos,setsar=1,"
        )

    with tempfile.TemporaryDirectory(prefix="framed-preview-") as temp:
        temp = Path(temp)
        mask = temp / "opening-mask.pgm"
        mask.write_bytes(f"P5\n{width} {height}\n255\n".encode("ascii") + opening)
        mp4, gif = temp / "preview.mp4", temp / "preview.gif"
        inputs = ("-i", args.input.resolve(), "-threads", 1, "-loop", 1, "-i", mask,
                  "-threads", 1, "-loop", 1, "-f", "png_pipe", "-max_pixels", MAX_FRAME_PIXELS,
                  "-i", args.frame.resolve())
        graph = framed(args.video_fps, video_width, args.video_height) + "format=yuv420p[out]"
        ffmpeg(*inputs, "-filter_complex", graph,
               "-map", "[out]", "-an", "-c:v", "libx264", "-threads", 1, "-preset", "slow",
               "-crf", args.crf, "-movflags", "+faststart", mp4)
        if args.gif:
            graph = framed(args.gif_fps, gif_width, args.gif_height) + (
                f"split[a][b];[a]palettegen=max_colors={args.colors}:stats_mode=full[p];"
                "[b][p]paletteuse=dither=none:diff_mode=rectangle[out]"
            )
            ffmpeg(*inputs, "-filter_complex", graph, "-map", "[out]", "-an", "-threads", 1, "-loop", 0, gif)
        publish(mp4, args.mp4, gif, args.gif)


if __name__ == "__main__":
    main()
