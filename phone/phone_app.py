# SPDX-License-Identifier: GPL-3.0-only
"""WorldPainter on a phone. The maps are painted by WorldPainter's own engine (java/, WPCore), which runs next to the
app as a Java program; this file keeps the maps in files and passes on what the screens ask."""

import glob
import json
import os
import re
import secrets
import shutil
import subprocess
import threading
import time
import zipfile

import phone

MAPS = os.path.join(phone.files, "maps")        # ID.world, ID.json (name, size, edited), ID.png


class _Engine:
    """The Java program. One order at a time."""

    def __init__(self):
        self.lock, self.run = threading.RLock(), None
        self.map = None                         # the ID of the map it has open ("" for a new one nobody kept yet)

    def start(self):
        jars = sorted(glob.glob(os.path.join(phone.data, "jars", "*.jar")), key=lambda j: "WPCore" not in j)
        try:
            memory = os.sysconf("SC_PAGE_SIZE") * os.sysconf("SC_PHYS_PAGES") // 3_000_000
        except (ValueError, OSError):
            memory = 512
        self.run = phone.java(jars, "org.mcos.worldpainter.Painter", memory=max(400, min(2000, memory)), stdin=subprocess.PIPE, stdout=subprocess.PIPE)
        self.answer(None)

    def answer(self, progress):
        while True:
            line = self.run.stdout.readline()
            if not line:
                code, self.run, self.map = self.run.wait(), None, None
                raise phone.Problem("This map is too big for this phone's memory. What you painted before is kept." if code in (-9, 137, 3)
                                    else "WorldPainter had to start again. Try it once more.")
            if line[:1] == b"#":
                return self.run.stdout.read(int(line[1:]))
            said = json.loads(line)
            if "progress" in said:
                if progress:
                    progress(said["progress"])
            elif "problem" in said:
                raise phone.Problem(said["problem"])
            elif "wrong" in said:
                raise RuntimeError(said["wrong"])
            else:
                return said["ok"]

    def __call__(self, do, progress=None, **more):
        with self.lock:
            if self.run is None:
                self.start()
            try:
                self.run.stdin.write((json.dumps({"do": do, **more}) + "\n").encode())
                self.run.stdin.flush()
            except OSError:
                pass                            # (it ended: answer() says so)
            return self.answer(progress)

    def stop(self):
        if self.run:
            self.run.stdin.write(b"stop\n")
            self.run.stdin.flush()


_engine = _Engine()
_dirty = False


def start():
    """The first time, Java is unpacked: some seconds."""
    with _engine.lock:
        if _engine.run is None:
            _engine.start()
    return {"grounds": _engine("grounds")}


def _path(id, kind):  # noqa: A002
    if not re.fullmatch(r"[0-9a-f]{12}", id):
        raise ValueError(id)
    return os.path.join(MAPS, f"{id}.{kind}")


def _about(id):  # noqa: A002
    with open(_path(id, "json"), encoding="utf-8") as f:
        return json.load(f)


def _write(id, about):  # noqa: A002
    with open(_path(id, "json.part"), "w", encoding="utf-8") as f:
        json.dump(about, f, ensure_ascii=False)
    os.replace(_path(id, "json.part"), _path(id, "json"))


# ---- the list of maps -------------------------------------------------------------------------

def maps():
    os.makedirs(MAPS, exist_ok=True)
    found = []
    for f in glob.glob(os.path.join(MAPS, "*.world")):
        id = os.path.basename(f)[:-6]  # noqa: A001
        try:
            found.append({"id": id, "picture": os.path.exists(_path(id, "png")), **_about(id)})
        except (OSError, ValueError):
            pass
    return sorted(found, key=lambda m: -m["edited"])


def rename(id, name):  # noqa: A002
    _write(id, {**_about(id), "name": _name(name)})


def remove(id):  # noqa: A002
    if _engine.map == id:
        _engine.map = None
    for kind in ("world", "png", "json"):
        if os.path.exists(_path(id, kind)):
            os.remove(_path(id, kind))


def copy(id):  # noqa: A002
    new = secrets.token_hex(6)
    for kind in ("world", "png"):
        if os.path.exists(_path(id, kind)):
            shutil.copy(_path(id, kind), _path(new, kind))
    _write(new, {**_about(id), "name": _about(id)["name"] + " (copy)", "edited": time.time()})


def _name(name):
    return " ".join(name.split())[:60] or "My world"


# ---- a new map --------------------------------------------------------------------------------

def _new(do, **more):
    with _engine.lock:
        keep()
        _engine.map = None
        info = _engine(do, progress=lambda p: phone.emit("making", p), **more)
        _engine.map = ""
        return info


