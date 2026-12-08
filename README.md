# MCD2 图鉴 · 安卓版

把 [saltedfishjun/mcd2](https://github.com/saltedfishjun/mcd2)（《我的世界：地下城 II》图鉴 + BD 配装器）打包成的安卓应用。

网页本身是纯静态站点，因此这里采用 **离线 WebView** 方案：把整套前端资源打包进 APK，无需服务器即可使用；同时补上安卓端应有的体验。

## 功能

- **完全离线**：图鉴、词条、附魔、掉落概率、世界地图、任务、BD 配装器全部内置，断网可用
- **两个入口**：装备图鉴、BD 配装器；配装器页可直接返回图鉴
- **系统返回键**：按网页历史后退，回到入口后再按退出
- **文件导出**：配装 JSON、分享图 PNG、探索进度、装备 CSV、Excel 档案保存到系统「下载」（Android 10+；旧版本保存到应用专属下载目录）
- **剪贴板 / 分享**：复制分享码、分享链接走原生剪贴板；新增「系统分享」按钮
- **分享链接**：指向官网地址，别人点开即可载入配装；本应用也注册了该链接，可直接在应用内打开
- **本地存档**：配装的保存/另存/载入沿用网页的 `localStorage`，升级应用不丢
- **深色主题**：状态栏、导航栏、启动页与站点视觉一致

## 安装

在 [Releases](https://github.com/frlite/mcd2-android/releases) 下载 `MCD2-android-latest.apk` 安装即可。

- 最低 Android 7.0（API 24）
- 首次安装需允许「安装未知来源应用」
- 应用使用固定签名，后续覆盖安装不会丢本地存档

## 构建

本地构建需要 **JDK 17** 与 **Android SDK 34**：

```bash
# 1. 拉取固定版本的上游站点，生成离线资源（需要 Python 3）
python3 scripts/sync_site.py

# 2. 构建
./gradlew assembleRelease
# 产物：app/build/outputs/apk/release/app-release.apk
```

也可以直接推送到 GitHub，由 Actions 自动构建：

- `main` 分支每次推送 → 更新 `latest` Release 并上传 APK
- 推送 `v*` 标签 → 创建对应版本的 Release
- 也可在 Actions 页面手动触发（workflow_dispatch）

构建流程见 [`.github/workflows/android.yml`](.github/workflows/android.yml)。

## 项目结构

```
app/src/main/
├── AndroidManifest.xml
├── java/com/frlite/mcd2/MainActivity.kt   # WebView、下载、剪贴板、分享、返回键
├── assets/www/                             # 构建时生成，不提交到仓库
└── res/                                    # 主题、启动页、图标

scripts/
├── sync_site.py        # 下载固定提交的站点、裁剪资源、做安卓离线适配
└── make_icons.py       # 生成旧版 Android 的 PNG 图标

keystore/mcd2-release.jks  # 本应用专用的公开签名密钥（口令见构建脚本）
```

### 离线资源适配了什么

`sync_site.py` 不是简单复制，还会做这些处理：

- `图鉴.html` → `atlas.html`，避免个别设备对中文资源名的编码问题
- 落地页去掉需要联网的 B 站 iframe，改成外链
- 配装器图标复用根目录 `icons/`，不再重复打包一份
- 配装器分享链接改为 `https://mcd2.sfish.net/builder/index.html?c=…`
- 未打包的大体积原始档案（`data/raw/*`、`catalog.json`、`world.json`）链接改为官网地址
- `档案说明.md` 改名为 `about.txt`，由 WebView 直接阅读

### 更新上游站点

修改 `scripts/sync_site.py` 里的 `COMMIT`（以及 workflow 里的 `MCD2_COMMIT`）为上游新提交，然后重新构建即可。

## 与网页版的关系

本仓库**不修改**上游站点的业务逻辑和美术资源，只做打包与移动端适配。数据、图标、地图版权归原作者与 Mojang / Microsoft 所有。上游项目：

- 站点：<https://mcd2.sfish.net/>
- 源码：<https://github.com/saltedfishjun/mcd2>
- 图鉴数据作者：B 站 UP 主「雨过天也清」

## 签名说明

`keystore/mcd2-release.jks` 是仅用于本粉丝工具自动更新的签名密钥，口令写在 `app/build.gradle.kts` 的默认值里，**不是秘密**。它只保证同一应用的后续版本可以覆盖安装。请勿用它给其他应用签名。

## 免责声明

《我的世界：地下城 II》名称、图标与数据版权归 Mojang / Microsoft 所有。本项目为非官方粉丝工具，仅供个人学习与参考，请勿用于商业用途。
