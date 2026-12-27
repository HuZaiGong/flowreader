# CLAUDE.md（中文版）

本文件是 [CLAUDE.md](CLAUDE.md) 的中文对照版，为 Claude Code (claude.ai/code) 在本仓库工作时提供指引。两份内容保持同步；当文档与源码冲突时，一律以源码为准。

仓库语言约定：文档与用户可见字符串用中文，代码与标识符用英文。

FlowReader（心流阅读）是离线优先的 Android 电子书阅读器：Jetpack Compose + Material 3、Clean Architecture + MVVM，没有账号层。支持 EPUB / TXT / PDF / Markdown / FB2 / MOBI / 漫画（CBZ 与图片 ZIP）。唯一的网络代码是局域网 OPDS 客户端与局域网备份传输，两者都自行校验对端地址；除此之外不联网。

`AGENTS.md` 与 `AGENTS_CN.md` 保存了更长的阅读器与 Compose 行为陷阱清单，请与本文件一并阅读。

## 命令

工具链：JDK 17、Android SDK 35（compileSdk/targetSdk 35，minSdk 26）、AGP 8.6.0、Kotlin 2.1.0、Compose BOM 2024.12.01、Hilt 2.55、Room 2.6.1、Roborazzi 1.40、Robolectric 4.14.1。wrapper 从腾讯云镜像拉取 Gradle 9.6.1，因此 wrapper 下载失败通常是镜像问题，而不是项目问题。

```bash
./gradlew assembleDebug            # 开发包
./gradlew assembleRelease          # R8 全模式压缩 + 资源裁剪；存在 keystore.properties 时用正式签名，否则回退到 debug 签名
./gradlew testDebugUnitTest        # 全部 JVM 单元测试
./gradlew verifyKotlinStyle        # ktlint（不含 :app）+ 全仓空白字符门禁
./gradlew coverageSummary          # 测试广度文件比，须保持 >= 40%
./gradlew :app:koverVerifyDebug    # 聚合 debug 行覆盖率门禁（>= 20%，当前约 20.9%）
./gradlew verifyRoborazziDebug     # 截图回归门禁（8 张金样）
./gradlew recordRoborazziDebug     # 有意的视觉改动后重录基准图
./gradlew performanceBaseline      # debug+release APK 体积门禁（256KB 容差；仅 -PupdatePerformanceBaseline 才重写基线）
./gradlew :app:connectedDebugAndroidTest  # 在已连接的模拟器/真机上运行仪器测试（CI 为 android-emulator.yml）
./gradlew clean                    # KSP/生成产物状态看起来异常时
```

单个测试类，或单个模块的测试：

```bash
./gradlew :app:testDebugUnitTest --tests com.flowreader.app.util.BookParserTest
./gradlew :domain:testDebugUnitTest
```

## CI 与发布自动化

`ci.yml` 在 `main`/`dev` 分支 push 及向 `main` 提 PR 时触发；`android-emulator.yml` 另在 `dev`/`main` push、面向 `main` 的 PR 与手动 `workflow_dispatch` 时触发。

