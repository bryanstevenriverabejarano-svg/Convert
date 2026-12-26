"""Exercise the actual release cache manifest helper with temporary fixtures."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest


SCRIPT = Path(__file__).with_name("check-hexagon-cache.sh").resolve()
LIBS = ("libggml-hexagon.so", "libggml-htp-v75.so")


@unittest.skipUnless(all(shutil.which(x) for x in ("bash", "sha256sum", "diff")),
                     "Hexagon release helper requires Linux shell tools")
class HexagonCacheTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.directory = Path(self.tmp.name).resolve()
        for i, name in enumerate(LIBS):
            (self.directory / name).write_bytes(bytes([i + 1]) * 32)

    def invoke(self, mode):
        return subprocess.run(
            ["bash", str(SCRIPT), mode, str(self.directory)],
            capture_output=True, check=False,
        )

    def record(self):
        result = self.invoke("record")
        self.assertEqual(result.returncode, 0, result.stderr)

    def test_exact_outputs_are_reusable(self):
        self.record()
        self.assertEqual(self.invoke("verify").returncode, 0)

    def test_changed_binary_is_rejected(self):
        self.record()
        (self.directory / LIBS[0]).write_bytes(b"corrupt")
        self.assertNotEqual(self.invoke("verify").returncode, 0)

    def test_missing_or_empty_binary_is_rejected(self):
        self.record()
        (self.directory / LIBS[1]).unlink()
        self.assertNotEqual(self.invoke("verify").returncode, 0)
        (self.directory / LIBS[1]).touch()
        self.assertNotEqual(self.invoke("verify").returncode, 0)

    def test_partial_or_extra_manifest_is_rejected(self):
        self.record()
        manifest = self.directory / "SHA256SUMS"
        actual = manifest.read_bytes()
        manifest.write_bytes(actual.splitlines(keepends=True)[0])
        self.assertNotEqual(self.invoke("verify").returncode, 0)
        manifest.write_bytes(actual + b"extra\n")
        self.assertNotEqual(self.invoke("verify").returncode, 0)

    def test_missing_manifest_is_rejected(self):
        self.assertNotEqual(self.invoke("verify").returncode, 0)

    def test_symlink_binary_is_rejected(self):
        self.record()
        library = self.directory / LIBS[0]
        target = self.directory / "target.bin"
        library.rename(target)
        try:
            library.symlink_to(target)
        except (OSError, NotImplementedError):
            self.skipTest("symlinks unavailable")
        self.assertNotEqual(self.invoke("verify").returncode, 0)


if __name__ == "__main__":
    unittest.main()
