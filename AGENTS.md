# FlowReader（心流阅读）代理工作须知

FlowReader 系离线优先之 Android 电子书阅读器：Jetpack Compose + Material 3、Clean Architecture + MVVM、Hilt 依赖注入、Room + FTS4。全部数据留存本机——无账号、无统计、无同步。支持 EPUB / TXT / PDF / Markdown / FB2 / MOBI / JPG-PNG-WebP / ZIP / CBZ（只读；DRM 一律拒收）。文档与用户可见文案为中文；代码、标识符与注释为英文。

Gradle 模块：`:app`、`:core`、`:data`、`:domain`、`:feature:library`、`:feature:reader`。包名 `com.flowreader.app`，applicationId `com.flowreader.app`，minSdk 26，compile/target SDK 35，GPL-3.0。当前构建文件版本 `56.8`（versionCode 5680），与 `CHANGELOG.md` 最新发布条目 v56.8 对齐。

## 一、常用指令

- `./gradlew assembleDebug`——开发调试 APK。
- `./gradlew assembleRelease`——R8 全模式压缩 + 资源裁剪。**仓库根目录存在 `keystore.properties`（已被 git 忽略）时使用发布密钥库签名，否则回退至调试密钥**（详见 `app/build.gradle.kts` 的 `signingConfigs`/`buildTypes` 块）。此回退保证无密钥库的 CI 仍能产出可测 `app-release.apk`；唯有持有密钥库的机器构建方得正式签名。
- `./gradlew testDebugUnitTest`——全量 JVM 单测（JUnit 4 + MockK + Robolectric；无需模拟器）。
- `./gradlew :app:testDebugUnitTest --tests <FQCN>`——运行单个测试类（例：`com.flowreader.app.util.BookParserTest`）。
- `./gradlew verifyKotlinStyle`——对**除 `:app` 外**的全部模块执行 ktlint（根 `build.gradle.kts` 的 `subprojects` 块），并对全仓**所有** `.kt`/`.kts` 施加轻量空白字符闸门：凡出现制表符或行尾空白，构建即失败。ktlint 强制执行 140 字符行宽，能在单行放下的签名不得折行。
- `./gradlew recordRoborazziDebug`——于 `app/src/test/snapshots/` 下录制截图金样；`./gradlew verifyRoborazziDebug` 为 CI 闸门。Roborazzi 1.40 + Robolectric 运行于 JVM（`@GraphicsMode(NATIVE)`）；捕获 API 为 `captureRoboImage(filePath = "src/test/snapshots/<name>.png") { content }`——1.40 已无 `RoborazziRule`。现有 8 张金样：`library_shelf_light.png`、`library_skeleton_dark.png`，以及 `AppShellScreenshotTest` 的 `library_shell_light.png`、`library_shell_dark.png`、`library_shell_large_font.png`、`library_shell_rtl.png`、`settings_shell_light.png`、`tablet_navigation_rail_light.png`。
- `./gradlew performanceBaseline`——构建 debug+release，依 `baseline/apk-size.properties` 比对 APK 体积（现为 debug 27810KB / release 11118KB）；任一方超过基线 **256KB** 即令构建失败，且**仅在显式传入 `-PupdatePerformanceBaseline` 时才回写基线**（`./gradlew clean performanceBaseline -PupdatePerformanceBaseline`）。该任务属 CI 环节。**严禁凭增量构建的 APK 判断体积回归**：AGP 增量打包（zipflinger）替换 dex 条目而不重写归档，旧条目会留下空洞；同一会话十余次重建后，debug APK 的条目间填充高达 **1114KB，而干净构建仅 73KB**（`DebugProbesKt.bin` 前单个 933KB 空洞），表面“增长”1063KB，实际仅增 8KB。务必先执行 `clean assembleDebug`，或在一次性 `git worktree` 中作干净构建后再比对。
- `./gradlew coverageSummary`——测试广度文件数量比（详见“测试策略”），下限 40%；现为 **100.0%（72/72 文件）**。
- `./gradlew :app:koverVerifyDebug`——Kover 0.9.11 聚合 `:app`、`:core`、`:data`、`:domain`、`:feature:*` 的 debug 单元测试行覆盖率，下限 20%（当前约 20.9%）；仅统计 `src/test`，不包含 `app/src/androidTest`。
- `./gradlew clean`——生成物/KSP 状态可疑时先行清理。
- `./gradlew :app:connectedDebugAndroidTest`——需已连接的模拟器/真机；CI 由 `android-emulator.yml` 在 API 35 x86_64 模拟器执行，本地无 KVM 时无法运行硬件加速模拟器。
- CI 位于 `.github/workflows/ci.yml`（`main`/`dev` 分支 push 与面向 `main` 的 PR 触发），次序为：`verifyKotlinStyle` → `testDebugUnitTest` → `coverageSummary` → `:app:koverVerifyDebug` → `assembleDebug` → `verifyRoborazziDebug` → `performanceBaseline`。`.github/workflows/build.yml` 对 PR 只构建 debug APK；发布 job 仅在 `v*` 标签推送或手动 `workflow_dispatch`（`publish` 输入）时运行，校验标签与 `versionName` 一致、从 GitHub Secrets 临时还原发布密钥库、用 `apksigner` 对照 `release-cert.sha256` 校验证书指纹，并在发布正文与附件中给出 APK SHA-256。`main` 分支由仓库 ruleset 保护，要求 `verify`、`build`、`emulator` 检查并通过 PR 合入，禁止 force-push 与删除。未实际执行 Gradle 任务、未查阅 CI 结果，不得宣称检查已通过。
- `.github/workflows/android-emulator.yml` 在 GitHub 托管 `ubuntu-latest`（带 `/dev/kvm`）的 API 35 x86_64 AOSP 模拟器上执行 `:app:connectedDebugAndroidTest` 与 `.github/scripts/android-smoke.sh`（安装 debug APK、冷启动 `MainActivity`、校验进程/前台 Activity/无 FATAL 或 ANR、截图），并将测试报告、日志与截图作为 artifact 上传；触发条件为 `dev`/`main` push、面向 `main` 的 PR 及手动 `workflow_dispatch`。仪器测试覆盖启动、`ACTION_VIEW` 导入并进入阅读器、Room 笔记/书签/进度 CRUD、备份导出恢复，以及真实平台 SQLite 的 FTS4 检索。模拟器覆盖 AOSP 行为，ARM64/OEM 真机仍须发布前验收。

## 二、工具链

- 须具备 JDK 17 与 Android SDK 35。
- Gradle Wrapper `9.6.1` 自 `mirrors.cloud.tencent.com` 拉取；Wrapper 或网络故障通常系镜像所致。
- 主要版本：AGP `8.6.0`、Kotlin `2.1.0`、Compose BOM `2024.12.01`、Hilt `2.55`、Room `2.6.1`（KSP）、Kover `0.9.11`、ktlint `12.1.2`、Roborazzi `1.40.0`、Robolectric `4.14.1`、MockK `1.13.16`、coroutines `1.9.0`、Navigation Compose `2.8.5`、Coil `2.7.0`、JSoup `1.18.3`、Readium Kotlin Toolkit `3.1.2`、`desugar_jdk_libs 2.0.4`、`profileinstaller 1.4.1`。
- 已启用 `coreLibraryDesugaring`（`java.time` 在 minSdk 26 可用）。Room schema 导出至 `data/schemas/`（`:app` 中指向 `app/schemas` 的 KSP 参数系遗留，数据库现已归 `:data`）。KSP 输出位于各模块 `build/generated/ksp/`。
- `.editorconfig`：UTF-8、LF、4 空格缩进、`max_line_length = 140`、ktlint `android_studio` 风格、`ktlint_function_naming_ignore_when_annotated_with = Composable`。

## 三、模块与依赖戒律

允许依赖方向：`feature:* → core/domain`、`data → core/domain`、`app → core/data/domain/feature:*`。feature 模块不得依赖 `:app`；`:data` 不得依赖 feature；`:domain` 不得沾染 app/Room/Compose/Hilt。

