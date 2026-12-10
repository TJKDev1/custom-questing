"""Starts a built loader jar in a clean production server and checks that it works there.

Dev runs use Mojang names and load the mod from build output. A production Fabric server runs on intermediary names,
and a production NeoForge server loads the mod from its jar, so a mixin or a resource can work in dev and fail there.
The script installs the official server for the versions in gradle/libs.versions.toml into WORK_DIR, which must be empty
or missing, puts the jar in mods/, on Fabric with Fabric API, and starts the server. It checks that:

- the mod logs its load line and no mixin warning or error is logged;
- every mixin in the jar's server mixin configs was applied to a class the run loaded, using -Dmixin.debug.export;
- a client without the mod gets a disconnect packet naming the server's mod version, and one with another protocol
  one naming both mod versions;
- a test player with the server's protocol joins in offline mode and gets Stone Age from a /give, so
  PlayerAdvancements.award runs through the criterion task mixin;
- /datapack list shows customquesting/pack enabled;
- /customquesting reload decodes a changed quest file and the console prints the translated message, not its key;
- the server stops cleanly on /stop.

With openpartiesandclaims as the last argument, the server also has Open Parties and Claims, and Forge Config API Port
on Fabric, at the versions in gradle/libs.versions.toml, from Modrinth's Maven. The check then requires the party mixin,
which a config plugin lists only when the mod is installed, and checks that creating a party moves the test player's
team in the progress store.

The installers, servers and Fabric API are downloaded from Fabric's and NeoForged's sites, and the installers and
servers run with JAVA. A mixin whose target class this run never loads fails the check; extend the scenario so it loads
that class.

Usage: check_production_server.py fabric|neoforge MOD_JAR WORK_DIR JAVA [openpartiesandclaims]
"""

import hashlib
import json
import os
import queue
import re
import shutil
import socket
import struct
import subprocess
import sys
import threading
import time
import tomllib
import urllib.request
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PLAYER = "CqTest"
CHECK_MOD_VERSION = "0.0.0-check"
PROTOCOL_CHANNEL = "customquesting:protocol_version"
QUEST_DATA = "config/customquesting/pack/data/cqtest/customquesting"
CHAPTER_FILE = QUEST_DATA + "/chapter/check.json"
QUEST_FILE = QUEST_DATA + "/quest/check/check.json"
# Protocol 767 is Minecraft 1.21.1. Packet ids are the positions in LoginProtocols, ConfigurationProtocols and
# GameProtocols.
PROTOCOL = 767
LOGIN_SUCCESS, LOGIN_CUSTOM_QUERY = 0x02, 0x04
CONFIG_CUSTOM_PAYLOAD, CONFIG_DISCONNECT, CONFIG_FINISH, CONFIG_KEEP_ALIVE, CONFIG_PING, CONFIG_KNOWN_PACKS = (
    0x01, 0x02, 0x03, 0x04, 0x05, 0x0E)
SERVERBOUND_CONFIG_CUSTOM_PAYLOAD = 0x02
PLAY_KEEP_ALIVE, PLAY_PLAYER_POSITION = 0x26, 0x40
SERVERBOUND_CHAT_COMMAND = 0x04
NBT_NUMBERS = {1: ">b", 2: ">h", 3: ">i", 4: ">q", 5: ">f", 6: ">d"}
MIXIN_PROBLEM = re.compile(r"/(WARN|ERROR)\].*mixin", re.IGNORECASE)
MODRINTH_MAVEN = "https://api.modrinth.com/maven"
# Open Parties and Claims has a mixin on a client widget in its common config, and it and Forge Config API Port name
# refmaps their jars don't have. Mixin warns about these in every server with them, so the party scenario skips them.
OTHER_MODS_MIXIN_WARNING = re.compile(
    r"(?<!\w)openpartiesandclaims\.(create\.)?mixins\.json"
    r"|forgeconfigapiport\.common\."
    r"|net/minecraft/client/gui/components/AbstractWidget")
PARTY_MIXIN = "io.github.tjkdev1.customquesting.compat.openpartiesandclaims.mixin.PartyManagerMixin"


def versions(catalog: str) -> dict[str, str]:
    return tomllib.loads(catalog)["versions"]


