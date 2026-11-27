package com.family.myhome

import java.time.LocalDate
import java.time.format.DateTimeFormatter

enum class Status { EXPIRED, SOON, OK, NONE }

object Dates {
    private val F = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    fun fmt(d: LocalDate): String = d.format(F)
    // 여러 모양의 날짜 글자를 읽어요: 2026-12-10, 2026.12.10, 2026/12/10, 20261210, 2026년 12월 10일, 엑셀 날짜 숫자
    fun parse(raw: String?): LocalDate? {
        val s = (raw ?: "").trim()
        if (s.isEmpty()) return null
        Regex("""^(\d{4})\s*[-./년]\s*(\d{1,2})\s*[-./월]\s*(\d{1,2})\s*일?(?:[T\s].*)?$""").find(s)?.let { m ->
            return safe(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
        }
        Regex("""^(\d{4})(\d{2})(\d{2})$""").find(s)?.let { m -> return safe(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()) }
        val n = s.toDoubleOrNull()
        if (n != null && n in 20000.0..80000.0) return LocalDate.of(1899, 12, 30).plusDays(n.toLong())
        return null
    }
    private fun safe(y: Int, m: Int, d: Int): LocalDate? = try { LocalDate.of(y, m, d) } catch (e: Exception) { null }
    fun daysLeft(expiry: String, today: LocalDate): Int? {
        val d = parse(expiry) ?: return null
        return java.time.temporal.ChronoUnit.DAYS.between(today, d).toInt()
    }
    fun status(days: Int?, alertDays: Int): Status = when {
        days == null -> Status.NONE
        days < 0 -> Status.EXPIRED
        days <= alertDays -> Status.SOON
        else -> Status.OK
    }
    fun dday(days: Int?): String = when {
        days == null -> "기한 없음"
        days < 0 -> "${-days}일 지남"
        days == 0 -> "오늘까지"
        else -> "D-$days"
    }
    fun korean(d: LocalDate): String {
        val w = arrayOf("월", "화", "수", "목", "금", "토", "일")[d.dayOfWeek.value - 1]
        return "${d.monthValue}월 ${d.dayOfMonth}일 ($w)"
    }
}

object Logic {
    // 알림에서는 냉장 → 냉동 → 실온 순으로 먼저 보여 주고, 약·영양제 같은 분류는 뒤로 보내요
    fun alertRank(catId: String): Int = when (catId) { "fridge" -> 0; "freezer" -> 1; "pantry" -> 2; else -> 9 }

    data class Urgent(val item: Item, val days: Int)

    fun urgent(items: List<Item>, alertDays: Int, today: LocalDate): List<Urgent> =
        items.mapNotNull { i -> Dates.daysLeft(i.expiry, today)?.let { d -> if (d <= alertDays) Urgent(i, d) else null } }
            .sortedWith(compareBy<Urgent> { alertRank(it.item.catId) }.thenBy { it.days }.thenBy { it.item.name })

    fun sortByExpiry(items: List<Item>, today: LocalDate): List<Item> =
        items.sortedWith(compareBy<Item> { Dates.daysLeft(it.expiry, today) ?: Int.MAX_VALUE }.thenBy { it.name })

    fun matches(i: Item, q: String, room: String, spot: String, cat: String): Boolean {
        val t = q.trim().lowercase()
        if (t.isEmpty()) return true
        val hay = listOf(i.name, i.purpose, i.memo, room, spot, cat).joinToString(" ").lowercase()
        return t.split(Regex("\\s+")).all { hay.contains(it) }
    }

    // 알림 글자: 지남/임박을 나눠서 줄로 만들어요
    fun alertLines(list: List<Urgent>, catLabel: (String) -> String, max: Int = 12): List<String> {
        val lines = list.take(max).map { u ->
            val d = Dates.dday(u.days)
            "${u.item.name} · $d (${catLabel(u.item.catId)})"
        }
        return if (list.size > max) lines + "… 외 ${list.size - max}개" else lines
    }

    fun nextAlertMillis(nowMillis: Long, hour: Int, minute: Int, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Long {
        val now = java.time.Instant.ofEpochMilli(nowMillis).atZone(zone)
        var t = now.toLocalDate().atTime(hour, minute).atZone(zone)
        if (!t.isAfter(now.plusSeconds(30))) t = t.plusDays(1)
        return t.toInstant().toEpochMilli()
    }
}
