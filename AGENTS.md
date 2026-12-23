# Bills 开发指南

适用于整个仓库。Bills 是第三方哔哩哔哩 Android 客户端，主打轻量和高性能，使用 Kotlin、Jetpack Compose、Material 3、Hilt 和协程。优先保持启动快、滚动流畅、资源占用低，沿用现有界面和交互习惯。

## 开始前

- 默认用简体中文沟通，代码如需注释的地方也用中文来注释。用户要求先分析时，先给出方案和取舍，等确认后再改代码。用户要求自行验收界面时，保留本地编译和逻辑测试，跳过安装、启动应用和设备测试。
- 先看 `git status --short` 和相关文件的差异，保留已有工作。修改围绕当前需求，避免无关重排、批量格式化或回退他人的改动。
- 从页面入口追到实际数据源，先找同类页面和公共组件。改共享逻辑前用 `rg` 查调用方，确认影响范围。**修改任何代码前，先列出本次涉及的所有文件与调用链清单；严禁使用 `TODO` 占位符或简化假实现敷衍交付。**只有一个页面需要的行为，优先在调用处配置。
- 以 `settings.gradle.kts`、各模块 `build.gradle.kts` 和实际调用链为准。依赖版本集中在 `gradle/libs.versions.toml`。新增依赖前先确认现有能力能否满足需求。

## 去哪里改

Kotlin 源码通常在各模块的 `src/main/java/com/dhs0319/bills/` 下。先在对应模块按文件名搜索，无需通读整个项目。

| 任务 | 入口和关联代码 |
| --- | --- |
| 应用启动、全局初始化 | `app` 的 `BiliApplication.kt`、`AppInitializer.kt`、`MainActivity.kt`。Coil 全局加载器和图片映射器在 `BiliApplication` 注册 |
| 路由、底栏、跨页跳转 | `app` 的 `navigation/AppNavHost.kt`、`TopLevelRoute.kt` 和各功能的 `navigation/*Navigation.kt`。普通 Compose 页通过 `core/navigation` 的 `billsPage` 复用退场图层。视频路由在 `app` 的 `VideoNavigation.kt`，播放器和内嵌原生视图单独处理 |
| 首页、热门、推荐列表 | `feature/home` 下的 `HomeScreen.kt`、`popular/HomePopularPage.kt`、`paging/HomePager.kt` 和 `HomeMediaGrid.kt`。数据分别看 `core/feed`、`core/popular` 等 |
| 视频详情和播放 | `feature/video` 的 `VideoScreen.kt`、`VideoViewModel.kt`、`detail/VideoDetailPage.kt`。详情数据看 `core/video`，播放会话看 `core/playback`，播放器实现看 `infra/player` |
| 小窗、后台播放、播放通知 | `app` 的 `playback/PlaybackHost.kt`、`PlaybackHostViewModel.kt`、`PlaybackService.kt`。同时检查 `AppNavHost.kt` 中的宿主切换 |
| 个人空间、动态 | `feature/space` 的 `SpaceScreen.kt`、`SpaceTabs.kt`、`SpaceViewModel.kt` 和 `core/space`。空间动态与 `feature/dynamic` 共用 `core/dynamic`，卡片展示各自维护 |
| 评论、表情、提及、私信 | `feature/comment`、`core/comment`、`feature/im`、`core/im`。`feature/video`、`feature/dynamic`、`feature/space` 和 `feature/im` 都依赖 `feature/comment` |
| 登录、设置、本地存储 | `core/auth` 的 `AuthStore.kt`，`core/settings` 的 `AppSettings.kt` 和 `SettingsDataStore.kt`。Room 数据库在相应业务模块内，例如 `core/search` |
| 主题、公共组件、领域模型 | `core/designsystem` 的 `theme`、`component`、`icon`，共享模型和跳转目标在 `core/model`，日志与图片 URL 处理在 `core/common` |
| 网络和协议 | 先找业务 Repository，再看 `infra/network-http`、`infra/network-web`、`infra/network-grpc`。协议源文件在 `infra/protobuf/src/main/proto`，修改源文件后由 Gradle 生成代码 |

## 实现约定

### 状态、请求和数据

- 页面入口负责获取 ViewModel、通过 `collectAsStateWithLifecycle()` 收集状态并连接导航回调。可复用内容接收状态和事件，便于独立预览与测试。可参考 `SpaceScreen` 和 `SpaceContent` 的分工。
- 业务状态和请求由 ViewModel 管理，网络、解析、映射与缓存放到对应 Repository。临时菜单、手势与滚动状态尽量留在使用它们的组件中。只给真正不可变的模型标注 `@Immutable`。
- 复用现有网络客户端、账号来源和 Hilt 注入；**新增或修改注入类的构造参数时，同步核对对应的 Hilt Module 绑定**。先检查接口已有字段与回退路径，避免逐卡补请求。耗时解析、磁盘操作和阻塞调用移出主线程。捕获取消异常时继续抛出 `CancellationException`。
- 刷新、排序、切换账号或分类时，取消或隔离旧请求，防止迟到结果覆盖新状态。缓存要有明确的键、容量和失效条件。修改持久化结构时兼顾已有数据、旧版本默认值和迁移。
- 分页区分首屏、追加、失败重试和结束状态。游标按接口语义推进，防止重复请求和空页循环。只处理新页的去重与映射，避免反复扫描或复制全部历史数据。可参考 `HomePager` 和 `SpacePages`。
- 跳转复用 `VideoTarget`、`SpaceRoute` 等现有模型。导航参数保留恢复所需的标识和上下文，图片、大对象、完整响应留在内存或数据层。

