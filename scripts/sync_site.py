#!/usr/bin/env python3
"""下载并整理 mcd2 站点的离线资源到 app/src/main/assets/www。

站点本身是纯静态前端。这里只复制运行所需文件，并做少量“桌面站 → 安卓离线”
适配（相对路径、外部下载链接、分享链接、入口文件名等）。

用法：
    python3 scripts/sync_site.py
可用环境变量覆盖上游提交：
    MCD2_COMMIT=<sha> python3 scripts/sync_site.py
"""

from __future__ import annotations

import os
import pathlib
import re
import shutil
import sys
import tarfile
import tempfile
import urllib.request

# 固定提交，保证每次构建的站点内容一致。升级站点时改这里即可。
COMMIT = os.environ.get("MCD2_COMMIT", "4fe1d31f53c49351454068fb8cc50ef7f39b3a38")
ROOT = pathlib.Path(__file__).resolve().parent.parent
DEST = ROOT / "app" / "src" / "main" / "assets" / "www"
CACHE = pathlib.Path(tempfile.gettempdir()) / f"mcd2-site-{COMMIT}.tar.gz"
UPSTREAM = "https://codeload.github.com/saltedfishjun/mcd2/tar.gz/" + COMMIT
OFFICIAL = "https://mcd2.sfish.net"

FILES = [
    "index.html",
    "atlas.css",
    "atlas.js",
    "explorers.css",
    "explorers.js",
    "drop-model.js",
    "data/catalog.js",
    "data/drop_probabilities.js",
    "data/world.js",
    "data/csv/装备总表.csv",
    "data/csv/逐级词条概率.csv",
    "outputs/2026-09-30/Minecraft_Dungeons_II_装备档案.xlsx",
    "builder/index.html",
    "builder/data.js",
    "builder/drop-sources.js",
]

DIRS = ["fonts", "icons", "maps"]


def fail(msg: str) -> None:
    print("ERROR: " + msg, file=sys.stderr)
    sys.exit(1)


def download() -> None:
    if CACHE.exists() and CACHE.stat().st_size > 1_000_000:
        print(f"使用缓存 {CACHE}")
        return
    CACHE.parent.mkdir(parents=True, exist_ok=True)
    print(f"下载 {UPSTREAM}")
    tmp = CACHE.with_suffix(".part")
    req = urllib.request.Request(
        UPSTREAM, headers={"User-Agent": "mcd2-android-build/1.0"}
    )
    with urllib.request.urlopen(req, timeout=180) as resp, open(tmp, "wb") as out:
        shutil.copyfileobj(resp, out)
    if tmp.stat().st_size < 1_000_000:
        fail("上游压缩包下载不完整")
    tmp.replace(CACHE)
    print(f"已下载 {CACHE.stat().st_size / 1048576:.1f} MiB")


def extract() -> pathlib.Path:
    work = pathlib.Path(tempfile.mkdtemp(prefix="mcd2-src-"))
    print(f"解压到 {work}")
    with tarfile.open(CACHE) as tar:
        try:
            tar.extractall(work, filter="data")  # Python 3.12+
        except TypeError:
            tar.extractall(work)
    children = [p for p in work.iterdir() if p.is_dir()]
    if len(children) != 1:
        fail(f"压缩包结构异常，顶层目录数量为 {len(children)}")
    return children[0]


def read(path: pathlib.Path) -> str:
    return path.read_text(encoding="utf-8")


def write(path: pathlib.Path, text: str) -> None:
    path.write_text(text, encoding="utf-8")


def patch_once(text: str, old: str, new: str, label: str) -> str:
    if old not in text:
        fail(f"适配补丁失败（上游页面结构可能变化）：{label}")
    return text.replace(old, new, 1)


def copy_assets(src: pathlib.Path) -> None:
    if DEST.exists():
        shutil.rmtree(DEST)
    DEST.mkdir(parents=True, exist_ok=True)

    for rel in FILES:
        s = src / rel
        if not s.is_file():
            fail(f"缺少文件：{rel}")
        d = DEST / rel
        d.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(s, d)

    for rel in DIRS:
        s = src / rel
        if not s.is_dir():
            fail(f"缺少目录：{rel}")
        shutil.copytree(s, DEST / rel)

    # 图鉴入口改成 ASCII 文件名，规避个别设备的资源路径编码问题。
    shutil.copy2(src / "图鉴.html", DEST / "atlas.html")
    # Markdown 直接作为纯文本阅读，避免 WebView 下载 .md。
    shutil.copy2(src / "档案说明.md", DEST / "about.txt")