- `:app`——组装根：Hilt 依赖图、导航壳、全部界面与 ViewModel、仓库实现、解析器（`util/`）、桌面小部件、ContentProvider。多数界面之旧居，正逐步迁往 `:feature:*` 边界。
- `:core`——设计系统与纯函数：`designsystem/token`（`FlowTokens`、`FlowBrandColors`、`FlowColorPresets`、`FlowTypography`）、`designsystem/theme`（`FlowTheme`、`FlowLocale`）、`designsystem/component`（`BookCover`、`FlowScaffold`、`FlowTopBar`、`FlowStateHost`、`SkeletonBox`、`FlowComponentPreviews`）、`designsystem/reader`（`ReaderPalette`、`ReaderTypography`、`ReaderMetrics`）、`core/util`（纯函数：`ReaderBehavior`、`ReaderCustomTheme`、`ColorContrast`、`ColorSpaces`、`SeedColorScheme`、`ColorWheelMath`、`ReaderBackgroundImage`、`ReadingProgress`、`FlowFormatters`、`CoverArt`、`ShelfExporter`、`AnnotationExporter`、`CjkTokenizer`、`SearchHistory`、`SqlLike`）。仅依赖 `:domain`；Coil 作为 `api` 依赖引入，确保 `BookCover` 开箱完整可用。
- `:data`——Room 本地存储：`AppDatabase`、7 个 DAO、8 个实体（`ReadingListItemEntity` 与 `ReadingListEntity` 共用 `ReadingListEntity.kt` 文件）。不沾 Hilt，不沾 Compose。
- `:domain`——模型（`Book`、`ReadingSettings`、`ReadingList`、`ReadingStats` 等）与仓库契约；另有 `ReadingListOrder` 等纯逻辑。仅依赖 coroutines-core。
- `:feature:library`——空的迁移边界（暂无源码）。
- `:feature:reader`——已迁入之阅读逻辑：`ChapterPaginator`、`ReaderProgressEngine`、`ReaderSessionTracker`、`ReaderPositionUnit`（均有单测）。

## 四、总体架构

数据流：`Composable → ViewModel → domain 仓库接口 → data 仓库实现 → Room DAO`。

- 入口：`MainActivity.kt`（亦负责解析 `ACTION_VIEW` 导入 URI——见“安全红线”）、`FlowReaderApplication.kt`（`@HiltAndroidApp`）；根界面位于 `ui/FlowReaderApp.kt`（`FlowReaderRoot`）与 `ui/Navigation.kt`（`FlowReaderNavHost`）。
- `ui/screens/<screen>/` 以 `*Screen.kt` 配 `*ViewModel.kt`；界面有：`library`、`stats`、`settings`、`wheel`、`bookdetail`、`reader`、`search`、`notes`、`readinglist`、`opds`。各 ViewModel 均暴露不可变 `StateFlow<XxxUiState>`，其背后为私有 `MutableStateFlow`。外壳为 `ui/AppShellViewModel.kt`，向 `FlowReaderNavHost` 提供主题模式与颜色来源（`AppSettings`）。
- 仓库接口在 `domain/repository/` 下分文件存放（10 个：Book、Chapter、Bookmark、Annotation、Category、ReadingStats、Backup、Settings、Search、ReadingList）；实现在 `:app` 的 `data/repository/`，于 `di/AppModule.kt` 绑定。
- `di/AppModule.kt`：`DatabaseModule`（`@Provides`：含迁移的 AppDatabase + 7 个 DAO）与 `RepositoryModule`（`@Binds` × 10）。新增仓库须在此补绑定。
- 全无 use-case 层（`domain/usecase/` 并不存在——已删除，勿再寻找空目录）；逻辑寓于 ViewModel 与 feature 模块引擎之中。

## 五、导航与主题

- 路由定义于 `ui/Navigation.kt` 的 `sealed class Screen`，标题一律用 `@StringRes`（不得写字面量——v53 应用内语言切换会在首次组合时冻结含字符串的静态量）：`library`、`stats`、`settings`（底部标签 / 侧栏）、`wheel`、`notes`、`reading_lists`、`opds`（次级入口，自书库顶栏溢出菜单进入）、`search?query={query}`、`book_detail/{bookId}`、`reader/{bookId}?chapterIndex={chapterIndex}`。
- `Screen.Reader.createRoute(bookId, chapterIndex = -1)` 续读时省略 `chapterIndex`，非负值则直跳该章。`Screen.Search.createRoute(query)` 空串时省略参数。
- 自 v55 起导航自适应：`screenWidthDp >= 600` 时以自建 `NavigationRail` 替换底部栏（`NavigationSuiteScaffold` 需 m3 1.4 / Compose 1.9+）。
- 应用主题为 `AppThemeMode`（LIGHT/DARK/FOLLOW_SYSTEM）+ `ColorSource`（BRAND 默认、DYNAMIC、CUSTOM），于 `FlowReaderNavHost` 经 `:core` 的 `FlowTheme` 统一应用一次；阅读器正文自有一套调色板，绝不跟随应用主题。不得逐屏套主题壳。
- **三种颜色来源各读 `AppSettings` 的不同字段**（v56.6）：BRAND → `colorPreset`（12 个 `AppColorPreset` 之一），CUSTOM → `customSeedArgb`，DYNAMIC → 二者皆不读。`FlowTheme` 在 Android 12 以下使用 DYNAMIC 或 CUSTOM 未设种子色时，均回退至 `colorPreset`。
- **`AppColorPreset.VIOLET` 系有意特殊处理**：`FlowColorPresets.schemeOf(VIOLET)` 原样返回手工调校的 `FlowLightColorScheme`/`FlowDarkColorScheme`，不经生成器。其为默认预设，若改走生成器，将令所有从未改动设置的用户整体变色，并移动 Roborazzi 金样。`FlowColorPresetsTest` 逐角色断言；不得“图省事”删去该分支。
- **`SeedColorScheme`（`:core/util`，无 Compose）对任意种子色均保证每一组文字配对达 WCAG AA。** 它是对 M3 HCT 色调板的 HSL 近似，并非移植——`material-color-utilities` 不在依赖之列，`dynamicLightColorScheme` 只读取壁纸。单靠色调阶梯无法守住 AA（中等亮度种子会使 `onPrimary` 与 `primary` 同亮度），故各 `onX` 角色均朝背离其背景之方向扫掠，不足时回退黑/白。新增角色时，须对**其可能落脚的每一处表面**校验：`onSurfaceVariant` 须同时对照 `surfaceVariant` 与纯 `surface`，因全应用副标题均将其用于 `surface`。
- 生成方案中的 error 角色固定，不由种子推导：红色错误属惯例。亦不设饱和度下限，故 `GRAPHITE` 保持中性。
- `SettingsRepositoryImpl.appSettings` 须在映射结果上加 `distinctUntilChanged()`：该 DataStore 文件还保存小组件快照与搜索历史，无关写入不得向下游发射。`AppShellViewModel` 只在其消费的主题/配色/语言字段变化时发射，避免阅读设置或提醒写入重组导航根与整棵页面树；阅读器 `loadSettings()` 同样对 `defaultReadingSettings` 去重。
- `updateColorPreset()` / `updateCustomSeedColor()` 须将 `COLOR_SOURCE` 与自身键写入**同一个 `edit{}`**。两次写入会发出中间态 `AppSettings`（新来源 + 旧颜色），主题随该流重组，界面将闪现上一套方案。
- 调色工作室（`ColorStudioDialog`，`:app`）将色相环 + SV 方块、光谱条、亮度/饱和度条与十六进制输入框绑定至同一 HSV 状态。全部几何计算在 `:core` 的 `ColorWheelMath`（无 Compose、有测试）——逆映射差一，表现即“圆点不跟手”，唯有 JVM 单测可以低成本捕获。一次转盘手势驱动哪个控件，须在**按下时一次判定**并贯穿整个拖动；若逐次移动判定，SV 拖动一旦越过方块边缘，手势便会落入色相环。十六进制输入框是无障碍通路（Canvas 无法受 TalkBack 驱动）；各滑条同样携带 `setProgress` 语义。
- 阅读器配色为 18 个 `ReaderPaletteId`（`domain/model/ReadingSettings.kt`）；实际颜色在 `:core` 的 `ReaderPalette.kt`。全部 18 套对比度于 `core/.../ReaderPaletteContrastTest` 中断言达 WCAG AA。
- 颜色枚举的新界面标签一律经 `stringResource` 解析，不得使用枚举的 `displayName`。那些字段是早于 v53 语言切换的中文字面量，阅读器面板仍在使用；新界面复用它们会在其余八种语言下显示中文。
- 自定义文字/背景色（`ReadingSettings.customTextColorArgb`/`customBackgroundColorArgb`，DataStore 持久化）：`:core` 的 `ReaderCustomTheme.resolve()` 以 WCAG AA 校验该对颜色，不达标时回退至可恢复对比的一侧。与 Room 无涉——阅读设置从未存于 Room。
- 应用内语言切换（`AppLanguage`）：`FlowLocaleProvider` 必须以 **`ContextWrapper`** 包装 `LocalContext`/`LocalConfiguration`/`LocalLayoutDirection`——裸用 `createConfigurationContext()` 结果不是 Activity，会使 `hiltViewModel()` 的 `findActivity()` 抛异常。语言：zh（默认）、en、ja、ko、de、es、fr、pt、ru。
- **`FlowTheme` 以 `remember` 包裹其 `ColorScheme` 属加固措施，并非修复缺陷——不得擅自改写其定性。** Compose 编译器报告（`./gradlew :core:compileDebugKotlin -PcomposeReports=true`，`:core` 自 v56.6.1 起接入）显示 `restartable skippable fun FlowTheme(...)` 且五个参数皆为 `stable`，故输入不变时 Compose 直接跳过函数体；该方案从未在每次导航时被重建。保留 `remember` 仅因故障模式严重而隐蔽：`MaterialTheme` 的 `staticCompositionLocalOf` 会在值变更时重建整棵子树，`ColorScheme` 无 `equals`（material3 1.3.x 仅声明 `toString`，故按恒等比较），而生成虽廉却非免费（生成约 4µs / 全方案约 14µs）。`FlowThemeStabilityTest` 钉住跨重组之方案恒等性；在将其当作已发布缺陷回归闸门前，先读其 KDoc，因它并非此物。
- `SettingsScreen` 显示 `BuildConfig.VERSION_NAME`。

