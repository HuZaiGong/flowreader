# FlowReader 架构说明

本文档描述当前 `dev` 分支（v56.8）的实际代码结构，不是未来迁移计划。新增代码应遵守这里的依赖方向；行为层面的细节约束见 [AGENTS.md](AGENTS.md)，用户功能说明见 [README.md](README.md)。

## 总览

FlowReader 是一个离线优先的 Android 应用，采用 Jetpack Compose + Material 3、Clean Architecture 与 MVVM。应用的组合根在 `:app`，领域契约在 `:domain`，Room 持久化在 `:data`，共享设计系统与纯逻辑在 `:core`，部分阅读器逻辑已抽到 `:feature:reader`。

```text
Composable
    ↓
ViewModel (StateFlow)
    ↓
domain repository interface
    ↓
app repository implementation
    ↓
Room DAO / DataStore / FullTextSearch
```

允许的 Gradle 依赖方向：

```text
:feature:*  →  :core, :domain
:data      →  :core, :domain
:app       →  :core, :data, :domain, :feature:*
```

禁止反向依赖：feature 不得依赖 `:app`，`:data` 不得依赖 feature，`:domain` 不得依赖 Android UI、Compose、Room 或 Hilt。

## 模块地图

| 模块 | 当前职责 | 当前状态 |
| --- | --- | --- |
| `:app` | Android 入口、Hilt 图、导航外壳、全部屏幕/ViewModel、解析器与导入、网络客户端、Widget、ContentProvider、10 个仓库实现 | 组合根；大部分 UI 仍在这里 |
| `:core` | `FlowTheme`、颜色/token、阅读色板、共享 Compose 组件，以及可 JVM 测试的纯工具（含 `CjkTokenizer`、`SearchHistory`、`SqlLike`、导出器等） | 设计系统与跨模块工具 |
| `:data` | `AppDatabase`、8 个 Room entity、7 个 DAO、schema 导出 | 仅 Room 持久化层 |
| `:domain` | 领域模型与 10 个 repository interface | 纯 Kotlin 契约层；没有 `usecase/` |
| `:feature:reader` | `ChapterPaginator`、`ReaderProgressEngine`、`ReaderSessionTracker`、`ReaderPositionUnit` | 已抽出的阅读器纯逻辑，均有 JVM 测试 |
| `:feature:library` | 迁移边界 | 空占位模块，已接入编译与 lint |

### `:app` 的主要边界

- 入口：`MainActivity.kt`、`FlowReaderApplication.kt`。
- 外壳：`ui/FlowReaderApp.kt`、`ui/Navigation.kt`、`ui/AppShellViewModel.kt`。
- 页面：`ui/screens/<screen>/`，当前包含 library、stats、settings、wheel、bookdetail、reader、search、notes、readinglist、opds。
- 仓库实现：`data/repository/`。`BackupRepository.kt` 和 `SettingsRepository.kt` 的文件名按接口命名，但类分别是 `BackupRepositoryImpl` 与 `SettingsRepositoryImpl`。
- 导入与阅读基础设施：`util/BookParser.kt`、`BookLoader.kt`、`ZipImporter.kt`、`CacheManager.kt`、`FullTextSearch.kt`、`TtsManager.kt`、`OpdsClient.kt`、`LanTransferClient/Server.kt` 等。
- IPC/系统集成：`provider/FlowReaderContentProvider.kt`、`widget/ReadingProgressWidgetProvider.kt`。

源码包名大多仍为 `com.flowreader.app.*`，即使模块 namespace 是 `com.flowreader.core`、`com.flowreader.data` 或 `com.flowreader.domain`。新增文件沿用现有源码包名；`:feature:reader` 使用 `com.flowreader.feature.reader`。

## 导航与 UI 外壳

路由定义在 `app/.../ui/Navigation.kt` 的 sealed class `Screen` 中：

```text
library, stats, settings, wheel, notes, reading_lists, opds
search?query={query}
book_detail/{bookId}
reader/{bookId}?chapterIndex={chapterIndex}
```

底部导航只承载书库、统计、设置；宽度 `screenWidthDp >= 600` 时切换为导航栏，其余页面从书库顶栏进入。路由标题保存为 `@StringRes`，避免应用内语言切换后静态字符串冻结。`Screen.Reader.createRoute(bookId, chapterIndex = -1)` 中的 `-1` 表示续读，不传章节参数。

全局主题只在 NavHost 层应用一次：`AppThemeMode`（浅色/深色/跟随系统）与 `ColorSource`（内置/动态/自定义）是独立维度；阅读器正文使用自己的 `ReaderPalette`，不随应用主题改变。窗口 inset 的唯一契约在 `FlowShellScaffold`：外层 `Scaffold` 使用零 `contentWindowInsets` 并消费 shell padding，页面自身的 `Scaffold` 只应用一次状态栏 inset。修改时应同时查看 `ShellWindowInsetsTest`。

## 数据与持久化

### Room

`data/local/AppDatabase.kt` 当前是 version 7，包含 8 个 entity 与 7 个 DAO，`exportSchema = true`。schema 位于 `data/schemas/com.flowreader.app.data.local.AppDatabase/`。迁移由 `app/di/AppModule.kt` 注册：

