import json
import tempfile
import unittest
import zipfile
from pathlib import Path

from check_production_server import (MIXIN_PROBLEM, mixin_classes, read_string, read_varint, string, unapplied_mixins,
                                     varint, versions)

CONFIG = {
    "package": "example.mixin",
    "mixins": ["CommonMixin"],
    "server": ["ServerMixin"],
    "client": ["client.ClientMixin"],
}


class VersionsTest(unittest.TestCase):
    def test_reads_the_versions_table(self) -> None:
        catalog = '[versions]\nminecraft = "1.21.1"\nneoforge = "21.1.268"\n\n[libraries]\nx = { module = "a:b" }\n'
        self.assertEqual(versions(catalog), {"minecraft": "1.21.1", "neoforge": "21.1.268"})


class MixinTest(unittest.TestCase):
    def setUp(self) -> None:
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.folder = Path(folder.name)
        self.jar = self.folder / "mod.jar"
        with zipfile.ZipFile(self.jar, "w") as archive:
            archive.writestr("mod.mixins.json", json.dumps(CONFIG))
            archive.writestr("assets/mod/other.mixins.json", json.dumps({"package": "x", "mixins": ["Nested"]}))

    def test_lists_common_and_server_mixins_of_root_configs(self) -> None:
        self.assertEqual(mixin_classes(self.jar), {"example.mixin.CommonMixin", "example.mixin.ServerMixin"})

    def test_reports_mixins_no_exported_class_names(self) -> None:
        exported = self.folder / "out" / "class" / "net" / "minecraft"
        exported.mkdir(parents=True)
        (exported / "Target.class").write_bytes(b"\x00@MixinMerged example.mixin.CommonMixin\x00")
        missing = unapplied_mixins({"example.mixin.CommonMixin", "example.mixin.ServerMixin"}, self.folder / "out")
        self.assertEqual(missing, {"example.mixin.ServerMixin"})

    def test_matches_mixin_warnings_and_errors_only(self) -> None:
        self.assertTrue(MIXIN_PROBLEM.search("[01:30:17] [Server thread/ERROR]: Mixin apply for mod x failed"))
        self.assertTrue(MIXIN_PROBLEM.search("[01:20:15.699] [main/WARN] [mixin/]: Reference map not found"))
        self.assertFalse(MIXIN_PROBLEM.search("[01:20:15.699] [main/INFO] [mixin/]: Compatibility level set"))
        self.assertFalse(MIXIN_PROBLEM.search("[01:20:20] [main/WARN] [minecraft/VanillaPackResourcesBuilder]: x"))


class VarintTest(unittest.TestCase):
    def test_round_trips(self) -> None:
        for value in (0, 1, 127, 128, 767, 25565, 2**31 - 1):
            self.assertEqual(read_varint(b"\xff" + varint(value), 1), (value, 1 + len(varint(value))))

    def test_writes_negative_numbers_in_five_bytes(self) -> None:
        self.assertEqual(varint(-1), b"\xff\xff\xff\xff\x0f")


class StringTest(unittest.TestCase):
    def test_round_trips_after_an_offset(self) -> None:
        data = bytes([0]) + string("customquesting:protocol_version") + bytes([1])
        self.assertEqual(read_string(data, 1), ("customquesting:protocol_version", len(data) - 1))


if __name__ == "__main__":
    unittest.main()
