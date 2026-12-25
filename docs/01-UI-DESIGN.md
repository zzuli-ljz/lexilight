# LexiLight 词光 — UI 设计方案

> 成人英语学习 APK（个人自用）· 原生 Android / Kotlin / Jetpack Compose · 设计基线 Android 10 (API 29)
> 视觉定位：**干净治愈学习风**，图文卡片、柔和动效、独立原创视觉体系，不复用百词斩素材。

---

## 1. 设计原则

| 原则 | 落地方式 |
| --- | --- |
| 图文并茂 | 词库有封面、单词有配图、空状态有矢量插画、统计有图形；拒绝纯文字按钮堆砌 |
| 大字体与呼吸感 | 正文 16sp 起，标题 20~32sp，卡片内边距 16~20dp，触控目标 ≥ 48dp |
| 本地优先的可感知性 | 顶栏常驻「同步状态胶囊」，离线/同步中/成功/失败均有独立视觉 |
| 全部图标自绘 | 统一 `ImageVector` 矢量图标库 + 矢量启动图标，禁止 emoji 充当图标 |
| 双主题一致 | 亮色/暗色共用语义色槽（Semantic Token），仅替换色值，不改结构与层级 |

---

## 2. 配色规范（Semantic Tokens）

### 2.1 亮色主题 Light

| Token | 色值 | 用途 |
| --- | --- | --- |
| `bgCanvas` | `#F6F9F6` | 页面底色（柔白微绿，降低长时间阅读疲劳） |
| `bgSurface` | `#FFFFFF` | 卡片、底部栏、弹窗表面 |
| `bgSurfaceAlt` | `#EDF4EF` | 二级容器、进度条轨道、标签底 |
| `brandPrimary` | `#3E8E7E` | 主按钮、选中态、进度环主色（松绿） |
| `brandPrimarySoft` | `#D8EEE6` | 主色浅底、选中胶囊 |
| `brandSecondary` | `#E8A87C` | 打卡/成就点缀（暖杏橙） |
| `brandAccent` | `#7C9EE8` | 新词、链接、辅色（雾蓝） |
| `textPrimary` | `#21332E` | 主标题、单词主体 |
| `textSecondary` | `#667A73` | 释义、说明、时间戳 |
| `textOnPrimary` | `#FFFFFF` | 主色按钮文字 |
| `outline` | `#DFE8E2` | 卡片描边、分割线 |
| `stateSuccess` | `#4CAF87` | 同步成功、掌握 |
| `stateWarning` | `#E5A94C` | 模糊、同步中 |
| `stateDanger` | `#D96B6B` | 不认识、同步失败 |

### 2.2 暗色主题 Dark

| Token | 色值 | 用途 |
| --- | --- | --- |
| `bgCanvas` | `#111916` | 页面底色（深墨绿灰，非纯黑） |
| `bgSurface` | `#1B2521` | 卡片表面 |
| `bgSurfaceAlt` | `#25322C` | 二级容器 |
| `brandPrimary` | `#6FD1B8` | 主色（提亮保证对比度 ≥ 4.5:1） |
| `brandPrimarySoft` | `#233E36` | 主色浅底 |
| `brandSecondary` | `#F0B68A` | 暖杏橙 |
| `brandAccent` | `#9CB8F5` | 雾蓝 |
| `textPrimary` | `#EAF2EE` | 主文字 |
| `textSecondary` | `#9DB0A8` | 次文字 |
| `textOnPrimary` | `#10201B` | 主色按钮文字（暗色下用深字） |
| `outline` | `#2D3C35` | 描边 |
| `stateSuccess` | `#64D1A5` | 成功 |
| `stateWarning` | `#F0BD6B` | 警示 |
| `stateDanger` | `#EE8585` | 失败 |

### 2.3 掌握状态语义色（双主题共用色槽）

| 状态 | Token | 亮色 | 暗色 |
| --- | --- | --- | --- |
| 新词 New | `masteryNew` | `#7C9EE8` | `#9CB8F5` |
| 学习中 Learning | `masteryLearning` | `#E5A94C` | `#F0BD6B` |
| 熟悉 Familiar | `masteryFamiliar` | `#56B98F` | `#64D1A5` |
| 已掌握 Mastered | `masteryMastered` | `#3E8E7E` | `#6FD1B8` |

---

## 3. 字体与排版规范

| 层级 | 字号 / 行高 | 字重 | 使用场景 |
| --- | --- | --- | --- |
| Display | 34sp / 42sp | Bold | 背词卡片主单词、打卡大字 |
| Headline | 26sp / 34sp | Bold | 页面标题、今日学习数 |
| Title | 20sp / 28sp | SemiBold | 卡片标题、词库名 |
| Body | 16sp / 24sp | Medium | 释义、例句、正文 |
| Label | 14sp / 20sp | Medium | 标签、音标、次要信息 |
| Caption | 12sp / 18sp | Regular | 时间戳、统计脚注 |