- `MIGRATION_4_5`：增加 `books.tags`。
- `MIGRATION_5_6`：增加书签 `(bookId, chapterIndex, position)` 索引。
- `MIGRATION_6_7`：增加 `reading_lists` 与 `reading_list_items` 及其约束。

项目禁止 `fallbackToDestructiveMigration()`。备份导入通过 `database.withTransaction` 保持原子性。

### FTS4

`util/FullTextSearch.kt` 在 Room 之外维护 `flowreader_fts.db`，使用 `book_content` + `book_content_fts` 支持书内搜索和全库搜索。虚拟表使用 **FTS4** 而非 FTS5：Android 系统自带 SQLite 未编译 `SQLITE_ENABLE_FTS5`，使用 FTS5 会在真机上报 `no such module: fts5`，而 `sqlite-jdbc` 自带 FTS5 会掩盖该问题。索引文本并非原文，而是 `CjkTokenizer`（`:core`）对原文 `fold()`（仅保留字母数字并转小写）后切出的重叠二元组（bigram）；写入与查询共用同一路径，查询以 FTS4 短语匹配，单字查询使用引号内前缀 `"x*"`。承载原文与 id 的列均以 `notindexed=` 声明，仅 `title_indexed` / `content_indexed` 参与索引；`CjkTokenizer.isSearchableQuery()` 是书内与全库搜索共用的查询闸门。

`flowreader_fts.db` 的 schema 版本存于 `PRAGMA user_version`（当前 `SCHEMA_VERSION = 3`，即 FTS4 迁移）；版本不符即丢弃并重建索引。`indexed_books` 保存每书完成标记（最后写入，以便中断续跑）。索引生命周期统一由 `SearchRepository` 管理：`requestIndexMaintenance()` / `searchChapters()` 只请求维护而不等待完成，`awaitIndexReady()` 等待汇合，`jobMutex` 将并发调用折叠为一次运行，维护任务运行于 `@ApplicationScope`（不得使用 `viewModelScope`）；`indexBook(bookId, force = false)` 供阅读器等入口按需索引且跳过漫画，`rebuildIndex()` 供显式重建，`removeBookFromIndex()` 与 `FullTextSearch.deleteBooks()` 负责失效，`indexProgress` 向搜索界面提供进度。备份恢复在 Room 事务提交后调用 `FullTextSearch.deleteBooks()` 清除旧索引。

索引锁归共享对象 `FullTextSearch.withIndexLock()`，不可重入：每个入口只取一次锁，`rebuildIndex()` 与维护任务在持锁后调用同一私有 `indexBookLocked()`；`deleteBooks()` 自行取锁，调用方不得持锁。`indexChapter()` 在同一事务内 DELETE 后 INSERT 重写章节，不得使用 `INSERT OR REPLACE`（否则 FTS4 外部内容索引残留旧词项）。删除/更新触发器为 `BEFORE DELETE` / `BEFORE UPDATE`，在内容行仍可读时执行 `DELETE FROM book_content_fts WHERE docid = old.id`（FTS4 无 `'delete'` 命令）；查询按 `ORDER BY rowid` 排序（FTS4 无 `rank` 列）。书内查询中的 `book_id` 必须使用 `CAST(? AS INTEGER)`，因为 FTS4 外部内容列没有类型亲和性。`BookDao.searchBooks` / `getBooksByTag` 的 `LIKE` 参数经 `SqlLike.escape()` 转义并声明 `ESCAPE '\'`；搜索历史由 `SearchHistory` 转义编解码。

### DataStore 与缓存

`SettingsRepositoryImpl` 通过 `Context.dataStore` 保存应用主题、语言、阅读设置、目标、搜索历史和 Widget 快照；阅读设置从未进入 Room。章节元数据、正文和封面只有一个缓存入口 `CacheManager`，其容量按可用内存与命中率自适应，并响应系统内存压力；不要新增第二个章节内容缓存。

## 依赖注入与仓库

所有 Hilt 装配集中在 `app/di/AppModule.kt`：

- `DatabaseModule` 提供 `AppDatabase`、迁移和 7 个 DAO。
- `RepositoryModule` 用 `@Binds` 将 10 个 `domain/repository` 接口绑定到 `app/data/repository` 实现。

新增仓库需要同步修改接口、实现、`@Binds`，并补测试。ViewModel 对外暴露不可变 `StateFlow<XxxUiState>`；错误使用 Kotlin 内置 `Result`，旧的自定义 `AppException`/`Result` 已删除。

## 测试与质量门禁