def libraries(catalog: str) -> dict[str, dict[str, str]]:
    return tomllib.loads(catalog)["libraries"]


def install_from_modrinth(library: dict[str, str], mods: Path) -> None:
    group, artifact = library["module"].split(":")
    version = library["version"]
    url = f"{MODRINTH_MAVEN}/{group.replace('.', '/')}/{artifact}/{version}/{artifact}-{version}.jar"
    download(url, mods / f"{artifact}-{version}.jar", url + ".sha1", "sha1")


def mixin_classes(jar: Path) -> set[str]:
    names = set()
    with zipfile.ZipFile(jar) as archive:
        for entry in archive.namelist():
            if "/" not in entry and entry.endswith(".mixins.json"):
                config = json.loads(archive.read(entry))
                for side in ("mixins", "server"):
                    names.update(f"{config['package']}.{name}" for name in config.get(side, []))
    return names


def unapplied_mixins(mixins: set[str], export_dir: Path) -> set[str]:
    found = set()
    for exported in export_dir.rglob("*.class"):
        data = exported.read_bytes()
        found.update(name for name in mixins if name.encode() in data)
    return mixins - found


def varint(value: int) -> bytes:
    out = bytearray()
    value &= 0xFFFFFFFF
    while True:
        byte = value & 0x7F
        value >>= 7
        if not value:
            out.append(byte)
            return bytes(out)
        out.append(byte | 0x80)


def read_varint(data: bytes, offset: int = 0) -> tuple[int, int]:
    value = shift = 0
    while True:
        byte = data[offset]
        offset += 1
        value |= (byte & 0x7F) << shift
        shift += 7
        if not byte & 0x80:
            return value, offset


def string(value: str) -> bytes:
    data = value.encode()
    return varint(len(data)) + data


def read_string(data: bytes, offset: int = 0) -> tuple[str, int]:
    length, offset = read_varint(data, offset)
    return data[offset:offset + length].decode(), offset + length


def read_nbt(data: bytes, offset: int, tag_type: int) -> tuple[object, int]:
    if tag_type in NBT_NUMBERS:
        size = struct.calcsize(NBT_NUMBERS[tag_type])
        return struct.unpack_from(NBT_NUMBERS[tag_type], data, offset)[0], offset + size
    if tag_type == 8:
        length = struct.unpack_from(">H", data, offset)[0]
        return data[offset + 2:offset + 2 + length].decode(), offset + 2 + length
    if tag_type == 9:
        element_type, length = struct.unpack_from(">bi", data, offset)
        offset += 5
        values = []
        for _ in range(length):
            value, offset = read_nbt(data, offset, element_type)
            values.append(value)
        return values, offset
    if tag_type == 10:
        values = {}
        while (child_type := data[offset]) != 0:
            name, offset = read_nbt(data, offset + 1, 8)
            values[name], offset = read_nbt(data, offset, child_type)
        return values, offset + 1
    element = {7: ">b", 11: ">i", 12: ">q"}[tag_type]
    length = struct.unpack_from(">i", data, offset)[0]
    offset += 4
    return list(struct.unpack_from(f">{length}{element[1]}", data, offset)), offset + length * struct.calcsize(element)


def component_text(component: object) -> str:
    """Renders a text component the way a client without the server's lang file does: a translation as its fallback."""
    if isinstance(component, str):
        return component
    if isinstance(component, list):
        return "".join(component_text(part) for part in component)
    if "translate" not in component:
        text = component.get("text", "")
    else:
        args = [component_text(arg) if isinstance(arg, (str, list, dict)) else str(arg)
                for arg in component.get("with", [])]
        positional = iter(args)
        text = re.sub(r"%(?:(\d+)\$)?s",
                      lambda match: args[int(match[1]) - 1] if match[1] else next(positional),
                      component.get("fallback", component["translate"]))
    return text + "".join(component_text(part) for part in component.get("extra", []))


