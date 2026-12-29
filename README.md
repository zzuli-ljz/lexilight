# 词光 · LexiLight

<p>
  <img src="https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin">
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material3-4285F4?logo=android&logoColor=white" alt="Compose">
  <img src="https://img.shields.io/badge/Android-10%2B%20%28API%2029%29-3DDC84?logo=android&logoColor=white" alt="Android">
  <img src="https://img.shields.io/badge/Room-2.6.1-FF6D00" alt="Room">
  <img src="https://img.shields.io/badge/Supabase-Auth%20%7C%20PostgREST%20%7C%20Storage-3ECF8E?logo=supabase&logoColor=white" alt="Supabase">
  <img src="https://img.shields.io/badge/Retrofit-2.11.0-2E7D32" alt="Retrofit">
  <img src="https://img.shields.io/badge/Gradle-8.10.2-02303A" alt="Gradle">
  <img src="https://img.shields.io/badge/release-v1.0.6-1F6F5C" alt="Version">
  <img src="https://img.shields.io/badge/license-MIT-0969DA" alt="License">
</p>

给自己做的成人英语学习 App。原生 Android，数据先落本地 Room，联网再和 Supabase 增量同步；没有社交、支付、广告，也不上架。

| 首页 | 词库 | 背词 |
|---|---|---|
| <img src="docs/screenshots/home.png" width="220" alt="首页"> | <img src="docs/screenshots/library.png" width="220" alt="词库"> | <img src="docs/screenshots/study.png" width="220" alt="背词"> |

---

## 中文

### 能做什么

- **五个词库，20,844 个去重词条**：零基础入门 1,987、四级 4,544、六级 3,991、考研 5,047、雅思 5,275。词条带英美音标、分词性释义、双语例句、固定搭配、词形变化、配图与发音外链；零基础全量补了本地 MP3。19,521 个词条有配图（含 36 张统一风格插画），没有合适配图的词不显示图框。
- **百词斩式四选一**：看英选汉 / 看汉选英，答对显示中文、停 1 秒自动过卡，答错 3D 翻转显示全部内容并可「我认识了，继续」跳过；答对过卡后顶部保留上一个词和释义，防止蒙对却不认识。看单词选释义进卡片自动朗读，看释义选词、拼写、例句填空作答后不论对错才朗读，避免读音泄题；答对/答错各有柔和提示音。
- **三种题型随时切**：四选一、拼写（看中文 + 音标拼单词，带提示）、例句 / 搭配挖空选词；选项不足时自动退回四选一，不会出现空选项。
- **四种学习来源**：当前学习词库、自定义词本、收藏夹、首页「易错词重练」。非词库来源直接按来源词开练，不受每日配额和到期时间限制；自定义词本可在词库页新建，手动加词或批量导入时指定加入。
- **学习队列按实际配额来**：每批最多 20 张，写进 `local_prefs.study_session`，中途退出再进来接着学；新词/复习不够时不硬凑 60。SM-2 间隔重复决定复习时间。
- **当前学习词库**：切换词库要二次确认，学习、复习、首页统计和进度都限定在这个库里。
- **阅读查词**：文章内点词查释义，支持本地词形还原（复数/时态/比较级等）与有道公开词典在线兜底；查不到原形时也能给出释义，收藏复用原形词条。正文按状态分色高亮（生词蓝下划线 / 已学灰 / 已收藏橙），文末「本篇生词」列出最多 12 个未学词，可点查或一键加入收藏。
- **发音通道**：单词走自托管 `word-audio` MP3 → 在线语音 → 系统 TTS；句子与短文走在线英文语音 → 系统 TTS，长文按句分段播放，在线失败自动降级。
- **其他页面**：首页字典式搜词直达单词详情卡片；「最近学过」单词列表；收藏页（可直接背诵收藏词）；收藏短文；打卡热力图、掌握度分布等图表；全局字号四档（0.9 / 1.0 / 1.12 / 1.25，只缩放 sp 不动 dp）；亮/暗主题；本地提醒。
- **在线更新**：`app-dist` 桶托管 `version.json`、`remote.json` 和 APK。远程配置下发首页公告、学习提示、默认配额、底部 Tab 显隐与文案，改完即生效；APK 更新支持应用内检查、流式下载、SHA-256 校验和直接拉起系统安装。
- **本地管理后台**：`admin/index.html` 纯静态页面，管词库、单词导入、统计、阅读短文、发布 APK 和热更新配置。