## 六、存储与数据

- `AppDatabase` 版本 **7**，**8 个实体**（Book、Chapter、Bookmark、Annotation、Category、ReadingStats、ReadingList、ReadingListItem），**7 个 DAO**，`exportSchema = true` → `data/schemas/com.flowreader.app.data.local.AppDatabase/{4,6,7}.json`。
- `di/AppModule.kt` 中显式迁移：`MIGRATION_4_5`（`books.tags`）、`MIGRATION_5_6`（书签 `(bookId, chapterIndex, position)` 索引）、`MIGRATION_6_7`（reading_lists + reading_list_items，`(listId, bookId)` 唯一索引、外键级联）。**严禁**使用 `fallbackToDestructiveMigration()`。
- `BackupRepositoryImpl.importData()` 整体包于 `database.withTransaction`——备份导入必须保持原子。备份导入/导出两端均限 200MB。
- `ChapterRepositoryImpl` 将章节元数据/内容路经 `CacheManager`；不得增设第二套章节内容缓存。`CacheManager` 按书自适应章节容量（2–12），每 50 次访问采样命中率，中等裁剪时驱逐最少使用者之书；v54.5 已实际接入命中/未命中统计。
- **FTS 索引互斥锁归 `FullTextSearch.withIndexLock()` 掌管，不得下放调用方**（v56.4.3）。v56.4 曾把 `Mutex` 置于 `SearchRepositoryImpl`，但 `ReaderViewModel.indexBookForSearch()` 直接调用 `deleteBookContent` + `indexChapter`，绕过了锁——单书重建可与全量重建交错，删掉全量重建已计为完成之书。锁现居共享对象，任何路径无法跳过。`kotlinx` 的 `Mutex` **不可重入**：每个入口只取一次锁；`rebuildIndex()` 在持锁后逐书调用 `indexBookLocked()`，维护任务亦在锁内调用同一私有函数，不得再嵌套 `withIndexLock()`。
- **`indexChapter()` 必须以同一事务内 DELETE 后 INSERT 重写章节，不得改用 `INSERT OR REPLACE`**（v56.6.3）。SQLite 在未开启 `PRAGMA recursive_triggers`（默认关闭）时，不为 REPLACE 冲突解决触发 `DELETE` 触发器；旧 rowid 的词项将留存 FTS4 外部内容索引而内容行已亡，`AUTOINCREMENT` 又不复用 rowid，后续对该书的查询即报索引损坏。相关 SQL 固化于 `DELETE_CHAPTER_SQL` / `INSERT_CHAPTER_SQL`，由 `FullTextSearchEngineTest` 覆盖。
- **`book_content_fts` 为 FTS4 外部内容表（`content='book_content'`），其列无类型亲和性，`book_id` 必须经 `CAST(? AS INTEGER)` 比较**（v56.4.3，此缺陷曾致限定书籍的搜索一无所获）。FTS4 不声明列类型，且 `SQLiteDatabase.rawQuery()` 只能绑定 `String`。两边皆无亲和性时，SQLite 永不等同 INTEGER `5` 与 TEXT `'5'`，裸 `book_id = ?` 静默恒假；标注 `notindexed=book_id` 不改变亲和性。相关 SQL 固化于 `SEARCH_IN_BOOK_SQL` / `SEARCH_ALL_SQL` 常量，供 `FullTextSearchQueryTest` 校验形状。针对底表 `book_content` 的查询（如 `deleteBookContent()`）无碍——该表声明了 `INTEGER` 列。**Android 平台自带 SQLite 未编译 `fts5` 模块**（v56.8 真机搜索全灭之根因：`CREATE VIRTUAL TABLE ... USING fts5` 报 `no such module: fts5`，而 `sqlite-jdbc` 自带 FTS5 致 JVM 测试虚绿）：索引必须使用 FTS4，不得回退 FTS5。`FullTextSearchEngineTest` 以 `org.xerial:sqlite-jdbc` 对真实 FTS4 构建运行交付的 `SCHEMA_SQL` / `SEARCH_IN_BOOK_SQL` / `SEARCH_ALL_SQL` 常量，且与 `rawQuery()` 一样全部按 `String` 绑定；`FullTextSearchAndroidSqliteTest`（Robolectric，加载 AOSP SQLite）端到端执行交付 DDL 与查询，防平台缺少虚拟表模块再度漏网；`FullTextSearchQueryTest` 仍校验 SQL 形状。FTS4 无 `rank` 列，故以 `ORDER BY rowid` 排序；FTS4 无 `'delete'` 命令，故删除/更新触发器须为 `BEFORE DELETE` / `BEFORE UPDATE` 并执行 `DELETE FROM book_content_fts WHERE docid = old.id`，不可改为 `AFTER`（彼时外部内容表旧行已不可读）。
- **进入 FTS 索引的文本，是经折叠流切出的重叠双字（bigram），绝不可为原文**（v56.6.3，此乃中文搜索全灭之整改）。FTS 默认 `unicode61` 分词器无中文词边界，连续汉字会成为**一个** token，前缀查询只能匹配其开头：`心流` 搜不到 `这是一个关于心流阅读的故事`，而逗号后的 `江南` 却能命中。`CjkTokenizer`（`:core`，无 Compose 故可 JVM 单测）在应用代码内完成分词：`fold()` 仅保留 `Character.isLetterOrDigit` 并转小写，再于该流上切双字。写入路径与查询路径必须调用**同一组函数**，否则永不相匹配。修改前须知：其一，以 FTS4 **短语**匹配查询，方能防止 `海上上海` 命中 `上海海上`（位置顺序是双字误报的唯一防线，不得放宽为 `OR`）；其二，折叠即**结构性转义**，因 FTS/FTS4 操作符字符无一能通过 `isLetterOrDigit`；其三，仅 `title_indexed` / `content_indexed` 两列参与索引——所有承载可读文本及 id 的列均以 `notindexed=` 声明，使约 3 倍索引流成本不落在原文上；其四，`indexStream()` 有 `MAX_INDEX_CHARS = 500_000` 上限，超长单章文本尾部不入索引。单字查询以 `"x*"` 前缀匹配（星号须在引号**内**，FTS4 不接受 `"x"*` 形式）；仅出现在折叠流最末位的单个码点不可达，此为已知边界。`trigram` 方案已否决：它要求至少 3 字符，而常见中文查询为双字词。
- **`flowreader_fts.db` 的 schema 版本由 `PRAGMA user_version` 记录**（v56.6.3 引入，v56.8 当前 `SCHEMA_VERSION = 3`，3 即 FTS4 迁移）。索引属纯派生数据：版本不符即 DROP 触发器、FTS 表、内容表与 `indexed_books` 并重建；改动 schema、虚拟表模块或 `CjkTokenizer` 分词规则必须递增版本，否则旧安装永远沿用旧索引。
- **索引状态存于 `indexed_books` 表，不存于字段**（v56.6.3）。`searchChapters()` 曾以内存集合比对书库 id，进程重启即失，致每次会话首次搜索都在搜索界面的防抖任务内**重新解析整座书库**——而下一次按键便将其取消，索引永无建成之日。现每书一行完成标记，且**最后写入**，使中断之运行可续而不必重头；维护任务运行于 `@ApplicationScope` 作用域（`di/ApplicationScope.kt`），离开界面无法取消。**绝不得从 `viewModelScope` 建立索引**。`SearchRepository.requestIndexMaintenance()` 发出即忘，`awaitIndexReady()` 等待汇合，`jobMutex` 将并发调用折叠为一次运行；`indexProgress` 暴露进度供搜索界面提示，并在完成后自动重跑当前查询。`searchChapters()` 只请求维护、不等待完成，以免查询被索引阻塞。
- **脚本入口统一由 `SearchRepository` 管理。** `indexBook(bookId, force = false)` 默认跳过已完成书籍，`ReaderViewModel` 打开书时只调用此方法，不得自行 delete/index；漫画不索引。`rebuildIndex()` 供显式重建与备份恢复使用；`removeBookFromIndex()` 与 `FullTextSearch.deleteBooks()` 负责失效。`indexBook` 必须校验书存在且格式非漫画。
- **检索资格由唯一查询闸门裁决，两处搜索界面必须共用。** `CjkTokenizer.isSearchableQuery()` 接受单个非 ASCII 字符（`爱` 确为词；一律 `length < 2` 曾使单字搜索静默无效），并拒收孤立拉丁字母或数字——那会退化为命中书库大半的前缀匹配。`SearchViewModel`、`ReaderViewModel.searchInBook()` 与 `SearchDialog` 按钮的 `enabled` 均读取此闸门，确保 ViewModel 会拒绝的查询绝不显得可点。
- **`CancellationException` 继承自 `Exception`，故防抖搜索外裸写 `catch (Exception)` 会把正常取消报成“搜索失败”**（v56.6.3）。每次按键都会取消上一个任务。搜索防抖、加载更多与阅读器搜索三处均须先行重新抛出 `CancellationException`。
- **`LIKE` 通配符必须转义。** `BookDao.searchBooks` 与 `getBooksByTag` 声明 `ESCAPE '\'`，查询参数经 `SqlLike.escape()` 转义 `\`、`%`、`_`；否则搜索 `%` 返回全库、`a_c` 命中 `abc`（v56.6.3）。新增 SQL `LIKE` 查询同样办理。
- **搜索历史以转义编解码存储**（v56.6.3）：`SearchHistory`（`:core`）负责编码而非裸拼 `|`；重复查询提升至队首。
- **删除或替换书籍，必使其索引行失效。** `insertBook` 为 `onConflict = REPLACE`，故备份恢复可能把*另一本*书放到书库已用过的 id 上，而索引仍存旧文本**及其完成标记**——维护任务将其跳过，搜索便长期以新书名展示旧正文。`BackupRepositoryImpl` 在 Room 事务提交后调用 `FullTextSearch.deleteBooks()`，且刻意置于事务之外：索引是另一数据库，持事务时再取索引锁易招致锁序问题。三条删书路径均调用同一方法。`deleteBooks()` 自行取索引锁，调用方不得已持有该锁；`deleteBookContent()` 自身也须同时删除 `indexed_books` 标记，并把 `book_content` 与 `book_content_fts` 联动清理。
- **`reading_stats` 每书每日一行**（`(bookId, date)` 唯一索引），故按行 `LIMIT` 从来不是按天限制（v56.4.3）。`getRecentDailyStats(7)` 曾用 `getRecentStats(7)` = `ORDER BY date DESC LIMIT 7`，三位书之读者统计图只剩 2–3 天。凡求“最近 N 天”必须按日期过滤——`getStatsSince(startDate)`，起始日为 `今天 - (N - 1)`；或沿用 `getReadingReport(days)` 已在用的 `getAllStats()` + 起始日过滤。`date` 存 `yyyy-MM-dd`，其字典序与时间序一致，故 `date >= :startDate` 是正确的范围扫描。
- 代码按需使用内置 `kotlin.Result`；旧自定义 `AppException`/`Result` 包装已清除。

## 七、阅读器要则

- `ReaderViewModel` 自 `SavedStateHandle` 读取 `bookId` 与可选 `chapterIndex`；数据库操作前须校验 `bookId > 0`。进度计算在 `ReaderProgressEngine`（feature:reader），会话计时与 EMA 速度在 `ReaderSessionTracker`（时钟可注入），TTS 自当前位置朗读的逻辑在 `ReaderTtsCoordinator`（`app/ui/screens/reader/`）。
- `goToChapter()` 必须先加载章节内容再赋值 `currentChapter`；只赋元数据章节会使阅读器空白。
- 进度保存在 `debouncedSaveProgress()` 中防抖 3 秒。统计每 30 秒、切章时及 `onCleared()` 时保存——自 v56.3 起 `onCleared()` 在独立 IO 作用域执行其保存（因 `viewModelScope` 此时已取消）。页数取自真实章节字符差；未满一页的字符跨滚动更新结转；暂停超过 5 分钟另起新会话。
- **`currentPosition` 系两种不同量纲，阅读统计路径必须依量纲分支**（v56.4.3）。`SLIDE`/`NONE` 向 `updatePosition()` 提供字符偏移；`PAGED` 与漫画提供**渲染页索引**。一律询问 `ReaderPositionUnit.of(pageMode, format)`——绝不得内联自行推导。字符偏移交 `ReaderSessionTracker.recordProgress()`，页索引交 `recordPageProgress()`。配错不仅少算页数：页索引每翻页加 1，字符路径视作约每页 1 字符，`readPages` 恒为 0，而 `saveReadingStats()` 的 `if (seconds > 0 && pages > 0)` 守卫会丢弃**整场会话连同累计时长**。移动阈值（200 字符 vs 1 页）与 TTS 同此区分；TTS 不得拿页索引当字符起点（页模式自本章开头朗读）。
- `ReadingStatsRepository.getRecentDailyStats()` 必须按日期聚合行后再绘图；`getReadingReport(days)` 支撑周报/月报与目标。
- 护眼间隔持久化于 `ReadingSettings.eyeProtectionIntervalMinutes`（`ReaderSettingsSheet` 中 15/20/30/45/60 分钟档）。
- 全部阅读偏好必须经唯一入口 `ReaderViewModel.updateReadingSettings(ReadingSettings)` 写入；逐字段 setter 已于 v52 删除。
- 阅读器正文样式必须取自 `:core`（`readerBodyStyle`、`paragraphSpacing`、`ReaderMetrics`）。硬编码 `bodyLarge` 曾令字体、自定义字体与段距设置全部失效，此乃 v52 前之教训。
- `PageMode` 仅 `SLIDE` / `PAGED` / `NONE`，三者均已渲染：`SLIDE` 动画滚动章节，`PAGED` 以 `HorizontalPager` 渲染实测分页（`PagedReader`；`ChapterPaginator` 按原始偏移拆分超长段落，确保高亮/书签区间重分页后不漂移），`NONE` 直跳。**不得先行添加未实现之模式**——v52 的 `SIMULATION`/`CURL` 假实现已被清除，`docs/page_turn_evaluation.md`（v56）已定调模拟翻页不实现。漫画书用 `ComicReader`（SLIDE = 逐页滑动，NONE = 以 `LazyColumn` 虚拟化之纵列）。
- 点击分区、滑动、双击与长按由 `:core` 的 `ReaderBehavior` 依 `GestureSettings` 裁决；自动夜间模式为一分钟节拍器，不得改为组合时读取 `Calendar`。
- **阅读器控制栏自动隐藏（issue #9）**：进入阅读器先短暂显示 3 秒，随后自动收起；正文开始滚动、翻页或切章时立即隐藏；点击屏幕中间（`TOGGLE_CONTROLS`）或 TalkBack 自定义操作可随时切换。章节列表、设置、搜索、书签、标注、分享对话框、溢出菜单或进度条拖动期间暂停计时，关闭或松手后重新计满 3 秒。逻辑位于 `ReaderScreen` 的 `ReaderControlsAutoHideEffect`，不得以默认 `showControls = false` 代替（新用户需先看到入口），由 `ReaderAutoHideTest` 把守。
- **PAGED 模式章节边界自动续章（v56.8）**：点击末页右侧或滑过末页进入下一章，点击首页左侧或滑过首页回到上一章；判定抽为 `PagedChapterTransition.kt` 纯函数（`pagedForwardTurn()` / `pagedBackwardTurn()`，有单测）。边缘哨兵页仅在有相邻章节时存在；`PagedReader` 的 `currentPage` 观察必须忽略哨兵页（`contentPage !in pages.indices`），否则会将末页写回 `currentPosition` 并触发位置回滚效果，将分页器从哨兵页拉回，致滑动续章失效。首章首页与末章末页不得产生无效翻页。
- **PAGED 图片块**：`PagedReader` 将 `[IMG:path]` 标为 `Block.isImage`；`ChapterPaginator` 度量回调含 `isImage`，图片块为原子块不得按字符拆分，高于页面时独占一页；`PagedReader` 以共享 `ReaderImage` 按有界高度渲染，绝不得将标记当普通文字显示。
- **阅读器高频路径不得逐帧重组或写 `uiState`**：`ReaderContent` 不得在组合中读取 `scrollState.value`，须以 `snapshotFlow` 收集位移并用 `rememberUpdatedState` 持有回调；`ReaderControls` 的进度滑块/百分比须隔离在独立 `ReaderProgressPanel` 重组作用域；页面模式的章节比例来自 `ReaderViewModel.chapterFractionState`（`StateFlow`，普通字段无法驱动 `derivedStateOf`）。`ReaderViewModel.updatePosition()` 对快速滚动仅按 250ms 节拍发布 `currentPosition`，速度预测按 1.5s 更新，不得恢复逐帧 `_uiState` 写入。
- 滚动位置按章记于 `ReaderViewModel.chapterPositions`；`ReaderScreen` 的滚动恢复须与 `uiState.currentPosition` 对齐。
- `FullTextSearch` 注入 `ReaderViewModel` 仅用于书内查询；打开书籍（非漫画）后由 `SearchRepository.indexBook(bookId)` 确保该书籍已索引，不得在阅读器内自行 delete/index。`SearchDialog` 与 `ReaderViewModel.searchInBook()` 共用 `CjkTokenizer.isSearchableQuery()` 闸门，命中以 `matchStart` / `matchLength` 高亮显示，偏移为 -1 时按原文渲染；跳转至匹配章节。
- `TtsManager`（`util/TtsManager.kt`）封装 Android `TextToSpeech`，暴露 `StateFlow<TtsState>`；`ReaderViewModel` 观察之用于按钮状态，并在 `onCleared()` 中调用 `shutdown()`。朗读/暂停经 `ReaderTtsCoordinator`：字符模式下自 `currentPosition` 起，页模式下自本章开头起。须惰性初始化——进入阅读器不得启动 TTS 引擎。
- 进度小部件使用 DataStore 键 `widget_book_title`（string）/ `widget_progress_percent`（int），定义于 `data/repository/SettingsRepository.kt`，由 `ReaderViewModel.updateWidgetSnapshot()` 更新；`ReadingProgressWidgetProvider` 经 `goAsync()` 更新（绝不 `runBlocking`）。
- `ReadingSettings.autoNightMode` 在 `ReaderScreen` 中按时间判定（19:00–07:00 深色）；它不改变全局应用主题。
- 字体选择用 `domain/model/ReadingSettings.kt` 中的 `ReaderFontFamily`（4 种可解析字面）；导入的 `.ttf/.otf` 优先于内置字面，不可读时静默回退。
- 原生文本选择（v54）：长按开启 `ReaderContent` 内自研引擎（`ReaderParagraph` + `ReaderSelectionBar`），支持拖动扩展与可拖把手；动作栏对精确区间高亮/复制/加书签。`ReaderTextMapping`（`components/ReaderTextMapping.kt`）将显示偏移映射回原始章节偏移（纯函数、有测试）。
- **`rawRange()` 末位为闭区间，`Annotation.endPosition` 末位为开区间。** 须以 `ParagraphContent.selectionSpan()` 转换，绝不得内联作算术（v56.4.3）：`buildParagraphContent` 渲染 `substring(relStart, relEnd)`，而 `ReaderContent`/`PagedReader` 的段落过滤按开区间段尾比较，直接传闭区间值会静默丢掉选区最后一字——单字选区将毫无高亮。
- **`buildParagraphContent` 不得重发先前批注已追加之文字。** 高亮可重叠或嵌套；逐个追加完整区间既在渲染段落中重复共享字符，又使 `rawOffsets` 与显示文本脱节，后续每次选区都会映射到错误章节偏移。嵌套批注还会把 `lastEnd` 拖回并重复间隙文字。须将每段起点钳制至已输出位置，完全被覆盖者跳过。
- **`Bookmark.position` 是阅读器自身位置，绝不是字符偏移。** `goToBookmark()` 将其经 `goToChapter()` 送入 `currentPosition`，而后者在 SLIDE/NONE 中是滚动像素、在 PAGED 中是页索引——选区字符偏移两者皆非，且无布局便无法换算回去。故 `addBookmark(text)` 不接收任何位置参数（v56.4.3）；在此之前，由选中文字所建书签会滚到任意像素或被夹到章节末页。`Annotation` 的位置*才是*字符偏移——二者不可互换。**不得使用平台 `SelectionContainer` 的提升选区重载**——Compose 1.9.x 起它为 `internal`；本引擎刻意只用公开的 `TextLayoutResult` API。
- 书签仓库规范化文本、校验正整数 ID、经 `addBookmark()` 存储，并按章节/位置排序以保证导航稳定。

## 八、界面与组合要则

- 严禁在 `LazyColumn` 条目内再嵌 `LazyColumn`；嵌套列表用普通 `Column`（否则高度无界必崩）。
- `WheelViewModel.spin()` 是普通函数，自行启动协程；不得在 `LaunchedEffect` 中把它当挂起函数调用。转盘动画以 `System.nanoTime()` 加 `delay(16L)` 依流逝时间推进——须保留此时间基准动画，不得改为定步循环。`WheelScreen` 以 `derivedStateOf` 隔离 `error`/`result`，`WheelSpinner` 通过 `rotationProvider` 在 `graphicsLayer` 绘制阶段读取旋转角，使 60 FPS 的 `rotationAngle` 更新不会重组转盘界面或无关 UI。
- 书库筛选（分类 chips + 查询 + 排序）归于 `LibraryViewModel`；`selectedCategoryId` 必须反映于 `LibraryUiState`。批量操作每个动作发一条 SQL，经 `sealed LibraryMessage` 回报。
- 全局搜索由独立 `SearchScreen` / `SearchViewModel` 驱动：进入时调用 `SearchRepository.requestIndexMaintenance()`，防抖后分别查 `searchBooks()` 与 `searchChapters()`，分页加载章节命中；界面显示索引进度与结果不完整提示，并在索引完成时自动重跑当前查询。结果必须包含来源书名，命中高亮由 `matchStart` / `matchLength` 经 `AnnotatedString` 渲染。书库不再内嵌全局搜索。
- `BookParser` 读取上限：单章 EPUB 16MB、单张内嵌图 24MB、整本 TXT/MD/FB2/MOBI 文件 128MB；EPUB 另限图片总计 256MB、1,000 张、章节文本总计 128MB、20,000 章、50,000 个归档条目；超限条目跳过或明确报错。EPUB 清单与章节图片路径须经 `resolveEpubPath()` 相对 OPF/XHTML 目录解析（百分号解码、路径规范化、拒绝越出归档根、支持大小写不敏感回退）；提取图片持久化于 `filesDir/epub_images/` 而非 `cacheDir`，失败解析须清理；封面在 `parseEpubStream` 内提取（EPUB3 `cover-image`、EPUB2 `<meta name="cover">`、manifest 与文件名回退）。`[IMG:path]` 标记须以空行与其他块分隔。
- `ZipImporter` / `ZipImportRules`（定义于 `ZipImporter.kt`）把守 ZIP/CBZ 导入：拒收绝对路径与 `..`（zip-slip），跳过 `__MACOSX` 与隐藏条目，限制条目数与单条大小，只放行解析器支持的扩展名。漫画 ZIP 作为单本漫画导入（文件名自然排序，首图为封面）；普通书籍 ZIP 批量导入。
- 启动：已接入 `androidx.profileinstaller`，`app/src/main/baseline-prof.txt` 载有手写冷启动配置（类级规则抗重命名，方法规则钉住热路径）；启动路径类改名时须同步维护配置规则。
- **窗口内边距契约唯一位于 `ui/Navigation.kt` 的 `FlowShellScaffold`**（v56.4.2，issue #6）。应用把逐屏 `Scaffold` + `TopAppBar` 嵌套于外壳 `Scaffold` 之内，两者读取同一 `WindowInsets`。`Modifier.padding(paddingValues)` *应用*内边距却不*消费*之，故外壳原先放任每屏二次应用状态栏内边距——每个标题上方多出一条状态栏高度空白带（24 + 24 + 64 = 112dp 而非 88dp），底部亦重复计算。故外壳设置 `contentWindowInsets = WindowInsets(0, 0, 0, 0)` **并**加 `.consumeWindowInsets(paddingValues)`：顶部给零，使各屏 `TopAppBar` 只应用一次状态栏并绘制于其下（这正是 `enableEdgeToEdge()` 与 `themes.xml` 透明栏之本意）；底部则予消费，因外壳底部 padding 即实测 `NavigationBar` 高度，其中已含导航栏内边距。不得在此基础上再为单屏叠加 inset padding，也不得在此恢复默认 `contentWindowInsets`。由 `ShellWindowInsetsTest` 把守。
- Insets 对 Robolectric **默认不可见**（`WindowInsets.statusBars.top` 为 0），此即 issue #6 能同时躲过单测套件与 Roborazzi 闸门之故。测试 inset 行为必须将 `WindowInsetsCompat` 派发至 **ComposeView**（`activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)`）；派发至 `window.decorView` 到不了 Compose。`ShellWindowInsetsTest.injectSystemBars()` 为可行范式。
- `screenWidthDp >= 600` 分支用普通 `Row` 内的 `NavigationRail`，无 `Scaffold`，故那里 inset 已由各屏应用一次；该分支有意不经 `FlowShellScaffold`。
- **阅读手势指南与应用使用指南（v56.8）**：`GestureGuideDialog`（阅读器溢出菜单与“设置 → 阅读偏好”）按当前 `GestureSettings` 显示手势；动作名称必须经 `gestureActionLabel()` 本地化，不得使用 `GestureAction.displayName`（其系历史中文字面量）。指南打开时暂停控制栏自动隐藏。`UsageGuideDialog` 由 `LibraryViewModel` 读取 `onboarding_completed` 标记，首次启动时展示一次，关闭即写入；可从书架溢出菜单与“设置 → 帮助”重新打开。
- **凡接收 `modifier` 的包装，必须在其能渲染的*每一个*分支上应用之。** `FlowStateHost` 曾在 error / loading / empty 分支应用 `modifier`，成功分支却裸调 `content()`（v56.4.4）。`LibraryScreen`、`StatsScreen`、`BookDetailScreen` 将 `Scaffold` 的 inset padding 经该 `modifier` 传入，致使有数据后丢失全部 88dp 安全区、内容自 y=0 绘制于 `TopAppBar` 之下，而同屏 loading/empty 状态位置正常——典型征兆即“数据未出时正常，有数据便异常”。经 `FlowScaffold` 的屏幕因自身 `Box` 内已加 padding 而免疫；`SettingsScreen` 因直接给 `Column` 加 padding 亦免疫。状态包装渲染调用方内容时，应包裹之（`Box(modifier = modifier) { content() }`），不得裸调。
- **凡展示给用户的数字，绝不得用 `String.format("%.1f", x)`；应在字符串资源内格式化并传入原始数字。** 无 `Locale` 重载使用 **JVM 默认区域设置**，而字符串资源依**应用内** `AppLanguage` 解析——在逗号小数区域（de/es/fr/pt/ru）下二者不一致，产生的 `"4,7"` 喂给数字占位符即抛异常。须在资源中写 `%1$.1f`，将 `Double` 交给 `stringResource`：`Resources.getString(id, args)` 按资源配置区域格式化。v56.6.1 修复了唯一此类位置（调色工作室的对比度读数）；同句中的硬编码阈值（`4.5:1`）在那五种语言下亦需改为逗号。新增格式化数字时，两半都要检查。
- **不得写入同一组合中又读取的状态**——此为反向写入，Compose 须多跑一趟组合收敛，且在拖动的*每一帧*都如此。`ColorStudioDialog` 曾把十六进制输入框文本存于 `mutableStateOf`，并在组合期间由各取色回调重新赋值（v56.6.1）。通解是：状态中只保留*用户*的编辑（`null` 表示未编辑），并**推导**显示值——`val hexDisplay = hexDraft ?: ColorSpaces.toHexString(argb)`——回调解把草稿重置为 `null`，而不是写入新值。
- 列表行的副标题必须以“决定该值是否生效的字段”为门，不能只看该值是否存在：自调色行曾读取 `customSeedArgb` 并宣称“使用中”，即便当时 `ColorSource` 为 `BRAND`（v56.6.1）。应为 `customSeedArgb?.takeIf { colorSource == ColorSource.CUSTOM }`。
- 外壳级 inset 测试只能证明外壳。`ShellWindowInsetsTest.tabScreenAppliesEachInsetExactlyOnce` 在 v56.4.4 中仍为绿色，因其 `FakeScreen` 自加 `Box` padding，从未经过真正丢弃 padding 的 `FlowStateHost`。inset 回归测试必须复现**真实**组合链 `Scaffold` → `FlowStateHost` → 列表，不得以理想化替身充数。
- `BookCover` 按 `context`/`coverPath` `remember` `ImageRequest`，`ReaderBackground` 按路径 `remember` 文件有效性检查，避免每次组合重复构造图片请求或执行磁盘 IO。

## 九、测试策略

- `ci.yml` 快闸门仅跑 JVM 单测与 Kover 行覆盖率；插桩测试位于 `app/src/androidTest`（4 个测试类 + 共享 `InstrumentedTestGraph` 辅助：`AppLaunchInstrumentedTest` 启动真实 `MainActivity`；`ImportAndReadInstrumentedTest` 经 `ACTION_VIEW` 导入真实 TXT 并走书架→详情→阅读器；`RepositoryAndBackupInstrumentedTest` 在真实平台 SQLite 上验证 Room 笔记/书签/进度 CRUD 与备份往返；`FullTextSearchInstrumentedTest` 验证 FTS4 建表、检索、重索引与删除），由 `android-emulator.yml` 在 API 35 x86_64 AOSP 模拟器执行，不计入 `coverageSummary` 或 Kover 行覆盖率（两者仅统计 `src/test`）。`:app` 的 JVM 测试使用 Robolectric（`unitTests.isIncludeAndroidResources = true`）；`:core` 设置 `unitTests.isReturnDefaultValues = true`。
- 测试分布（`coverageSummary` 口径当前共 72 文件，另有 `app/src/androidTest` 的 4 个测试类与共享辅助由模拟器工作流执行、不计入该口径）：`app/src/test` 31 文件（解析器、导入文件名、仓库、Provider、`ReaderTextMapping`、`ReaderAutoHideTest`、`PagedChapterTransitionTest`、`LanTransferServer`/`LanTransferClient`、`CacheManager`、`FullTextSearchQueryTest`、`FullTextSearchEngineTest`、`FullTextSearchAndroidSqliteTest`、`SearchRepositoryImplTest`、`SearchViewModelTest`、`SettingsRepositoryFlowTest`、`AppShellViewModelTest`、`WheelScreenTest`、`HighlightedSnippetTest`、`ShellWindowInsetsTest`、`FlowThemeStabilityTest`、Roborazzi 截图等）；`core/src/test` 18（色板对比度、`ReaderBehavior`、`ReaderCustomTheme`、`ColorSpaces`、`SeedColorScheme`、`ColorWheelMath`、`ReaderBackgroundImage`、`CjkTokenizer`、`SearchHistory`、`SqlLike`、`FlowColorPresets`、导出器/格式化器、度量等）；`domain/src/test` 19（模型行为——`ReadingSettings` 规范化、`ReadingListOrder`、`ReaderPaletteId` 迁移映射、`AppColorPreset`、`AppLanguage`、`SearchIndexProgress` 等）；`feature/reader/src/test` 4 文件（`ChapterPaginator`、`ReaderProgressEngine`、`ReaderSessionTracker`、`ReaderPositionUnit`）。
- **ViewModel 原则上保持薄、业务规则抽成 `:core`/`:feature:*` 的纯类并测试**；`ui/screens/**` 的 ViewModel 照旧计入覆盖分母。唯一例外为 `SearchViewModelTest`（v56.6.3）：它覆盖防抖取消、`CancellationException` 放行、索引进度重跑、分页与搜索历史等异步交互，不构成“每个 ViewModel 都需写单测”的先例。新增 ViewModel 时仍应优先抽纯逻辑；确需验证异步交互时再作此类测试。
- `coverageSummary` 是**文件数量比，不是行覆盖率**：`(app/core/feature/domain 测试源集中的测试文件数) / (app 仓库实现 + `ui/screens/**` ViewModel + :core 全部主源文件 + domain 仓库接口 + domain 模型)` 须 ≥ 40%。注意 `AppShellViewModel`（位于 `ui/` 而非 `ui/screens/`）不入分母。新增 domain 模型、ViewModel 或 `:core` 文件而不配测试，可使构建失败，纵使其他一无改动。现为 100.0%（72/72）。注意 `:feature:*` 主源文件**不入分母**，仅其测试计入分子。
- 截图金样：以 `recordRoborazziDebug` 录制，以 `verifyRoborazziDebug` 把关；值得钉住的新界面应在 `app/src/test/snapshots/` 下补金样。除原有 `BookCover` 与 `BookShelfSkeleton` 两张组件金样外，`AppShellScreenshotTest` 现覆盖带 `Scaffold`/`TopAppBar`/底部导航的浅色与深色外壳、2 倍字体缩放、RTL、设置页外壳与 `w=840dp` 平板导航栏，并注入系统栏 inset。涉及真实布局与 inset 的回归仍须以实测布局断言（`assertTopPositionInRootIsEqualTo` / `getBoundsInRoot`，参照 `ShellWindowInsetsTest`）把守，不可只依赖像素金样。

## 十、安全红线

本项目坚持离线优先、隐私优先——务必保持。v56.3/v56.4 为专项安全审计，v56.4.1 落实后续加固（`SECURITY_AUDIT_REPORT.md` / `SECURITY_FIX_SUMMARY.md`）；v56.6.2 关闭第三方静态评审 `SECURITY_REVIEW_2026-08-20.md` 全部 7 项发现。以下为不可逾越之红线：

- **唯一网络权限**——`INTERNET` 是 `AndroidManifest.xml` 中唯一的网络权限，仅用于局域网 OPDS 客户端与局域网备份传输。无账号、无统计、无崩溃上报、无同步。允许明文流量，仅因家庭局域网 OPDS 服务器（Calibre、COPS、Komga）少用 HTTPS；真正边界在代码，不在配置。（旧存储权限仍按版本限定声明，仅供旧版 Android 文件访问：`READ_EXTERNAL_STORAGE` maxSdkVersion 32、`WRITE_EXTERNAL_STORAGE` maxSdkVersion 29。）
- **OPDS 限局域网**：`OpdsAddress` 把可达范围限定为 loopback / RFC1918 / RFC4193 / `.local` 类名称，并**对每一跳重定向重新校验**；公网主机不可达。目录读取限 2MB，下载限 200MB，获取链接按 MIME 过滤。
- **导入处处限额**：`BookParser` 读取上限（见上文）、`ZipImportRules` zip-slip/条目上限、SAF 与局域网两条路径的备份导入均限 200MB；`ACTION_VIEW`（“用 FlowReader 打开”）导入走同一限额管线，且仅消费一次（清空 `intent.data`/`EXTRA_STREAM`），防止配置变更重复导入。
- **`ContentResolver` 的 `DISPLAY_NAME` 是攻击者可控输入，不是文件名。** 每个导入名必须经 `ImportFileName.sanitize()`（仅取最后路径段，`[字母 数字 . _ - 空格]` 之外一律替换，去除前导点，限 120 字符），且每个文件必须用 `ImportFileName.resolveWithin(dir, name)` 自其构建——该方法经 `canonicalFile` 复核包含关系，不能证明包含时返回 null。v56.6.2 之前原始名称直达 `File(booksDir, name)`，恶意应用的 `ACTION_VIEW` 附带 `../../databases/flowreader_db` 即可覆盖数据库。
- **`ImportFileName.sanitize()` 有意保留 Unicode——不得“收紧”为 ASCII。** `BookParser.sanitizeFileName()` 才是 ASCII 版，它服务于漫画*目录*名；用于书名会把 `三体.epub` 变成 `_.epub`。两个函数，各司其职。
- **导入名由调用方恰好解析一次。** `copyFileToInternal` 将名称作为参数接收，而不重新查询 resolver，因为同一 Uri 两次查询可能返回两个不同名称——一个通过校验，一个写入磁盘（TOCTOU）。
- **凡读取攻击者提供的字节，一律经限额。** `BookParser.copyCapped`（超限返 **-1**）与 `readCappedBytes`/`readCappedText`（超限返 **null**）是唯一获准的读取器；对 EPUB 条目或所选 Uri 裸用 `copyTo()`/`readText()`/`readBytes()` 即为缺陷。限额：容器 256MB、整本文档 128MB、单图 24MB、单章 EPUB 16MB、EPUB 结构元数据 4MB（`container.xml`/OPF——v56.6.2 前为无界 `readText()`）。
- **`copyCapped` 按契约不删除残缺文件。** 各调用方在 `finally` 中或遇 -1 时自行删除。若在内部加删除，会对已自行清理的路径重复删除。三个限额辅助函数作为 `internal` 置于 `BookParser` 伴生对象，理由唯一：`BookParserCapsTest` 可传入 1000 字节上限，而无需构造 256MB 测试夹具。
- **局域网边界适用于应用*获取*的一切，不仅 OPDS。** `LanTransferClient.download()` 在 v56.6.2 之前只检查 `http://` 协议，故粘贴来的公网 URL 会从互联网拉取 200MB 并交给备份导入器——后者会整体覆盖书库。现它执行同一 `OpdsAddress.isPrivateHost()` 策略，并要求 `/backup/` + 16 位十六进制。任何新增出站获取都须加同样校验：`INTERNET` 权限只有一个，它为局域网而生，且唯有调用点能落实。
- **禁止 DRM 规避**：DRM 保护的 MOBI/AZW 文件直接拒收；HUFF/CDIC 压缩文件一律拒收，不得半解码。
- **Android Backup 有意不传输任何内容**（注释于 v56.6.1 更正；此前声称相反，且早先此处笔记误称 OPDS 密码会被备份——OPDS 根本无认证，应用内并无任何凭据）。`<include>` 列表会*限制*备份至其所列域，而 `backup_rules.xml` / `data_extraction_rules.xml` 仅列 `sharedpref`，该域实为**空**：应用无任何 `getSharedPreferences`/`PreferenceManager` 调用，DataStore 的 `dataStoreFile()` 解析至 `filesDir/datastore/settings.preferences_pb`，属 `file` 域。故 Room 数据库、FTS 数据库、封面、阅读器背景*以及*偏好设置全部留于本机。绝不得以 `<include domain="file" .../>` “修正”之：那会通过 Google 备份传输把用户阅读习惯送出本机，违背离线优先设计。跨设备迁移依靠应用内 SAF/局域网备份，由用户显式触发，并在单一原子事务中导入。
- **ContentProvider**（`com.flowreader.app.provider`）只读暴露书籍元数据与进度——不含文件路径、不含书籍正文；写入一律拒绝。它绝不得阻塞 Binder 线程：v56.4.1 起用同步 DAO 方法 `getAllBooksSync()`/`getBookByIdSync()` 取代 `runBlocking`。v56.6.2 起 `android:readPermission` 为自定义 `dangerous` 权限 `com.flowreader.app.permission.READ_LIBRARY`（`writePermission` 为 `signature` 级），故调用方须先声明并在运行时获授权，而不复安装即可静默访问。保持 authority 导出系有意为之；选 `dangerous` 而非 `signature` 正是为了让第三方工具仍可用。Android 在类外强制执行，故无单测覆盖——清单属性*即是*强制手段，且 4 条 label/description 字符串须在全部 9 种语言中保留，因它们会出现在系统授权对话框。
- **FileProvider** 路径经白名单（`res/xml/file_paths.xml`），v56.4.1 起由三条整树授权收窄为唯一目录（`share_cards/`——全应用唯一 `getUriForFile()` 消费点）。新增路径须按最小可用子目录添加，不得放宽回 `.`。
- **“密钥是否已提交？”须由 `git ls-files -v` 与历史扫描作答，绝不可靠读工作区。** 根目录 `providers.yaml` 看似存有明文密钥，且 `git status` 看似干净——两件事同时为真，因该文件标有 `S`（`skip-worktree`），git 完全忽略工作区副本。该标志存于 `.git/index`：逐克隆独立，克隆者绝不继承，且若传入提交触及该文件，`git pull` 会直接失败。已提交历史中仅出现过 `{env:VAR_NAME}`。两次评审（含第三方报告，其点名了一条自 v56.6.1 起已入 gitignore 的路径）都曾误判，直到全历史扫描才在一份*规划文档*中找到唯一真实出现——该文档在论证密钥无害时引用了该密钥。须谨记之推论：**论证一个密钥不是密钥，无需引用它——引用本身即制造泄露。**
- **发布签名须在产物上验证，而非在构建文件上。** `apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk` 必须打印项目证书（`CN=HuZaiGong, OU=Dev, O=flowreader`），而非 `CN=Android Debug`。发布工作流从 GitHub Secrets（`RELEASE_KEYSTORE_BASE64`、`RELEASE_KEYSTORE_PASSWORD`、`RELEASE_KEY_ALIAS`、`RELEASE_KEY_PASSWORD`）临时还原密钥库，并用 `RELEASE_CERT_SHA256` 变量或仓库内 `release-cert.sha256` 校验指纹；密钥库与密码绝不进入仓库或工作流文件。先比较 APK 的 mtime 与 `keystore.properties`：在密钥库存在之前构建的陈旧 APK 会验成 debug 签名，而配置明明无误，读起来恰似修复未生效。
- **局域网传输**（`LanTransferServer`/`LanTransferClient`）：随机令牌保护；绑定发现的局域网接口（自 v56.4 起绝不绑 `0.0.0.0`）；对话框关闭即停 HTTP 服务。v56.4.1 修复了潜在令牌生成偏置（`random.nextInt(charset.length)`；两项回归测试覆盖）。服务器以**单线程**提供服务，故每条连接都需要读超时：v56.6.2 设置 `soTimeout = 5s`，若无它，对端连上却一言不发，就会在对话框开启期间长期霸占唯一工作者。令牌匹配为 `isBackupRequest()`——对整行请求作精确匹配，且为 `internal` 以便无 socket 测试。被替换的 `requestLine.contains("/backup/$token")` 还会响应 `GET /anything/backup/<token>` 与 `GET /backup/<token>extra`，此类缺口正是后续路径处理改动会悄然倚靠之物。
- **净化处理**：FTS 查询经 `CjkTokenizer.fold()` 结构性转义（仅字母数字可存活，FTS/FTS4 操作符无法进入查询串，已无 `escapeFtsQuery()`）；HTML/Markdown 批注导出必转义；`OpdsClient` 过滤 MIME 类型。
- 全仓不得出现 WebView。v56.3 审计闸门要求**不得新增 `!!`**（唯一留存者为 ContentProvider `onCreate` 中的标准 `context!!`）。

## 十一、项目文档与环境产物

- `README.md` / `README_EN.md`——中文与英文产品概览，于 v56.6.1 重写为面向“是否安装”之读者的行文，架构与质量关口事实仍保留，但移至功能导览之后。二者已同步至 v56.8（调色板数、实体数、覆盖率、备份表述、版本号）；`AGENTS.md` / `ARCHITECTURE.md` 仍为结构权威，两份 README 须彼此同步。
- `ARCHITECTURE.md`——当前 v56.8 模块图、依赖方向、持久化边界、导航壳与质量关口。
- `CHANGELOG.md`——完整语义化版本更新日志，中文；最新条目 v56.8。
- `ROADMAP.md`——产品规划与“否决清单”，现状评估已更新至 v56.8；新增触及原则（离线优先、性能、克制）的功能前，必先查阅。
- `SECURITY_AUDIT_REPORT.md`——v56.3/v56.4 安全审计，中文。结论：0 高危、2 中危（ContentProvider 阻塞 Binder、FileProvider 过度授权）、3 低危（含潜在令牌缺陷）、2 提示；未发现远程或第三方可利用的现行漏洞。
- `SECURITY_FIX_SUMMARY.md`——v56.4.1 所发整改之中文摘要（CVE-LOCAL-001 令牌生成器、ContentProvider 移除 `runBlocking`、FileProvider 收窄）。
- `SECURITY_REVIEW_2026-08-20.md`——v56.6.1 基线的第三方静态审查记录，7 条事项均于 v56.6.2 处置，含定位更正与处置状态表；属历史记录。
- `docs/page_turn_evaluation.md`——v56 评估，结论为模拟翻页不实现，且不得获得 UI 入口。
- `docs/search_fix_plan.md`——v56.6.3 搜索整改之分析与方案记录，已实施归档；实施结果见 `CHANGELOG.md`。
- `V56.5.0_PLAN.md`——v56.5.0 计划之已实施归档；`UI_REFACTOR_PLAN.md` 为 v52 时期迁移计划。
- `CLAUDE.md` / `CLAUDE_CN.md`——现行代理指南（保持同步；中文版为译文，事实以英文版为准）。`AGENTS_CN.md` 为 `AGENTS.md` 之常规中文对照（v56.6.2 重写、v56.8 同步）。**本文件 `AGENTS.md` 按用户约定以中文官场官话书写，为结构与行为陷阱之权威；改动技术事实时，须同步改动 `AGENTS_CN.md` 及 `CLAUDE.md` / `CLAUDE_CN.md`，或删除对应镜像。**
- `.opencode/` + `providers.yaml`（及 `providers.yaml.example`）、`index.html`、`.claude/settings.local.json` 属开发者/AI 工具环境产物，非应用代码。
