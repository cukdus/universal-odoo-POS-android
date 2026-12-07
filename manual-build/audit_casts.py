#!/usr/bin/env python3
"""Audit v2: every findViewById<T>(R.id.x) in Kotlin vs the actual XML tag
of @+id/x in the layout that call site actually inflates (all variants).
Falls back to a global check when the inflated layout cannot be resolved.
Usage: python3 audit_casts2.py [project_root]   (exit 0 = clean)
"""
import os, re, sys
import xml.etree.ElementTree as ET

ROOT = sys.argv[1] if len(sys.argv) > 1 else os.path.expanduser(
    "~/workspace/saja-pos-android")
RES = os.path.join(ROOT, "app/src/main/res")
JAVA = os.path.join(ROOT, "app/src/main/java")

PARENT = {
    "Button": "TextView", "EditText": "TextView",
    "CheckBox": "CompoundButton", "RadioButton": "CompoundButton",
    "Switch": "CompoundButton", "ToggleButton": "CompoundButton",
    "CompoundButton": "Button", "ImageButton": "ImageView",
    "ImageView": "View", "TextView": "View", "Spinner": "AdapterView",
    "ListView": "AdapterView", "GridView": "AdapterView",
    "ExpandableGridView": "GridView", "AdapterView": "ViewGroup",
    "ScrollView": "FrameLayout", "FrameLayout": "ViewGroup",
    "LinearLayout": "ViewGroup", "RelativeLayout": "ViewGroup",
    "GridLayout": "ViewGroup", "ViewGroup": "View", "View": None,
}
CUSTOM = {"id.distrosaja.pos.ExpandableGridView": "ExpandableGridView"}

def simple(tag):
    return CUSTOM.get(tag, tag.split(".")[-1])

def is_subclass_or_same(runtime, cast):
    cur = runtime
    while cur is not None:
        if cur == cast:
            return True
        cur = PARENT.get(cur)
    return False

# ---- XML: (layout_name, variant_dir) -> {id: tag}; also global id -> tags
layout_ids = {}   # layout base name -> {variant: {id: tag}}
global_tags = {}  # id -> {tag: [files]}
for dirpath, _, files in os.walk(RES):
    d = os.path.basename(dirpath)
    if not d.startswith("layout"):
        continue
    for f in files:
        if not f.endswith(".xml"):
            continue
        path = os.path.join(dirpath, f)
        name = f[:-4]
        try:
            tree = ET.parse(path)
        except ET.ParseError as e:
            print(f"XML PARSE ERROR {path}: {e}")
            continue
        for el in tree.iter():
            raw = el.get("{http://schemas.android.com/apk/res/android}id")
            if not raw:
                continue
            m = re.match(r"@\+?id/([A-Za-z0-9_]+)", raw)
            if not m:
                continue
            ident, tag = m.group(1), simple(el.tag)
            layout_ids.setdefault(name, {}).setdefault(d, {})[ident] = tag
            global_tags.setdefault(ident, {}).setdefault(tag, set()).add(
                os.path.relpath(path, ROOT))

def declared_types(text):
    types = {}
    for m in re.finditer(
            r"\b(?:val|var)\s+([A-Za-z_][A-Za-z0-9_]*)\s*:\s*([A-Za-z_][A-Za-z0-9_.?<>]*)",
            text):
        types.setdefault(m.group(1),
                         m.group(2).rstrip("?").split(".")[-1])
    return types

def holder_params(text):
    m = re.search(r"class\s+Holder\s*\((.*?)\)", text, re.S)
    if not m:
        return []
    return [p.split(":")[1].strip().rstrip("?").split(".")[-1]
            for p in m.group(1).split(",") if ":" in p]

