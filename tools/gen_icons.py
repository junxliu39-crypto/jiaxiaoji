"""从 docs/prototype/index.html 的 <symbol> 生成 Compose ImageVector（QingciIcons.kt）。

原型图标全部为 24×24 简笔线性图标：默认描边 1.7、圆头圆角、无填充；
fill="currentColor" 且 stroke="none" 的元素转为实心路径。
用法：python tools/gen_icons.py
"""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
HTML = ROOT / "docs" / "prototype" / "index.html"
OUT = ROOT / "app/src/main/java/com/iwip/qingci/core/designsystem/icon/QingciIcons.kt"


def num(v: float) -> str:
    s = f"{v:.3f}".rstrip("0").rstrip(".")
    return s if s not in ("", "-0") else "0"


def attrs(text: str) -> dict:
    return dict(re.findall(r'([a-zA-Z-]+)="([^"]*)"', text))


def circle_path(a: dict) -> str:
    cx, cy, r = float(a["cx"]), float(a["cy"]), float(a["r"])
    return (
        f"M {num(cx - r)} {num(cy)} A {num(r)} {num(r)} 0 1 0 {num(cx + r)} {num(cy)} "
        f"A {num(r)} {num(r)} 0 1 0 {num(cx - r)} {num(cy)} Z"
    )


def rect_path(a: dict) -> str:
    x, y, w, h = float(a["x"]), float(a["y"]), float(a["width"]), float(a["height"])
    rx = float(a.get("rx", 0))
    ry = rx
    if rx <= 0:
        return f"M {num(x)} {num(y)} H {num(x + w)} V {num(y + h)} H {num(x)} Z"
    return (
        f"M {num(x + rx)} {num(y)} H {num(x + w - rx)} "
        f"A {num(rx)} {num(ry)} 0 0 1 {num(x + w)} {num(y + ry)} "
        f"V {num(y + h - ry)} A {num(rx)} {num(ry)} 0 0 1 {num(x + w - rx)} {num(y + h)} "
        f"H {num(x + rx)} A {num(rx)} {num(ry)} 0 0 1 {num(x)} {num(y + h - ry)} "
        f"V {num(y + ry)} A {num(rx)} {num(ry)} 0 0 1 {num(x + rx)} {num(y)} Z"
    )


def element_path(tag: str, a: dict) -> str:
    if tag == "path":
        return a["d"]
    if tag == "circle":
        return circle_path(a)
    if tag == "rect":
        return rect_path(a)
    raise ValueError(tag)


def kotlin_prop(symbol_id: str) -> str:
    body = symbol_id[2:] if symbol_id.startswith("i-") else symbol_id
    return "".join(part.capitalize() for part in re.split(r"[-_]", body))


def add_path_code(d: str, filled: bool, indent: str) -> str:
    lines = [f"{indent}addPath("]
    lines.append(f'{indent}    pathData = PathParser().parsePathString("{d}").toNodes(),')
    if filled:
        lines.append(f"{indent}    fill = SolidColor(Color.Black),")
    else:
        lines.append(f"{indent}    fill = null,")
        lines.append(f"{indent}    stroke = SolidColor(Color.Black),")
        lines.append(f"{indent}    strokeLineWidth = 1.7f,")
        lines.append(f"{indent}    strokeLineCap = StrokeCap.Round,")
        lines.append(f"{indent}    strokeLineJoin = StrokeJoin.Round,")
    lines.append(f"{indent})")
    return "\n".join(lines)


# i-pill 的旋转矩形直接写成旋转后的胶囊路径（-45°，绕 12,12），避免依赖 ImageVector 分组旋转
PILL_ROTATED_RECT = (
    "M 5.566 13.344 L 13.344 5.566 "
    "A 3.6 3.6 0 0 1 18.434 10.656 L 10.656 18.434 "
    "A 3.6 3.6 0 0 1 5.566 13.344 Z"
)


def element_code(tag: str, attr_text: str, indent: str) -> str:
    a = attrs(attr_text)
    if a.get("transform"):
        filled = a.get("fill") == "currentColor"
        return add_path_code(PILL_ROTATED_RECT, filled, indent)
    d = element_path(tag, a)
    filled = a.get("fill") == "currentColor"
    return add_path_code(d, filled, indent)


def main() -> None:
    html = HTML.read_text(encoding="utf-8")
    symbols = re.findall(r'<symbol id="([^"]+)"[^>]*>(.*?)</symbol>', html, re.S)
    props = []
    for symbol_id, inner in symbols:
        prop = kotlin_prop(symbol_id)
        elements = re.findall(r"<(\w+)([^>]*?)/?>", inner)
        body = "\n".join(element_code(tag, attr_text, "            ") for tag, attr_text in elements)
        props.append((symbol_id, prop, body))

    out = []
    out.append("package com.iwip.qingci.core.designsystem.icon\n")
    out.append("import androidx.compose.ui.graphics.Color")
    out.append("import androidx.compose.ui.graphics.SolidColor")
    out.append("import androidx.compose.ui.graphics.StrokeCap")
    out.append("import androidx.compose.ui.graphics.StrokeJoin")
    out.append("import androidx.compose.ui.graphics.vector.ImageVector")
    out.append("import androidx.compose.ui.graphics.vector.PathParser")
    out.append("import androidx.compose.ui.unit.dp\n")
    out.append("/**")
    out.append(" * 内置简笔线性图标：由 docs/prototype/index.html 的 SVG symbol 自动生成（tools/gen_icons.py），")
    out.append(" * 24×24 viewBox、描边 1.7、圆头圆角；颜色统一为黑色，由 Icon(tint = ...) 着色。")
    out.append(" * 名称与原型 symbol 对应：i-kebab-case → UpperCamelCase，例如 i-chev-down → ChevDown。")
    out.append(" * 请勿手改本文件；改图标请改原型后重新生成。")
    out.append(" */")
    out.append("object QingciIcons {\n")
    for symbol_id, prop, body in props:
        out.append(f"    /** {symbol_id} */")
        out.append(f"    val {prop}: ImageVector by lazy {{")
        out.append(f'        ImageVector.Builder(name = "QingciIcons.{prop}", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {{')
        out.append(body)
        out.append("        }.build()")
        out.append("    }\n")
    out.append("    private val byName: Map<String, ImageVector> by lazy {")
    out.append("        mapOf(")
    for symbol_id, prop, _ in props:
        out.append(f'            "{symbol_id}" to {prop},')
    out.append("        )")
    out.append("    }\n")
    out.append("    /** 按原型 symbol 名（含或不含 i- 前缀）取图标；未知名称回退到 Tag。 */")
    out.append("    fun of(name: String?): ImageVector {")
    out.append('        val key = name?.takeIf { it.isNotBlank() } ?: return Tag')
    out.append('        return byName[key] ?: byName["i-$key"] ?: Tag')
    out.append("    }\n")
    out.append("    /** 原型中全部图标名（不含 i- 前缀），用于图标选择器。 */")
    out.append("    val names: List<String> = listOf(")
    names = [symbol_id[2:] if symbol_id.startswith("i-") else symbol_id for symbol_id, _, _ in props]
    for i in range(0, len(names), 8):
        out.append('        ' + ", ".join(f'"{n}"' for n in names[i:i + 8]) + ",")
    out.append("    )")
    out.append("}\n")

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text("\n".join(out), encoding="utf-8")
    print(f"generated {len(props)} icons -> {OUT}")


if __name__ == "__main__":
    main()
