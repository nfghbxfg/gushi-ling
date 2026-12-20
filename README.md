# 古诗令 · GushiLing

中文古典诗词对答游戏（Android，完全离线）。内置 3,010,711 句诗、词、曲，支持「诗句接龙」「飞花令」「双飞令」三种玩法、人机对战、排行榜、全诗详情与难度分层抽样。

An offline Android game of classical Chinese poetry. It bundles 3,010,711 verse lines and provides three game modes (Relay, Feihua, Shuangfei), human-vs-machine matches, local leaderboards, full-poem viewer and layered sampling difficulty.

---

## 一、特性 / Features

- **三种玩法**：诗句接龙（首尾字相接）、飞花令（单令字）、双飞令（同一句同时含两个令字）。
- **诗库**：3,010,711 句，13,211 位作者，267,532 篇名；五级常见度分层（核心名句 3,718、常见 223,273、一般 222,804、冷门 2,314,893、生僻长尾 246,023）。
- **难度体系**：简单 / 普通 / 挑战。差异体现在识记样本规模、常见字门槛（`char_freq.txt`，10,764 字）、提示强度与次数、保障句数、保底轮次。
- **输入容错**：忽略标点、空格、全半角；繁简与常见异体归一；1~2 字版本差异按异文接受；库外合规句按有效处理。
- **提示**：四级提示（出处与字数 → 首字 → 前三字 → 整句），自完整诗库选取。
- **人机对战**：三种玩法均可观战；双方独立抽样，每步间隔 1.5 秒。
- **全诗详情**：对局中任一句可点按查看标题、作者、朝代与全文（`poems.bin`，341,198 首）。
- **排行榜**：各模式历史最高分与前 5 名，本地 SharedPreferences 存储。
- **自定义令字**：飞花令 1 字、双飞令 2 字，提交时校验诗库覆盖量。
- **零权限、纯离线**：无网络、无存储、无账号。

## 二、构建 / Build

依赖：

- JDK 11+（构建验证环境：OpenJDK 25）
- Android SDK `build-tools` 35+（`aapt2`、`d8`、`zipalign`、`apksigner`）
- `platforms/android-34/android.jar`

```bash
export BUILD_TOOLS=/path/to/android-sdk/build-tools/35.0.0
export ANDROID_JAR=/path/to/android-sdk/platforms/android-34/android.jar
./build.sh          # 产物：dist/GushiLing-v1.5.apk
```

说明：项目不使用 Gradle，采用 aapt2 + javac + d8 + zipalign + apksigner 直接构建。`assets` 中 `.bin` 文件以 `-0 bin` 未压缩方式打包（`poems.bin` 依赖未压缩 asset 的 `AssetFileDescriptor` 定位读取）。build-tools 34 的 `d8` 存在匿名内部类编译缺陷，须使用 35 及以上版本。

### 引擎测试 / Engine tests

```bash
javac --release 11 -encoding UTF-8 -d /tmp/eng \
  engine/src/main/java/com/gushi/game/*.java \
  engine/src/test/java/com/gushi/game/EngineTest.java
java -Xmx1600m -cp /tmp/eng EngineTest \
  app/assets/poemdb.bin app/assets/dual_pairs.txt app/assets/char_freq.txt
```

输出写入 `/tmp/engine_test.md`；最近一次结果见 `docs/engine-test-output.md`（82 项通过，0 项失败）。

### 数据资产重建 / Data assets

```bash
python3 tools/build_poemdb.py  <chinese-poetry 语料目录> app/assets
python3 tools/fix_variants.py  app/assets/poemdb.bin
python3 tools/gen_char_freq.py app/assets/poemdb.bin app/assets/char_freq.txt
python3 tools/build_poems.py   <chinese-poetry 语料目录> app/assets
python3 tools/build_mini.py    testdata/assets/poemdb.bin
```

## 三、技术架构 / Architecture

```
┌──────────────────────────────────────┐
│ UI 层（Android View，代码构建）       │ MainActivity / HomeScreen / GameScreen
│                                      │ AutoDuelScreen / PoemDetailScreen / InfoScreen
│                                      │ LeaderboardScreen / UiKit
├──────────────────────────────────────┤
│ 引擎层（纯 Java，零 Android 依赖）     │ Session / Sampler / AutoDuel / Normalizer / T2S
├──────────────────────────────────────┤
│ 数据层                                │ PoemDB（poemdb.bin 93 MB + poems.bin 53 MB）
│                                      │ char_freq.txt / dual_pairs.txt
└──────────────────────────────────────┘
```

