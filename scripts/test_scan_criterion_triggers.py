import io
import struct
import tempfile
import unittest
import zipfile
from pathlib import Path

from scan_criterion_triggers import parse_class, scan

TRIGGER = "net/minecraft/advancements/CriterionTrigger"
SIMPLE = "net/minecraft/advancements/critereon/SimpleCriterionTrigger"
LISTENER = "net/minecraft/advancements/CriterionTrigger$Listener"
PLAYER_TRIGGER = "net/minecraft/advancements/critereon/PlayerTrigger"
IMPOSSIBLE_TRIGGER = "net/minecraft/advancements/critereon/ImpossibleTrigger"


def class_file(
    name: str,
    parent: str = "java/lang/Object",
    interfaces: tuple[str, ...] = (),
    calls: tuple[tuple[str, str], ...] = (),
) -> bytes:
    pool: list[bytes] = []

    def add(entry: bytes) -> int:
        pool.append(entry)
        return len(pool)

    def utf8(text: str) -> int:
        encoded = text.encode()
        return add(b"\x01" + struct.pack(">H", len(encoded)) + encoded)

    def class_ref(text: str) -> int:
        return add(b"\x07" + struct.pack(">H", utf8(text)))

    this = class_ref(name)
    parent_index = class_ref(parent)
    interface_indexes = [class_ref(interface) for interface in interfaces]
    for owner, method in calls:
        owner_index = class_ref(owner)
        name_and_type = add(b"\x0c" + struct.pack(">HH", utf8(method), utf8("()V")))
        add(b"\x0a" + struct.pack(">HH", owner_index, name_and_type))
    # A long takes two slots; the second has no bytes of its own.
    add(b"\x05" + bytes(8))
    add(b"")
    return (
        b"\xca\xfe\xba\xbe"
        + struct.pack(">HHH", 0, 65, len(pool) + 1)
        + b"".join(pool)
        + struct.pack(">HHHH", 0x21, this, parent_index, len(interface_indexes))
        + b"".join(struct.pack(">H", index) for index in interface_indexes)
        + struct.pack(">HHH", 0, 0, 0)
    )


def jar(classes: dict[str, bytes], nested: dict[str, bytes] | None = None) -> bytes:
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w") as archive:
        for name, data in classes.items():
            archive.writestr(f"{name}.class", data)
        for name, data in (nested or {}).items():
            archive.writestr(name, data)
    return buffer.getvalue()


class ParseClassTest(unittest.TestCase):
    def test_reads_names_parent_interfaces_and_calls(self) -> None:
        info = parse_class(class_file("a/B", "a/Base", ("a/I",), ((LISTENER, "run"),)))
        self.assertEqual(info.name, "a/B")
        self.assertEqual(info.parent, "a/Base")
        self.assertEqual(info.interfaces, ["a/I"])
        self.assertEqual(info.calls, {(LISTENER, "run")})

    def test_rejects_other_files(self) -> None:
        with self.assertRaises(ValueError):
            parse_class(b"PK\x03\x04")


# The parts of the Minecraft jar the scan needs to resolve parents.
MINECRAFT = jar(
    {
        TRIGGER: class_file(TRIGGER),
        SIMPLE: class_file(SIMPLE, interfaces=(TRIGGER,)),
        PLAYER_TRIGGER: class_file(PLAYER_TRIGGER, SIMPLE),
        IMPOSSIBLE_TRIGGER: class_file(IMPOSSIBLE_TRIGGER, interfaces=(TRIGGER,)),
    }
)


class ScanTest(unittest.TestCase):
    def scan_jars(self, jars: dict[str, bytes]) -> dict[str, tuple[str, bool, bool]]:
        with tempfile.TemporaryDirectory() as root:
            minecraft = Path(root) / "minecraft.jar"
            minecraft.write_bytes(MINECRAFT)
            mods = Path(root) / "mods"
            mods.mkdir()
            for name, data in jars.items():
                (mods / name).write_bytes(data)
            return {t.name: (t.jar, t.is_simple, t.calls_listener) for t in scan(minecraft, mods)}

    def test_simple_trigger(self) -> None:
        found = self.scan_jars({"mod.jar": jar({"mod/Caught": class_file("mod/Caught", SIMPLE)})})
        self.assertEqual(found, {"mod/Caught": ("mod.jar", True, False)})

    def test_custom_trigger_that_calls_the_listener(self) -> None:
        custom = class_file("mod/Cast", interfaces=(TRIGGER,), calls=((LISTENER, "run"),))
        found = self.scan_jars({"mod.jar": jar({"mod/Cast": custom})})
        self.assertEqual(found, {"mod/Cast": ("mod.jar", False, True)})

    def test_custom_trigger_without_a_listener_call(self) -> None:
        found = self.scan_jars({"mod.jar": jar({"mod/Odd": class_file("mod/Odd", interfaces=(TRIGGER,))})})
        self.assertEqual(found, {"mod/Odd": ("mod.jar", False, False)})

    def test_parent_in_another_jar(self) -> None:
        found = self.scan_jars(
            {
                "lib.jar": jar({"lib/Base": class_file("lib/Base", SIMPLE)}),
                "mod.jar": jar({"mod/Child": class_file("mod/Child", "lib/Base")}),
            }
        )
        self.assertEqual(found["mod/Child"], ("mod.jar", True, False))
        self.assertEqual(found["lib/Base"], ("lib.jar", True, False))

    def test_parent_in_the_minecraft_jar(self) -> None:
        classes = {
            "mod/Used": class_file("mod/Used", PLAYER_TRIGGER),
            "mod/Never": class_file("mod/Never", IMPOSSIBLE_TRIGGER),
        }
        found = self.scan_jars({"mod.jar": jar(classes)})
        self.assertEqual(found, {"mod/Used": ("mod.jar", True, False), "mod/Never": ("mod.jar", False, False)})

    def test_intermediary_names(self) -> None:
        classes = {
            "mod/Simple": class_file("mod/Simple", "net/minecraft/class_4558"),
            "mod/Custom": class_file(
                "mod/Custom",
                interfaces=("net/minecraft/class_179",),
                calls=(("net/minecraft/class_2985", "method_12878"),),
            ),
        }
        found = self.scan_jars({"fabric.jar": jar(classes)})
        self.assertEqual(found["mod/Simple"], ("fabric.jar", True, False))
        self.assertEqual(found["mod/Custom"], ("fabric.jar", False, True))

    def test_nested_jar(self) -> None:
        inner = jar({"inner/Caught": class_file("inner/Caught", SIMPLE)})
        outer = jar({}, {"META-INF/jarjar/inner.jar": inner})
        found = self.scan_jars({"outer.jar": outer})
        self.assertEqual(found, {"inner/Caught": ("outer.jar!META-INF/jarjar/inner.jar", True, False)})

    def test_other_classes_are_ignored(self) -> None:
        classes = {"mod/Item": class_file("mod/Item", "net/minecraft/world/item/Item", ("java/lang/Runnable",))}
        self.assertEqual(self.scan_jars({"mod.jar": jar(classes)}), {})


if __name__ == "__main__":
    unittest.main()
