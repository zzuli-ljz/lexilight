-- ============================================================
-- 词光 LexiLight · word_item 富字段升级（在 SQL Editor 执行）
-- 兼容原有字段，仅追加新列，不影响已有数据
-- ============================================================

alter table public.word_item
  add column if not exists examples_json text not null default '[]',   -- 双语例句 [{"en":"...","zh":"..."}]
  add column if not exists phrases_json text not null default '[]',    -- 固定搭配 [{"phrase":"...","zh":"..."}]
  add column if not exists forms_json   text not null default '[]',    -- 词形变化 [{"name":"复数","value":"..."}]
  add column if not exists synonyms_json text not null default '[]',   -- 同义词 [{"words":["..."]}]
  add column if not exists exam_tags    text not null default '',      -- 考试标签，逗号分隔
  add column if not exists audio_path   text;                          -- Storage 音频路径（可选）

-- 音频桶：存放单词发音 MP3（公开可读，仅 service_role 可写）
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('word-audio', 'word-audio', true, 524288, array['audio/mpeg','audio/mp3','audio/ogg','audio/wav'])
on conflict (id) do nothing;

-- 复用已有公开读策略，把 word-audio 加入白名单
drop policy if exists "public_assets_read" on storage.objects;
create policy "public_assets_read" on storage.objects
  for select to anon, authenticated
  using (bucket_id in ('word-images','lib-covers','article-images','word-audio'));

-- 确认生效
select column_name, data_type from information_schema.columns
where table_schema = 'public' and table_name = 'word_item'
order by ordinal_position;
