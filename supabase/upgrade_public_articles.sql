-- ============================================================
-- 阅读短文公共可读策略（多设备 / 多账号必做，可在 Supabase SQL Editor 重复执行）
-- 后台管理台以 service_role 发布 reading_article（is_saved=false）作为公共短文，
-- 行的 user_id 是发布者账号；默认 RLS 只允许 user_id = auth.uid() 可见，
-- 因此其他账号 / 其他手机登录后拉不到任何公共短文。
-- 执行后：
--   * 所有已登录用户都能读取公共短文（含软删除行，便于删除操作同步到各设备）
--   * 用户仍只能新增 / 修改自己的收藏副本（is_saved=true, user_id=auth.uid()）
-- ============================================================

drop policy if exists "reading_article_public_read" on public.reading_article;
create policy "reading_article_public_read" on public.reading_article
  for select to authenticated
  using (is_saved = false);