def download(url: str, target: Path, checksum_url: str, algorithm: str) -> None:
    with urllib.request.urlopen(url, timeout=120) as response:
        target.write_bytes(response.read())
    with urllib.request.urlopen(checksum_url, timeout=120) as response:
        expected = response.read().decode().split()[0]
    actual = hashlib.new(algorithm, target.read_bytes()).hexdigest()
    if actual != expected:
        raise SystemExit(f"{target.name}: {algorithm} is {actual}, expected {expected}")


def install(loader: str, work: Path, java: str, pinned: dict[str, str]) -> list[str]:
    installer = work / "installer.jar"
    if loader == "fabric":
        version = pinned["fabric-installer"]
        url = f"https://maven.fabricmc.net/net/fabricmc/fabric-installer/{version}/fabric-installer-{version}.jar"
        download(url, installer, url + ".sha1", "sha1")
        subprocess.run([java, "-jar", str(installer), "server", "-dir", str(work), "-mcversion", pinned["minecraft"],
                        "-loader", pinned["fabric-loader"], "-downloadMinecraft"], cwd=work, check=True)
        api = pinned["fabric-api"]
        url = f"https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/{api}/fabric-api-{api}.jar"
        (work / "mods").mkdir()
        download(url, work / "mods" / f"fabric-api-{api}.jar", url + ".sha1", "sha1")
        command = ["-jar", "fabric-server-launch.jar"]
    else:
        version = pinned["neoforge"]
        url = f"https://maven.neoforged.net/releases/net/neoforged/neoforge/{version}/neoforge-{version}-installer.jar"
        download(url, installer, url + ".sha256", "sha256")
        subprocess.run([java, "-jar", str(installer), "--install-server", str(work)], cwd=work, check=True)
        args = "win_args.txt" if os.name == "nt" else "unix_args.txt"
        command = [f"@libraries/net/neoforged/neoforge/{version}/{args}"]
    installer.unlink()
    return [java, "-Xmx2G", "-Dmixin.debug.export=true", *command, "nogui"]


def free_port() -> int:
    with socket.socket() as probe:
        probe.bind(("127.0.0.1", 0))
        return probe.getsockname()[1]