- `ci.yml` 按此顺序执行：`verifyKotlinStyle` → `testDebugUnitTest` → `coverageSummary` → `:app:koverVerifyDebug` → `assembleDebug` → `verifyRoborazziDebug` → `performanceBaseline`。
- `android-emulator.yml` 在 GitHub 托管 `ubuntu-latest`（带 `/dev/kvm`）的 API 35 x86_64 AOSP 模拟器上执行 `:app:connectedDebugAndroidTest` 与 `.github/scripts/android-smoke.sh`（安装 debug APK、冷启动 `MainActivity`、检查进程／前台 Activity／无 FATAL 或 ANR、截图），上传测试报告、logcat 与截图 artifact。覆盖 AOSP 平台行为，ARM64/OEM 真机仍需发布前验收。
- `build.yml` 对 PR 只构建 debug APK；`release` job 只在 `v*` 标签推送或手动 `workflow_dispatch`（可选 `publish` 输入）时运行：校验标签等于 `v<versionName>`，从仓库 Secrets 临时还原发布密钥库并写入 `keystore.properties`，用 `apksigner` 拒绝 `CN=Android Debug` 并对 `release-cert.sha256`／`RELEASE_CERT_SHA256` 校验证书指纹，同时在发布正文与附件中给出 APK SHA-256。`main` 分支受仓库 ruleset 保护，要求 `verify`、`build`、`emulator` 检查并通过 PR 合入，禁止 force-push 与删除。`versionCode` 规则是 `主*100 + 次*10 + 修订`（5640 = 56.4.0）；升版本必须同步 `app/build.gradle.kts` 的 `versionName`/`versionCode` 与 `CHANGELOG.md` 的 `## [vX.Y.Z]` 标题。

未真正运行过 Gradle 任务前，不要声称检查已通过。

## 容易踩的验证门禁

- **ktlint 跳过 `:app`。** 根 `build.gradle.kts` 的 `subprojects` 块对除 `:app` 以外的每个模块启用 ktlint。`:app` 模块的 Kotlin 只受 `verifyKotlinStyle` 内那道空白字符门禁约束——仓库里任何 `.kt`/`.kts` 文件出现 Tab 或行尾空格，都会让整个构建失败。`.editorconfig` 规定：4 空格缩进、LF 换行、140 字符行宽、`android_studio` ktlint 风格。

- **`coverageSummary` 是文件数量比，不是行覆盖率。** 分子：`app`/`core`/`feature:*`/`domain` 四个测试源集里的测试文件。分母：app 的 `data/repository/*Repository*.kt` + app 的 `ui/screens/**/*ViewModel.kt` + feature 的 `*ViewModel.kt` + **`:core` 的全部主源文件** + `domain/repository/*.kt` + `domain/model/*.kt`。当前 72/72 = 100.0%（31 个 app + 18 个 core + 4 个 feature + 19 个 domain 测试）。该口径只统计 `src/test`；`app/src/androidTest` 另有 4 个仪器测试类与共享 `InstrumentedTestGraph` 辅助（`AppLaunchInstrumentedTest`、`ImportAndReadInstrumentedTest`、`RepositoryAndBackupInstrumentedTest`、`FullTextSearchInstrumentedTest`），由 `android-emulator.yml` 执行。注意 `AppShellViewModel` 在 `ui/` 而非 `ui/screens/`，不在分母里；`:feature:*` 的 main 源文件也不在分母里，只有它们的测试计入分子。仅仅新增一个 `:core` 文件、一个 domain 模型或一个 ViewModel 而不配上对应测试，就足以让构建失败。另由 `:app:koverVerifyDebug` 执行 **20% 聚合 debug 行覆盖率门禁**（Kover 0.9.11，当前约 20.9%，同样只统计 `src/test`）。

- **基准截图已入库。** Roborazzi 1.40 + Robolectric 跑在 JVM 上（不需要模拟器）；8 张基准图在 `app/src/test/snapshots/`：原有 `library_shelf_light.png`、`library_skeleton_dark.png`，以及 `AppShellScreenshotTest` 录制的 `library_shell_light.png`、`library_shell_dark.png`、`library_shell_large_font.png`、`library_shell_rtl.png`、`settings_shell_light.png`、`tablet_navigation_rail_light.png`（覆盖浅/深色外壳、2 倍字体、RTL、设置页与 840dp 平板导航栏，并注入系统栏 inset）。截图 API 是 `captureRoboImage(filePath = "src/test/snapshots/<name>.png") { content }` 搭配 `@GraphicsMode(NATIVE)`——1.40 已经没有 `RoborazziRule` 了。插件只在 `:app` 启用。任何有意的视觉改动都需要跑 `recordRoborazziDebug` 并提交新的 PNG；布局/inset 仍须由 `ShellWindowInsetsTest` 这类实测断言把守。

