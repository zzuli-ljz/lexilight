package com.lexilight.app.core

import com.lexilight.app.data.local.WordItemEntity
import com.lexilight.app.data.remote.SupabaseModule

/**
 * 统一查词入口：精确匹配 → 本地词形还原 → 在线词典兜底。
 * 命中本地词库时复用完整词条（释义、音标、例句、发音、收藏与同步链路）。
 */
data class LookupResult(
    val queried: String,
    val word: WordItemEntity? = null,
    val lemma: String? = null,
    val formLabel: String? = null,
    val online: OnlineDictionary.OnlineEntry? = null
) {
    /** 展示给用户的原形：本地还原优先，其次在线词典给出的原形 */
    val displayLemma: String? get() = lemma ?: online?.lemma
    val found: Boolean get() = word != null || online != null
}

object WordLookup {
    private fun normalize(input: String): String =
        input.trim().lowercase().filter { it in 'a'..'z' || it == '\'' }.trim('\'')

    /** 只做本地匹配，返回命中词条与还原出的原形（原词精确命中时原形为 null） */
    suspend fun findLocal(input: String): Pair<WordItemEntity?, String?> {
        val clean = normalize(input)
        if (clean.isBlank()) return null to null
        val dao = SupabaseModule.db.wordItemDao()
        dao.exact(clean)?.let { return it to null }
        for (c in WordLemmatizer.candidates(clean)) {
            dao.exact(c.word)?.let { return it to c.word }
        }
        return null to null
    }

    suspend fun lookup(input: String): LookupResult {
        val clean = normalize(input)
        if (clean.isBlank()) return LookupResult("")
        val dao = SupabaseModule.db.wordItemDao()
        dao.exact(clean)?.let { return LookupResult(clean, word = it) }
        for (c in WordLemmatizer.candidates(clean)) {
            dao.exact(c.word)?.let { return LookupResult(clean, word = it, lemma = c.word, formLabel = c.form) }
        }

        // 本地全部未命中：请求在线词典兜底；若其给出原形且本地词库有该原形，则改用本地完整词条
        val online = OnlineDictionary.lookup(clean)
        if (online?.lemma != null) {
            dao.exact(online.lemma)?.let {
                return LookupResult(clean, word = it, lemma = online.lemma, formLabel = "词形变化")
            }
        }
        return LookupResult(clean, online = online)
    }
}
