package com.family.myhome

// 서버가 주는 데이터(JSON)를 앱 모양으로 바꾸고, 앱 데이터를 서버가 받는 모양으로 바꿔요.
object Protocol {
    class State(
        val items: List<Item>, val logs: List<LogEntry>, val cats: List<Cat>,
        val spots: List<Spot>?,            // 서버에 저장된 배치가 없으면 기본 배치를 써요(null이면 이번 응답에는 배치가 없다는 뜻)
        val roomNames: Map<String, String>, val layoutRev: Long, val alertDays: Int?, val appUrl: String,
    )

    private fun str(m: Map<*, *>, k: String): String = (m[k] as? String) ?: (m[k]?.toString() ?: "")
    private fun lng(m: Map<*, *>, k: String): Long = (m[k] as? Number)?.toLong() ?: 0L
    private fun int(m: Map<*, *>, k: String, d: Int = 0): Int = (m[k] as? Number)?.toInt() ?: d

    @Suppress("UNCHECKED_CAST")
    fun parseState(root: Any?): State {
        val m = root as? Map<String, Any?> ?: throw IllegalArgumentException("서버 응답 모양이 달라요.")
        val items = (m["items"] as? List<*> ?: emptyList<Any?>()).mapNotNull { it as? Map<*, *> }.map {
            Item(str(it, "id"), str(it, "name"), str(it, "purpose"), str(it, "memo"), int(it, "qty"), str(it, "unit").ifEmpty { "개" }, str(it, "expiry"),
                str(it, "category").ifEmpty { "etc" }, str(it, "spot"), str(it, "image"), lng(it, "createdAt"), lng(it, "updatedAt"))
        }.filter { it.id.isNotEmpty() }
        val logs = (m["logs"] as? List<*> ?: emptyList<Any?>()).mapNotNull { it as? Map<*, *> }.map {
            LogEntry(lng(it, "at"), str(it, "type"), str(it, "itemName"), int(it, "qty"), str(it, "unit"), str(it, "note"), str(it, "by"))
        }
        val cats = (m["cats"] as? List<*> ?: emptyList<Any?>()).mapNotNull { it as? Map<*, *> }.map { Cat(str(it, "id"), str(it, "label"), str(it, "hint")) }
        var spots: List<Spot>? = null; val names = HashMap<String, String>()
        val lay = m["layout"] as? Map<*, *>
        if (m.containsKey("layout")) {
            (lay?.get("_names") as? Map<*, *>)?.forEach { (k, v) -> if (k is String && v is String) names[k] = v }
            val out = ArrayList<Spot>()
            for (r in HouseData.rooms) {
                val saved = (lay?.get(r.id) as? List<*>)?.mapNotNull { it as? Map<*, *> }
                if (saved != null && saved.isNotEmpty()) saved.forEach { s -> out.add(Spot(str(s, "id"), r.id, str(s, "name"), int(s, "x"), int(s, "y"), int(s, "w", 30), int(s, "h", 20))) }
                else out.addAll(r.spots)
            }
            spots = out
        }
        return State(items, logs, cats, spots, names, lng(m, "layoutRev"), (m["alertDays"] as? Number)?.toInt(), str(m, "appUrl"))
    }

    // 서버는 이름 60자, 메모 100자, 용도 30자, 단위 10자까지만 받아요
    fun itemPayload(i: Item, by: String, withId: Boolean): Map<String, Any?> {
        val m = linkedMapOf<String, Any?>(
            "name" to i.name.trim().take(60), "category" to i.catId, "qty" to i.qty, "unit" to i.unit.trim().take(10).ifEmpty { "개" },
            "expiry" to i.expiry, "memo" to i.memo.trim().take(100), "purpose" to i.purpose.trim().take(30), "spot" to i.spotId, "image" to i.image, "by" to by,
        )
        if (withId) m["id"] = i.id
        return m
    }

    fun spotsPayload(list: List<Spot>): List<Map<String, Any?>> = list.map { linkedMapOf("id" to it.id, "name" to it.name.trim().take(20), "x" to it.x, "y" to it.y, "w" to it.w, "h" to it.h) }

    // 새 수납 위치를 방 안쪽에 겹치지 않게 놓을 자리를 정해요 (웹 앱의 엑셀 등록과 같은 규칙)
    fun newSpotRect(room: HouseData.RoomDef, indexAmongNew: Int): IntArray {
        val w = Math.round(Math.max(24.0, room.bw * .22)).toInt(); val h = Math.round(Math.max(16.0, room.bh * .12)).toInt()
        val col = indexAmongNew % 3; val row = indexAmongNew / 3
        val x = Math.round(room.bx + 8.0 + col * (w + 6)).toInt()
        val y = Math.round(Math.min(room.by + room.bh - h - 4.0, room.by + room.bh * .35 + row * (h + 6))).toInt()
        return intArrayOf(x, y, w, h)
    }

    // ----- 사진으로 읽기 / 제품 검색 -----
    class ScanResult(val name: String, val expiry: String, val label: String, val madeDate: String, val computed: Boolean, val note: String, val expired: Boolean)
    class Product(val name: String, val brand: String, val image: String)
    class PhotoCand(val image: String, val site: String)
    class SearchResult(val products: List<Product>, val photos: List<PhotoCand>, val hasKakao: Boolean, val hasFood: Boolean, val foodErr: String, val kakaoErr: String)

    fun parseScan(data: Any?): ScanResult {
        val m = data as? Map<*, *> ?: throw IllegalArgumentException("서버 응답 모양이 달라요.")
        return ScanResult(str(m, "name"), str(m, "expiry"), str(m, "label"), str(m, "madeDate"), m["computed"] == true, str(m, "note"), m["expired"] == true)
    }
    fun parsePhotos(list: Any?): List<PhotoCand> = (list as? List<*> ?: emptyList<Any?>()).mapNotNull { it as? Map<*, *> }.map { PhotoCand(str(it, "image"), str(it, "site")) }.filter { it.image.startsWith("https://") }
    fun parseSearch(data: Any?): SearchResult {
        val m = data as? Map<*, *> ?: throw IllegalArgumentException("서버 응답 모양이 달라요.")
        val products = (m["results"] as? List<*> ?: emptyList<Any?>()).mapNotNull { it as? Map<*, *> }.map { Product(str(it, "name"), str(it, "brand"), str(it, "image")) }.filter { it.name.isNotEmpty() }
        return SearchResult(products, parsePhotos(m["photos"]), m["hasKakao"] == true, m["hasFood"] == true, str(m, "foodErr"), str(m, "kakaoErr"))
    }

    fun newId(): String = java.util.UUID.randomUUID().toString().replace("-", "").take(12)
}
