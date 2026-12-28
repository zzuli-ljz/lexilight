# v1.0.5 (versionCode 6)

## 中文

这一版把学习方式从单一的「四选一」扩成了四种来源 × 三种题型，阅读页也能看出哪些词没学、哪些已收藏。顺手修掉了换账号后同步一直报 403 的问题。

### 本次更新

- **自定义词本 / 收藏夹直接背**：词库页的自定义词本卡片多了「背诵」按钮；收藏页新增「背诵收藏的单词」。这两种来源不按每日配额和到期时间筛选，点进去就能练。
- **错词专项复习**：首页新增「易错词重练」，把答错过的词单独拉出来复习。
- **拼写 / 听写题型**：背词页顶部可在四选一、拼写、例句填空之间切换。拼写题给中文释义和音标，输入单词后提交，答对自动进入下一词。
- **例句 / 搭配挖空**：从词条的例句或固定搭配中挖掉目标词，四个选项选词填空；凑不出四个选项时自动退回四选一。
- **阅读生词高亮与本篇生词表**：正文按状态上色——生词蓝色下划线、已学灰色、已收藏橙色；文末列出本篇最多 12 个未学词，可以逐个点查，也可以「全部加入收藏」。
- **修复同步失败（403 / RLS）**：换过账号后，本地残留的旧账号学习记录会被一起上传，被 RLS 拒绝导致整批同步失败。现在同步前会清理其他账号的本地私有数据、重置私有表游标，并且只上传当前登录账号的变更；受影响的累计已学等统计也会回正。

### 自 v1.0.1 以来

- **v1.0.2**：阅读非原形词查不到释义——补了本地词形还原（WordLemmatizer）和有道公开词典在线兜底，并回填了词库的 `forms_json`；修复后台发布热更新配置时毫秒时间戳导致 App 解析失败的问题。
- **v1.0.3**：背词页点收藏立即同步；检查更新区分「有新版 / 已是最新 / 检查失败」；同步失败按 5s→10s→20s→40s→60s 自动退避重试。
- **v1.0.4**：自定义词本与收藏直背、错词重练、拼写题型、例句挖空、阅读生词高亮与本篇生词表。
- **v1.0.5**：修复换账号残留数据引发的同步失败。

### 安装

下载 `LexiLight-debug.apk` 安装，Android 10 及以上。已经装了旧版本的，打开 App 到「我的 → 版本与更新 → 检查更新」可以直接下载并覆盖安装。

- 大小：30,883,296 bytes（约 29.5 MB）
- SHA-256：`441f9f71447d98504954c5b900070bcdf4dfbdc580d32322c404f99a4b3bd008`

仓库依旧不含任何 Supabase 密钥，自己部署按 README 配 `android/local.properties` 和 `admin/local-config.js`。

## English

This release turns studying into four sources × three question modes, adds state-coloured words and an in-article vocabulary list to Reading, and fixes the 403 sync failure that showed up after switching accounts.

### What's new

- **Study custom wordbooks and favorites directly**: custom wordbook cards in Library now have a Study button, and Favorites has "Study saved words". These sources skip daily quotas and due-date filtering.
- **Mistakes review**: a new "Review mistakes" entry on the home screen drills words you answered wrong.
- **Spelling mode**: switch between four-choice, spelling, and sentence cloze at the top of the study screen. Spelling shows the Chinese meaning and IPA, then checks your typed answer.
- **Sentence / collocation cloze**: the target word is blanked out in an example or collocation, with four options (falls back to four-choice when four options can't be built).
- **Reading highlights and article vocabulary**: words are coloured by state (new: blue underline, learned: grey, saved: orange); a section at the end lists up to 12 unlearned words with tap-to-look-up and add-all-to-favorites.
- **Sync fix (403 / RLS)**: leftover private rows from a previous account were uploaded together with the current user's changes and rejected by RLS, failing the whole batch. Sync now purges other accounts' local private data, resets private-table cursors, and uploads only the signed-in user's rows; stats return to normal as well.

### Since v1.0.1

- **v1.0.2**: local lemmatizer + Youdao public dictionary fallback for inflected words in Reading, `forms_json` backfilled; fixed the remote-config `version` millisecond timestamp issue.
- **v1.0.3**: favorites sync immediately from the study screen; update check distinguishes available / up to date / failed; exponential backoff retries on sync failure.
- **v1.0.4**: custom wordbooks and favorites as study sources, mistakes review, spelling, cloze, reading highlights and vocabulary list.
- **v1.0.5**: sync failure after account switch fixed.

### Install

Download `LexiLight-debug.apk` (Android 10+). Existing installs can update from "Me → Version & updates → Check for updates".

- Size: 30,883,296 bytes (~29.5 MB)
- SHA-256: `441f9f71447d98504954c5b900070bcdf4dfbdc580d32322c404f99a4b3bd008`
