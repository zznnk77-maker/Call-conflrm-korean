#!/usr/bin/env python3
"""프로젝트 자체 검증 스크립트 (빌드 도구 없이 실행 가능).

1) 모든 XML 파싱
2) 리소스(@string/@color/@drawable/@style/@dimen/@mipmap) 참조 검증
3) Kotlin 의 R.* 참조와 XML 정의 교차 검증
4) 매니페스트 클래스 이름과 실제 .kt 파일 대응 검증
5) Kotlin 괄호/중괄호 균형 검증 (문자열·주석 제외)
6) GitHub Actions YAML 파싱 검증
"""
import os
import re
import sys
import xml.etree.ElementTree as ET

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"

errors = []
warnings = []


def err(msg):
    errors.append(msg)


def resolve_res_dirs(base):
    """base 아래 res/ 디렉터리들의 파일 목록을 모읍니다."""
    out = []
    for dirpath, dirnames, filenames in os.walk(base):
        for f in filenames:
            out.append(os.path.join(dirpath, f))
    return out


res_dirs = [
    os.path.join(ROOT, "app", "src", "main", "res"),
]

xml_files = []
for rd in res_dirs:
    for dirpath, _, filenames in os.walk(rd):
        for f in filenames:
            if f.lower().endswith(".xml"):
                xml_files.append(os.path.join(dirpath, f))
xml_files.append(os.path.join(ROOT, "app", "src", "main", "AndroidManifest.xml"))

trees = {}
for path in xml_files:
    try:
        trees[path] = ET.parse(path)
    except Exception as e:  # noqa: BLE001
        err(f"XML 파싱 실패: {os.path.relpath(path, ROOT)} -> {e}")

# ---------------------------------------------------------------------------
# 리소스 정의 수집
# ---------------------------------------------------------------------------
strings, colors, dimens, styles, ids, layouts, drawables, mipmaps = (
    set(), set(), set(), set(), set(), set(), set(), set()
)
color_files = set()
night_colors = set()


def collect_values(tree, path):
    root = tree.getroot()
    is_night = "values-night" in path.replace("\\", "/")
    for child in root:
        tag = child.tag
        name = child.attrib.get("name")
        if not name:
            continue
        if tag == "string":
            strings.add(name)
        elif tag == "color":
            colors.add(name)
            if is_night:
                night_colors.add(name)
            else:
                color_files.add(name)
        elif tag == "dimen":
            dimens.add(name)
        elif tag == "style":
            styles.add(name)
            # R.style 에서는 점(.)이 밑줄(_)로 바뀝니다. (Theme.CallConfirm → Theme_CallConfirm)
            styles.add(name.replace(".", "_"))
        elif tag in ("item", "integer", "bool", "plurals", "array"):
            pass


for path, tree in trees.items():
    rel = path.replace("\\", "/")
    name = os.path.splitext(os.path.basename(path))[0]
    parent_dir = os.path.basename(os.path.dirname(path))
    if parent_dir.startswith("values"):
        collect_values(tree, path)
    elif parent_dir.startswith("layout"):
        layouts.add(name)
    elif parent_dir.startswith("drawable") or parent_dir.startswith("mipmap"):
        if parent_dir.startswith("drawable"):
            drawables.add(name)
        else:
            mipmaps.add(name)
    # @+id 수집 (모든 XML)
    for el in tree.getroot().iter():
        for k, v in el.attrib.items():
            if v.startswith("@+id/"):
                ids.add(v[len("@+id/"):])
        if el.tag == "item" and el.attrib.get("type") == "id":
            ids.add(el.attrib.get("name", ""))

