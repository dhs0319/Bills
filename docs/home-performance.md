# Bills 首页推荐与列表页性能优化指南

整理日期：2026-12-13。依据当前工作区源码。本文记录详情页已有做法和首页后续实验，**没有测得首页耗时，也没有证明换 Web 接口会更快**。

建议先回答三个问题：首屏是否发了两次相同请求？第一张可点击的卡片何时出现？卡片出现后还要等多久才看到封面？这三个问题分别对应请求调度、数据与界面、图片加载，修复方式不同。

## 1. 从视频详情页复用什么

| 详情页已做 | 首页怎么用 | 不要照搬的部分 |
| --- | --- | --- |
| [普通视频优先 Web，特殊内容保留 App](../core/video/src/main/java/com/dhs0319/bills/core/video/VideoDetailRepository.kt) | 在同一页面模型下比较接口的速度、有效内容和功能覆盖 | 不因详情页使用 Web 就替换推荐流；不要同时请求两套完整列表竞速 |
| [基础数据先展示，其他信息独立加载](../core/video/src/main/java/com/dhs0319/bills/core/video/WebVideoDetails.kt) | 首批有效卡片可点击，不等下一页、全部封面或搜索推荐词 | 不为每张卡片补调一次详情、UP 主或统计接口 |
| 详情相关推荐按账号和视频缓存 30 秒，最多 4 份；UP 主公开统计缓存 60 秒，最多 16 份 | 优先复用已有列表、滚动位置和进行中的首屏请求 | 详情相关推荐和首页个性化推荐不是同一份数据。不要用固定 TTL 吞掉主动刷新、兴趣提交或账号变化 |
| [局部读取状态，按文字行高预留统计区](../feature/video/src/main/java/com/dhs0319/bills/feature/video/detail/VideoDetailPage.kt) | 封面比例固定；一张卡片操作只影响对应卡片；骨架与真卡按相同字号、列宽检查 | 不把所有标题强制固定为两行，不为可选推荐理由长期留白 |
| [预览只走内存，导航只留恢复参数](../app/src/main/java/com/dhs0319/bills/navigation/VideoNavigation.kt) | 保留 `VideoTarget.src` 已有标题、昵称、头像和封面提示；接口数据到达后以接口为准 | 不把图片、整张卡片或整页 JSON 塞进导航；没有提示时允许走骨架屏 |

## 2. 首页推荐现在怎么加载

**接口：`GET app.bilibili.com/x/v2/feed/index`，App 签名 REST。** `hdFeed` 选择 `APP` 或 `HD` 请求配置，二者使用同一路径。兴趣提交也走该路径，附加兴趣参数。普通推荐与兴趣请求不能相互复用。

```text
应用启动 → 读取 DNS 设置、启动 DNS → prefetchInitialFeed ─┐
推荐页激活 → HomeViewModel.activate → HomePager.start ──┴→ fetchFeed
    → 等待符合条件的预取结果，或直接请求
    → 响应读取、JSON 解析 → 卡片映射和过滤 → 去重、合并、逐页发布
    → 真实网格首帧 → 首屏封面逐张显示
```

| 环节 | 已确认的行为及源码 |
| --- | --- |
| 启动 | [AppInitializer.initialize](../app/src/main/java/com/dhs0319/bills/AppInitializer.kt) 发起推荐预取，并启动三个图片域名的连接预热、播放器准备等任务。预热请求不是推荐接口请求。 |
| 预取 | [FeedRepository](../core/feed/src/main/java/com/dhs0319/bills/core/feed/FeedRepository.kt) 只启动一次初始预取。`idx=0, pull=true, flush=0` 且账号、游客模式匹配、距开始不足 30 秒时可复用，成功消费后清除。普通异常可转直接请求，取消继续抛出。这不是可重复读取 30 秒的列表缓存。 |
| 数据处理 | [BiliRestClient](../infra/network-http/src/main/java/com/dhs0319/bills/infra/network/BiliRestClient.kt) 在 IO 线程读取响应并构造 `JSONObject`；仓库在 `Dispatchers.Default` 映射卡片。翻页 `nextIdx` 来自原始列表末卡，即使末卡被过滤也不能改用最后一张可见卡。 |
| 页面状态 | [HomeViewModel](../feature/home/src/main/java/com/dhs0319/bills/feature/home/HomeViewModel.kt) 独立加载搜索推荐词；有兴趣选择数据时会读取 `interestDone`。下拉刷新使用当前首项 `idx`，兴趣提交会丢弃初始预取并重新加载。 |
| 分页 | [HomePager](../feature/home/src/main/java/com/dhs0319/bills/feature/home/paging/HomePager.kt) 默认目标为新增 20 条，每次加载最多拉 3 页，**每页成功即发布**。推荐刷新把新内容插到旧列表前，保留旧尾游标。已有并发保护、过期结果隔离和去重。 |
| 展示 | [HomeVideoPage](../feature/home/src/main/java/com/dhs0319/bills/feature/home/video/HomeVideoPage.kt) 使用 `identityKey`、`contentType` 和 16:10 封面。[HomeMediaGrid](../feature/home/src/main/java/com/dhs0319/bills/feature/home/paging/HomeMediaGrid.kt) 仅在空列表加载时使用独立骨架网格，有内容即显示；激活页传入 `prefetchScreens = 1`。 |