def make(look, ground, size, round, seed):  # noqa: A002
    """Makes a map to look at; create() keeps it."""
    text = str(seed).strip()
    try:
        number = int(text)
    except ValueError:                          # (words, like in Minecraft)
        number = 0
        for c in text.encode("utf-16-be")[1::2]:
            number = (number * 31 + c) & 0xffffffff
        number = number - (1 << 32) if number >> 31 else number
    number = (number + (1 << 63)) % (1 << 64) - (1 << 63)
    return _new("make", look=look, ground=ground, size=size, round=round, seed=number)


def picture(file, size, low, high):
    return _new("picture", file=file, size=size, low=low, high=high, seed=secrets.randbits(40))


def create(name):
    if _engine.map != "":
        raise phone.Problem("Choose what the map should look like first.")
    return _keep_new(_name(name))


def _keep_new(name):
    global _dirty
    os.makedirs(MAPS, exist_ok=True)
    id = secrets.token_hex(6)  # noqa: A001
    _write(id, {"name": name, "edited": time.time()})
    _engine.map, _dirty = id, True
    keep()
    return id


def bring(path, name):
    """A .world file from a computer."""
    _new("open", file=path)
    return _keep_new(_name(re.sub(r"\.world$", "", name, flags=re.I)))


# ---- painting ---------------------------------------------------------------------------------

def enter(id):  # noqa: A002
    with _engine.lock:
        if _engine.map != id:
            keep()
            _engine.map = None
            _engine("open", file=_path(id, "world"), progress=None)
            _engine.map = id
        return {**_engine("info"), "name": _about(id)["name"]}


def paint(id, do, **more):  # noqa: A002
    """stroke, pour, undo, redo, spawn or around: see Painter.java. Afterwards the map isn't saved yet: keep()."""
    global _dirty
    with _engine.lock:
        if do not in ("stroke", "pour", "undo", "redo", "spawn", "around"):
            raise ValueError(do)
        enter(id)
        got = _engine(do, **more)
        _dirty = True
        return got


def at(id, x, y):  # noqa: A002
    with _engine.lock:
        enter(id)
        return _engine("at", x=x, y=y)


def keep():
    """Saves the open map if it changed."""
    global _dirty
    with _engine.lock:
        id = _engine.map  # noqa: A001
        if not id or not _dirty:
            return
        info = _engine("info")
        _engine("save", file=_path(id, "world"))
        with open(_path(id, "png"), "wb") as f:
            f.write(_engine("whole", size=192))
        _write(id, {**_about(id), "edited": time.time(), "w": info["w"] * 128, "h": info["h"] * 128})
        _dirty = False


def serve(path, query):
    if path == "look":
        with _engine.lock:
            enter(query["id"])
            return "image/png", _engine("look", x=int(query["x"]), y=int(query["y"]), out=int(query["out"]), lines=query.get("lines") == "1")
    if path == "whole":
        return "image/png", _engine("whole", size=640)
    if path == "picture":
        return "image/png", _path(query["id"], "png")
    return None


# ---- Minecraft --------------------------------------------------------------------------------

def versions(id):  # noqa: A002
    with _engine.lock:
        enter(id)
        return _engine("versions")


def export(id, version, mode, cheats):  # noqa: A002
    """A .zip with the Minecraft world, in Download."""
    name = _about(id)["name"]
    to = os.path.join(phone.cache, "export")
    shutil.rmtree(to, ignore_errors=True)
    os.makedirs(to)
    told = [0.0]

    def progress(part, text="Making the Minecraft world"):
        if time.time() - told[0] > .3:
            told[0] = time.time()
            phone.emit("exporting", part)
            phone.busy(text, part)
    phone.busy("Making the Minecraft world", 0)
    try:
        with _engine.lock:
            enter(id)
            keep()
            if _engine("export", progress=lambda p: progress(p * .9), to=to, version=version, mode=mode, cheats=cheats) is None:
                return None                     # (stopped)
        file = os.path.join(phone.cache, (re.sub(r'[\\/:*?"<>|]', "", name).strip(" .") or "World") + ".zip")
        found = [os.path.join(d, f) for d, _, fs in os.walk(to) for f in fs]
        whole, done = sum(os.path.getsize(f) for f in found) or 1, 0
        folder = os.path.basename(file)[:-4]
        with zipfile.ZipFile(file, "w", zipfile.ZIP_DEFLATED, compresslevel=3) as z:
            for f in found:
                inside = os.path.relpath(f, to).split(os.sep)
                z.write(f, "/".join([folder, *inside[1:]]))
                done += os.path.getsize(f)
                progress(.9 + .1 * done / whole)
        return phone.save(file, mime="application/zip")
    finally:
        shutil.rmtree(to, ignore_errors=True)
        phone.busy(None)


def stop():
    _engine.stop()


def file(id):  # noqa: A002
    """The map itself, for WorldPainter on a computer."""
    with _engine.lock:
        keep()
        path = os.path.join(phone.cache, (re.sub(r'[\\/:*?"<>|]', "", _about(id)["name"]).strip(" .") or "World") + ".world")
        shutil.copy(_path(id, "world"), path)
    return phone.save(path, mime="application/octet-stream")
