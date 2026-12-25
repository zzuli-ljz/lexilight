package com.lexilight.app.core

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** 统一时间格式：PostgREST timestamptz 与 Room String 之间做规范化，保证字典序可比较 */
private val ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

fun nowIso(): String = ISO.format(Instant.now())

fun millisToIso(ms: Long): String = ISO.format(Instant.ofEpochMilli(ms))

fun normalizeIso(raw: String?): String = runCatching {
    if (raw.isNullOrBlank()) nowIso() else ISO.format(Instant.parse(raw))
}.getOrDefault(nowIso())

fun isoToMillis(raw: String?): Long = runCatching {
    if (raw.isNullOrBlank()) 0L else Instant.parse(raw).toEpochMilli()
}.getOrDefault(0L)

/** 今天日期（本地时区），用于 study_record.study_date 与热力图 */
fun todayDate(): String = java.time.LocalDate.now().toString()
