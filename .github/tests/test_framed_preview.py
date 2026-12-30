"""Screen geometry and local preview export checks without Python packages."""

import hashlib
import importlib.util
import json
from pathlib import Path
import shutil
import struct
import subprocess
import sys
import tempfile
from types import SimpleNamespace
import unittest
from unittest.mock import patch
import zlib


PREVIEW = Path(__file__).resolve().parents[2] / "assets/design/preview"
SCRIPT = PREVIEW / "convert-framed-preview.py"
SPEC = importlib.util.spec_from_file_location("framed_preview", SCRIPT)
preview = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(preview)


class FrameOpeningTest(unittest.TestCase):
    def test_inclusive_threshold_cutout_and_diagonal_exclusion(self):
        rows = ("..#######",
                "..#######",
                "##.##..##",
                "##.ba..##",
                "##.....##",
                "#########",
                "#########")
        levels = {".": 0, "#": 255, "a": 128, "b": 129}
        alpha = bytes(levels[c] for row in rows for c in row)
        mask, bounds = preview.frame_opening(9, 7, alpha)
        self.assertEqual(bounds, (2, 2, 7, 5))
        expected = ("10011", "10111", "11111")
        self.assertEqual(mask, bytes(255 * int(c) for row in expected for c in row))

    def test_invalid_planes_opaque_center_and_open_edges_are_rejected(self):
        for width, height, alpha in ((0, 0, b""), (-1, 3, b""), (5, 5, bytes(24)), (5, 5, bytes(26))):
            with self.subTest(width=width, height=height, size=len(alpha)), self.assertRaises(ValueError):
                preview.frame_opening(width, height, alpha)
        with self.assertRaisesRegex(ValueError, "center"):
            preview.frame_opening(5, 5, bytes([129]) * 25)
        for step in (1, -1, 5, -5):
            alpha = bytearray([255]) * 25
            for n in range(3):
                alpha[12 + n * step] = 128
            with self.subTest(step=step), self.assertRaisesRegex(ValueError, "enclosed"):
                preview.frame_opening(5, 5, alpha)

    def test_iteration_handles_deep_enclosed_regions(self):
        row = b"\xff" + bytes(4101) + b"\xff"
        border = b"\xff" * len(row)
        mask, bounds = preview.frame_opening(len(row), 3, border + row + border)
        self.assertEqual(bounds, (1, 1, 4102, 2))
        self.assertEqual(mask, b"\xff" * 4101)

    def test_decoder_requests_one_bounded_plane_and_rejects_bad_headers(self):
        with patch.object(preview, "ffmpeg", return_value=b"P6\n3 3\n255\n" + bytes(9)) as decode:
            with self.assertRaisesRegex(ValueError, "grayscale"):
                preview.read_alpha("frame.png")
        args = decode.call_args.args
        self.assertEqual(args[args.index("-frames:v") + 1], 1)
        self.assertEqual(args[args.index("-max_pixels") + 1], preview.MAX_FRAME_PIXELS)

    def test_failed_copy_keeps_the_old_file_and_cleans_up(self):
        with tempfile.TemporaryDirectory() as folder:
            target = Path(folder) / "preview.mp4"
            target.write_bytes(b"old")
            with self.assertRaises(OSError):
                preview.publish(Path(folder) / "missing.mp4", target)
            self.assertEqual(target.read_bytes(), b"old")
            self.assertEqual(list(target.parent.iterdir()), [target])

    def test_failed_gif_publication_restores_the_original_pair_and_cleans_up(self):
        replace = Path.replace
        for existing in (True, False):
            with self.subTest(existing=existing), tempfile.TemporaryDirectory() as folder:
                root = Path(folder)
                mp4, gif = root / "new.mp4", root / "new.gif"
                video, animation = root / "published.mp4", root / "other" / "published.gif"
                animation.parent.mkdir()
                mp4.write_bytes(b"new video")
                animation.write_bytes(b"old gif")
                if existing:
                    video.write_bytes(b"old video")

                def snapshot():
                    return {p: p.read_bytes() if p.is_file() else None for p in root.rglob("*")}

                def fail_second_replace(pending, target):
                    if target == animation:
                        self.assertEqual(video.read_bytes(), b"new video")
                        raise OSError("GIF destination locked")
                    return replace(pending, target)

                before = snapshot()
                with patch.object(Path, "replace") as swap, self.assertRaises(FileNotFoundError):
                    preview.publish(mp4, video, gif, animation)
                swap.assert_not_called()
                self.assertEqual(snapshot(), before)

                gif.write_bytes(b"new gif")
                before = snapshot()
                with patch.object(Path, "replace", fail_second_replace), self.assertRaisesRegex(OSError, "locked"):
                    preview.publish(mp4, video, gif, animation)
                self.assertEqual(snapshot(), before)

    def test_failed_rollback_keeps_the_old_mp4_and_reports_the_recovery_path(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            mp4, gif = root / "new.mp4", root / "new.gif"
            video, animation = root / "published.mp4", root / "published.gif"
            mp4.write_bytes(b"new video")
            gif.write_bytes(b"new gif")
            video.write_bytes(b"old video")
            animation.write_bytes(b"old gif")
            original_paths = set(root.iterdir())
            replace = Path.replace

            def block_publication_and_restore(pending, target):
                if target == animation:
                    raise PermissionError("GIF locked")
                if target == video and pending.read_bytes() == b"old video":
                    raise PermissionError("MP4 locked")
                return replace(pending, target)

            with patch.object(Path, "replace", block_publication_and_restore), self.assertRaises(OSError) as error:
                preview.publish(mp4, video, gif, animation)

            retained = set(root.iterdir()) - original_paths
            self.assertEqual(len(retained), 1)
            backup, = retained
            self.assertEqual(backup.read_bytes(), b"old video")
            self.assertIn(str(backup), str(error.exception))
            self.assertIn("GIF locked", str(error.exception))
            self.assertIn("MP4 locked", str(error.exception))
            self.assertEqual(animation.read_bytes(), b"old gif")
            self.assertEqual(video.read_bytes(), b"new video")

    def test_failed_gif_encoding_keeps_both_previous_exports(self):
        def encode(*args):
            output = args[-1]
            if output.suffix == ".mp4":
                output.write_bytes(b"new video")
                return
            self.assertEqual(output.with_suffix(".mp4").read_bytes(), b"new video")
            raise subprocess.CalledProcessError(1, "ffmpeg")

        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            args = SimpleNamespace(input=root / "input.mp4", frame=root / "frame.png",
                                   mp4=root / "old.mp4", gif=root / "old.gif", video_height=96,
                                   gif_height=55, video_fps=12, gif_fps=8, crf=18, colors=64)
            args.mp4.write_bytes(b"old video")
            args.gif.write_bytes(b"old gif")
            alpha = b"\xff" * 4 + b"\0" + b"\xff" * 4
            with (patch.object(preview, "read_alpha", return_value=(3, 3, alpha)),
                  patch.object(preview, "ffmpeg", side_effect=encode),
                  self.assertRaises(subprocess.CalledProcessError)):
                preview.convert(args)
            self.assertEqual(args.mp4.read_bytes(), b"old video")
            self.assertEqual(args.gif.read_bytes(), b"old gif")


def indexed_frame():
    """Make an odd-sized indexed PNG with an inset screen and a camera cutout."""
    def chunk(name, data):
        return struct.pack(">I", len(data)) + name + data + struct.pack(">I", zlib.crc32(name + data))

    def pixel(x, y):
        if 28 <= x <= 34 and y < 16:
            return 0
        return int(5 <= x < 58 and 7 <= y < 88)

    rows = b"".join(b"\0" + bytes(pixel(x, y) for x in range(63)) for y in range(95))
    return (b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 63, 95, 8, 3, 0, 0, 0))
            + chunk(b"PLTE", b"\x18\x18\x18\0\0\0") + chunk(b"tRNS", b"\xff\0")
            + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b""))