- **`performanceBaseline` 现在是真门禁。** 它构建 debug + release 两个包，与 `baseline/apk-size.properties`（debug 27810KB / release 11118KB）对比，任一方增长超过 256KB 即令构建失败；它**只在显式传入 `-PupdatePerformanceBaseline` 时才回写基线**（平时本地运行不再产生 diff）。若增长确属预期，运行 `./gradlew clean performanceBaseline -PupdatePerformanceBaseline` 并提交基线。**不要拿增量构建出来的 APK 判断体积回归**，AGP 的增量打包会留下条目间空洞，曾把 8KB 的真实差异放大成 1063KB 的假增长。要判断就先 `clean`。

## 模块划分与当前实况

模块：`:app`、`:core`、`:data`、`:domain`、`:feature:library`、`:feature:reader`。

允许的依赖方向：`feature:* → core/domain`、`data → core/domain`、`app → core/data/domain/feature:*`。feature 不得依赖 `:app`；`:data` 不得依赖 feature；`:domain` 保持不引入 app/Room/Compose/Hilt。

`:feature:*` 的抽取仍在进行中，而且进度并不均匀：

- `:domain` — `domain/model/` 下 12 个模型文件，`domain/repository/` 下 10 个仓库接口（接口一文件一个）。有几个模型文件里装了不止一个类型：`Chapter`、`PageMode`、`GestureSettings`、`AppThemeMode`、`ColorSource`、`ReaderPaletteId`、`ReaderFontFamily` 都寄居在其他文件中（前六个都在 `ReadingSettings.kt` 里）。**没有** `usecase/` 包——业务逻辑刻意放在 ViewModel 里。

- `:core` — 30 个 Kotlin 文件：设计系统，加上所有值得写单测的、不依赖 Compose 的工具。包含 `designsystem/token/`、`designsystem/theme/`（`FlowTheme`、`FlowLocale`）、`designsystem/component/`（`BookCover`、`FlowScaffold`、`FlowTopBar`、`FlowStateHost`、`SkeletonBox`、`FlowComponentPreviews`）、`designsystem/reader/`（18 套 `ReaderPalette`、`ReaderMetrics`、`ReaderTypography`），以及 `core/util/`（`ColorContrast`、`ColorSpaces`、`SeedColorScheme`、`ColorWheelMath`、`ReaderBackgroundImage`、`CoverArt`、`FlowFormatters`、`ReaderBehavior`、`ReaderCustomTheme`、`ReadingProgress`、`AnnotationExporter`、`ShelfExporter`、`CjkTokenizer`、`SearchHistory`、`SqlLike`）。`core/util/` 与 `ReaderMetrics` 刻意与 Compose 解耦。`:core` 自带 `strings.xml`，并且**确实**通过 `api(...)` 暴露了 Coil，好让 `BookCover` 自洽可用；它不含 Hilt、Room 与导航。

  `:core` 那 9 条字符串是加载／空／错误状态与几个无障碍描述，会直接显示给用户，所以**它的 locale 必须与 `:app` 的 9 种语言保持一致**。v56.6.2 之前 `:core` 只有 `values-en/ja/ko`，于是德、西、法、葡、俄五种语言下所有加载态和错误态都显示中文——`:app` 在 v56 扩到 9 种语言时没有一并扩 `:core`。往 `:core` 加字符串时，9 个 locale 目录一起加。

- `:feature:reader` — v54 抽出的阅读器纯逻辑：`ChapterPaginator`、`ReaderProgressEngine`、`ReaderSessionTracker`、`ReaderPositionUnit`，各自配有 JVM 测试。注意这个模块用的是 `com.flowreader.feature.reader` 包名，与其余所有模块都不同。

- `:feature:library` — 仍然是一个参与编译与 lint 的空占位模块，没有源文件。

