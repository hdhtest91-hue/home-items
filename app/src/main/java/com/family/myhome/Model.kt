package com.family.myhome

// 서버(구글 시트)와 같은 모양의 데이터예요.
data class Cat(val id: String, var label: String, var hint: String = "")
data class Room(val id: String, var name: String, val icon: String)
data class Spot(val id: String, val roomId: String, var name: String, var x: Int, var y: Int, var w: Int, var h: Int)

data class Item(
    val id: String,
    var name: String,
    var purpose: String = "",
    var memo: String = "",
    var qty: Int = 1,
    var unit: String = "개",
    var expiry: String = "",     // yyyy-MM-dd, 없으면 빈 문자열
    var catId: String = "etc",
    var spotId: String = "",     // 수납 위치(방은 위치에 딸려 있어요)
    var image: String = "",      // 작은 사진 (data:image/jpeg;base64,...)
    val created: Long = 0L,
    var updated: Long = 0L,
)

data class LogEntry(val ts: Long, val type: String, val name: String, val qty: Int, val unit: String, val note: String, val by: String)

val UNITS = listOf("개", "봉", "병", "팩", "통", "상자", "캔", "포", "장", "정", "권", "g", "kg", "ml", "L")

object CatIcons {
    private val byId = mapOf("fridge" to "🥛", "freezer" to "❄️", "pantry" to "🥫", "medicine" to "💊", "supplement" to "🌿", "kitchenware" to "🍳", "living" to "🧴", "cleaning" to "🧹", "docs" to "📄", "etc" to "📦")
    fun of(id: String, label: String): String = byId[id] ?: when {
        label.contains("냉장") -> "🥛"; label.contains("냉동") -> "❄️"; label.contains("약") || label.contains("의약") -> "💊"
        label.contains("영양") -> "🌿"; label.contains("주방") -> "🍳"; label.contains("청소") -> "🧹"; label.contains("책") || label.contains("문서") -> "📄"
        else -> "🏷️"
    }
}