- 数字统一 `FontFeatureSettings("tnum")` 等宽数字，避免统计跳动。
- 英文优先圆润无衬线字体栈（系统默认 + `Nunito` 可选内置），中文使用系统黑体，不额外下载字体包。

---

## 4. 组件规范（均独立封装）

| 组件 | 文件 | 形态与状态 |
| --- | --- | --- |
| `LexiButton` | `CommonComponents.kt` | 主/次/文字三型；正常、按压（缩放 0.97 + 加深）、禁用、选中（主色浅底 + 描边）；圆角 16dp，高 52dp |
| `LexiCard` | `CommonComponents.kt` | 圆角 24dp，1dp 描边，柔和阴影；支持 `onClick` 按压反馈 |
| `SyncStatusPill` | `CommonComponents.kt` | 顶栏胶囊：Idle（离线云图标）/ Syncing（旋转矢量环）/ Success（勾 + 时间）/ Failure（感叹号 + 重试） |
| `EmptyState` | `CommonComponents.kt` | 自绘矢量插画（书页 + 星光 + 收藏夹）＋ 主说明 ＋ 引导按钮，绝不空白 |
| `WordImage` | `WordImage.kt` | Coil 加载 Supabase Storage 签名/公开 URL → 磁盘缓存 → 内存缓存；加载中骨架微光、失败矢量占位图；支持重试 |
| `MasteryBadge` | `CommonComponents.kt` | 四态胶囊标签，带状态色点 |
| `ProgressRing` | `Charts.kt` | 环形进度（今日目标），支持动画扫掠 |
| `StudyHeatmap` | `Charts.kt` | 近 16 周日历热力图，5 级色阶 |
| `MasteryDonut` | `Charts.kt` | 掌握分布环形图 + 图例 |
| `DailyBarChart` | `Charts.kt` | 近 7 日学习量柱状图 |

---

## 5. APP 启动图标设计描述

**名称：词光 LexiLight**

- **外轮廓**：自适应图标（Adaptive Icon），安全区 66dp 内的圆角方形（squircle），底色为松绿 `#3E8E7E` → 青蓝 `#5AA9A0` 的 135° 线性渐变，暗色模式启动时同色系不反色以保持品牌识别。
- **主图形**：一本**展开的书**抽象为两片对称上扬的羽翼／书页，用 2.5dp 圆头描边 + 半透明填充绘制，象征"阅读与轻盈记忆"；书页中缝向上延伸出一道柔和光束，象征"点亮词义"。
- **点睛**：书页上方偏右一枚四角星（原创矢量路径，非 emoji），代表每次记住一个词时的"顿悟瞬间"。
- **风格约束**：纯几何矢量、无文字、无 emoji、无渐变溢出安全区；缩放到 48×48 像素时四角星和书页折线仍清晰。
- **资源落地**：
  - `res/drawable/ic_launcher_background.xml`（矢量渐变底）
  - `res/drawable/ic_launcher_foreground.xml`（矢量书页 + 光束 + 四角星，viewBox 108×108）
  - `res/mipmap-anydpi-v26/ic_launcher.xml` / `ic_launcher_round.xml`（引用上面两层）
  - 低版本 API 29 仍走 anydpi-v26 自适应图标即可。

---

## 6. 页面结构与流程图

```
[启动 Splash]
   │  读取 SessionStore
   ├─ 无有效会话 ──▶ [登录 / 注册 / 重置密码] ──▶ 签发 JWT 持久化
   └─ 有会话 ──────┐
                   ▼
        ┌──────[首页仪表盘 Home]──────┐
        │  底部 4 Tab：首页 / 词库 / 阅读 / 我的
        ├── 今日进度环 + 新词/复习双入口
        ├── 连续打卡 + 热力图 + 7日柱状
        └── 同步状态胶囊（全局）
                   │ 点击「开始学习」
                   ▼
        [背词卡片流 Study]
          新词学习 ── 穿插 ── 复习任务
          卡片正面(单词+配图+音标) ──翻转── 背面(释义+例句+TTS)
          [认识 / 模糊 / 不认识] ──▶ SM2 更新 ──▶ 写入 Room ──▶ 入同步队列
                   │ 全部完成
                   ▼
        [学习结算 + 打卡成功动画] ──▶ 回首页

[词库 Library] ──▶ 公共词库卡片(封面/难度/进度条) ──▶ 词库详情(搜索/筛选)
                 └─▶ 自定义词本(封面) ──▶ 手动加词 / 粘贴批量导入 / 单词详情

[阅读 Reading] ──▶ 文章列表(配图) ──▶ 阅读器 ──点任意词──▶ 释义弹卡
                                                    └──▶ 一键加入生词本

[我的 Profile] ──▶ 统计详情 / 主题切换 / 每日提醒 / 每日新词量 / 手动同步 / 导出 JSON / 退出登录
```

---

## 7. 关键页面视觉说明