**如何读请求记录：** 同一次启动里，若第一批只新增 8 条，随后用新的 `idx`、`pull=false` 继续补页，属于现有分页策略。若相同配置下两次 `idx=0, pull=true, flush=0` 时间重叠且没有主动刷新，才优先排查重复首刷。若第二次发生在第一次失败后，则先看重试成本。

## 3. 先建立基线

按一次用户操作分组，用本地递增编号关联预取、页面加载和后续补页。用单调时钟记录各阶段，预取可能早于页面激活，**不要把预取总时长算成用户等待时间**。只记录耗时、计数、配置类别和结果，不写完整 URL、请求头、账号标识、追踪参数或响应正文。

| 记录点 | 采集方式 | 能定位的问题 |
| --- | --- | --- |
| 起点 | 冷启动记录启动及推荐页激活两个时刻；刷新从手势触发计；返回从详情退出计 | 启动准备慢，还是页面激活后慢 |
| 首次调用 | 记录预取开始、激活时已完成/等待中/未命中/失效/失败，以及设置读取和请求发出时刻 | 请求晚发、预取错过、重复请求 |
| HTTP | 分开记录排队、DNS、连接、首字节、响应读完和字节数；标记连接复用 | 网络建立、服务等待或下载慢。不能把 `getSigned` 整体耗时当服务器耗时 |
| 数据 | 分开记录 JSON 构造、`parseResponse`、去重合并、首次非空 `publish`；记录原始数、过滤数、去重后新增数 | 大包解析、有效卡片不足、长列表复制 |
| 首帧 | 首张真实可点击卡片绘制、首张封面显示、首屏可见封面加载完成分别计时；失败单列 | 区分接口慢、Compose 慢和图片慢。不要以 `isRefreshing=false` 代替首帧 |
| 持续使用 | 连续翻页、下拉刷新、详情返回，记录慢帧占比、内存峰值、请求数和滚动位置 | 检查首屏提速是否转移成本到滚动、流量或内存 |

同一设备、构建类型、网络、账号状态、推荐设置和列数下交替跑 A/B。冷启动、热返回、手动刷新、翻页分别统计；区分图片缓存冷热与进程冷热。先做少量排查，正式比较建议每组每场景至少 30 次，记录样本数和失败数；P95 波动大时增加样本，不能只挑最快一次。

| 版本 / 场景 | 样本 / 失败 | 首卡 P50 / P95（ms） | 首图 P50 / P95（ms） | 首批请求数 / KiB | 有效卡片数 | 慢帧占比 |
| --- | --- | --- | --- | --- | --- | --- |
| A 当前实现 | 待测 | | | | | |
| B 单项改动 | 待测 | | | | | |

## 4. 推荐页排查顺序

下列都是**待验证项**，按证据选择改动。一次只改一个主要变量。

1. **核对首刷时序。** `fetchFeed` 在没有预取时直接请求，`prefetchInitialFeed` 只检查预取自身是否启动过。模拟页面先到、预取先到、预取已完成三种顺序。若出现重复首刷，优先在仓库统一协调默认首刷，避免增加第二层缓存。共享请求要区分单个等待者退出与整个请求失效。
2. **核对预取失效与取消。** 当前复用判断没有直接比较 [FeedRequestSettings](../core/settings/src/main/java/com/dhs0319/bills/core/settings/AppSettings.kt)。覆盖 HD、个性化、课程及青少年模式切换。`getSigned` 默认 `cancelWithCaller=false`，检查刷新替换请求、提交兴趣和销毁页面后旧 HTTP 是否仍在读包；只对确实废弃的请求启用取消。保留 `generation` 检查，取消不显示为网络错误。
3. **按有效卡片数调整补页。** 首卡快但流量高时，分开统计 `HomePager` 补批和 [AdaptiveMediaGrid](../core/designsystem/src/main/java/com/dhs0319/bills/core/designsystem/component/AdaptiveMediaGrid.kt) 接近尾部预取。先在推荐页单独试验阈值，不全局修改共享分页默认值。检查平板首屏填充、快速滑到底和空页有界重试。
4. **首卡慢时定位本地开销。** 看设置读取、参数构建、卡片映射、主线程列表合并各占多少。长列表刷新关注 `refreshedItems + oldItems` 的分配。普通与兴趣请求可以共用请求构建逻辑，但不能删掉兴趣参数、账号配置或卡片反馈数据。没有测到瓶颈时不引入新的解析框架。
5. **首图慢或布局跳动时查 UI。** 对照实际卡宽、图片请求尺寸、缓存命中和解码耗时；比较三个域名预热开启与关闭的首图收益。核对大字体、横竖屏、推荐理由、直播标识和菜单占位。检查首项变化与刷新回顶是否重复触发 `scrollToItem(0)`，详情返回应保持原位置。