- `:data` — 只有 Room：`data/local/` 下的 `AppDatabase` + 7 个 DAO + 8 个实体。8 个实体分布在 7 个文件里（`ReadingListEntity.kt` 同时装了 `ReadingListEntity` 与 `ReadingListItemEntity`，外加 `ReadingListWithCount` / `ReadingListBookRow` 两个投影类）。

- `:app` — 组装根：`MainActivity`、`FlowReaderApplication`、`ui/Navigation.kt`、`ui/FlowReaderApp.kt`、`ui/AppShellViewModel.kt`、`di/AppModule.kt`、`ui/screens/` 下 10 个屏幕包、`util/`（各类解析器、`CacheManager`、`FullTextSearch`、`MemoryManager`、`TtsManager`、`OpdsClient`、`LanTransfer*`、`ShareCardGenerator`、`ZipImporter`、`BookLoader`）、`widget/`、`provider/`，以及 `data/repository/` 里的 **全部 10 个仓库实现**。

注意命名空间与包名不一致：模块 namespace 是 `com.flowreader.core` / `.domain` / `.data`，但源码包名是 `com.flowreader.app.*`。新文件请沿用 `com.flowreader.app.*`（`:feature:reader` 除外）。

向 `:feature:*` 迁移代码时记住：那些模块只声明了 Compose UI + Material3（外加 `:core`/`:domain`）。Hilt、Room、导航、lifecycle 与 Coil 都声明在 `:app`，需要显式补上。

## 数据流

`Composable → ViewModel → domain 仓库接口 → data 仓库实现 → Room DAO / DataStore`。

每个 `ui/screens/<screen>/` 目录内，`*Screen.kt` 与 `*ViewModel.kt` 成对出现。每个 ViewModel 都以一个私有 `MutableStateFlow` 作为支撑，对外暴露不可变的 `StateFlow<XxxUiState>`。错误处理使用 Kotlin 内置的 `Result`；旧的自定义 `AppException`/`Result` 封装已经删除。

所有 Hilt 装配集中在一个文件里，即 `app/src/main/java/com/flowreader/app/di/AppModule.kt`：`DatabaseModule` 构建 `AppDatabase`、注册迁移，并逐个 `@Provides` 全部 7 个 DAO；`RepositoryModule` 用 `@Binds` 把全部 10 个实现绑定到各自接口。新增一个仓库意味着四件事：`domain/repository/` 里的接口、`app/data/repository/` 里的实现、一条 `@Binds` 条目，以及一个测试（否则覆盖率门禁会挂）。有两个实现文件是以接口而非实现命名的——`BackupRepository.kt` 里装的是 `BackupRepositoryImpl`，`SettingsRepository.kt` 里装的是 `SettingsRepositoryImpl`。

### 三套彼此独立的持久化

1. **Room**（`flowreader_db`）— `AppDatabase` 是**第 7 版**，8 个实体，`exportSchema = true`；导出的 schema 在 `data/schemas/com.flowreader.app.data.local.AppDatabase/`（有 4、6、7，没有 5.json）。`MIGRATION_4_5`（新增 `books.tags`）、`MIGRATION_5_6`（书签 `(bookId, chapterIndex, position)` 索引）与 `MIGRATION_6_7`（v53 的书单及其条目）全部在 `DatabaseModule` 中注册。刻意**不使用** `fallbackToDestructiveMigration()`——任何表结构变更都必须手写迁移。`app/build.gradle.kts` 里仍然把 `room.schemaLocation` 设成 `$projectDir/schemas`，但该目录并不存在，而且自 `AppDatabase` 迁到 `:data` 之后也不再有任何东西生成到那里。`BackupRepositoryImpl.importData()` 使用 `database.withTransaction`——请保持备份导入的原子性。