class Server:
    def __init__(self, command: list[str], work: Path):
        self.process = subprocess.Popen(command, cwd=work, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                                        stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace")
        self.lines: queue.Queue[str | None] = queue.Queue()
        self.log: list[str] = []
        threading.Thread(target=self._pump, daemon=True).start()

    def _pump(self) -> None:
        for line in self.process.stdout:
            sys.stdout.write(line)
            self.log.append(line)
            self.lines.put(line)
        self.lines.put(None)

    def wait_for(self, pattern: str, seconds: float) -> str:
        end = time.monotonic() + seconds
        while time.monotonic() < end:
            try:
                line = self.lines.get(timeout=1)
            except queue.Empty:
                continue
            if line is None:
                raise SystemExit(f"Server exited while waiting for: {pattern}")
            if re.search(pattern, line):
                return line
        raise SystemExit(f"Timed out after {seconds:.0f} s waiting for: {pattern}")

    def run(self, command: str, expected: str) -> str:
        self.process.stdin.write(command + "\n")
        self.process.stdin.flush()
        return self.wait_for(expected, 60)


class Player:
    """A client that logs in, answers keep-alives and teleports, and ignores everything else.

    With a protocol offset it speaks Custom Questing's protocol check as the mod does: it lists the protocol channel
    before answering the server's first ping, and answers the server's protocol version with that version plus the
    offset. Without one it's a client without the mod. A disconnect packet during configuration ends the session and
    sets reason to its text.
    """

    def __init__(self, port: int, name: str = PLAYER, protocol_offset: int | None = 0):
        self.name = name
        self.protocol_offset = protocol_offset
        self.socket = socket.create_connection(("127.0.0.1", port))
        self.sending = threading.Lock()
        self.stream = self.socket.makefile("rb")
        self.reason: str | None = None
        self.ended = threading.Event()
        threading.Thread(target=self._play, args=(port,), daemon=True).start()

    def _send(self, packet_id: int, payload: bytes = b"") -> None:
        body = varint(packet_id) + payload
        with self.sending:
            self.socket.sendall(varint(len(body)) + body)

    def _receive(self) -> tuple[int, bytes]:
        length = 0
        for shift in range(0, 35, 7):
            byte = self.stream.read(1)
            if not byte:
                raise EOFError
            length |= (byte[0] & 0x7F) << shift
            if not byte[0] & 0x80:
                break
        body = self.stream.read(length)
        packet_id, offset = read_varint(body)
        return packet_id, body[offset:]

    def _play(self, port: int) -> None:
        name = self.name.encode()
        listed_channel = False
        self._send(0x00, varint(PROTOCOL) + varint(9) + b"127.0.0.1" + struct.pack(">H", port) + varint(2))
        self._send(0x00, varint(len(name)) + name + bytes(16))
        state = "login"
        try:
            while True:
                packet_id, data = self._receive()
                if state == "login" and packet_id == LOGIN_CUSTOM_QUERY:
                    self._send(0x02, varint(read_varint(data)[0]) + b"\x00")
                elif state == "login" and packet_id == LOGIN_SUCCESS:
                    self._send(0x03)
                    state = "configuration"
                elif state == "configuration" and packet_id in (CONFIG_KEEP_ALIVE, CONFIG_PING):
                    if self.protocol_offset is not None and not listed_channel:
                        self._send(SERVERBOUND_CONFIG_CUSTOM_PAYLOAD,
                                   string("minecraft:register") + PROTOCOL_CHANNEL.encode())
                        listed_channel = True
                    self._send(packet_id, data)
                elif state == "configuration" and packet_id == CONFIG_CUSTOM_PAYLOAD:
                    channel, offset = read_string(data)
                    if channel == PROTOCOL_CHANNEL and self.protocol_offset is not None:
                        protocol = read_varint(data, offset)[0] + self.protocol_offset
                        self._send(SERVERBOUND_CONFIG_CUSTOM_PAYLOAD,
                                   string(PROTOCOL_CHANNEL) + varint(protocol) + string(CHECK_MOD_VERSION))
                elif state == "configuration" and packet_id == CONFIG_DISCONNECT:
                    self.reason = component_text(read_nbt(data, 1, data[0])[0])
                    return
                elif state == "configuration" and packet_id == CONFIG_KNOWN_PACKS:
                    self._send(0x07, varint(0))
                elif state == "configuration" and packet_id == CONFIG_FINISH:
                    self._send(0x03)
                    state = "play"
                elif state == "play" and packet_id == PLAY_KEEP_ALIVE:
                    self._send(0x18, data)
                elif state == "play" and packet_id == PLAY_PLAYER_POSITION:
                    # x, y, z as doubles, yaw and pitch as floats and a flags byte come before the teleport id.
                    self._send(0x00, varint(read_varint(data, 33)[0]))
        except (EOFError, OSError):
            pass
        finally:
            self.ended.set()

    def refusal(self, seconds: float) -> str:
        if not self.ended.wait(seconds):
            raise SystemExit(f"{self.name} wasn't disconnected within {seconds:.0f} s")
        if self.reason is None:
            raise SystemExit(f"{self.name} lost the connection without a disconnect packet")
        return self.reason

    # An unsigned command, as a client sends one that has no message arguments.
    def command(self, text: str) -> None:
        self._send(SERVERBOUND_CHAT_COMMAND, string(text))

    def close(self) -> None:
        self.socket.close()


def configure(work: Path, jar: Path, port: int) -> None:
    (work / "eula.txt").write_text("eula=true\n")
    (work / "server.properties").write_text(
        f"online-mode=false\nnetwork-compression-threshold=-1\nserver-port={port}\nlevel-type=minecraft\\:flat\n"
        "generate-structures=false\nspawn-protection=0\n")
    (work / "mods").mkdir(exist_ok=True)
    shutil.copy(jar, work / "mods" / jar.name)
    for file, text in ((CHAPTER_FILE, '{"format": 1, "title": "Check"}'), (QUEST_FILE, '{"title": "Check 1"}')):
        (work / file).parent.mkdir(parents=True)
        (work / file).write_text(text)


def check(loader: str, jar: Path, work: Path, java: str, parties: bool) -> None:
    catalog = (ROOT / "gradle" / "libs.versions.toml").read_text(encoding="utf-8")
    pinned = versions(catalog)
    command = install(loader, work, java, pinned)
    port = free_port()
    configure(work, jar, port)
    if parties:
        install_from_modrinth(libraries(catalog)[f"openpartiesandclaims-{loader}"], work / "mods")
        if loader == "fabric":
            install_from_modrinth(libraries(catalog)["forge-config-api-port-fabric"], work / "mods")
    server = Server(command, work)
    try:
        run_scenario(loader, work, port, server, parties)
    finally:
        if server.process.poll() is None:
            server.process.kill()
    problems = [line.rstrip() for line in server.log
                if MIXIN_PROBLEM.search(line) and not (parties and OTHER_MODS_MIXIN_WARNING.search(line))]
    if problems:
        raise SystemExit("Mixin warnings or errors:\n" + "\n".join(problems))
    expected = mixin_classes(jar) | ({PARTY_MIXIN} if parties else set())
    missing = unapplied_mixins(expected, work / ".mixin.out")
    if missing:
        raise SystemExit("Mixins not applied to any loaded class: " + ", ".join(sorted(missing)))
    print(f"{jar.name} works in a production {loader} server" + (" with Open Parties and Claims" if parties else ""))


def run_scenario(loader: str, work: Path, port: int, server: Server, parties: bool) -> None:
    server.wait_for(rf"Custom Questing loaded on {'Fabric' if loader == 'fabric' else 'NeoForge'}", 300)
    server.wait_for(r"Done \(", 300)
    # The refusal is checked in the packet, not the log: in 1.21.1 Connection.disconnect closes the channel before it
    # sets the reason, so the server can log "Disconnected" instead.
    expect_refusal(Player(port, "CqNoMod", None), r"This server needs Custom Questing \S+\. Install it to join\.")
    expect_refusal(Player(port, "CqOtherProtocol", 1), r"This server runs Custom Questing (\S+) and you have "
                   + re.escape(CHECK_MOD_VERSION) + r"\. Install \1 to join\.")
    player = Player(port)
    server.wait_for(rf"{PLAYER} joined the game", 60)
    server.run(f"give {PLAYER} minecraft:cobblestone", rf"{PLAYER} has made the advancement \[Stone Age\]")
    server.run("datapack list", r"data pack\(s\) enabled: .*\[customquesting/pack\]")
    (work / QUEST_FILE).write_text('{"title": "Check 2"}')
    server.run("customquesting reload", r"Reloaded config/customquesting/pack in \S+ ms: 1 chapter changed\.")
    if parties:
        inspect = f"customquesting inspect player {PLAYER}"
        alone = re.search(r"Team (\S+), members", server.run(inspect, r"Team \S+, members")).group(1)
        # The command needs a player as its source, which execute as doesn't give it while the command is parsed.
        player.command("oparties create")
        # The command arrives on the player's connection, so the console can run inspect before the party exists.
        for _ in range(30):
            team = re.search(r"Team (\S+), members", server.run(inspect, r"Team \S+, members")).group(1)
            if team != alone:
                break
            time.sleep(1)
        else:
            raise SystemExit(f"Creating a party didn't move {PLAYER} out of their team of one, {alone}")
    player.close()
    server.run("stop", r"Stopping server")
    if server.process.wait(timeout=120) != 0:
        raise SystemExit(f"Server exited with code {server.process.returncode}")


def expect_refusal(player: Player, pattern: str) -> None:
    try:
        reason = player.refusal(60)
    finally:
        player.close()
    if not re.fullmatch(pattern, reason):
        raise SystemExit(f"{player.name} was refused with {reason!r}, expected {pattern}")


def main(argv: list[str]) -> int:
    options = argv[5:]
    if len(argv) < 5 or argv[1] not in ("fabric", "neoforge") or options not in ([], ["openpartiesandclaims"]):
        print(__doc__.strip().splitlines()[-1], file=sys.stderr)
        return 2
    work = Path(argv[3])
    if work.exists() and any(work.iterdir()):
        print(f"{work} is not empty", file=sys.stderr)
        return 2
    work.mkdir(parents=True, exist_ok=True)
    check(argv[1], Path(argv[2]).resolve(), work.resolve(), argv[4], options == ["openpartiesandclaims"])
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
