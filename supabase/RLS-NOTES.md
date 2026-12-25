# Supabase RLS 与增量同步说明

## 1. 密钥边界（重要）

| 密钥 | 放置位置 | 说明 |
| --- | --- | --- |
| `anon` / publishable key | Android APK `Config.kt`、本地管理 HTML | 受 RLS 约束，可公开存放 |
| `service_role` key | **仅本地管理 HTML**（不部署、不进 APK） | 绕过 RLS，用于批量导入词库/单词、查看全部用户统计与同步日志 |

> 管理 HTML 只在本地 `file://` 打开，service_role 不上传网络；APK 内绝对不能出现 service_role。

## 2. RLS 策略速查

| 表 | SELECT | INSERT / UPDATE / DELETE |
| --- | --- | --- |
| `word_lib` | `is_public = true AND is_deleted = false`（anon + authenticated） | 仅 `service_role`（后台维护） |
| `word_item` | 公共词 `owner_id IS NULL` 或自己的 `owner_id = auth.uid()` | 仅 `owner_id = auth.uid()` 自建词 |
| `user_word` | `user_id = auth.uid()` | `user_id = auth.uid()` |
| `custom_wordbook` | `user_id = auth.uid()` | `user_id = auth.uid()` |
| `custom_wordbook_item` | `user_id = auth.uid()` | `user_id = auth.uid()` |
| `reading_article` | `user_id = auth.uid()` | `user_id = auth.uid()` |
| `study_record` | `user_id = auth.uid()` | `user_id = auth.uid()` |
| `sync_error_log` | `user_id = auth.uid()`（后台 service_role 看全部） | `user_id = auth.uid()` |

- `auth.users` 为 Supabase 内置表，不建重复用户表；所有业务表通过 `user_id` 外键关联。
- `set_owner_user_id()` 触发器在服务端强制补全 `user_id = auth.uid()`，客户端即使漏传也无法跨用户写数据。
- 公共参考表（`word_lib`、`word_item` 公共词）用 `owner_id IS NULL` 表示系统维护，不绑定具体用户；所有「用户产生的数据」都绑定 `user_id`。

## 3. 增量同步协议（本地优先）

### 3.1 本地状态机
Room 每张可同步实体都带：
- `updated_at: Long`（epoch millis，客户端写入时取本地时钟）
- `is_deleted: Boolean`（软删除）
- `sync_state: String`（`PENDING` / `SYNCED` / `FAILED`）

所有写操作先落 Room 并标记 `PENDING` → 界面立即响应（离线可用）→ `SyncManager` 在联网/定时/手动/前台恢复时触发同步。

### 3.2 Push（本地 → 云端）
1. 查询所有 `sync_state = 'PENDING'` 的记录，按表分批（每批 ≤ 200 条）。
2. 以 `POST /rest/v1/{table}` + `Prefer: resolution=merge-duplicates,return=representation` 执行 UPSERT（主键 `id` 为客户端生成的 UUID，保证多设备互不冲突）。
3. 成功：把 `sync_state` 改 `SYNCED`，并回写服务端返回的 `updated_at`。
4. 失败：写 `sync_error_log`（尽力而为），`sync_state = FAILED`，顶部胶囊显示失败并可重试。

### 3.3 Pull（云端 → 本地）
1. 每台设备在本地 DataStore 保存各表 `lastPulledAt`（last-write cursor）。
2. 请求：`GET /rest/v1/{table}?select=*&updated_at=gte.{cursorMinus2s}&order=updated_at.asc&limit=1000`，分页循环直到返回数 < limit。
   - 使用 `gte` 并回退 2 秒是为了避免毫秒截断漏数据；客户端按 `id` 去重。
   - 软删除行 `is_deleted = true` 同样会被拉回并在本地软删除，不会物理消失。
3. 应用变更采用 **updated_at 较新者胜（LWW）**：
   - 云端 `updated_at > 本地 updated_at` → 覆盖本地，并设 `sync_state = SYNCED`。
   - 云端 `updated_at <= 本地 updated_at` → 保留本地（若本地为 `PENDING` 则下次 Push 会推送）。
4. 更新该表 `lastPulledAt = max(服务端 updated_at)`。

### 3.4 冲突处理细则
| 场景 | 处理 |
| --- | --- |
| 同一 `user_word` 在两台设备离线修改 | Push 后云端保留 `updated_at` 更大的一份；另一台设备下次 Pull 覆盖本地 |
| 时间戳完全相同（极端并发） | 以云端为准，保证最终一致性；`sync_error_log` 记录 `CONFLICT_SAME_TS` 供排障 |
| 设备时钟偏差导致本地时间过快 | Push 时回填服务端 `updated_at`（触发器 `now()`）作为权威时间；Pull 以此为基准，抑制时钟漂移 |
| 删除 vs 修改 | 软删除也是一次 `updated_at` 更新，按 LWW 自然收敛；不物理删除避免 Tombstone 丢失 |
| 公共词库更新 | `word_lib` / `word_item` 只 Pull 不 Push，客户端只读；后台通过 service_role 更新配图/释义后设备自动拉取 |

### 3.5 图片缓存
- URL：`https://<project>.supabase.co/storage/v1/object/public/word-images/<image_path>`。
- Coil 内存缓存 + DiskCache（250MB，7 天）：`ImageLoader.Builder(context).memoryCache(...).diskCache(DiskCache.Builder().maxSize(250L*1024*1024)...)`
- 弱网/离线时命中磁盘缓存；失败显示自绘矢量占位图 + 点击重试；不预下载整库图片，仅按需加载当前卡片及相邻 2 张。
