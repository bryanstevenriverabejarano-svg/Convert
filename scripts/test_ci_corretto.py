"""Offline regression tests for the CI JDK integrity boundary."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

SCRIPT = Path(__file__).with_name("download-ci-corretto.sh").resolve()


class CorrettoIntegrityTest(unittest.TestCase):
    def invoke_with_invalid_archive(self, architecture):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            fake_bin = root / "bin"
            fake_bin.mkdir()
            marker = root / "url"
            output = root / "output"
            # Fictitious fixtures: no network or vendor binary is downloaded or run.
            (fake_bin / "uname").write_text(
                "#!/bin/sh\nprintf '%s\\n' \"$FAKE_ARCH\"\n", encoding="utf-8"
            )
            (fake_bin / "curl").write_text(
                """#!/bin/sh
set -eu
while [ "$#" -gt 0 ]; do
  case "$1" in
    --output) shift; archive="$1" ;;
    https://*) printf '%s\\n' "$1" > "$FAKE_URL" ;;
  esac
  shift
done
printf 'fictitious corrupt archive' > "$archive"
""", encoding="utf-8")
            for path in fake_bin.iterdir():
                path.chmod(0o700)
            env = dict(os.environ, PATH=str(fake_bin) + os.pathsep + os.environ["PATH"],
                       RUNNER_TEMP=tmp, GITHUB_OUTPUT=str(output), FAKE_ARCH=architecture,
                       FAKE_URL=str(marker))
            result = subprocess.run(["bash", str(SCRIPT)], env=env, capture_output=True,
                                    text=True, timeout=10)
            self.assertNotEqual(result.returncode, 0)
            self.assertFalse(output.exists(), "Invalid archive must never reach setup-java")
            return marker.read_text(encoding="utf-8").strip() if marker.exists() else None

    def test_x64_corrupt_download_rejected(self):
        self.assertEqual(self.invoke_with_invalid_archive("x86_64"),
            "https://corretto.aws/downloads/resources/21.0.13.1.2/amazon-corretto-21.0.13.1.2-linux-x64.tar.gz")

    def test_arm64_corrupt_download_rejected(self):
        self.assertEqual(self.invoke_with_invalid_archive("aarch64"),
            "https://corretto.aws/downloads/resources/21.0.13.1.2/amazon-corretto-21.0.13.1.2-linux-aarch64.tar.gz")

    def test_unknown_architecture_never_downloads(self):
        self.assertIsNone(self.invoke_with_invalid_archive("riscv64"))


if __name__ == "__main__":
    unittest.main()