- **引擎与 UI 分离**：`engine` 模块为纯 Java，可在 JVM 上运行全部规则测试。
- **文本池**：3,010,711 句以 UTF-16BE 字节池 + `int[] off` / `short[] len` 存储，按需构造 `String`。
- **倒排索引**：首字/尾字倒排全量预建；含字索引按需扫描 + LRU（12 字）缓存。
- **全诗索引**：`poems.bin` 按 64 首一块 zlib 压缩，运行时仅常驻 `sentPoem`（约 12 MB）与 8 块 LRU 缓存，通过 `FileChannel` 定位读取、`InflaterInputStream` 解压。
- **并发**：诗库加载、抽样、出句、提示均在后台线程执行，UI 线程仅负责渲染。
- **无第三方 UI 依赖**：不引入 AndroidX / Compose。

## 四、目录结构 / Repository layout

```
app/                    Android 应用（Manifest、资源、Java 源码、assets）
  assets/poemdb.bin     诗库（92,990,595 字节）
  assets/poems.bin      全诗详情索引（53,028,111 字节）
  assets/char_freq.txt  常见字频次表（10,764 字）
  assets/dual_pairs.txt 双飞令双字组合池
engine/                 纯 Java 游戏引擎与自动化测试
tools/                  诗库构建、异体清理、字频统计、全诗索引构建等脚本
docs/                   规则、诗库、测试与限制文档
testdata/               引擎测试用小规模诗库
build.sh                构建脚本
dist/                   构建产物（APK、源码包）
```

## 五、版本 / Versions

| 版本 | versionCode | 主要内容 |
|------|-------------|----------|
| 1.0 | 1 | 三种玩法、3,010,711 句诗库、五级分层抽样、输入容错、四级提示、离线运行 |
| 1.1 | 2 | 索引预热与缓存优化、页面淡入、加载失败重试、后台异常隔离 |
| 1.2 | 3 | 排行榜（各模式最高分与前 5 名）、核心层收紧至 3,718 句、异体尾字修正 |
| 1.3 | 4 | 提示第 4 级、人机对战、常见字频次表与难度联动、自定义令字 |
| 1.4 | 5 | 提示第 4 级改为整句、提示自全库选取、取消回合上限、难度与识记样本重做、异体字清理 |
| 1.5 | 6 | 人机对战样本取难度全量子集且不受常见字约束、各难度保底轮次、全诗详情页、页面回退逻辑 |

各版本技术变更详见 GitHub Releases。

## 六、安装 / Install

- 包名：`com.gushi.app`
- 版本：1.5（versionCode 6）
- 最低系统：Android 5.0（API 21）；目标 SDK 34
- 权限：无
- 签名：测试证书自签名

```bash
adb install -r dist/GushiLing-v1.5.apk
```

首次启动加载诗库与索引，约 1~3 秒。

## 七、文档 / Documentation

- `docs/01-调研与借鉴.md` — 同类产品与语料调研
- `docs/02-规则说明.md` — 玩法与难度规则
- `docs/03-诗库说明.md` — 语料来源、清洗、分层、文件格式
- `docs/04-测试报告.md` — 测试方法与结果
- `docs/05-已知限制.md` — 已知限制与改进方向
- `docs/engine-test-output.md` — 引擎自动化测试输出

## 八、数据来源与许可 / Credits & License

- 语料：chinese-poetry（MIT License），含《全唐诗》《全宋诗》《全宋词》《元曲》《诗经》《楚辞》等；另含人工补录的汉魏南北朝、明清及蒙学篇目（公有领域）。
- 繁简转换字表：OpenCC（Apache-2.0）。
- 项目代码：见 `LICENSE`。

---

## English Summary

**GushiLing** is an offline Android game built on a 3,010,711-line classical Chinese poetry corpus. It offers three modes — Relay (head-to-tail character chaining), Feihua (single-token lines) and Shuangfei (lines containing two tokens) — with three difficulty tiers driven by a layered corpus (five frequency tiers), a character-frequency table, per-difficulty memorized samples and a guaranteed-round fallback. Additional features include four-level hints drawn from the full corpus, human-vs-machine matches with independent sampling per side, local leaderboards, custom tokens, a full-poem viewer backed by a block-compressed index (`poems.bin`, 341,198 poems), and input tolerance for punctuation, traditional/variant forms and minor textual variants.

The engine is pure Java with no Android dependencies and is covered by 82 automated JVM tests. The UI is built directly on Android framework views without AndroidX or Compose. The app is built without Gradle using `aapt2`, `javac`, `d8`, `zipalign` and `apksigner` (see `build.sh`), targets SDK 34 and supports API 21+.

Corpus source: chinese-poetry (MIT). Traditional-to-simplified mapping: OpenCC (Apache-2.0). See `docs/` for the full specification (in Chinese).