### 7.1 首页仪表盘
- 顶部：问候语 + 日期 + 右侧 `SyncStatusPill`，下方横向"连续打卡 N 天"暖杏橙卡片（带矢量火焰/星光图标）。
- 主卡：今日目标 `ProgressRing`（环内大号「已完成 / 目标」），右侧上下两块色块分区：新词待学（雾蓝）、待复习（松绿），各带大号数字与圆角主按钮。
- 中部：近 7 日柱状图卡片 + 掌握分布环形图卡片，双列或纵向自适应。
- 底部：近 16 周学习热力图卡片 + 最近学习记录列表。

### 7.2 词库选择
- 顶部搜索框 + 难度筛选胶囊（全部 / 零基础 / 四级 / 六级 / 考研 / 自定义）。
- 两列网格卡片：上方 16:9 封面图（`WordImage` 带骨架和占位），下方词库名、难度标签、简介两行截断、掌握进度条（已掌握 / 总词数）。
- 卡片右下角悬浮圆形"+"按钮更快建自定义词本；列表数据来自 Room，不写死。

### 7.3 背词卡片（核心）
- 卡片占屏主区域，圆角 28dp，带轻微阴影，支持 `graphicsLayer { rotationY }` 3D 翻转（正面 0°，背面 180°，400ms `FastOutSlowInEasing`）。
- **正面**：上方配图（4:3，占卡高约 45%，圆角 20dp）；中部超大单词 Display 34sp；下方音标（美/英可切换）+ 喇叭矢量图标触发系统 TTS；底部提示"上滑看释义 / 点击翻转"。
- **背面**：保留配图缩略与单词小标题；分层展示中文释义（加粗主义 + 次要义）、双语例句（英文 + 中文分行，点击例句朗读）、词库来源标签。
- **三态按钮**：`不认识`（危险色描边）、`模糊`（警示色描边）、`认识`（主色实心），宽度三分，按压缩放 0.96，提交后卡片带方向滑出动画（左：不认识 / 上：模糊 / 右：认识）并立即加载下一张。
- 支持手势滑动翻卡与左右滑判定；顶部显示当前进度 `12 / 30` 与环形进度条；右上角收藏与难度标记。

### 7.4 阅读器
- 米白纸张质感卡片（暗色下为深墨绿灰），行高 1.7，字号 18sp，段间距 20dp，题图 16:9。
- 点击任意英文单词 → 底部弹出 `ModalBottomSheet` 释义卡（单词、音标、释义、TTS、加入生词本按钮），动效 `spring(dampingRatio = 0.82)`。
- 顶部收藏/保存文章按钮，保存后写入 `reading_article` 并参与同步。

### 7.5 弹窗 / 下拉 / 切换
- 弹窗：`ModalBottomSheet` 或居中对话框，入场 fade + scale 0.94→1.0，遮罩渐显，265ms。
- 下拉刷新：`PullToRefreshBox`，指示器为自绘旋转书页矢量图标，触发后调用 `SyncManager.syncNow()`。
- 主题切换：颜色通过 `animateColorAsState` 平滑过渡，无闪烁重启。

---

## 8. 交互细节与反馈设计

| 场景 | 设计 |
| --- | --- |
| 点击反馈 | 所有可点击卡片/按钮具备 `pressScale(0.97)` + 涟漪；三态按钮额外改变背景/描边/图标 |
| 滑动翻卡 | 阈值 96dp 或速度 > 600px/s；未达阈值弹性回弹 `spring` |
| 下拉刷新 | 下拉超过 72dp 释放即触发同步，同步期间顶部胶囊旋转 |
| 同步状态 | 胶囊四态：离线（云+斜线）、同步中（旋转环）、成功（勾+「刚刚同步」）、失败（感叹号+点击重试）；失败下方附可展开异常说明 |
| 空状态 | 专属矢量插画 + 一句话说明 + 主行动按钮：无词库/无待学/无搜索结果/无收藏/无阅读/无网络 |
| 打卡成功 | 全屏轻遮罩 + 环形描边扫掠 + 四角星绽放 + 连续天数数字滚动动画，1.8s 自动收起，可点击跳过 |
| 发音 | TTS 播放时喇叭图标出现扩散声波矢量动画；不可用则提示"系统 TTS 未就绪" |

---

## 9. 图标清单（全部自绘 `ImageVector`，无 emoji）

`Home`、`LibraryBook`、`BookOpen`、`Reader`、`User`、`CloudSync`、`CloudOff`、`CheckCircle`、`AlertCircle`、`Speaker`、`Star`、`StarFilled`、`Bookmark`、`BookmarkFilled`、`Search`、`Plus`、`Close`、`ArrowBack`、`ArrowForward`、`FlipCard`、`Refresh`、`Settings`、`Moon`、`Sun`、`Bell`、`Download`、`Upload`、`Trash`、`Edit`、`Filter`、`Calendar`、`Chart`、`Trophy`、`Target`、`Sparkle`、`Menu`、`More`、`Retry`、`Mic`、`Play`、`Pause`、`ToggleCheck`。

统一规格：24×24dp viewport，圆头圆角描边 `strokeWidth = 2dp`，`StrokeCap.Round`，`StrokeJoin.Round`；填充态使用主色浅底 + 主色描边。