### UI 与性能

- 沿用 `BiliTheme`、`MaterialTheme` 的颜色、字形与圆角，动画遵循 `LocalAnimations`。优先看 `SlidingTabRow`、`HorizontalVideoCard`、`AdaptiveMediaGrid`、`StateMessageCard` 和 `BiliPullToRefreshBox`。
- 根据可用宽度适配手机竖屏、横屏、平板和分屏。检查深浅主题、字体缩放、长标题、系统栏及键盘避让。明确由哪一层消费 Insets，避免重复留白。加载、失败和内容切换时尽量稳定布局。
- 长列表使用稳定且唯一的 `key`，混合卡片按结构提供 `contentType`。把频繁变化的滚动偏移、播放进度和动画值限制在最小读取范围，能在布局或绘制阶段读取的值避免在页面根部读取。
- 昂贵的格式化、富文本解析和测量按实际输入复用。只在派生结果变化明显更少时使用 `derivedStateOf`。避免无界缓存、逐帧分配、常驻轮询和不必要的全页重组。
- 图片优先用 `BiliAsyncImage`、`CoverImage`、`AvatarImage`、`PreviewImageGrid` 和合适的 `BiliImageVariant`。列表按显示尺寸加载缩略图，预览保留原图。检查占位比例、失败回退和旋转后的尺寸变化。
- 保持现有 Media3 播放器复用关系。切换详情、全屏、小窗或后台时，检查 Surface 绑定、播放意图、音频、弹幕时钟和任务释放。避免在页面另建播放器或重复启动进度采样。

## 按任务查阅

- 首页和长列表见 [首页性能指南](docs/home-performance.md)。
- 播放器、后台播放和弹幕见 [播放器状态与性能](docs/player-performance.md) 和 [弹幕渲染与生命周期](docs/danmaku-rendering.md)。
- 评论与输入体验见 [评论性能检查](docs/comment-performance-review.md)、[评论编辑器](docs/comment-editor.md) 和 [私信发送框](docs/im-composer.md)。
- 日志使用项目 [Logger](core/common/README.md)。错误可能进入内存收集器，日志、测试数据和回复中均需隐去账号凭据、Cookie、签名密钥及私人消息。

## 构建与验证

使用 JDK 17、Android SDK 36 和仓库自带的 Gradle Wrapper。最低支持 Android 7.0（API 24）。以下为仓库根目录的 PowerShell 示例，macOS 或 Linux 可将 `.\gradlew.bat` 换成 `sh ./gradlew`。

```powershell
# 仅编译改动的模块
.\gradlew.bat :feature:space:compileDebugKotlin

# 按影响范围选跑 JVM 单元测试
.\gradlew.bat :feature:space:testDebugUnitTest :core:space:testDebugUnitTest
.\gradlew.bat :core:dynamic:testDebugUnitTest :feature:comment:testDebugUnitTest
.\gradlew.bat :core:playback:testDebugUnitTest :infra:player:testDebugUnitTest

# 仅编译界面测试，无需设备
.\gradlew.bat :feature:space:compileDebugAndroidTestKotlin

# 需要在设备上验收时单独运行
.\gradlew.bat :feature:space:connectedDebugAndroidTest

# 检查应用集成及补丁格式
.\gradlew.bat :app:assembleDebug
git diff --check
```

- **常规单模块局部改动，仅运行下方对应的 `:compileDebugKotlin` 和 `:testDebugUnitTest`，默认跳过耗时的 `:app:assembleDebug`。** 仅在改动公共组件、导航、依赖或多个模块时补做应用构建。纯文档改动检查路径、链接和示例即可。
- `src/androidTest` 的实际运行需要兼容设备或模拟器。应用 Debug 包名为 `com.dhs0319.bills.debug`，APK 按 `arm64-v8a` 和 `armeabi-v7a` 拆分，产物在 `app/build/outputs/apk/debug/`。
- 保留增量构建，按需使用 `--offline`。遇到构建失败先查首个具体错误。不要把清理全部缓存、升级工具链或关闭检查当作常规修复手段。
- 交付前复查改动和新增文件。说明完成了什么、哪些检查已通过、哪些尚未验证。性能结论区分代码层面的改进与设备实测，帧率、内存和功耗数值需有可复现的测量依据。
- 仅在任务涉及发布时修改版本、签名、`latest.json` 或 `.github/release-notes.md`。不要提交 `local.properties`、密钥、构建产物和本机配置。
