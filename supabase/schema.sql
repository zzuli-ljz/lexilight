-- ============================================================
-- LexiLight 词光 · Supabase 建表脚本
-- 在 Supabase Dashboard -> SQL Editor 中整段执行即可
-- 用户体系完全使用 auth.users，不额外建 users 表
-- ============================================================

-- 0. 通用 updated_at 触发器函数 ---------------------------------
create or replace function public.touch_updated_at()
returns trigger
language plpgsql
as $$
begin
  new.updated_at := now();
  return new;
end;
$$;

-- 自动填充 user_id（深度防御，防止漏填）
create or replace function public.set_owner_user_id()
returns trigger
language plpgsql
as $$
begin
  if new.user_id is null then
    new.user_id := auth.uid();
  end if;
  return new;
end;
$$;

-- ============================================================
-- 1. word_lib：公共词库（后台 service_role 维护，客户端只读）
-- ============================================================
create table if not exists public.word_lib (
  id           uuid primary key default gen_random_uuid(),
  owner_id     uuid references auth.users(id) on delete set null, -- 公共词库为 null
  name         text not null,
  description  text not null default '',
  difficulty   text not null default 'beginner'
               check (difficulty in ('beginner','cet4','cet6','kaoyan','advanced','custom')),
  cover_path   text,                       -- Storage 相对路径，如 "covers/cet4.png"
  is_public    boolean not null default true,
  sort_order   integer not null default 0,
  created_at   timestamptz not null default now(),
  updated_at   timestamptz not null default now(),
  is_deleted   boolean not null default false
);
create index if not exists idx_word_lib_public on public.word_lib (is_public, is_deleted, sort_order);
create trigger trg_word_lib_updated before update on public.word_lib
  for each row execute function public.touch_updated_at();

-- ============================================================
-- 2. word_item：单词主表（公共词库词 + 用户自建词共用）
--    owner_id 为 null 表示公共词；非 null 表示用户自建生词
-- ============================================================
create table if not exists public.word_item (
  id            uuid primary key default gen_random_uuid(),
  owner_id      uuid references auth.users(id) on delete cascade,
  word_lib_id   uuid references public.word_lib(id) on delete cascade,
  word          text not null,
  phonetic_uk   text not null default '',
  phonetic_us   text not null default '',
  meaning_zh    text not null default '',
  meaning_en    text not null default '',
  pos           text not null default '',
  example_en    text not null default '',
  example_zh    text not null default '',
  image_path    text,                      -- Storage 相对路径，如 "words/apple.png"
  audio_url     text,                      -- 可选外部发音地址，客户端优先系统 TTS
  difficulty_level smallint not null default 2 check (difficulty_level between 1 and 5),
  sort_order    integer not null default 0,
  created_at    timestamptz not null default now(),
  updated_at    timestamptz not null default now(),
  is_deleted    boolean not null default false,
  constraint chk_word_owner_or_lib check (owner_id is not null or word_lib_id is not null)
);
create index if not exists idx_word_item_lib on public.word_item (word_lib_id, sort_order);
create index if not exists idx_word_item_owner on public.word_item (owner_id, updated_at);
create unique index if not exists uq_word_item_lib_word
  on public.word_item (word_lib_id, lower(word)) where word_lib_id is not null and is_deleted = false;
create unique index if not exists uq_word_item_owner_word
  on public.word_item (owner_id, lower(word)) where owner_id is not null and is_deleted = false;
create trigger trg_word_item_updated before update on public.word_item
  for each row execute function public.touch_updated_at();

-- ============================================================
-- 3. user_word：用户个人单词记录（SM2 核心参数 + 同步游标字段）
-- ============================================================
create table if not exists public.user_word (
  id              uuid primary key default gen_random_uuid(),
  user_id         uuid not null default auth.uid() references auth.users(id) on delete cascade,
  word_item_id    uuid not null references public.word_item(id) on delete cascade,
  repetitions     integer not null default 0,       -- SM2 连续正确次数 n
  interval_days   integer not null default 0,       -- 当前复习间隔 I
  ease_factor     numeric(4,2) not null default 2.50 check (ease_factor >= 1.30),
  lapses          integer not null default 0,       -- 遗忘次数
  mastery_status  text not null default 'new'
                  check (mastery_status in ('new','learning','familiar','mastered')),
  next_review_at  timestamptz not null default now(),
  last_review_at  timestamptz,
  last_quality    smallint check (last_quality between 0 and 5),
  total_reviews   integer not null default 0,
  is_favorite     boolean not null default false,
  user_difficulty smallint not null default 2 check (user_difficulty between 1 and 5),
  created_at      timestamptz not null default now(),
  updated_at      timestamptz not null default now(),
  is_deleted      boolean not null default false,
  unique (user_id, word_item_id)
);
create index if not exists idx_user_word_due on public.user_word (user_id, next_review_at)
  where is_deleted = false;
