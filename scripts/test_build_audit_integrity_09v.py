"""Synthetic diagnostics; no actual APK, external file, or runtime is opened."""
import struct
import tempfile
import unittest
import warnings
import zipfile
from pathlib import Path

from check_android_native_alignment import check_apk, elf_errors
from test_android_native_alignment import elf
from audit_cognitive_dependencies import inventory


class NativeEvidenceChecks(unittest.TestCase):
    def test_program_headers_must_not_overlap_elf_header(self):
        broken = elf()
        struct.pack_into("<Q", broken, 32, 0)
        self.assertIn("invalid ELF program headers", elf_errors(broken))

    def test_truncated_load_segment_is_rejected(self):
        broken = elf()[:176]
        self.assertTrue(any("LOAD" in error for error in elf_errors(broken)))

    def test_load_filesize_cannot_exceed_memory(self):
        broken = elf()
        struct.pack_into("<Q", broken, 64 + 40, 1)
        self.assertTrue(any("LOAD" in error for error in elf_errors(broken)))

    def test_advertised_alignment_requires_congruent_offsets(self):
        self.assertTrue(any("LOAD" in error for error in
                            elf_errors(elf(align=65536, off=4096, addr=20480))))

    def test_duplicate_native_zip_entry_is_not_valid_evidence(self):
        with tempfile.TemporaryDirectory() as folder:
            apk = Path(folder) / "fixture.apk"
            name = "lib/arm64-v8a/libtest.so"
            with warnings.catch_warnings():
                warnings.simplefilter("ignore", UserWarning)
                with zipfile.ZipFile(apk, "w", compression=zipfile.ZIP_DEFLATED) as z:
                    z.writestr(name, elf())
                    z.writestr(name, elf())
            self.assertTrue(any("duplicate" in error.lower()
                                for item in check_apk(apk) for error in item["errors"]))


class InventoryEvidenceChecks(unittest.TestCase):
    def test_symlink_cannot_escape_inventory_root(self):
        with tempfile.TemporaryDirectory() as temp:
            base = Path(temp)
            root = base / "repo"
            source = root / "app/src/main/java/salve/core"
            source.mkdir(parents=True)
            external_fixture = base / "synthetic.java"
            external_fixture.write_text("package salve.core; class Synthetic {}", encoding="utf-8")
            try:
                (source / "Synthetic.java").symlink_to(external_fixture)
            except (OSError, NotImplementedError):
                self.skipTest("symlinks unsupported by this test environment")
            with self.assertRaises(ValueError):
                inventory(root)

    def test_duplicate_fqcn_cannot_be_silently_overwritten(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            for sub in ("a", "b"):
                folder = root / "app/src/main/java" / sub
                folder.mkdir(parents=True)
                (folder / "Same.java").write_text("package salve.core; class Same {}", encoding="utf-8")
            with self.assertRaises(ValueError):
                inventory(root)

    def test_invalid_utf8_cannot_be_silently_indexed(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            folder = root / "app/src/main/java"
            folder.mkdir(parents=True)
            (folder / "Bad.java").write_bytes(b"package salve.core;\nclass Bad {\xff}")
            with self.assertRaises(UnicodeError):
                inventory(root)


if __name__ == "__main__":
    unittest.main()