### 技术栈

| 层 | 选型 | 版本 |
|---|---|---|
| 语言 / 构建 | Kotlin、Gradle、AGP | 2.0.21 / 8.10.2 / 8.7.3 |
| UI | Jetpack Compose、Material 3、Navigation Compose、自绘 `ImageVector` | BOM 2024.12.01 / 2.8.5 |
| 本地存储 | Room（KSP）、DataStore Preferences | 2.6.1 / 1.1.1 |
| 网络 | Retrofit、OkHttp、kotlinx.serialization、Coroutines | 2.11.0 / 4.12.0 / 1.7.3 / 1.9.0 |
| 图片 | Coil Compose（250MB 磁盘缓存） | 2.7.0 |
| 后端 | Supabase Auth（邮箱 OTP + 密码）、PostgREST、Storage、RLS | — |
| 后台 | 原生 HTML/CSS/JS + `@supabase/supabase-js@2`，Python 本地同源代理 | — |
| 最低支持 | Android 10 (API 29)，targetSdk 35，JDK 17 | — |

### 目录

```text
docs/01-UI-DESIGN.md          配色、字体、图标、页面与动效设计
docs/screenshots/             首页 / 词库 / 背词截图
supabase/schema.sql           建表、RLS、触发器、Storage 桶
supabase/upgrade_*.sql        字段扩展、公共短文只读策略
android/                      Gradle 工程，minSdk 29
  app/src/main/java/com/lexilight/app/
    core/                     配置、远程配置、应用内更新、TTS、音频、提示音
    data/local/               Room 实体、DAO、Database
    data/remote/              Retrofit 接口、GoTrue 鉴权、SessionStore
    data/sync/SyncManager.kt  双向增量同步
    domain/sm2/SM2.kt         间隔重复算法
    feature/                  auth / home / study / library / dictionary /
                              favorites / reading / settings / reminder / nav
    theme/ ui/                亮暗语义色、字号缩放、组件、自绘图标、图表
admin/index.html              本地静态管理后台
admin/start_admin.py          本地同源代理，绕开浏览器 file:// 跨域限制
scripts/                      词库全量导入、图片与音频上传、自动配图脚本
assets/                       词库封面、单词插画与生成网格原图
```

### 同步怎么跑

本地 Room 是唯一数据源，所有写操作先落 `sync_state = PENDING`，联网后走 `pushAll()` → 游标回退 2 秒 → 分页 `pullAll()` → 按 `updated_at` 取较新值（LWW），删除用 `is_deleted` 软删传播。推送顺序上 `word_item` 在 `user_word` 之前，避免阅读页新收藏单词时触发外键 409。公共词库、公共单词只读，用户私有表按 `user_id = auth.uid()` 隔离；公共短文按 `is_saved = false` 对所有登录用户开放，同步时全量分页拉取，不依赖游标。换账号后同步前会自动清理本地残留的其他账号私有数据并重置私有表游标，只推当前登录账号的变更，避免被 RLS 拒绝（403）导致整批失败；同步失败按 5s→10s→20s→40s→60s 指数退避自动重试。

### 本地跑起来

1. Supabase 建项目，SQL Editor 执行 `supabase/schema.sql`，再按需执行 `supabase/upgrade_word_fields.sql` 和 `supabase/upgrade_public_articles.sql`。
2. 在 `android/local.properties` 里加两行（这个文件不入库）：
   ```properties
   supabase.url=https://YOUR_PROJECT.supabase.co
   supabase.anon_key=YOUR_PUBLISHABLE_OR_ANON_KEY
   ```