2. **第二个裸 SQLite 数据库**（`flowreader_fts.db`）由 `util/FullTextSearch.kt` 通过 `openOrCreateDatabase` 管理：一张 **FTS4** 虚拟表（`book_content_fts`）影随一张 `book_content` 表，完全在 Room 之外，同时支撑书内搜索（`ReaderViewModel` 注入 `FullTextSearch` 仅作查询）与全局搜索。**必须保持 FTS4，不得回退 FTS5**：Android 自带 SQLite（以及 Robolectric 的 AOSP SQLite）未编译 `SQLITE_ENABLE_FTS5`，`CREATE VIRTUAL TABLE ... USING fts5` 在真机上抛 `no such module: fts5`，而 `sqlite-jdbc` 自带 FTS5 令 JVM 测试虚绿（此即 v56.8 真机搜索全灭的根因）。进入索引的文本并非原文，而是 `CjkTokenizer`（`:core`）对原文 `fold()`（仅保留字母数字并转小写）后切出的重叠二元组；写入与查询共用同一路径，查询以 FTS4 短语匹配；单字查询使用引号内前缀 `"x*"`（FTS4 不接受 `"x"*`）。原文与 id 列均以 `notindexed=` 声明，仅 `title_indexed` / `content_indexed` 参与索引；`CjkTokenizer.isSearchableQuery()` 是两处搜索界面共用的查询闸门。`PRAGMA user_version` 记录索引 schema 版本（当前 `SCHEMA_VERSION = 3`，即 FTS4 迁移），版本不符即丢弃重建；`indexed_books` 保存每书完成标记（最后写入，以便中断续跑）。索引生命周期统一由 `SearchRepository` 管理：`requestIndexMaintenance()` / `searchChapters()` 只请求维护、不等待完成，`awaitIndexReady()` 等待汇合，`jobMutex` 折叠并发调用，维护任务运行于 `@ApplicationScope`（绝不得用 `viewModelScope`）；`indexBook(bookId, force = false)` 是阅读器等入口的按需索引入口（跳过漫画），`rebuildIndex()` 供显式重建，`removeBookFromIndex()` / `FullTextSearch.deleteBooks()` 负责失效，`indexProgress` 供搜索界面提示进度。备份恢复在 Room 事务提交后调用 `FullTextSearch.deleteBooks()`。索引改动由 `FullTextSearch.withIndexLock()` 串行化——锁自 v56.4.3 起挂在共享对象上，且**不可重入**：每个入口只取一次锁，`rebuildIndex()` 与维护任务在持锁后调用 `indexBookLocked()`；`deleteBooks()` 自行取锁，调用方不得持锁。`indexChapter()` 必须用同一事务内的 DELETE 后 INSERT 重写章节，不得改用 `INSERT OR REPLACE`。FTS4 没有 `'delete'` 命令，删除/更新触发器须为 `BEFORE DELETE` / `BEFORE UPDATE`，在内容行仍可读时执行 `DELETE FROM book_content_fts WHERE docid = old.id`；FTS4 也无 `rank` 列，查询按 `ORDER BY rowid` 排序。另外，书内查询比较 `book_id` 必须走 `CAST(? AS INTEGER)`——FTS4 列没有类型亲和性，裸的 `book_id = ?` 会静默恒为假。测试方面：`FullTextSearchEngineTest` 以 `sqlite-jdbc` 对真实 FTS4 构建执行交付的 DDL/SQL，`FullTextSearchAndroidSqliteTest` 在 Robolectric 加载的 AOSP SQLite 上端到端运行同一 DDL/SQL（可捕获平台缺少虚拟表模块），`FullTextSearchQueryTest` 校验 SQL 形状。`BookDao.searchBooks` / `getBooksByTag` 的 `LIKE` 参数经 `SqlLike.escape()` 转义并声明 `ESCAPE '\'`；搜索历史由 `SearchHistory` 转义编解码。不要试图把它并入 `AppDatabase`。