create index if not exists idx_user_word_sync on public.user_word (user_id, updated_at);
create trigger trg_user_word_owner before insert on public.user_word
  for each row execute function public.set_owner_user_id();
create trigger trg_user_word_updated before update on public.user_word
  for each row execute function public.touch_updated_at();

-- ============================================================
-- 4. custom_wordbook：用户自定义生词本
-- ============================================================
create table if not exists public.custom_wordbook (
  id          uuid primary key default gen_random_uuid(),
  user_id     uuid not null default auth.uid() references auth.users(id) on delete cascade,
  name        text not null,
  description text not null default '',
  cover_path  text,
  created_at  timestamptz not null default now(),
  updated_at  timestamptz not null default now(),
  is_deleted  boolean not null default false
);
create index if not exists idx_wordbook_sync on public.custom_wordbook (user_id, updated_at);
create trigger trg_wordbook_owner before insert on public.custom_wordbook
  for each row execute function public.set_owner_user_id();
create trigger trg_wordbook_updated before update on public.custom_wordbook
  for each row execute function public.touch_updated_at();

-- ============================================================
-- 5. custom_wordbook_item：自定义词本与单词关联表
-- ============================================================
create table if not exists public.custom_wordbook_item (
  id           uuid primary key default gen_random_uuid(),
  user_id      uuid not null default auth.uid() references auth.users(id) on delete cascade,
  wordbook_id  uuid not null references public.custom_wordbook(id) on delete cascade,
  word_item_id uuid not null references public.word_item(id) on delete cascade,
  note         text not null default '',
  created_at   timestamptz not null default now(),
  updated_at   timestamptz not null default now(),
  is_deleted   boolean not null default false,
  unique (wordbook_id, word_item_id)
);
create index if not exists idx_wordbook_item_sync on public.custom_wordbook_item (user_id, updated_at);
create trigger trg_wordbook_item_owner before insert on public.custom_wordbook_item
  for each row execute function public.set_owner_user_id();
create trigger trg_wordbook_item_updated before update on public.custom_wordbook_item
  for each row execute function public.touch_updated_at();

-- ============================================================
-- 6. reading_article：用户保存的阅读文章
-- ============================================================
create table if not exists public.reading_article (
  id          uuid primary key default gen_random_uuid(),
  user_id     uuid not null default auth.uid() references auth.users(id) on delete cascade,
  title       text not null,
  content     text not null,
  cover_path  text,
  source_url  text,
  level       text not null default 'cet4',
  is_saved    boolean not null default true,
  created_at  timestamptz not null default now(),
  updated_at  timestamptz not null default now(),
  is_deleted  boolean not null default false
);
create index if not exists idx_article_sync on public.reading_article (user_id, updated_at);
create trigger trg_article_owner before insert on public.reading_article
  for each row execute function public.set_owner_user_id();
create trigger trg_article_updated before update on public.reading_article
  for each row execute function public.touch_updated_at();

-- ============================================================
-- 7. study_record：每日学习流水 + 打卡记录（事件级，便于同步）
-- ============================================================
create table if not exists public.study_record (
  id             uuid primary key default gen_random_uuid(),
  user_id        uuid not null default auth.uid() references auth.users(id) on delete cascade,
  study_date     date not null default current_date,
  action         text not null default 'new' check (action in ('new','review','checkin')),
  word_item_id   uuid references public.word_item(id) on delete set null,
  quality        smallint check (quality between 0 and 5), -- SM2 质量分：认识5/模糊3/不认识1
  studied_seconds integer not null default 0,
  created_at     timestamptz not null default now(),
  updated_at     timestamptz not null default now(),
  is_deleted     boolean not null default false
);
create index if not exists idx_study_record_date on public.study_record (user_id, study_date);
create index if not exists idx_study_record_sync on public.study_record (user_id, updated_at);
create trigger trg_study_record_owner before insert on public.study_record
  for each row execute function public.set_owner_user_id();
create trigger trg_study_record_updated before update on public.study_record
  for each row execute function public.touch_updated_at();

-- 每日聚合视图（首页仪表盘/热力图直接查此视图，不落库避免冲突）
create or replace view public.v_daily_study as
select
  user_id,
  study_date,
  count(*) filter (where action = 'new' and is_deleted = false)    as new_count,
  count(*) filter (where action = 'review' and is_deleted = false) as review_count,
  count(*) filter (where action = 'checkin' and is_deleted = false) > 0 as checked_in
from public.study_record
group by user_id, study_date;