3. JDK 17 打开 `android/`，`./gradlew assembleDebug`，安装到 Android 10+ 设备。App 内只放 publishable/anon key。
4. 管理后台：把 `admin/local-config.js.template` 复制为 `admin/local-config.js`，填 Project URL 和 Legacy `service_role`（`eyJ...` 开头；新版 `sb_secret_...` 不能在浏览器里用），然后双击 `admin/start_admin.bat` 或执行 `python admin/start_admin.py`，访问 `http://127.0.0.1:8765/`。走本地同源代理是为了绕开浏览器对 `file://` 页面的跨域和代理干扰。
5. 词库导入（可选，仓库已带封面与插画素材）：
   ```bash
   export SUPABASE_URL="https://YOUR_PROJECT.supabase.co"
   export SUPABASE_SECRET_KEY="YOUR_SERVICE_ROLE_OR_SECRET_KEY"
   python scripts/import_all_libs.py --with-covers --images-dir assets/word-images
   python scripts/upload_word_images.py
   ```
   批量补图（可选，云端词条已有配图则不必重跑）：`scripts/fill_word_images.py` 用 Pixabay 免费图库按名词词性与 tags 匹配抓图，`scripts/fill_abstract_images.py` 先用智谱免费模型把抽象词转成具象搜索词再抓图；两个脚本各自从 `.toolchain/pixabay.key`、`.toolchain/llm.key` 读取密钥（该目录已 gitignore），全程无大模型生图。

### 已知边界

- 词表来自 `KyleBing/english-vocabulary` 的开源词表，释义/例句经免费词典 API 补充；免费接口没有 SLA，导入脚本带限速和失败跳过。
- 阅读查词兜底（有道公开词典）、例句与短文在线朗读（百度翻译语音）都依赖第三方免费接口；设备如果既没联网又没装系统 TTS 引擎，就没有发声通道。
- 跟读是本地词级文本比对，不接付费语音打分。
- 自用项目，管理后台的 `service_role`、Pixabay / 模型 Key 只放本机 gitignored 文件，不要提交或部署。

---

## English

### What it does

A personal vocabulary app for adult English learners. Native Android, local-first with Room, incremental sync to Supabase. No social features, payments, ads, or Play Store release.

- **Five word lists, 20,844 unique entries**: Beginner 1,987 / CET-4 4,544 / CET-6 3,991 / Postgraduate 5,047 / IELTS 5,275. Each entry carries UK/US IPA, part-of-speech definitions, bilingual examples, collocations, inflections, illustrations, and a pronunciation link; the entire Beginner list also has self-hosted MP3 audio. 19,521 entries have artwork (including 36 illustrations in one consistent style); words without a good match show no image frame.
- **Four-choice quiz**: recognize meaning from the word or the word from its meaning. Correct answer shows the Chinese meaning for 1 second, then advances; wrong answer flips the card to reveal everything, with an "I know it, skip" action. A pill above the next card keeps the previous word and its meaning in view. Word-to-meaning cards are read aloud on entry; meaning-to-word, spelling, and cloze stay silent until you answer (right or wrong), so audio never gives away the answer. Soft confirmation/error tones play on answer.
- **Three question modes**: four-choice, spelling (Chinese prompt + IPA, with hints), and sentence/collocation cloze. When there are not enough distractors it falls back to four-choice instead of rendering empty options.
- **Four study sources**: the active word list, custom wordbooks, favorites, and a "mistakes review" entry on the home screen. Non-list sources skip daily quotas and due-date filtering; custom wordbooks can be created from the Library tab and assigned during manual entry or bulk import.
- **Honest daily queue**: batches of up to 20 persisted in `local_prefs.study_session` so quitting mid-session resumes where you left off. No padding the queue to 60 when there are not enough due words. SM-2 schedules reviews.
- **Active word list**: switching requires confirmation; study, review, and progress are scoped to the selected list.
- **Reading lookup**: tap any word in an article for its definition, with local lemmatization (plurals, tenses, comparatives) and an online fallback to Youdao's public dictionary JSON; saving reuses the base-form entry. Words are colour-coded by state (new: blue underline, learned: grey, saved: orange), and an "in this article" section lists up to 12 unlearned words with tap-to-look-up and add-all-to-favorites.
- **Audio channels**: words go self-hosted `word-audio` MP3 → online speech → Android system TTS; sentences and articles go online speech → system TTS in sentence-sized chunks, falling through automatically when online audio fails.
- **Also included**: dictionary-style search on the home screen that jumps straight to the word card, "recently studied" list, favorites tab (study your saved words directly), saved articles, charts, four global font scales (0.9 / 1.0 / 1.12 / 1.25, sp only so dp layouts never break), light/dark themes, local reminders.
- **In-app updates**: `app-dist` Storage bucket hosts `version.json`, `remote.json`, and APK builds. Remote config pushes the home notice, study tip, default quotas, and bottom-tab visibility/labels without a reinstall. APK updates support in-app version check, streamed download with progress, SHA-256 verification, and system installer handoff.
- **Local admin console**: `admin/index.html`, a static page for word lists, word import, stats, reading articles, APK releases, and remote config.