- `./gradlew testDebugUnitTest`：`:app`、`:core`、`:domain`、`:feature:reader` 的 JVM 测试。FTS 行为由 `FullTextSearchEngineTest`（纯 JVM，经 `org.xerial:sqlite-jdbc` 对真实 FTS4 执行仓库 SQL 常量）与 `FullTextSearchAndroidSqliteTest`（Robolectric 加载的 AOSP SQLite 端到端执行交付 DDL/SQL，可捕获平台缺少虚拟表模块）把守，`FullTextSearchQueryTest` 仍校验 SQL 形状；索引生命周期与搜索界面交互分别由 `SearchRepositoryImplTest`、`SearchViewModelTest` 覆盖；PAGED 翻页边界由 `PagedChapterTransitionTest` 覆盖。
- `./gradlew verifyKotlinStyle`：除 `:app` 外的 ktlint，加上全仓 `.kt`/`.kts` Tab 与行尾空白门禁。
- `./gradlew coverageSummary`：文件数量比，不是行覆盖率；当前门槛为 40%，现为 100.0%（72/72）。分母包含 `:core` 主源文件、domain 模型/接口、app 仓库实现和 ViewModel。
- `./gradlew :app:koverVerifyDebug`：Kover 0.9.11 聚合 `:app`、`:core`、`:data`、`:domain`、`:feature:*` 的 debug 单元测试行覆盖率，门槛 20%（当前约 20.9%）；只统计 `src/test`。
- `./gradlew recordRoborazziDebug` / `verifyRoborazziDebug`：Robolectric JVM 截图基准，8 张金样位于 `app/src/test/snapshots/`：两张组件金样（书架浅色、骨架深色）与 `AppShellScreenshotTest` 的外壳金样（浅色/深色、2 倍字体、RTL、设置页、平板导航栏，均注入系统栏 inset）。
- `./gradlew :app:connectedDebugAndroidTest`：`app/src/androidTest` 中的 4 个仪器测试类（`AppLaunchInstrumentedTest` 启动真实 `MainActivity`；`ImportAndReadInstrumentedTest` 经 `ACTION_VIEW` 导入并进入阅读器；`RepositoryAndBackupInstrumentedTest` 在真实平台 SQLite 上验证 Room 笔记/书签/进度 CRUD 与备份往返；`FullTextSearchInstrumentedTest` 验证 FTS4 检索/重索引/删除；共享 `InstrumentedTestGraph` 辅助）与 `.github/scripts/android-smoke.sh`（APK 安装冷启动检查）由 `.github/workflows/android-emulator.yml` 在 API 35 x86_64 AOSP 模拟器执行；该工作流在 `dev`/`main` push、面向 `main` 的 PR 与手动触发时运行，并上传报告、日志与截图 artifact。
- `./gradlew performanceBaseline`：构建 debug/release 并与 `baseline/apk-size.properties` 比较（当前 debug 27810KB / release 11118KB），任一方增长超过 256KB 即构建失败；只有传入 `-PupdatePerformanceBaseline` 才会重写基线；判断体积变化前先做 clean build。

CI 工作流 `.github/workflows/ci.yml` 在 `main`/`dev` push 与面向 `main` 的 PR 上运行，顺序是：`verifyKotlinStyle` → `testDebugUnitTest` → `coverageSummary` → `:app:koverVerifyDebug` → `assembleDebug` → `verifyRoborazziDebug` → `performanceBaseline`。`.github/workflows/build.yml` 对 PR 只构建 debug APK；`release` job 仅在 `v*` 标签推送或手动 `workflow_dispatch` 时运行，校验标签与 `versionName` 一致，从 GitHub Secrets 临时还原发布密钥库，用 `apksigner` 对照 `release-cert.sha256` 校验证书指纹，并在发布正文与附件中提供 APK SHA-256。`.github/workflows/android-emulator.yml` 负责 API 35 x86_64 AOSP 模拟器上的仪器测试与 APK 冒烟测试；`coverageSummary` 与 Kover 均不统计 `app/src/androidTest`。`main` 分支由 ruleset 保护，要求 `verify`、`build`、`emulator` 检查并经 PR 合入，禁止 force-push 与删除。

## 安全边界

所有外部文件名与字节均视为不可信输入：使用 `ImportFileName.sanitize/resolveWithin`，使用解析器的大小上限，ZIP/CBZ 拒绝路径穿越。网络权限只有 `INTERNET`，但 Manifest 仍保留针对旧 Android 的 maxSdk 存储权限；OPDS 与 LAN 备份在每个请求点校验局域网地址。FTS 查询经 `CjkTokenizer.fold()` 作结构性转义，`LIKE` 参数经 `SqlLike.escape()` 转义。ContentProvider 只读暴露元数据与进度，v56.6.2 起需要 `READ_LIBRARY` 运行时权限；FileProvider 只开放 `share_cards/`。发布签名在存在 `keystore.properties` 时使用正式密钥，否则本地/新克隆构建回退 debug 签名；正式发布由工作流从 GitHub Secrets 临时还原密钥库，并以 `release-cert.sha256` 校验产物证书指纹，密钥库与密码绝不进入仓库或工作流文件。详见 [SECURITY.md](SECURITY.md) 与 [AGENTS.md](AGENTS.md)。

## 维护规则

本文件记录“现在是什么”。版本历史放在 [CHANGELOG.md](CHANGELOG.md)，路线图放在 [ROADMAP.md](ROADMAP.md)，不要把未来计划写成已存在的模块或 API。改动模块、依赖方向、数据库 schema、路由或 CI 时，应在同一提交更新本文件及对应的中英文用户/贡献者文档。
