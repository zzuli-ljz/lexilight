# v1.0.1 (versionCode 2)

## 中文

这是第一个带在线更新能力的版本。v1.0.0 装到手机上之后，可以直接在「我的 → 版本与更新」里检查、下载并安装这个包，不用再传 APK。

### 新增

- **远程配置热更新**：首页公告、背词页学习提示、每日新词/复习默认配额、底部 Tab 显隐与文案，由 Supabase `app-dist/config/remote.json` 下发，启动或点「检查更新」即生效，不需要重装。
- **应用内更新**：比对 `releases/version.json` 的 `versionCode`，OkHttp 流式下载 APK 并实时显示进度，SHA-256 校验后通过 FileProvider 调起系统安装器；首次安装需要允许「安装未知应用」，授权返回后按钮会自动恢复。
- **密码注册与登录**：邮箱验证码受 Resend 未验证域名限制，额外补了邮箱 + 密码注册/登录，以及「我的 → 登录密码」修改入口。
- **阅读短文跨设备同步**：公共短文改为 `is_saved = false` 全量分页拉取，不再受 RLS 和同步游标限制；其他手机登录后也能看到。
- **词库学习进度**：卡片显示「已学习 / 总数」和百分比，按 Room 数据实时刷新，不再只统计已掌握词。

### 修复

- 阅读页点词加入收藏时，`word_item` 推送顺序调整到 `user_word` 之前，解决新建词条触发外键 409、同步失败的问题。
- 收藏夹与详情页的收藏状态同步补齐。
- 全局字号四档（0.9 / 1.0 / 1.12 / 1.25）只缩放 sp 不动 dp，按钮、选项行、底部栏改为按内容撑高，大字号下不裁切不挤压。

### 安装

直接下载 `LexiLight-debug.apk` 安装，要求 Android 10 及以上。首次打开填 Supabase 配置并登录；如果已经装了 v1.0.0，打开后在「我的 → 版本与更新」里升级即可。

- 大小：31,094,194 bytes（约 29.7 MB）
- SHA-256：`e3b2a472095651b995a7729663ee9efc61dfd5211067b7ad8d974cc76b681cc6`

### 需要自己配的两件事

仓库不含任何 Supabase 密钥。按 README 把 `supabase.url` / `supabase.anon_key` 写进 `android/local.properties`，把 Project URL 和 Legacy `service_role` 写进本机 `admin/local-config.js`。Supabase 侧需关闭 Confirm email（如果用密码注册），并执行 `supabase/upgrade_public_articles.sql`。

---

## English

First release with over-the-air updates. If you are already on v1.0.0, open **Me → Version & Update** to download and install this build from inside the app.

### Added

- **Remote config**: home notice, study tip, default daily new/review quotas, and bottom-tab visibility/labels are served from `app-dist/config/remote.json` and take effect on launch or manual check, without reinstalling.
- **In-app APK update**: checks `versionCode` in `releases/version.json`, streams the APK with a progress bar, verifies SHA-256, and hands off to the system installer via FileProvider. First-time installs need the "install unknown apps" permission; the install button reappears after you return from system settings.
- **Email + password auth**: added alongside email OTP (Resend's unverified domain restricts OTP delivery), with a password change card in Settings.
- **Cross-device reading articles**: public articles (`is_saved = false`) are pulled in full on every sync instead of by cursor, so other devices see them regardless of RLS ownership.
- **Word list progress**: cards now show studied/total counts and a percentage that updates live from Room.

### Fixed

- Push order changed so `word_item` is uploaded before `user_word`, fixing the foreign-key 409 that broke sync when saving a word from an article.
- Favorites state sync on the detail screen and favorites tab.
- Four global font scales (0.9 / 1.0 / 1.12 / 1.25) scale sp only; buttons, quiz options, and the bottom bar grow with content instead of clipping at large sizes.

### Install

Download `LexiLight-debug.apk`, Android 10 or newer. On first launch, configure Supabase and sign in. If v1.0.0 is already installed, use **Me → Version & Update** to upgrade.

- Size: 31,094,194 bytes (~29.7 MB)
- SHA-256: `e3b2a472095651b995a7729663ee9efc61dfd5211067b7ad8d974cc76b681cc6`

### Configuration

No credentials are committed. Put `supabase.url` / `supabase.anon_key` in `android/local.properties`, and the Project URL plus Legacy `service_role` in a local `admin/local-config.js` (see README). On Supabase, disable Confirm email if using password signup and run `supabase/upgrade_public_articles.sql`.