## 5. 什么时候值得换接口

当首屏主要耗时确实在推荐请求、没有重复拉取、且网络和本地处理已分开计量，再做接口实验。先对照现有 APP 与 HD 配置；如需研究 Web 或 PiliPlus，记录对照项目的版本或提交、真实调用位置、首刷与翻页参数、数据量和缓存策略。不要把详情接口当首页接口，也不要把第三方客户端的体感当成接口实测。

- 每次操作只走一条候选路径。不同接口分别从自己的首屏游标开始，不能混用游标或直接拼接两份推荐结果。
- 比较首卡和首图 P50/P95、每屏有效卡片数、每张有效卡片传输量、失败率及慢帧。若返回更少导致额外补页，计入总成本。
- 核对登录与游客、个性化关闭、青少年和课程模式、兴趣选择、不感兴趣及撤回、视频/直播/动态跳转、来源追踪和刷新边界。缺少必要功能的候选不能直接替换现有实现。
- 只有收益可重复且功能无回归才保留改动。无收益时撤掉实验分支和临时埋点，避免长期维护两套实现。

## 6. 扩展到其他页面

| 页面 | 当前接口与入口 | 首先区分 |
| --- | --- | --- |
| 热门 | [PopularRepository](../core/popular/src/main/java/com/dhs0319/bills/core/popular/PopularRepository.kt) `bilibili.app.show.v1.Popular/Index` | 原始末卡游标 `idx/lastParam/ver` 与过滤后视频数量 |
| 直播推荐 | [LiveRecommendRepository](../core/live/src/main/java/com/dhs0319/bills/core/live/LiveRecommendRepository.kt) `/xlive/app-interface/v2/index/feed` | 关注区与房间列表、封面与直播标识绘制 |
| 听视频 | [ListenRepository](../core/listen/src/main/java/com/dhs0319/bills/core/listen/ListenRepository.kt) `bilibili.app.listener.v1.Listener/RcmdPlaylist` | 首屏顶部卡片与后续分页，列表与取流分别测 |
| 专栏 | [ArticleRecommendRepository](../core/article/src/main/java/com/dhs0319/bills/core/article/ArticleRecommendRepository.kt) `/x/article/recommends/plus` | 列表响应与多图卡片加载 |
| 搜索 | [SearchRepository](../core/search/src/main/java/com/dhs0319/bills/core/search/SearchRepository.kt) `DefaultWords`、`Suggest3`、`SearchAll`、`SearchByType` | 默认词、联想与结果页分别计时；检查输入变化后旧结果是否被丢弃 |
| 动态 | [DynamicRepository](../core/dynamic/src/main/java/com/dhs0319/bills/core/dynamic/DynamicRepository.kt) `DynAll`、`DynAllPersonal` | 主列表与未读请求、富文本和图片布局分别测 |

## 7. 下一轮验收

- [ ] 默认首刷仅一次有效请求；重复、失败重试、正常补页分别有记录。账号或设置变更不显示上一份内容。
- [ ] 首批有效卡片不等补页；刷新保留旧内容和分界线；继续翻页不重复、不跳页；失败可重试。
- [ ] 快速切换标签、详情返回、小窗展开和弱网取消不触发意外刷新、回顶或旧数据覆盖。
- [ ] 保留视频点击后的昵称、标题、头像和封面预览；无预览时正常恢复。检查大字体与窄屏下骨架切换。
- [ ] 复用 [HomePagerTest](../feature/home/src/test/java/com/dhs0319/bills/feature/home/paging/HomePagerTest.kt)；仓库预取的时序、失效和取消另补测试，分页测试不能替代网络层测试。
- [ ] 填写 A/B 表，记录设备、网络、构建版本、实际修改和回退条件。没有对照数据时只报告代码变化。

在仓库根目录运行相关回归检查（不安装到设备）：

```powershell
.\gradlew.bat :feature:home:testDebugUnitTest :core:popular:testDebugUnitTest :app:assembleDebug
```
