# v1.0.6 (versionCode 7)

## 中文

这一版修背词和发音里几个很影响体验的问题：看释义选词不再被读音泄题，提示音和句子朗读也不再莫名没声。另外把词库配图补到了绝大多数词条。

### 本次更新

- **背词不再提前泄题**：只有「看单词选释义」进入卡片时自动朗读；看释义选词、拼写、例句填空进卡片不发声，**作答后不论对错才读单词**。手动点小喇叭仍可随时重听。
- **提示音不响**：提示音原先走通知/系统音量流，手机静音、勿扰或通知音量压低时会被静默。现在改走媒体音量通道，跟单词发音同一个音量。
- **句子和系统 TTS 不读**：
  - 补齐 Android 11+ 必需的 TTS 服务可见性声明，避免系统找不到语音引擎；
  - 单词发音改为「词条 MP3 → 在线语音 → 系统 TTS」，句子与短文改为「在线英文语音 → 系统 TTS」，长文按句分段依次播放；
  - 系统 TTS 增加初始化重试、逐个尝试英语口音、国产 ROM 仅中文语音包时判定不可用、引擎异常时重建重播，以及长文本分块绕开 4000 字符上限；
  - 在线音频 3.5 秒超时就降级，不会卡住无声。
- **阅读页统一发音**：朗读全文、跟读句、点词弹窗全部走新的发音通道。
- **词库配图**：用 Pixabay 免费图库 + 智谱免费模型生成具象搜索词，为 4,402 个名词和 3,752 个抽象词补了图；目前 19,521 / 20,844 个词条有图（93.6%），同词跨词库共用一张，未命中的词仍不显示图框。

### 安装

下载 `LexiLight-debug.apk` 安装，Android 10 及以上。已装旧版的可以直接在 App 内「我的 → 版本与更新 → 检查更新」下载覆盖安装。

- 大小：30,899,740 bytes（约 29.5 MB）
- SHA-256：`ebe0cca8540e70ac74d3a38645e1f81715111f456ee8568c7fee03d54b3a05ad`

仓库依旧不含任何 Supabase / Pixabay / 模型密钥，自己部署按 README 配 `android/local.properties` 和 `admin/local-config.js`。

## English

This one fixes the study and audio issues that get in the way most: meaning-to-word questions no longer give away the answer through speech, and confirmation tones and sentence playback no longer go silent for no obvious reason. Most vocabulary entries now have illustrations too.

### What's new

- **No more audio spoilers**: only word-to-meaning cards read the word aloud on entry; meaning-to-word, spelling, and cloze stay silent until you answer, then read the word whether you got it right or wrong. The speaker button still works anytime.
- **Confirmation tones**: they used to ride the notification/system volume stream and got muted by silent mode or Do Not Disturb. They now use the media stream, the same as word audio.
- **Sentences and system TTS**:
  - Added the Android 11+ `<queries>` declaration for TTS services so the system can actually find a speech engine;
  - Words now go MP3 → online speech → system TTS; sentences and articles go online speech → system TTS, split into sentence-sized chunks and played in order;
  - TTS helper retries initialization, probes English voices, detects Chinese-only ROMs, rebuilds the engine on errors, and splits long text to work around the 4000-character limit;
  - Online audio times out after 3.5 seconds and falls through instead of hanging silently.
- **Reading audio**: full-article read-aloud, follow-read sentences, and tap-to-look-up all use the unified audio channel.
- **Word illustrations**: filled in images for 4,402 nouns and 3,752 abstract words using Pixabay plus free GLM queries for concrete search terms. 19,521 / 20,844 entries (93.6%) now have artwork; words without a good match still show no image frame.

### Install

Download `LexiLight-debug.apk` (Android 10+). Existing installs can update from "Me → Version & updates → Check for updates".

- Size: 30,899,740 bytes (~29.5 MB)
- SHA-256: `ebe0cca8540e70ac74d3a38645e1f81715111f456ee8568c7fee03d54b3a05ad`