-- ============================================================
-- 8. sync_error_log：多设备同步异常日志（管理后台排障用）
-- ============================================================
create table if not exists public.sync_error_log (
  id            uuid primary key default gen_random_uuid(),
  user_id       uuid not null default auth.uid() references auth.users(id) on delete cascade,
  device_id     text not null default '',
  table_name    text not null,
  operation     text not null,               -- push / pull / image
  entity_id     text not null default '',
  error_code    text not null default '',
  error_message text not null default '',
  payload       jsonb,
  created_at    timestamptz not null default now()
);
create index if not exists idx_sync_error_created on public.sync_error_log (created_at desc);
create trigger trg_sync_error_owner before insert on public.sync_error_log
  for each row execute function public.set_owner_user_id();

-- ============================================================
-- 9. 行级安全策略 RLS
-- ============================================================
alter table public.word_lib enable row level security;
alter table public.word_item enable row level security;
alter table public.user_word enable row level security;
alter table public.custom_wordbook enable row level security;
alter table public.custom_wordbook_item enable row level security;
alter table public.reading_article enable row level security;
alter table public.study_record enable row level security;
alter table public.sync_error_log enable row level security;

-- word_lib：公共可读；普通用户不可写，后台使用 service_role 密钥写入（绕过 RLS）
create policy "word_lib_public_read" on public.word_lib
  for select to anon, authenticated
  using (is_public = true and is_deleted = false);

-- word_item：公共词可读；用户可读写自己创建的词
create policy "word_item_read" on public.word_item
  for select to anon, authenticated
  using ((owner_id is null and is_deleted = false) or owner_id = auth.uid());

create policy "word_item_insert_own" on public.word_item
  for insert to authenticated with check (owner_id = auth.uid());

create policy "word_item_update_own" on public.word_item
  for update to authenticated
  using (owner_id = auth.uid()) with check (owner_id = auth.uid());

create policy "word_item_delete_own" on public.word_item
  for delete to authenticated using (owner_id = auth.uid());

-- 用户私有表：严格 user_id = auth.uid()
create policy "user_word_all" on public.user_word
  for all to authenticated
  using (user_id = auth.uid()) with check (user_id = auth.uid());

create policy "custom_wordbook_all" on public.custom_wordbook
  for all to authenticated
  using (user_id = auth.uid()) with check (user_id = auth.uid());

create policy "custom_wordbook_item_all" on public.custom_wordbook_item
  for all to authenticated
  using (user_id = auth.uid()) with check (user_id = auth.uid());

create policy "reading_article_all" on public.reading_article
  for all to authenticated
  using (user_id = auth.uid()) with check (user_id = auth.uid());

create policy "study_record_all" on public.study_record
  for all to authenticated
  using (user_id = auth.uid()) with check (user_id = auth.uid());

create policy "sync_error_insert_own" on public.sync_error_log
  for insert to authenticated with check (user_id = auth.uid());

create policy "sync_error_select_own" on public.sync_error_log
  for select to authenticated using (user_id = auth.uid());

-- ============================================================
-- 10. Storage Buckets 与策略
-- ============================================================
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values
  ('word-images',   'word-images',   true, 5242880,  array['image/png','image/jpeg','image/webp','image/svg+xml']),
  ('lib-covers',    'lib-covers',    true, 5242880,  array['image/png','image/jpeg','image/webp','image/svg+xml']),
  ('article-images','article-images',true, 5242880,  array['image/png','image/jpeg','image/webp']),
  ('user-uploads',  'user-uploads',  false, 5242880, array['image/png','image/jpeg','image/webp'])
on conflict (id) do nothing;

-- 公共素材桶：所有人可读，仅 service_role 写（后台批量上传）
create policy "public_assets_read" on storage.objects
  for select to anon, authenticated
  using (bucket_id in ('word-images','lib-covers','article-images'));

-- 用户私有上传：路径首段必须是 auth.uid()
create policy "user_uploads_own" on storage.objects
  for all to authenticated
  using (bucket_id = 'user-uploads' and (storage.foldername(name))[1] = auth.uid()::text)
  with check (bucket_id = 'user-uploads' and (storage.foldername(name))[1] = auth.uid()::text);

-- ============================================================
-- 11. Auth 邮件模板建议（Dashboard -> Authentication -> Emails）
--     自用场景可关闭 "Confirm email" 以便注册后立即登录；
--     重置密码启用 "Reset Password"，回调地址配置为自定义 deep link。
-- ============================================================

-- ============================================================
-- 12. 显式表级授权（部分项目 public schema 默认权限未覆盖，缺此段会报 42501）
--     RLS 仍严格限制 anon/authenticated 的行访问；service_role 绕过 RLS 仅供本地后台
-- ============================================================
grant usage on schema public to anon, authenticated, service_role;
grant select, insert, update, delete on all tables in schema public
  to anon, authenticated, service_role;
grant usage, select on all sequences in schema public
  to anon, authenticated, service_role;
alter default privileges in schema public
  grant select, insert, update, delete on tables to anon, authenticated, service_role;
alter default privileges in schema public
  grant usage, select on sequences to anon, authenticated, service_role;
-- ============================================================