### Stack

| Layer | Choice | Version |
|---|---|---|
| Language / build | Kotlin, Gradle, AGP | 2.0.21 / 8.10.2 / 8.7.3 |
| UI | Jetpack Compose, Material 3, Navigation Compose, hand-drawn `ImageVector` | BOM 2024.12.01 / 2.8.5 |
| Local data | Room (KSP), DataStore Preferences | 2.6.1 / 1.1.1 |
| Networking | Retrofit, OkHttp, kotlinx.serialization, Coroutines | 2.11.0 / 4.12.0 / 1.7.3 / 1.9.0 |
| Images | Coil Compose (250MB disk cache) | 2.7.0 |
| Backend | Supabase Auth (email OTP + password), PostgREST, Storage, RLS | — |
| Admin | Plain HTML/CSS/JS + `@supabase/supabase-js@2`, Python local same-origin proxy | — |
| Minimum | Android 10 (API 29), targetSdk 35, JDK 17 | — |

### Sync model

Room is the source of truth. Every write is marked `sync_state = PENDING`, then on connectivity `pushAll()` runs, the sync cursor is rewound by 2 seconds, `pullAll()` pages through remote changes, and conflicts resolve by `updated_at` (last write wins). Deletes propagate as `is_deleted`. `word_item` is pushed before `user_word` so a newly saved word from the reading view never hits a foreign-key 409. Public lists and words are read-only; private tables are isolated by `user_id = auth.uid()`. Public articles (`is_saved = false`) are visible to all signed-in users and pulled in full each sync rather than by cursor. On account switch, leftover private rows from other accounts are purged and private-table cursors reset before pushing, and only the current user's changes are uploaded — otherwise an RLS rejection (403) fails the whole batch. Failed syncs retry with exponential backoff (5s → 10s → 20s → 40s → 60s).

### Setup

1. Create a Supabase project and run `supabase/schema.sql`, plus `supabase/upgrade_word_fields.sql` and `supabase/upgrade_public_articles.sql` as needed.
2. Add to `android/local.properties` (gitignored):
   ```properties
   supabase.url=https://YOUR_PROJECT.supabase.co
   supabase.anon_key=YOUR_PUBLISHABLE_OR_ANON_KEY
   ```
3. Open `android/` with JDK 17 and run `./gradlew assembleDebug`. Only the publishable/anon key belongs in the APK.
4. For the admin console, copy `admin/local-config.js.template` to `admin/local-config.js` and fill in the Project URL and a Legacy `service_role` key (`eyJ...`; `sb_secret_...` is blocked in browsers). Run `python admin/start_admin.py` (or double-click `admin/start_admin.bat`) and open `http://127.0.0.1:8765/`. The local same-origin proxy avoids browser CORS and proxy issues when opening from disk.
5. Optional data import:
   ```bash
   export SUPABASE_URL="https://YOUR_PROJECT.supabase.co"
   export SUPABASE_SECRET_KEY="YOUR_SERVICE_ROLE_OR_SECRET_KEY"
   python scripts/import_all_libs.py --with-covers --images-dir assets/word-images
   python scripts/upload_word_images.py
   ```
   Bulk illustrations (optional; the hosted word lists already have them): `scripts/fill_word_images.py` fetches noun photos from Pixabay and filters by tags, while `scripts/fill_abstract_images.py` first asks Zhipu's free model for concrete visual search terms. Keys live in gitignored `.toolchain/pixabay.key` and `.toolchain/llm.key`; no image generation model is used.

### Caveats

- Word lists derive from the open-source `KyleBing/english-vocabulary` dataset, enriched through free dictionary APIs with no SLA; the import scripts rate-limit and skip failures.
- Reading lookup (Youdao public dictionary) and online speech for sentences/articles (Baidu Translate TTS) rely on third-party free endpoints. If a device is offline and has no system TTS engine installed, nothing will be spoken.
- Pronunciation practice is local word-level text comparison, not paid speech scoring.
- Personal project: `service_role`, Pixabay and model keys stay in gitignored local files. Never commit them or deploy the admin console.

## License

MIT
