import json
import struct
import tempfile
import unittest
import zipfile
from pathlib import Path

from check_production_server import (MIXIN_PROBLEM, OTHER_MODS_MIXIN_WARNING, component_text, libraries, mixin_classes,
                                     read_nbt, read_string, read_varint, string, unapplied_mixins, varint, versions)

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


class LibrariesTest(unittest.TestCase):
    def test_reads_the_libraries_table(self) -> None:
        catalog = '[versions]\nminecraft = "1.21.1"\n\n[libraries]\nx = { module = "a:b", version = "c-1" }\n'
        self.assertEqual(libraries(catalog), {"x": {"module": "a:b", "version": "c-1"}})


class OtherModsMixinWarningTest(unittest.TestCase):
    def test_matches_the_party_mods_own_warnings_only(self) -> None:
        self.assertTrue(OTHER_MODS_MIXIN_WARNING.search(
            "[main/WARN]: @Mixin target net.minecraft.class_339 was not found openpartiesandclaims.mixins.json:"
            "MixinAbstractWidget from mod openpartiesandclaims"))
        self.assertTrue(OTHER_MODS_MIXIN_WARNING.search(
            "[main/WARN]: Reference map 'forgeconfigapiport.common.refmap.json' for"
            " forgeconfigapiport.common.mixins.json could not be read."))
        self.assertFalse(OTHER_MODS_MIXIN_WARNING.search(
            "[main/WARN] [mixin/]: @Mixin target x was not found customquesting_openpartiesandclaims.mixins.json:"
            "PartyManagerMixin"))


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


def nbt_string(value: str) -> bytes:
    data = value.encode()
    return struct.pack(">H", len(data)) + data


class DisconnectReasonTest(unittest.TestCase):
    def test_renders_a_translation_from_network_nbt_as_its_fallback(self) -> None:
        key = "customquesting.error.protocol_mismatch"
        fallback = "This server runs Custom Questing %1$s and you have %2$s. Install %1$s to join."
        reason = (b"\x0a"
                  + b"\x08" + nbt_string("translate") + nbt_string(key)
                  + b"\x08" + nbt_string("fallback") + nbt_string(fallback)
                  + b"\x09" + nbt_string("with") + b"\x08" + struct.pack(">i", 2)
                  + nbt_string("1.0.0") + nbt_string("0.0.0-check")
                  + b"\x00")
        component, offset = read_nbt(reason, 1, reason[0])
        self.assertEqual(offset, len(reason))
        self.assertEqual(component_text(component),
                         "This server runs Custom Questing 1.0.0 and you have 0.0.0-check. Install 1.0.0 to join.")

    def test_reads_numbers_and_arrays(self) -> None:
        data = (b"\x0a" + b"\x03" + nbt_string("i") + struct.pack(">i", -2)
                + b"\x0b" + nbt_string("a") + struct.pack(">iii", 2, 7, 8) + b"\x00")
        self.assertEqual(read_nbt(data, 1, 10), ({"i": -2, "a": [7, 8]}, len(data)))

    def test_renders_text_with_positional_arguments_and_extra(self) -> None:
        component = {"translate": "k", "with": ["a", {"text": "b"}], "extra": [{"text": "!"}, "?"]}
        self.assertEqual(component_text(component), "k!?")
        component["translate"] = "%s and %s"
        self.assertEqual(component_text(component), "a and b!?")
        self.assertEqual(component_text("plain"), "plain")


if __name__ == "__main__":
    unittest.main()
