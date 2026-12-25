"""Converts Lucide (stroke) and Ionicons (fill/stroke) SVGs into Android VectorDrawables.

Usage: python svg2vd.py <svg_dir> <out_res_drawable_dir> <prefix>
"""
import os
import re
import sys
import xml.etree.ElementTree as ET

NS = "{http://www.w3.org/2000/svg}"


def num(v, d=0.0):
    try:
        return float(str(v).replace("px", ""))
    except (TypeError, ValueError):
        return d


def fmt(v):
    s = ("%.3f" % v).rstrip("0").rstrip(".")
    return s if s not in ("-0", "") else "0"


def style_dict(el):
    out = {}
    for part in (el.get("style") or "").split(";"):
        if ":" in part:
            k, v = part.split(":", 1)
            out[k.strip()] = v.strip()
    return out


def attr(el, name, inherited):
    st = style_dict(el)
    if name in st:
        return st[name]
    if el.get(name) is not None:
        return el.get(name)
    return inherited.get(name)


def circle(cx, cy, r):
    return "M%s,%s m-%s,0 a%s,%s 0 1,0 %s,0 a%s,%s 0 1,0 -%s,0" % (
        fmt(cx), fmt(cy), fmt(r), fmt(r), fmt(r), fmt(2 * r), fmt(r), fmt(r), fmt(2 * r))


def ellipse(cx, cy, rx, ry):
    return "M%s,%s m-%s,0 a%s,%s 0 1,0 %s,0 a%s,%s 0 1,0 -%s,0" % (
        fmt(cx), fmt(cy), fmt(rx), fmt(rx), fmt(ry), fmt(2 * rx), fmt(rx), fmt(ry), fmt(2 * rx))


def rect(x, y, w, h, rx, ry):
    if rx <= 0 and ry <= 0:
        return "M%s,%s h%s v%s h-%s Z" % (fmt(x), fmt(y), fmt(w), fmt(h), fmt(w))
    if rx <= 0:
        rx = ry
    if ry <= 0:
        ry = rx
    rx = min(rx, w / 2)
    ry = min(ry, h / 2)
    return ("M%s,%s h%s a%s,%s 0 0 1 %s,%s v%s a%s,%s 0 0 1 -%s,%s h-%s a%s,%s 0 0 1 -%s,-%s v-%s a%s,%s 0 0 1 %s,-%s Z" % (
        fmt(x + rx), fmt(y), fmt(w - 2 * rx), fmt(rx), fmt(ry), fmt(rx), fmt(ry), fmt(h - 2 * ry),
        fmt(rx), fmt(ry), fmt(rx), fmt(ry), fmt(w - 2 * rx), fmt(rx), fmt(ry), fmt(rx), fmt(ry),
        fmt(h - 2 * ry), fmt(rx), fmt(ry), fmt(rx), fmt(ry)))


def points(pts, close):
    nums = [float(n) for n in re.findall(r"-?\d*\.?\d+(?:e-?\d+)?", pts)]
    pairs = list(zip(nums[0::2], nums[1::2]))
    if not pairs:
        return ""
    d = "M%s,%s" % (fmt(pairs[0][0]), fmt(pairs[0][1]))
    for x, y in pairs[1:]:
        d += " L%s,%s" % (fmt(x), fmt(y))
    return d + (" Z" if close else "")


def color(v):
    if v is None or v == "none":
        return None
    return "#FF000000"


def walk(el, inherited, out):
    inh = dict(inherited)
    for k in ("fill", "stroke", "stroke-width", "stroke-linecap", "stroke-linejoin"):
        v = attr(el, k, {})
        if v is not None:
            inh[k] = v
    tag = el.tag.replace(NS, "")
    d = None
    if tag == "path":
        d = el.get("d")
    elif tag == "circle":
        d = circle(num(el.get("cx")), num(el.get("cy")), num(el.get("r")))
    elif tag == "ellipse":
        d = ellipse(num(el.get("cx")), num(el.get("cy")), num(el.get("rx")), num(el.get("ry")))
    elif tag == "rect":
        d = rect(num(el.get("x")), num(el.get("y")), num(el.get("width")), num(el.get("height")),
                 num(el.get("rx")), num(el.get("ry")))
    elif tag == "line":
        d = "M%s,%s L%s,%s" % (fmt(num(el.get("x1"))), fmt(num(el.get("y1"))), fmt(num(el.get("x2"))), fmt(num(el.get("y2"))))
    elif tag == "polyline":
        d = points(el.get("points", ""), False)
    elif tag == "polygon":
        d = points(el.get("points", ""), True)
    if d:
        out.append((d, inh))
    for child in el:
        walk(child, inh, out)


def convert(path, prefix):
    root = ET.parse(path).getroot()
    vb = [num(v) for v in (root.get("viewBox") or "0 0 24 24").replace(",", " ").split()]
    vw, vh = vb[2], vb[3]
    base = {
        "fill": root.get("fill", "#000"),
        "stroke": root.get("stroke"),
        "stroke-width": root.get("stroke-width", "1"),
        "stroke-linecap": root.get("stroke-linecap", "butt"),
        "stroke-linejoin": root.get("stroke-linejoin", "miter"),
    }
    items = []
    for child in root:
        walk(child, base, items)
    lines = [
        '<?xml version="1.0" encoding="utf-8"?>',
        '<!-- Generated from %s (%s). -->' % (os.path.basename(path), "Lucide, ISC" if prefix == "ic" else "Ionicons, MIT"),
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"',
        '    android:width="24dp" android:height="24dp"',
        '    android:viewportWidth="%s" android:viewportHeight="%s">' % (fmt(vw), fmt(vh)),
    ]
    for d, st in items:
        fill = color(st.get("fill"))
        stroke = color(st.get("stroke"))
        attrs = ['android:pathData="%s"' % d.replace("\n", " ")]
        attrs.append('android:fillColor="%s"' % (fill or "#00000000"))
        if stroke:
            attrs.append('android:strokeColor="%s"' % stroke)
            attrs.append('android:strokeWidth="%s"' % fmt(num(st.get("stroke-width"), 1)))
            cap = st.get("stroke-linecap") or "butt"
            join = st.get("stroke-linejoin") or "miter"
            attrs.append('android:strokeLineCap="%s"' % (cap if cap in ("butt", "round", "square") else "butt"))
            attrs.append('android:strokeLineJoin="%s"' % (join if join in ("miter", "round", "bevel") else "miter"))
        if fill and (st.get("fill-rule") == "evenodd"):
            attrs.append('android:fillType="evenOdd"')
        lines.append("    <path " + "\n        ".join(attrs) + " />")
    lines.append("</vector>")
    return "\n".join(lines) + "\n"


def main():
    src, out, prefix = sys.argv[1], sys.argv[2], sys.argv[3]
    os.makedirs(out, exist_ok=True)
    n = 0
    for f in sorted(os.listdir(src)):
        if not f.endswith(".svg"):
            continue
        name = prefix + "_" + f[:-4].replace("-", "_")
        with open(os.path.join(out, name + ".xml"), "w", encoding="utf-8") as fh:
            fh.write(convert(os.path.join(src, f), prefix))
        n += 1
    print("converted", n)


if __name__ == "__main__":
    main()