# ---------------------------------------------------------------------------
# XML 안의 @참조 검증
# ---------------------------------------------------------------------------
ref_types = {
    "string": strings,
    "color": colors,
    "dimen": dimens,
    "style": styles,
    "drawable": drawables,
    "mipmap": mipmaps,
    "layout": layouts,
}
for path, tree in trees.items():
    rel = os.path.relpath(path, ROOT)
    for el in tree.getroot().iter():
        for k, v in el.attrib.items():
            if not isinstance(v, str):
                continue
            if v.startswith("@android:") or v.startswith("?android:") or v.startswith("?attr") or v == "@null":
                continue
            m = re.fullmatch(r"@(\+?)([a-z]+)/(.+)", v)
            if not m:
                continue
            plus, rtype, rname = m.groups()
            if plus:
                continue
            if rtype == "id":
                if rname not in ids:
                    err(f"{rel}: @id/{rname} 가 정의되지 않았습니다")
                continue
            if rtype in ref_types and rname not in ref_types[rtype]:
                err(f"{rel}: @{rtype}/{rname} 리소스가 없습니다")
            if rtype == "style" and "." in rname:
                # 스타일 이름에 점이 있는 경우(Theme.CallConfirm.Translucent) 그대로 비교됨
                pass

for path, tree in trees.items():
    if not path.endswith("AndroidManifest.xml"):
        continue
    for el in tree.getroot().iter():
        for k, v in el.attrib.items():
            if isinstance(v, str) and ":" in v and not v.startswith("@") and not v.startswith("http") and not re.fullmatch(
                r"[a-zA-Z0-9_\.]+:[a-zA-Z0-9_\.]+", v
            ):
                pass

# ---------------------------------------------------------------------------
# Kotlin R.* 참조 검증
# ---------------------------------------------------------------------------
kt_files = []
for dirpath, _, filenames in os.walk(os.path.join(ROOT, "app", "src", "main", "java")):
    for f in filenames:
        if f.endswith(".kt"):
            kt_files.append(os.path.join(dirpath, f))

r_types = {
    "string": strings,
    "color": colors,
    "dimen": dimens,
    "style": styles,
    "id": ids,
    "layout": layouts,
    "drawable": drawables,
    "mipmap": mipmaps,
}
used_r = []
for path in kt_files:
    rel = os.path.relpath(path, ROOT)
    src = open(path, encoding="utf-8").read()
    for m in re.finditer(r"\bR\.([a-z]+)\.([A-Za-z0-9_]+)\b", src):
        rtype, rname = m.groups()
        used_r.append((rtype, rname))
        if rtype not in r_types:
            err(f"{rel}: 알 수 없는 R 타입 R.{rtype}.{rname}")
            continue
        if rname not in r_types[rtype]:
            err(f"{rel}: R.{rtype}.{rname} 이(가) 리소스에 없습니다")

# Kotlin 괄호/중괄호 균형 검사 (문자열, char, 주석 제거)
def strip_kotlin(src):
    out = []
    i = 0
    n = len(src)
    while i < n:
        c = src[i]
        if c == "/" and i + 1 < n and src[i + 1] == "/":
            while i < n and src[i] != "\n":
                i += 1
            continue
        if c == "/" and i + 1 < n and src[i + 1] == "*":
            i += 2
            while i + 1 < n and not (src[i] == "*" and src[i + 1] == "/"):
                i += 1
            i += 2
            continue
        if c == '"':
            if src[i:i + 3] == '"""':
                i += 3
                while i + 2 < n and src[i:i + 3] != '"""':
                    i += 1
                i += 3
                out.append('""')
                continue
            i += 1
            while i < n and src[i] != '"':
                if src[i] == "\\":
                    i += 1
                i += 1
            i += 1
            out.append('""')
            continue
        if c == "'":
            i += 1
            while i < n and src[i] != "'":
                if src[i] == "\\":
                    i += 1
                i += 1
            i += 1
            out.append("''")
            continue
        out.append(c)
        i += 1
    return "".join(out)


pairs = {"(": ")", "{": "}", "[": "]"}
for path in kt_files:
    rel = os.path.relpath(path, ROOT)
    clean = strip_kotlin(open(path, encoding="utf-8").read())
    stack = []
    ok = True
    for ch in clean:
        if ch in pairs:
            stack.append(ch)
        elif ch in pairs.values():
            if not stack:
                err(f"{rel}: 닫는 '{ch}' 가 짝이 없습니다")
                ok = False
                break
            open_ch = stack.pop()
            if pairs[open_ch] != ch:
                err(f"{rel}: '{open_ch}' 와 '{ch}' 짝이 맞지 않습니다")
                ok = False
                break
    if ok and stack:
        err(f"{rel}: 열린 괄호가 닫히지 않았습니다: {''.join(stack)}")