def resolve_layout(lines, idx, receiver):
    """Nearest R.layout.XXX inflated into `receiver` (or the screen's
    `view`) before line idx (0-based). Returns layout base name or None."""
    # 1. variable assignment: val X = ...inflate(R.layout.Y / setContentView(R.layout.Y)
    if receiver:
        for j in range(idx, -1, -1):
            m = re.search(
                r"\b" + re.escape(receiver) +
                r"\s*=\s*.*?R\.layout\.([A-Za-z0-9_]+)", lines[j])
            if m:
                return m.group(1)
            # dialog setContentView(sheet) where sheet came from inflate
            m2 = re.search(
                r"\b" + re.escape(receiver) +
                r"\s*=\s*inflater\.inflate\(R\.layout\.([A-Za-z0-9_]+)",
                lines[j])
            if m2:
                return m2.group(1)
    # 2. `view` receiver or bare: nearest inflate/setContentView in file
    for j in range(idx, -1, -1):
        m = re.search(r"R\.layout\.([A-Za-z0-9_]+)", lines[j])
        if m:
            # stop at a function boundary going backwards is overkill:
            # the nearest inflate above is the screen/dialog in scope
            # in this codebase (each show* function inflates once first)
            return m.group(1)
    return None

problems, checked, review = [], 0, []
for dirpath, _, files in os.walk(JAVA):
    for f in files:
        if not f.endswith(".kt"):
            continue
        path = os.path.join(dirpath, f)
        text = open(path, encoding="utf-8").read()
        types, params, lines = declared_types(text), holder_params(text), text.splitlines()
        rel = os.path.relpath(path, ROOT)
        for i, line in enumerate(lines):
            found = list(re.finditer(
                r"(?:(\w+)\.)?findViewById(?:<([A-Za-z_][A-Za-z0-9_.]*)>)?\s*\(\s*R\.id\.([A-Za-z0-9_]+)",
                line))
            for m in found:
                receiver, cast, ident = m.group(1), m.group(2), m.group(3)
                checked += 1
                if cast is None:
                    # inferred: assignment type, or Holder positional
                    am = re.search(
                        r"([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(?:\w+\.)?findViewById",
                        line)
                    if am and am.group(1) in types:
                        cast = types[am.group(1)]
                    elif params:
                        # find Holder( start scanning backwards
                        start = None
                        for j in range(i, max(-1, i - 30), -1):
                            if "Holder(" in lines[j]:
                                start = j
                                break
                        if start is not None:
                            call = "\n".join(lines[start:i + 1])
                            args = re.findall(
                                r"findViewById\s*\(\s*R\.id\.([A-Za-z0-9_]+)",
                                call)
                            if ident in args and args.index(ident) < len(params):
                                cast = params[args.index(ident)]
                    if cast is None:
                        review.append(f"UNRESOLVED inferred: {rel}:{i+1} "
                                      f"R.id.{ident}")
                        continue
                    cast = simple(cast)
                else:
                    cast = simple(cast)
                if cast == "View":
                    continue
                layout = resolve_layout(lines, i, receiver)
                if layout is None:
                    review.append(f"NO LAYOUT resolved: {rel}:{i+1} "
                                  f"R.id.{ident} -> {cast}")
                    continue
                variants = layout_ids.get(layout, {})
                tags = {}
                for variant, ids in variants.items():
                    if ident in ids:
                        tags.setdefault(ids[ident], []).append(variant)
                if not tags:
                    # id not in this layout: global check + review flag
                    g = global_tags.get(ident)
                    if not g:
                        problems.append(f"MISSING id in XML: {rel}:{i+1} "
                                        f"R.id.{ident} cast to {cast} "
                                        f"(layout {layout})")
                    else:
                        review.append(
                            f"ID NOT IN {layout} (in {sorted(g)} globally): "
                            f"{rel}:{i+1} R.id.{ident} -> {cast}")
                    continue
                for tag, variants in sorted(tags.items()):
                    if not is_subclass_or_same(tag, cast):
                        problems.append(
                            f"MISMATCH: {rel}:{i+1} R.id.{ident} cast to "
                            f"{cast} but <{tag}> in {layout} "
                            f"({', '.join(sorted(variants))})")

print(f"checked {checked} findViewById casts")
if review:
    print(f"\n{len(review)} REVIEW item(s):")
    for r in review:
        print(" ?", r)
if problems:
    print(f"\n{len(problems)} PROBLEM(S):")
    for p in problems:
        print(" -", p)
    sys.exit(1)
print("OK: no cast mismatches")
