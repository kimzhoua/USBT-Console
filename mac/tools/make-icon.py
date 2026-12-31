#!/usr/bin/env python3
# 从 1024 源图生成符合 macOS 观感的 AppIcon.icns：
#  - 去除原本铺满整幅、不透明的直角背景，改成圆角（squircle 近似），四角透明；
#  - 整体向内留出边距，避免在 Dock 里比邻居图标大一圈；
#  - 按标准 icns 类型输出多档 PNG 位图。
import io, os, struct
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
SRC = os.path.join(HERE, "icon-src.png")
OUT = os.path.join(ROOT, "build", "Resources", "AppIcon.icns")
PREVIEW = os.path.join(ROOT, "build", "Resources", "icon-master.png")

CAN = 1024
SCALE = 0.82            # 圆角方砖占画布比例（其余为透明边距），与 macOS 邻居图标对齐
RAD_FRAC = 0.224        # 圆角半径占方砖边长比例（接近 Big Sur squircle）

def rounded_mask(size, rad):
    m = Image.new("L", size, 0)
    d = ImageDraw.Draw(m)
    d.rounded_rectangle([0, 0, size[0] - 1, size[1] - 1], radius=rad, fill=255)
    return m

src = Image.open(SRC).convert("RGBA")

# 1) 先把源图本身的不透明直角边角切掉（去掉残留的浅色角边）
src.putalpha(Image.composite(
    src.getchannel("A"), Image.new("L", src.size, 0),
    rounded_mask(src.size, int(CAN * RAD_FRAC))))

# 2) 缩到方砖尺寸并居中到透明画布
tile = int(round(CAN * SCALE))
src = src.resize((tile, tile), Image.LANCZOS)
canvas = Image.new("RGBA", (CAN, CAN), (0, 0, 0, 0))
off = (CAN - tile) // 2
canvas.alpha_composite(src, (off, off))

os.makedirs(os.path.dirname(OUT), exist_ok=True)
canvas.save(PREVIEW)

# 3) 标准 icns 成员（类型, 边长）
members = [
    ("ic11", 32), ("ic12", 64),
    ("ic07", 128), ("ic13", 256),
    ("ic08", 256), ("ic14", 512),
    ("ic09", 512), ("ic10", 1024),
]

payloads = []
for typ, size in members:
    im = canvas.resize((size, size), Image.LANCZOS)
    buf = io.BytesIO()
    im.save(buf, "PNG")
    payloads.append((typ, buf.getvalue()))

body, toc = b"", b""
for typ, data in payloads:
    rec = typ.encode() + struct.pack(">I", 8 + len(data)) + data
    body += rec
    toc += typ.encode() + struct.pack(">I", 8 + len(data))
toc = b"TOC " + struct.pack(">I", 8 + len(toc)) + toc
total = 8 + len(toc) + len(body)
icns = b"icns" + struct.pack(">I", total) + toc + body
open(OUT, "wb").write(icns)
print("written", OUT, len(icns), "bytes")