def streams(path):
    return json.loads(subprocess.check_output([
        "ffprobe", "-v", "error", "-show_entries", "stream=codec_type,width,height,duration,nb_frames",
        "-of", "json", str(path),
    ], timeout=15))["streams"]


@unittest.skipUnless(shutil.which("ffmpeg") and shutil.which("ffprobe"), "FFmpeg tools unavailable")
class FramedExportTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory(prefix="framed preview #1 ")
        self.addCleanup(directory.cleanup)
        self.folder = Path(directory.name)
        self.frame = self.folder / "frame [100%].png"
        self.frame.write_bytes(indexed_frame())
        self.source = self.folder / "l'été & source.mp4"
        self.mp4 = self.folder / "preview [1].mp4"
        self.gif = self.folder / "preview [1].gif"

    def export(self, *extra):
        return subprocess.run([
            sys.executable, "-B", "-S", str(SCRIPT), "--input", str(self.source), "--frame", str(self.frame),
            "--mp4", str(self.mp4), "--video-height", "96", "--video-fps", "12", "--crf", "18",
            *map(str, extra),
        ], capture_output=True, timeout=30)

    def test_repository_frames_keep_the_original_bounds_and_mask(self):
        frames = PREVIEW / "frames"
        width, height, alpha = preview.read_alpha(frames / "X17Ultra Frame1.png")
        self.assertEqual((width, height), (1282, 2681))
        mask, bounds = preview.frame_opening(width, height, alpha)
        self.assertEqual(bounds, (37, 36, 1237, 2644))
        self.assertEqual(hashlib.sha256(mask).hexdigest(),
                         "6eb245e4e24b48209a19675bf6e75bb2cec44ce330ed7b8080c2ff2a1c8b128f")
        width, height, alpha = preview.read_alpha(frames / "X17Ultra Frame - Green Screen.png")
        self.assertEqual((width, height, min(alpha), max(alpha)), (1282, 2681, 0, 255))
        with self.assertRaisesRegex(ValueError, "center"):
            preview.frame_opening(width, height, alpha)

    def create_source(self, duration):
        subprocess.run([
            "ffmpeg", "-v", "error", "-filter_threads", "1",
            "-f", "lavfi", "-i", f"testsrc2=s=48x72:r=20:d={duration}",
            "-f", "lavfi", "-i", f"anullsrc=r=44100:cl=mono:d={duration}",
            "-c:v", "libx264", "-threads:v", "1", "-c:a", "aac", "-threads:a", "1", str(self.source),
        ], check=True, timeout=15)

    def test_gif_uses_the_source_timeline_when_mp4_has_only_one_frame(self):
        self.create_source(1.4)
        result = self.export("--video-fps", 1, "--gif", self.gif, "--gif-height", 55, "--gif-fps", 20)
        self.assertEqual(result.returncode, 0, result.stderr)
        video, = streams(self.mp4)
        animation, = streams(self.gif)
        self.assertEqual(int(video["nb_frames"]), 1)
        self.assertEqual(int(animation["nb_frames"]), 28)
        self.assertAlmostEqual(float(animation["duration"]), 1.4, delta=1 / 20)

    def test_mp4_alone_and_with_gif_keep_the_silent_full_video(self):
        self.create_source(1.35)
        original = self.source.read_bytes()
        video, audio = streams(self.source)
        self.assertEqual(audio["codec_type"], "audio")
        for with_gif in (False, True):
            with self.subTest(with_gif=with_gif):
                options = ("--gif", self.gif, "--gif-height", 55, "--gif-fps", 8, "--colors", 64)
                result = self.export(*options if with_gif else ())
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertEqual(self.gif.exists(), with_gif)
                outputs = [(self.mp4, 64, 96, 12)]
                if with_gif:
                    outputs.append((self.gif, 36, 55, 8))
                for path, width, height, fps in outputs:
                    stream, = streams(path)
                    self.assertEqual(stream["codec_type"], "video")
                    self.assertEqual((stream["width"], stream["height"]), (width, height))
                    self.assertAlmostEqual(float(stream["duration"]), float(video["duration"]), delta=1 / fps)
                    self.assertAlmostEqual(int(stream["nb_frames"]), float(video["duration"]) * fps, delta=1)
        self.assertEqual(self.source.read_bytes(), original)
        self.assertEqual(self.frame.read_bytes(), indexed_frame())

    def test_bad_input_and_colliding_paths_preserve_existing_files(self):
        self.source.write_bytes(b"invalid video")
        self.mp4.write_bytes(b"previous mp4")
        self.gif.write_bytes(b"previous gif")
        previous = {path: path.read_bytes() for path in self.folder.iterdir()}
        for options in (("--gif", self.gif), ("--gif", self.mp4), ("--mp4", self.source), ("--gif", self.frame)):
            with self.subTest(options=options):
                result = self.export(*options)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn(b"FFmpeg failed" if options[-1] == self.gif else b"distinct paths", result.stderr)
                self.assertEqual({path: path.read_bytes() for path in self.folder.iterdir()}, previous)
