"""Exercise the release checkout guard with disposable Git repositories (no network)."""
from pathlib import Path
import os
import subprocess
import tempfile
import unittest

CHECK = Path(__file__).with_name("check-release-checkout.sh").resolve()
BASH = os.environ.get("SALVE_TEST_BASH", "bash")


def git(cwd, *args):
    return subprocess.check_output(
        ["git", "-c", "user.name=Salve CI test", "-c", "user.email=ci@example.invalid",
         "-c", "protocol.file.allow=always", *args],
        cwd=cwd,
        text=True,
        stderr=subprocess.STDOUT,
    ).strip()


class ReleaseCheckoutTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory(prefix="salve-release-checkout-")
        self.addCleanup(self.temp.cleanup)
        base = Path(self.temp.name)
        native = base / "native"
        native.mkdir()
        git(native, "init", "-q")
        (native / "source.txt").write_text("v1\n", encoding="utf-8")
        git(native, "add", "source.txt")
        git(native, "commit", "-qm", "native v1")
        self.old_native = git(native, "rev-parse", "HEAD")
        (native / "source.txt").write_text("v2\n", encoding="utf-8")
        git(native, "commit", "-qam", "native v2")
        self.repo = base / "main"
        self.repo.mkdir()
        git(self.repo, "init", "-q")
        (self.repo / "source.txt").write_text("app\n", encoding="utf-8")
        git(self.repo, "add", "source.txt")
        git(self.repo, "submodule", "add", "-q", str(native), "native")
        git(self.repo, "commit", "-qm", "app")
        self.sha = git(self.repo, "rev-parse", "HEAD")

    def guard(self, cwd=None, sha=None):
        return subprocess.run(
            [BASH, str(CHECK), self.sha if sha is None else sha],
            cwd=self.repo if cwd is None else cwd,
            check=False,
            text=True,
            capture_output=True,
        )

    def assert_denied(self, result, detail):
        self.assertNotEqual(result.returncode, 0, result.stdout)
        self.assertIn(detail, result.stderr)

    def test_exact_clean_pinned_checkout(self):
        result = self.guard()
        self.assertEqual(result.returncode, 0, result.stderr)

    def test_wrong_commit(self):
        self.assert_denied(self.guard(sha="0" * 40), "Unexpected checked-out revision")

    def test_invalid_commit(self):
        self.assert_denied(self.guard(sha="main"), "Invalid expected revision")

    def test_tracked_dirty(self):
        (self.repo / "source.txt").write_text("unexpected\n", encoding="utf-8")
        self.assert_denied(self.guard(), "Checkout is not clean")

    def test_untracked_dirty(self):
        (self.repo / "unexpected.txt").write_text("unexpected\n", encoding="utf-8")
        self.assert_denied(self.guard(), "Checkout is not clean")

    def test_submodule_mismatch(self):
        git(self.repo / "native", "checkout", "-q", "--detach", self.old_native)
        self.assert_denied(self.guard(), "Missing, conflicted or mismatched native submodule")

    def test_missing_submodule(self):
        empty = self.repo.parent / "uninitialized"
        git(self.repo.parent, "clone", "-q", str(self.repo), str(empty))
        self.assert_denied(self.guard(cwd=empty), "Missing, conflicted or mismatched native submodule")


if __name__ == "__main__":
    unittest.main()
