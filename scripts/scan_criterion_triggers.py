"""Lists the advancement triggers in a folder of mod jars, for step 5 of docs/COMPAT.md#proving-it.

A criterion task works with a trigger if the trigger runs the task's listener. A trigger that extends
SimpleCriterionTrigger does. Any other class that implements CriterionTrigger has to be read by hand. The script
says whether such a class calls CriterionTrigger.Listener.run or PlayerAdvancements.award, which both reach the
mixin, but a call can sit on a path that never runs.

Reads class files only and runs nothing from the jars. Knows the Mojang names that NeoForge jars use and the
intermediary names of Minecraft 1.21.1 that Fabric jars use. Scans jars nested under META-INF/jarjar and
META-INF/jars too. A class's parents are looked up across every jar in the folder and in the Minecraft jar, so a
mod trigger that extends a vanilla trigger such as PlayerTrigger is found. Pass a Minecraft jar in the names the
mods use: the merged jar from build/moddev/artifacts for NeoForge, Loom's minecraft-merged-intermediary jar for
Fabric.

Usage: scan_criterion_triggers.py MINECRAFT_JAR FOLDER
"""

import io
import struct
import sys
import zipfile
from dataclasses import dataclass, field
from pathlib import Path

TRIGGER_INTERFACES = {"net/minecraft/advancements/CriterionTrigger", "net/minecraft/class_179"}
SIMPLE_TRIGGERS = {"net/minecraft/advancements/critereon/SimpleCriterionTrigger", "net/minecraft/class_4558"}
LISTENER_CALLS = {
    ("net/minecraft/advancements/CriterionTrigger$Listener", "run"),
    ("net/minecraft/class_179$class_180", "method_796"),
    ("net/minecraft/server/PlayerAdvancements", "award"),
    ("net/minecraft/class_2985", "method_12878"),
}
NESTED_JAR_FOLDERS = ("META-INF/jarjar/", "META-INF/jars/")

# Constant pool entry sizes after the tag byte, for the tags parse_class skips.
ENTRY_SIZES = {3: 4, 4: 4, 5: 8, 6: 8, 8: 2, 9: 4, 15: 3, 16: 2, 17: 4, 18: 4, 19: 2, 20: 2}


@dataclass
class ClassInfo:
    name: str
    parent: str | None
    interfaces: list[str]
    calls: set[tuple[str, str]] = field(default_factory=set)


@dataclass
class Trigger:
    name: str
    jar: str
    is_simple: bool
    calls_listener: bool


def parse_class(data: bytes) -> ClassInfo:
    if data[:4] != b"\xca\xfe\xba\xbe":
        raise ValueError("not a class file")
    texts: dict[int, str] = {}
    class_refs: dict[int, int] = {}
    pairs: dict[int, tuple[int, int]] = {}
    method_refs: list[int] = []
    count = struct.unpack_from(">H", data, 8)[0]
    offset = 10
    index = 1
    while index < count:
        tag = data[offset]
        offset += 1
        if tag == 1:
            length = struct.unpack_from(">H", data, offset)[0]
            texts[index] = data[offset + 2 : offset + 2 + length].decode("utf-8", "replace")
            offset += 2 + length
        elif tag == 7:
            class_refs[index] = struct.unpack_from(">H", data, offset)[0]
            offset += 2
        elif tag in (10, 11, 12):
            pairs[index] = struct.unpack_from(">HH", data, offset)
            if tag != 12:
                method_refs.append(index)
            offset += 4
        elif tag in ENTRY_SIZES:
            offset += ENTRY_SIZES[tag]
        else:
            raise ValueError(f"unknown constant pool tag {tag}")
        # Long and double entries take two slots.
        index += 2 if tag in (5, 6) else 1

    def class_name(i: int) -> str:
        return texts[class_refs[i]]

    this, parent = struct.unpack_from(">HH", data, offset + 2)
    interface_count = struct.unpack_from(">H", data, offset + 6)[0]
    interfaces = [
        class_name(struct.unpack_from(">H", data, offset + 8 + 2 * i)[0]) for i in range(interface_count)
    ]
    calls = set()
    for ref in method_refs:
        owner, name_and_type = pairs[ref]
        calls.add((class_name(owner), texts[pairs[name_and_type][0]]))
    return ClassInfo(class_name(this), class_name(parent) if parent else None, interfaces, calls)


def read_jar(data: bytes, jar_name: str, classes: dict[str, tuple[ClassInfo, str]]) -> None:
    with zipfile.ZipFile(io.BytesIO(data)) as jar:
        for entry in jar.namelist():
            if entry.endswith(".class"):
                info = parse_class(jar.read(entry))
                classes.setdefault(info.name, (info, jar_name))
            elif entry.endswith(".jar") and entry.startswith(NESTED_JAR_FOLDERS):
                read_jar(jar.read(entry), f"{jar_name}!{entry}", classes)


def ancestors(name: str, classes: dict[str, ClassInfo]) -> set[str]:
    seen: set[str] = set()
    pending = [name]
    while pending:
        current = pending.pop()
        if current in seen:
            continue
        seen.add(current)
        info = classes.get(current)
        if info is not None:
            pending.extend(info.interfaces)
            if info.parent is not None:
                pending.append(info.parent)
    return seen


def find_triggers(
    mods: dict[str, tuple[ClassInfo, str]], minecraft: dict[str, tuple[ClassInfo, str]]
) -> list[Trigger]:
    classes = {name: info for name, (info, _) in minecraft.items()}
    classes.update({name: info for name, (info, _) in mods.items()})
    triggers = []
    for name, (info, jar) in sorted(mods.items()):
        found = ancestors(name, classes)
        if found & TRIGGER_INTERFACES or found & SIMPLE_TRIGGERS:
            triggers.append(Trigger(name, jar, bool(found & SIMPLE_TRIGGERS), bool(info.calls & LISTENER_CALLS)))
    return triggers


def scan(minecraft_jar: Path, folder: Path) -> list[Trigger]:
    minecraft: dict[str, tuple[ClassInfo, str]] = {}
    read_jar(minecraft_jar.read_bytes(), minecraft_jar.name, minecraft)
    mods: dict[str, tuple[ClassInfo, str]] = {}
    for path in sorted(folder.rglob("*.jar")):
        read_jar(path.read_bytes(), str(path.relative_to(folder)), mods)
    return find_triggers(mods, minecraft)


def main(argv: list[str]) -> int:
    if len(argv) != 3:
        print(__doc__, file=sys.stderr)
        return 2
    triggers = scan(Path(argv[1]), Path(argv[2]))
    for trigger in triggers:
        if trigger.is_simple:
            kind = "simple"
        elif trigger.calls_listener:
            kind = "custom, calls the listener"
        else:
            kind = "custom, no listener call"
        print(f"{trigger.jar}\t{trigger.name}\t{kind}")
    custom = sum(1 for trigger in triggers if not trigger.is_simple)
    print(f"{len(triggers)} triggers, {custom} not extending SimpleCriterionTrigger", file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
