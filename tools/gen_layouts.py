SHIFT = 0x02
ALTGR = 0x40

def letters(swap_yz):
    out = {}
    for i in range(26):
        ch = chr(ord('a') + i)
        usage = 0x04 + i
        if swap_yz:
            if ch == 'y':
                usage = 0x1D
            elif ch == 'z':
                usage = 0x1C
        out[ord(ch)] = (0, usage, 0)
        out[ord(ch.upper())] = (SHIFT, usage, 0)
    return out

def digits():
    out = {}
    for i in range(1, 10):
        out[ord(str(i))] = (0, 0x1D + i, 0)
    out[ord('0')] = (0, 0x27, 0)
    return out

def common():
    return {32: (0, 0x2C, 0), 10: (0, 0x28, 0), 9: (0, 0x2B, 0)}

def build_en():
    t = {}
    t.update(letters(False))
    t.update(digits())
    t.update(common())
    for ch, u in zip("!@#$%^&*()", range(0x1E, 0x28)):
        t[ord(ch)] = (SHIFT, u, 0)
    pairs = [
        ("-", "_", 0x2D), ("=", "+", 0x2E), ("[", "{", 0x2F), ("]", "}", 0x30),
        ("\\", "|", 0x31), (";", ":", 0x33), ("'", '"', 0x34), ("`", "~", 0x35),
        (",", "<", 0x36), (".", ">", 0x37), ("/", "?", 0x38),
    ]
    for a, b, u in pairs:
        t[ord(a)] = (0, u, 0)
        t[ord(b)] = (SHIFT, u, 0)
    return t

def build_de():
    t = {}
    t.update(letters(True))
    t.update(digits())
    t.update(common())
    for ch, u in zip('!"§$%&/()=', range(0x1E, 0x28)):
        t[ord(ch)] = (SHIFT, u, 0)
    t[ord('²')] = (ALTGR, 0x1F, 0)
    t[ord('³')] = (ALTGR, 0x20, 0)
    t[ord('{')] = (ALTGR, 0x24, 0)
    t[ord('[')] = (ALTGR, 0x25, 0)
    t[ord(']')] = (ALTGR, 0x26, 0)
    t[ord('}')] = (ALTGR, 0x27, 0)
    t[ord('ß')] = (0, 0x2D, 0)
    t[ord('?')] = (SHIFT, 0x2D, 0)
    t[ord('\\')] = (ALTGR, 0x2D, 0)
    t[ord('´')] = (0, 0x2E, 1)
    t[ord('`')] = (SHIFT, 0x2E, 1)
    t[ord('ü')] = (0, 0x2F, 0)
    t[ord('Ü')] = (SHIFT, 0x2F, 0)
    t[ord('+')] = (0, 0x30, 0)
    t[ord('*')] = (SHIFT, 0x30, 0)
    t[ord('~')] = (ALTGR, 0x30, 0)
    t[ord('#')] = (0, 0x32, 0)
    t[ord("'")] = (SHIFT, 0x32, 0)
    t[ord('ö')] = (0, 0x33, 0)
    t[ord('Ö')] = (SHIFT, 0x33, 0)
    t[ord('ä')] = (0, 0x34, 0)
    t[ord('Ä')] = (SHIFT, 0x34, 0)
    t[ord('^')] = (0, 0x35, 1)
    t[ord('°')] = (SHIFT, 0x35, 0)
    t[ord(',')] = (0, 0x36, 0)
    t[ord(';')] = (SHIFT, 0x36, 0)
    t[ord('.')] = (0, 0x37, 0)
    t[ord(':')] = (SHIFT, 0x37, 0)
    t[ord('-')] = (0, 0x38, 0)
    t[ord('_')] = (SHIFT, 0x38, 0)
    t[ord('<')] = (0, 0x64, 0)
    t[ord('>')] = (SHIFT, 0x64, 0)
    t[ord('|')] = (ALTGR, 0x64, 0)
    t[ord('@')] = (ALTGR, 0x14, 0)
    t[ord('€')] = (ALTGR, 0x08, 0)
    t[ord('µ')] = (ALTGR, 0x10, 0)
    return t

def rows(t):
    return [(cp, *t[cp]) for cp in sorted(t)]

en = rows(build_en())
de = rows(build_de())

def cpp_table(name, r):
    lines = ["const LayoutEntry %s[] = {" % name]
    for i in range(0, len(r), 4):
        chunk = r[i:i + 4]
        lines.append("    " + " ".join("{%d, 0x%02X, 0x%02X, %d}," % e for e in chunk))
    lines.append("};")
    return "\n".join(lines)

cpp = '#include "LayoutTables.h"\n\nnamespace duckyesp {\n\n'
cpp += cpp_table("kEnTable", en) + "\n\n" + cpp_table("kDeTable", de) + "\n\n"
cpp += "const size_t kEnTableSize = sizeof(kEnTable) / sizeof(kEnTable[0]);\n"
cpp += "const size_t kDeTableSize = sizeof(kDeTable) / sizeof(kDeTable[0]);\n\n}\n"
open("firmware/DuckyESP/LayoutTables.cpp", "w").write(cpp)

def kt_string(r):
    parts = ["%d,%d,%d,%d" % e for e in r]
    lines = []
    cur = ""
    for p in parts:
        if len(cur) + len(p) > 90:
            lines.append(cur)
            cur = ""
        cur += p + ";"
    lines.append(cur)
    return " +\n        ".join('"%s"' % l for l in lines)

kt = "package com.duckyesp.app.domain.layout\n\ninternal object LayoutTables {\n"
kt += "    const val EN: String =\n        " + kt_string(en) + "\n\n"
kt += "    const val DE: String =\n        " + kt_string(de) + "\n}\n"
import os
os.makedirs("app/src/main/java/com/duckyesp/app/domain/layout", exist_ok=True)
open("app/src/main/java/com/duckyesp/app/domain/layout/LayoutTables.kt", "w").write(kt)
print(len(en), len(de))