def patch_assets() -> None:
    # 落地页：去掉需要联网的 B 站 iframe，改成外链；图鉴入口改为 atlas.html。
    index = read(DEST / "index.html")
    index = patch_once(index, 'href="图鉴.html"', 'href="atlas.html"', "index 图鉴链接")
    index = patch_once(
        index,
        "<title>MCD2 图鉴 + 配装器</title>",
        "<title>MCD2 图鉴 + 配装器（离线版）</title>",
        "index 标题",
    )
    video_card = (
        ' <div class="src" style="margin-top:14px">▶ 视频介绍：'
        f'<a href="https://www.bilibili.com/video/BV1hKYN6JEDk/" '
        'target="_blank" rel="noopener"><b>在 B 站观看（需联网）</b></a></div>'
    )
    index, n = re.subn(
        r'<div class="vwrap">.*?</div>\s*</div>',
        video_card + "</div>",
        index,
        count=1,
        flags=re.S,
    )
    if n != 1:
        fail("适配补丁失败：index 视频区域")
    write(DEST / "index.html", index)

    # 图鉴：说明文档改为 txt；把未打包的大体积原始档案链接指向官网。
    atlas = read(DEST / "atlas.html")
    atlas = patch_once(
        atlas, 'href="档案说明.md"', 'href="about.txt"', "图鉴说明文档链接"
    )
    write(DEST / "atlas.html", atlas)

    for rel in ("atlas.js", "explorers.js"):
        path = DEST / rel
        text = read(path)
        # 这些是体积很大的原始档案/JSON，不随 APK 打包；联网时从官网打开。
        text = text.replace('href="data/raw/', 'href="' + OFFICIAL + "/data/raw/")
        text = text.replace(
            'href="data/catalog.json"', f'href="{OFFICIAL}/data/catalog.json"'
        )
        text = text.replace(
            'href="data/world.json"', f'href="{OFFICIAL}/data/world.json"'
        )
        text = text.replace(
            'href="data/coverage.json"', f'href="{OFFICIAL}/data/coverage.json"'
        )
        write(path, text)

    # 配装器：分享服务只保留绝对地址；增加返回图鉴入口；图标复用根目录图标。
    builder = read(DEST / "builder" / "index.html")
    builder = patch_once(
        builder,
        "const SHARE_APIS=['/api/share','https://share.杯子网.top/api/share'];",
        "const SHARE_APIS=['https://share.杯子网.top/api/share'];",
        "配装器分享服务地址",
    )
    builder = patch_once(
        builder,
        '<div class="wrap">\n  <h1>',
        '<div class="wrap">\n'
        '  <div style="margin:0 0 8px"><a href="../atlas.html" '
        'style="color:#6fd3ff;text-decoration:none;font-size:13px">← 返回图鉴</a></div>\n'
        "  <h1>",
        "配装器返回入口",
    )
    builder = patch_once(builder, ">Demo</span>", ">离线版</span>", "配装器标题")
    builder = patch_once(
        builder,
        "<title>MCD2 配装器 · Demo</title>",
        "<title>MCD2 配装器 · 离线版</title>",
        "配装器页面标题",
    )
    # 分享链接指向官网，而不是 appassets 内部地址
    builder = patch_once(
        builder,
        "const url=location.origin+location.pathname+'?c='+encodeURIComponent(code);",
        "const url='https://mcd2.sfish.net/builder/index.html?c='+encodeURIComponent(code);",
        "配装器分享链接地址",
    )
    # 追加原生「系统分享」按钮及其实现（放在页面作用域内，能直接访问 KEY/S）
    builder = patch_once(
        builder,
        '<button onclick="shareLink()">复制分享链接</button>',
        '<button onclick="shareLink()">复制分享链接</button>'
        '<button onclick="nativeShare()">系统分享</button>',
        "配装器系统分享按钮",
    )
    native_share = """function nativeShare(){
  if(!KEY.some(function(k){ return S[k] && S[k].id; })) return toast('还没装任何装备');
  var url='https://mcd2.sfish.net/builder/index.html?c='+encodeURIComponent(buildCode());
  if(window.AndroidBridge && AndroidBridge.shareText){
    AndroidBridge.shareText(url, 'MCD2 配装分享');
  } else if(navigator.clipboard && navigator.clipboard.writeText){
    navigator.clipboard.writeText(url).then(function(){ toast('✅ 分享链接已复制'); }, function(){ toast(url); });
  } else { toast(url); }
}
"""
    builder = patch_once(
        builder,
        "function loadFromUrl(){",
        native_share + "function loadFromUrl(){",
        "配装器系统分享实现",
    )
    write(DEST / "builder" / "index.html", builder)

    data_js = read(DEST / "builder" / "data.js")
    count = data_js.count('"icon":"icons/')
    if count == 0:
        fail("适配补丁失败：配装器图标路径未找到")
    data_js = data_js.replace('"icon":"icons/', '"icon":"../icons/')
    write(DEST / "builder" / "data.js", data_js)
    print(f"配装器图标路径改写 {count} 处")


def report() -> None:
    total = 0
    files = 0
    for p in DEST.rglob("*"):
        if p.is_file():
            files += 1
            total += p.stat().st_size
    print(f"离线资源就绪：{files} 个文件，{total / 1048576:.1f} MiB -> {DEST}")


def main() -> None:
    download()
    src = extract()
    try:
        copy_assets(src)
        patch_assets()
        report()
    finally:
        shutil.rmtree(src.parent, ignore_errors=True)


if __name__ == "__main__":
    main()
