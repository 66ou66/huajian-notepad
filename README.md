# 花笺便签（Huajian Notepad）

在开源项目 [花笺 Floral Notepaper](https://github.com/Achilng/floral-notepaper)（Tauri 2 + React + Rust，MIT）基础上改造的极简便签：
**每写完一条按 `Shift+Enter`，这条右侧就自动盖上当前时间（灰色、右对齐，`YYYY-MM-DD HH:mm`）；回车只在当前条里换行。**
包含 **Windows 桌面版** 和 **原生 Android 版**。

> 灵感来源：给思源笔记装的自动时间戳插件（每条记录右侧显示时间）。思源是笔记软件，日常随手记太重，于是把它做成了便签。

## 特性

### Windows 桌面版（`desktop/`）
- 条目化编辑器：一行/一段一条，右侧灰色右对齐时间戳 `YYYY-MM-DD HH:mm`
- `Shift+Enter`：结束当前条 → 盖上当前时间（已有时间的不变）→ 新起一条；空条目不盖时间
- `Enter`：小窗里在光标处换行并立即保存（保存换行后的最新内容）；主窗口编辑器仍保持换行
- 已盖过时间的条目之后改字，时间保持不变；点/方向键可在条目间移动，空草稿行退格可删除
- 界面精简：
  - 去掉独立的「标题（可选）」输入框，**正文第一行自动作为笔记标题**
  - 顶栏整条默认隐藏，鼠标移到顶部区域才显示（无动画直接显隐）；隐藏栏里是加号（新建）、文件夹（打开）、钉住、最小化、关闭
  - 底栏保留「字数 · 状态 / 清空 / 保存」
- 默认深色主题，设置里可切换 浅色 / 跟随系统
- 保留花笺原有能力：多窗口小窗、`Ctrl+Space` 快捷便签、托盘、置顶磁贴、笔记分类/搜索、Markdown 预览、自动保存
- 启动方式（本机自用部署）：
  - 大窗口：`floral-notepaper.exe`（主界面：笔记列表 + 编辑/预览）
  - 小窗口：`floral-notepaper.exe --quick`（不显示主窗口，直接弹出快捷便签小窗并加载「上次编辑的那篇笔记」）
- 数据：笔记仍是普通 `.md` 文件，每条的时间存 `metadata.json` 的 `note.entries`；旧笔记打开自动按空行拆成条目

### Android 版（`android/`）
- 原生 Java，无 AndroidX / Gradle / 第三方依赖，APK 约 190 KB
- 配色纯黑白灰（黑底白字灰辅助），无绿色强调
- 笔记列表：
  - 顶栏左侧「分类▸（全部 / 今天 / 近7天 / 本月）+ N篇笔记」，右侧「眼睛开关 + 搜索 + 排序」
  - 眼睛开关：一键显示/隐藏列表每行右下角的时间，立即生效并记住
  - 搜索：实时按标题和正文过滤；排序 5 项：更新时间 新→旧（默认）/ 旧→新、创建时间 新→旧 / 旧→新、标题 A→Z
  - 每条：加粗标题（首行）+ 灰色摘要（其余行）+ 右下角完整时间 `yyyy-MM-dd HH:mm`；右下角悬浮「+」新建
- 笔记编辑页（纯文本多行编辑器）：顶栏随编辑状态自动切换（无动画）
  - 非编辑：`← | 标题 | 眼睛 | 垃圾桶`（新建页无垃圾桶；点返回直接保存并回列表）
  - 编辑中（点正文或弹出键盘）：`← | 标题 | 撤销 | 重做 | ✓保存`（无眼睛、垃圾桶）
  - 写完一行按回车：该行右下角自动显示灰色时间戳（不进入正文，按行存在 `lineTimes` 字段），回车同时立即保存
  - 第一行不写字直接按回车：首行替换为按回车当天的日期（yyyy-MM-dd）作为标题，光标落到第二行（写了字再回车则正常换行）
  - 输入实时自动保存（防抖 + 切后台立即存）；点 ✓ 保存后提示「已保存」、收起键盘并回到非编辑态（不退出，点正文可继续编辑）；编辑中按系统返回同样保存并收键盘；非编辑态点返回箭头保存回列表
  - 新建首次保存盖上创建时间；之后编辑只刷新 `updateTime`，创建时间不变；保存失败写 `draft.json` 草稿，下次打开自动恢复
- 撤销/重做、删除（弹窗确认）、眼睛开关均可用；数据存 App 私有目录 `entries.json`，不联网、不申请任何权限
- minSdk 23（Android 6.0+），targetSdk 34，当前版本 3.0

## 下载

到 [Releases](../../releases) 页下载：

| 平台 | 文件 |
|---|---|
| Windows x64 | `huajian-notepad-desktop-v1.0.0-windows-x64.exe`（便携版，直接双击运行；需系统自带 WebView2） |
| Android | `huajian-notepad-android-v3.0.apk` |

Android 版传到手机后点开安装（首次需允许「安装未知应用」）。

## 目录结构

```
huajian-notepad/
├── desktop/            # Windows 桌面版（改造自 花笺 Floral Notepaper）
│   ├── src/            # React 前端
│   │   ├── components/EntryEditor.tsx   # 条目化编辑器（核心新增）
│   │   ├── features/notes/entries.ts    # 条目/时间/正文互相转换与 Shift+Enter 逻辑
│   │   └── components/NotePad.tsx / MainWindow.tsx
│   └── src-tauri/      # Rust 后端（条目持久化、--quick 小窗等）
└── android/            # Android 原生版（Java）
    ├── AndroidManifest.xml
    ├── src/com/huajian/notepad/MainActivity.java      # 笔记列表（分类/搜索/排序/眼睛开关/悬浮+）
    ├── src/com/huajian/notepad/EditActivity.java      # 纯文本多行编辑页（撤销重做/行末时间戳/实时保存）
    ├── src/com/huajian/notepad/LineTimeEditText.java  # 行末灰色时间戳绘制
    ├── src/com/huajian/notepad/EntryStore.java        # entries.json 存储 + 草稿 + 行/标题拆分
    ├── src/com/huajian/notepad/NoteRow.java
    ├── res/                                           # 图标（Vector Drawable）+ 黑白主题
    └── build_apk.py    # 不用 Gradle 的手工构建脚本（aapt2 + javac + d8 + zipalign + apksigner）
```

## 构建

### Windows 桌面版

依赖：Node.js 20+/22+、Rust（stable）+ MSVC 工具链、WebView2 Runtime（Win11 自带）。

```bash
cd desktop
npm install
# 前端贡献者数据（可选，离线时脚本会写空数组）
node scripts/fetch-contributors.mjs
# 开发运行
npm run tauri dev
# 正式构建（务必用 Tauri CLI，它会启用 custom-protocol 特性把前端内嵌进 exe）
npx tauri build --no-bundle
# 产物：desktop/src-tauri/target/release/floral-notepaper.exe
```

> **注意**：不要直接 `cargo build --release`。没有 Tauri CLI 传入的 `custom-protocol` 特性时，编出来的 exe 是「开发模式」，只去连 `http://localhost:1420` 加载界面，启动后会显示 localhost 拒绝连接。

### Android 版

依赖：JDK 17+、Android SDK（`platforms;android-34`、`build-tools;34.0.0`）。**不需要 Android Studio / Gradle**。

```bash
export ANDROID_SDK_ROOT=/path/to/android-sdk
export JAVA_HOME=/path/to/jdk
python android/build_apk.py
# 产物：android/dist/huajian-notepad-v3.0.apk
```

脚本流程：`aapt2 compile/link` 资源与 Manifest → `javac --release 11` → `d8` 生成 dex → 合并进 APK → `zipalign` → `apksigner` 用自签调试证书签名（首次自动生成 `build/debug.keystore`）。

## 主要改造点

桌面版相对原版花笺的改动：

- **新增** `src/components/EntryEditor.tsx`：条目化编辑器（每条一个自适应高度的 textarea + 右侧时间列；`Shift+Enter` 盖章并新建条目，`Enter` 换行或换行并保存；处理中文输入法 `isComposing`；上下方向键跨条移动；空草稿退格删除）
- **新增** `src/features/notes/entries.ts`：`NoteEntry {text,time}` 与正文互转、`finishEntryAt()` 纯逻辑、与外部改动对齐
- `src-tauri/src/services/notes.rs`：`NoteEntry` 结构、`NoteMetadata/Note` 增加 `entries` 字段、保存时由条目重新生成 `.md` 正文、读取时若 `.md` 被外部改过则丢弃过期条目
- `src/components/MainWindow.tsx`、`NotePad.tsx`：主窗口和快捷小窗都换用 EntryEditor；小窗关闭先保存
- `src-tauri/src/desktop.rs`、`lib.rs`：`--quick` 启动参数（`notepad-quick` 常驻小窗、加载最近编辑的笔记、`notepad:open-last` 事件、单实例按参数分支）
- `index.html`、`src/App.css`：默认深色主题 + 条目编辑器样式

Android 版为全新原生实现（`MainActivity` + `EditActivity` + `LineTimeEditText` + `EntryStore` 等），不依赖原项目代码，仅复用花笺的图标。

## 已知问题

- 桌面版 `--quick` 小窗在个别操作下可能弹出 `failed to acquire webview reference` 提示（Tauri 2 IPC 层报错，暂未完全定位），主窗口功能不受影响。
- 桌面版为了简洁，编辑器改成了纯文本条目：原花笺的富文本/图片粘贴/格式工具条/分栏滚动同步在编辑区不再可用（预览、分类、搜索等保留）。

## 许可与致谢

- 本项目使用 [MIT License](./LICENSE)。
- 桌面版基于 [花笺 Floral Notepaper](https://github.com/Achilng/floral-notepaper)（MIT，Copyright (c) 2026 Achilng）改造，原项目许可证与第三方声明见 `desktop/LICENSE`、`desktop/THIRD_PARTY_NOTICES.md`。
- 字体 HarmonyOS Sans SC 遵循其原始许可（见 `desktop/src/assets/fonts/LICENSE_Fonts`）。