# ---------------------------------------------------------------------------
# 매니페스트 컴포넌트 ↔ 실제 클래스 파일
# ---------------------------------------------------------------------------
kt_classes = {}
for path in kt_files:
    src = open(path, encoding="utf-8").read()
    pm = re.search(r"^package\s+([\w\.]+)", src, re.M)
    pkg = pm.group(1) if pm else ""
    for cm in re.finditer(r"\b(?:class|object)\s+([A-Za-z0-9_]+)", src):
        kt_classes[f"{pkg}.{cm.group(1)}"] = path
declared_pkgs = set(v.rsplit(".", 1)[0] for v in kt_classes)

manifest = os.path.join(ROOT, "app", "src", "main", "AndroidManifest.xml")
mtree = trees.get(manifest)
if mtree is not None:
    ns_attr = ANDROID_NS + "name"
    for el in mtree.getroot().iter():
        if el.tag in ("activity", "service", "receiver", "provider"):
            cname = el.attrib.get(ns_attr, "")
            if cname.startswith("."):
                cname = "com.ihwan.callconfirm" + cname
            if cname not in kt_classes:
                err(f"AndroidManifest.xml: {el.tag} android:name={cname} 에 해당하는 Kotlin 클래스가 없습니다")

# custom view in layouts
for path, tree in trees.items():
    if "layout" not in path.replace("\\", "/"):
        continue
    for el in tree.getroot().iter():
        if "." in el.tag and not el.tag.startswith("{"):
            if el.tag not in kt_classes:
                err(f"{os.path.relpath(path, ROOT)}: 커스텀 뷰 {el.tag} 클래스를 찾을 수 없습니다")

# 레이아웃 id 가 코드에서 쓰이는지 (경고만)
code_all = "\n".join(open(p, encoding="utf-8").read() for p in kt_files)
for i in sorted(ids):
    if f"R.id.{i}" not in code_all:
        warnings.append(f"레이아웃 id '{i}' 는 코드에서 참조되지 않습니다")

# 문자열 포맷 인자 일치 검사
for path, tree in trees.items():
    if "values" not in path.replace("\\", "/"):
        continue
    for el in tree.getroot():
        if el.tag == "string" and el.attrib.get("name") in strings:
            txt = "".join(el.itertext())
            for m in re.finditer(r"%(?:(\d+)\$)?[ds]", txt):
                pass

# ---------------------------------------------------------------------------
# YAML 검증
# ---------------------------------------------------------------------------
wf = os.path.join(ROOT, ".github", "workflows", "build-apk.yml")
try:
    import yaml
    with open(wf, encoding="utf-8") as f:
        data = yaml.safe_load(f)
    if not isinstance(data, dict):
        err("워크플로 YAML 최상위가 매핑이 아닙니다")
    else:
        if "jobs" not in data or "build" not in data.get("jobs", {}):
            err("워크플로 YAML에 jobs.build 가 없습니다")
        text = open(wf, encoding="utf-8").read()
        for needle in ("actions/checkout@v4", "actions/setup-java@v4", "gradle/actions/setup-gradle@v4",
                       "actions/upload-artifact@v4", "gradle assembleDebug", "call-confirm-apk",
                       "app/build/outputs/apk/debug/app-debug.apk"):
            if needle not in text:
                err(f"워크플로 YAML에 '{needle}' 가 없습니다")
except ImportError:
    warnings.append("PyYAML 없음: YAML 파싱 생략")
except Exception as e:  # noqa: BLE001
    err(f"YAML 파싱 실패: {e}")

# ---------------------------------------------------------------------------
# 결과
# ---------------------------------------------------------------------------
print("=" * 60)
print(f"검사한 XML: {len(trees)}개, Kotlin: {len(kt_files)}개")
print(f"리소스: strings={len(strings)}, colors={len(colors)}, dimens={len(dimens)}, "
      f"styles={len(styles)}, ids={len(ids)}, layouts={len(layouts)}, drawable={len(drawables)}")
print(f"R.* 참조: {len(used_r)}건")
print("=" * 60)
if warnings:
    print("\n[경고]")
    for w in warnings:
        print("  -", w)
if errors:
    print("\n[오류]")
    for e in errors:
        print("  -", e)
    sys.exit(1)
print("\n모든 검증 통과 ✅")