3. **DataStore Preferences**（`settings`）— `SettingsRepositoryImpl` 独占 `Context.dataStore` 扩展与所有偏好键。`reader_theme` 这个键被复用为存放 `ReaderPaletteId`，旧的 `LIGHT`/`DARK` 值在 `ReaderPaletteId.fromStoredName` 中完成迁移。阅读设置从来没有进过 Room，所以阅读偏好的改动永远不需要数据库迁移。

`util/CacheManager.kt` 是唯一的章节内容/元数据/封面缓存。它的容量取自 `MemoryManager.getRecommendedCacheSize()`，每 50 次访问采样一次命中率，据此在 2–12 之间自适应每本书的章节容量，在中度内存回收时淘汰最少使用的书，并实现了 `ComponentCallbacks2`。`ChapterRepositoryImpl` 的章节读取全部走它——不要再加第二个章节缓存。

## 导航外壳

路由是 `ui/Navigation.kt` 中的 sealed class `Screen`，共 10 条：`library`、`stats`、`settings`、`wheel`、`notes`、`reading_lists`、`opds`、`search?query={query}`、`book_detail/{bookId}`、`reader/{bookId}?chapterIndex={chapterIndex}`。每个 `Screen` 持有的是 `@StringRes` 整型资源 ID，而不是 `String`——写死的 `String` 会在首次组合时固化，语言切换后不会更新。跳转请用 `createRoute(...)` 辅助函数；`Screen.Reader.createRoute(bookId, chapterIndex = -1)` 省略 `chapterIndex` 表示「续读」，传非负值则直达该章。

主题在 NavHost 层由 `:core` 的 `FlowTheme` 统一应用一次（`AppThemeMode` LIGHT/DARK/FOLLOW_SYSTEM × `ColorSource` BRAND/DYNAMIC/CUSTOM）——不要给单个屏幕再包一层主题。三种来源读的是 `AppSettings` 的三个不同字段：BRAND 读 `colorPreset`（12 个 `AppColorPreset` 之一），CUSTOM 读 `customSeedArgb`，DYNAMIC 两者都不读。底部标签只有书库 / 统计 / 设置；转盘、笔记、书单与 OPDS 都是从书库顶栏进入的次级页面。v55 起外壳是自适应的：宽度 ≥ 600dp 时把底栏换成手写的导航栏（navigation rail），因为 `NavigationSuiteScaffold` 需要 Material3 1.4，而后者又需要 Compose 1.9+。

窗口 inset 的契约只在 `FlowShellScaffold` 一处：外壳设 `contentWindowInsets = WindowInsets(0,0,0,0)` **并**加 `.consumeWindowInsets(paddingValues)`，因为 `Modifier.padding()` 只应用 inset 而不消费它，否则 9 个嵌套页面会把状态栏 inset 再加一遍（112dp 而非 88dp）。同理，接受 `modifier` 的包装组件必须在**每个**分支上都应用它——`FlowStateHost` 的成功分支曾是裸的 `content()`，导致页面一有数据就顶穿到 `TopAppBar` 底下。

## 阅读器与性能约束

