"""python3 -I quickfma.py JARS_FOLDER: makes the engine call org.mcos.worldpainter.Quick.fma instead of Math.fma.
Where the processor has no such instruction, Java works Math.fma out with BigDecimal: a map takes minutes instead of a second."""
import glob, os, struct, sys, zipfile

SIZES = {3: 4, 4: 4, 5: 8, 6: 8, 7: 2, 8: 2, 9: 4, 10: 4, 11: 4, 12: 4, 15: 3, 16: 2, 17: 4, 18: 4, 19: 2, 20: 2}


def patch(c):
    """A class file's constants: the ones that name Math.fma(float, float, float) get another class."""
    count, at, i = struct.unpack_from(">H", c, 8)[0], 10, 1
    pool = {}
    while i < count:
        kind = c[at]
        size = 2 + struct.unpack_from(">H", c, at + 1)[0] if kind == 1 else SIZES[kind]
        pool[i] = (kind, at + 1, size)
        at += 1 + size
        i += 2 if kind in (5, 6) else 1
    text = lambda n: c[pool[n][1] + 2:pool[n][1] + pool[n][2]]
    two = lambda n: struct.unpack_from(">HH", c, pool[n][1])
    out, found = bytearray(c), 0
    for kind, where, _ in pool.values():
        if kind != 10:
            continue
        owner, what = struct.unpack_from(">HH", c, where)
        name, form = two(what)
        if text(struct.unpack_from(">H", c, pool[owner][1])[0]) == b"java/lang/Math" and (text(name), text(form)) == (b"fma", b"(FFF)F"):
            struct.pack_into(">H", out, where, count + 1)
            found += 1
    if not found:
        return None
    new = b"org/mcos/worldpainter/Quick"
    out[at:at] = b"\x01" + struct.pack(">H", len(new)) + new + b"\x07" + struct.pack(">H", count)
    struct.pack_into(">H", out, 8, count + 2)
    return bytes(out)


done = 0
for jar in glob.glob(os.path.join(sys.argv[1], "*.jar")):
    with zipfile.ZipFile(jar) as z:
        files = [(i, z.read(i)) for i in z.infolist()]
    new = {i.filename: p for i, c in files if i.filename.endswith(".class") and b"\x00\x03fma" in c and not i.filename.endswith("/Quick.class") and (p := patch(c))}
    if new:
        with zipfile.ZipFile(jar + ".part", "w", zipfile.ZIP_DEFLATED) as z:
            for i, c in files:
                z.writestr(i, new.get(i.filename, c))
        os.replace(jar + ".part", jar)
        print(os.path.basename(jar), *new)
        done += len(new)
assert done, "nothing calls Math.fma any more: this script can go"
