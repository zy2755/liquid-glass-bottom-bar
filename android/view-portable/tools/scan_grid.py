#!/usr/bin/env python
"""把若干张扫描截图裁出底栏区域，拼成带标签的对比长图。

用法：
    python scan_grid.py <标签名> 输出.png -- 图1.png 图2.png ...
每个文件名里的 `_<值>` 会被当作取值显示在标签上。
"""
import sys
import os
from PIL import Image, ImageDraw

BAR_H = 400       # 从屏幕底部往上裁多少像素
PAD_X = 60        # 左右各裁掉多少
SCALE = 2         # 放大倍数，便于看边缘细节
LABEL_H = 34


def crop_bar(path):
    im = Image.open(path).convert('RGB')
    w, h = im.size
    c = im.crop((PAD_X, h - BAR_H, w - PAD_X, h - 30))
    return c.resize((c.width * SCALE, c.height * SCALE), Image.LANCZOS)


def label_of(path):
    base = os.path.basename(path)
    stem = base.rsplit('.', 1)[0]
    if '_' in stem:
        return stem.rsplit('_', 1)[1]
    return stem


def main():
    args = sys.argv[1:]
    if not args:
        print(__doc__)
        return 1
    name = args[0]
    rest = [a for a in args[1:] if a != '--']
    out, paths = rest[0], rest[1:]
    if not paths:
        paths = [p for p in sorted(os.listdir('.'))
                 if p.startswith('scan_' + name) and p.endswith('.png')]
    tiles = [(crop_bar(p), '%s = %s' % (name, label_of(p))) for p in paths]
    if not tiles:
        print('没有可拼的截图')
        return 1
    w = max(t.width for t, _ in tiles)
    h = sum(t.height + LABEL_H + 12 for t, _ in tiles) + 12
    canvas = Image.new('RGB', (w, h), (245, 245, 247))
    d = ImageDraw.Draw(canvas)
    y = 8
    for tile, text in tiles:
        d.text((10, y + 8), text, fill=(15, 15, 15))
        y += LABEL_H
        canvas.paste(tile, (0, y))
        y += tile.height + 12
    canvas.save(out)
    print('->', out, canvas.size, '(%d 张)' % len(tiles))
    return 0


if __name__ == '__main__':
    sys.exit(main())