- **阅读器控制栏自动隐藏（issue #9）**：进入阅读器先短暂显示 3 秒，随后自动收起；正文开始滚动、翻页或切章时立即隐藏；点击屏幕中间（`TOGGLE_CONTROLS`）或 TalkBack 自定义操作可随时切换。章节列表、设置、搜索、书签、标注、分享对话框、溢出菜单或进度条拖动期间暂停计时，关闭或松手后重新计满 3 秒。逻辑位于 `ReaderScreen` 的 `ReaderControlsAutoHideEffect`，由 `ReaderAutoHideTest` 把守；不得以默认 `showControls = false` 代替。
- **PAGED 模式章节边界自动续章（v56.8）**：点击末页右侧或滑过末页进入下一章，点击首页左侧或滑过首页回到上一章；判定为纯函数并有单测的 `PagedChapterTransition.kt`（`pagedForwardTurn()` / `pagedBackwardTurn()`）。`PagedReader` 仅在该侧确有相邻章节时添加边缘哨兵页；`currentPage` 观察**必须忽略哨兵页**（`contentPage !in pages.indices`），否则会把边界页码写回 `currentPosition` 并触发位置回滚效果，在分页器停稳前将其从哨兵页拉回。
- **PAGED 图片块**：`PagedReader` 将 `[IMG:path]` 标为 `Block.isImage`；`ChapterPaginator` 度量回调含 `isImage`，图片块为原子块不得按字符拆分，高于页面时独占一页；`PagedReader` 以共享 `ReaderImage` 按有界高度渲染，绝不得将标记当普通文字显示。
- **阅读器高频路径不得逐帧重组或写 `uiState`**：`ReaderContent` 以 `snapshotFlow` 收集 `scrollState.value`（绝不在组合中读取）；进度滑块隔离在独立 `ReaderProgressPanel` 重组作用域；页面模式的章节比例来自 `ReaderViewModel.chapterFractionState`（`StateFlow`，普通字段无法驱动 `derivedStateOf`）；`updatePosition()` 按 250ms UI 节拍发布 `currentPosition`，速度预测每 1.5 秒刷新。
- **阅读手势指南与应用使用指南（v56.8）**：`GestureGuideDialog`（阅读器溢出菜单与“设置 → 阅读偏好”）按当前 `GestureSettings` 展示手势；动作名称须经 `gestureActionLabel()` 本地化，不得使用冻结的中文字面量 `GestureAction.displayName`；指南打开时暂停控制栏自动隐藏。`UsageGuideDialog` 由 `LibraryViewModel` 通过 `onboarding_completed` 标记在首次启动展示一次（关闭即写入），可从书架溢出菜单与“设置 → 帮助”重新打开。
- `WheelViewModel.spin()` 是普通函数，内部自己启动协程；不要把它当挂起函数从 `LaunchedEffect` 里调。转盘动画用 `System.nanoTime()` 加 `delay(16L)`——保持基于实际流逝时间的动画，不要改成固定步长循环。`WheelScreen` 用 `derivedStateOf` 把 `error`/`result` 隔离开，`WheelSpinner` 通过 `rotationProvider` 在 `graphicsLayer` 中读取旋转角，好让 60 FPS 的 `rotationAngle` 更新不会重组无关 UI。
- `SettingsRepositoryImpl.appSettings` 以 `distinctUntilChanged()` 折叠未变化的投影（小组件快照与搜索历史共用该 DataStore 文件）；`AppShellViewModel.appSettings` 仅在主题/配色/语言字段变化时发射，避免阅读设置或提醒写入重组导航根。`BookCover` 按 context/路径记忆 `ImageRequest`，`ReaderBackground` 按路径记忆文件检查。

## 安全硬约束（摘要）

完整清单在 `AGENTS_CN.md` 的「安全考量」一节，这里只列最容易被改坏的几条：

- **外部传入的文件名是攻击者可控输入。** 一律过 `ImportFileName.sanitize()` + `resolveWithin()`，且**只由调用方解析一次**（重复查询 `ContentResolver` 会引入 TOCTOU）。注意 `sanitize()` 刻意保留 Unicode，而 `BookParser.sanitizeFileName()` 是纯 ASCII 的、只给漫画目录名用——拿去处理书名会把 `三体.epub` 变成 `_.epub`。
- **读取攻击者提供的字节一律走上限**：`copyCapped`（超限 -1）/ `readCappedBytes` / `readCappedText`（超限 null）。裸 `copyTo()`/`readText()` 就是 bug。上限：整包 256MB、整文档 128MB、单图 24MB、EPUB 单章 16MB、EPUB 结构性元数据 4MB；EPUB 另限图片总计 256MB / 1,000 张、章节文本总计 128MB / 20,000 章、归档条目 50,000。`copyCapped` 按契约不删残留文件，由各调用方删。
- **局域网边界要在每个发起请求的调用点各自落实**，不能指望 OPDS 客户端代劳：全应用只有一项 `INTERNET` 权限，它是为局域网存在的。`LanTransferClient` 曾只校验 `http://` 前缀，于是一个公网链接就能把 200MB 内容拉下来交给会整体覆盖书库的备份导入器。
- **导出的 ContentProvider 自 v56.6.2 起有权限门禁**：`READ_LIBRARY`（`dangerous`）+ `WRITE_LIBRARY`（`signature`）。这道检查在 Android 框架侧执行，单测覆盖不到，manifest 属性本身就是执行点；那 4 条文案必须 9 种语言齐全，因为会出现在系统授权对话框里。
- **判断「密钥是否已提交」要看 `git ls-files -v` 和全历史扫描，不能读工作区文件**——根目录 `providers.yaml` 被标了 `skip-worktree`，工作区内容与 HEAD 不同而 `git status` 永远干净。另一条推论：论证「某个值不是密钥」不需要引用那个值。
- **release 签名要在产物上验证**（`apksigner verify --print-certs`），并且先比 APK 与 `keystore.properties` 的时间戳——旧产物验证出 debug 签名，现象跟修复没生效一样。发布工作流从 GitHub Secrets（`RELEASE_KEYSTORE_BASE64`、`RELEASE_KEYSTORE_PASSWORD`、`RELEASE_KEY_ALIAS`、`RELEASE_KEY_PASSWORD`）临时还原密钥库，并把 `release-cert.sha256`（或 `RELEASE_CERT_SHA256` 变量）作为产物证书指纹的校验基准；密钥库与密码绝不进入仓库或工作流文件。新生成的生产密钥在仓库外单独备份；在它之前发布的 v56.8 APK 曾为 debug 签名，旧用户需卸载后重装正式签名版本。

## 文档现状（v56.8 核对）

以下文档已按 v56.8 源码逐项核对并同步：`AGENTS.md` 的覆盖率与 `:feature:*` 描述、README 的版本号／覆盖率／搜索说明、ROADMAP 的版本戳与搜索整改记录、CLAUDE 两份镜像的 FTS 架构与测试分布。当前状态：

- `AGENTS.md` / `AGENTS_CN.md` —— 结构与行为陷阱的权威。`AGENTS.md` 按用户约定以中文官场官话书写，为结构与行为陷阱之权威；`AGENTS_CN.md` 为常规中文对照（v56.6.2 重写，v56.8 同步）。
- `README.md` / `README_EN.md` —— v56.6.1 重写为面向读者的散文，并已同步至 v56.8（版本、覆盖率、搜索行为、持久化说明与安全边界）；两份必须互相同步。
- `ROADMAP.md` —— 已更新到 v56.8，含「否决清单」、待决事项、v56.6.3 搜索整改记录与流程债。
- `ARCHITECTURE.md` —— 当前 v56.8 的模块地图、依赖方向、持久化边界（含 FTS 索引生命周期）、导航外壳与测试门禁；它描述现状，不承载未来迁移计划。
- `CHANGELOG.md` —— 最新条目 v56.8。
- `docs/page_turn_evaluation.md` —— v56 评估，结论为仿真翻页不实现且不得获得 UI 入口。
- `docs/search_fix_plan.md` —— v56.6.3 搜索整改的分析与方案记录，已实施归档。
- `V56.5.0_PLAN.md` —— v56.5.0 计划之已实施归档；`UI_REFACTOR_PLAN.md` 为 v52 时期迁移计划。

**镜像维护规则：** `CLAUDE.md` / `CLAUDE_CN.md` 互为镜像，英文版为事实基准；`AGENTS.md`（中文官场官话版）为结构与行为陷阱之权威，`AGENTS_CN.md` 为常规中文对照。改了技术事实，须在同一提交同步对应镜像；若无法维护镜像，应删除镜像而不是保留「中间状态」，那比没有镜像更容易误导人。
