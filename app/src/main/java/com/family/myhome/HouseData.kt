package com.family.myhome

// 서버(구글 시트)와 같은 방·기본 수납 위치 목록이에요. 방은 고정이고, 수납 위치는 서버에 저장된 배치가 있으면 그것을 써요.
object HouseData {
    class RoomDef(val id: String, val name: String, val icon: String, val bx: Int, val by: Int, val bw: Int, val bh: Int, val spots: List<Spot>)
    val rooms: List<RoomDef> = listOf(
        RoomDef("util", "베란다", "🧺", 10, 8, 285, 167, listOf(Spot("util-wash", "util", "세탁기", 16, 90, 38, 34), Spot("util-kimchi", "util", "김치냉장고", 58, 90, 36, 34), Spot("util-shelf", "util", "다용도 선반", 110, 40, 124, 24), Spot("pan-shelf", "util", "팬트리 선반", 251, 18, 38, 62), Spot("pan-fridge", "util", "보조냉장고", 251, 88, 38, 40))),
        RoomDef("bath1", "공용욕실", "🛁", 10, 130, 85, 146, listOf(Spot("b1-cab", "bath1", "세면대 수납장", 16, 140, 40, 28), Spot("b1-shelf", "bath1", "욕실 선반", 60, 176, 28, 44))),
        RoomDef("kitchen", "주방", "🍽️", 98, 85, 197, 275, listOf(Spot("kit-upper", "kitchen", "상부장", 106, 91, 88, 18), Spot("kit-lower", "kitchen", "싱크대 하부장", 106, 114, 30, 128), Spot("kit-fridge", "kitchen", "냉장고", 200, 91, 40, 42), Spot("kit-table", "kitchen", "식탁", 186, 196, 62, 58), Spot("kit-cab", "kitchen", "주방 수납장", 106, 292, 48, 60))),
        RoomDef("bal1", "뒷발코니", "🌿", 300, 40, 220, 90, listOf(Spot("bal1-l", "bal1", "수납 선반", 308, 48, 94, 24), Spot("bal1-r", "bal1", "창고장", 418, 48, 94, 24))),
        RoomDef("room1", "작은방1", "📚", 300, 132, 175, 150, listOf(Spot("r1-desk", "room1", "책상", 306, 196, 40, 78), Spot("r1-shelf", "room1", "책장", 414, 140, 54, 22), Spot("r1-closet", "room1", "옷장", 360, 252, 72, 24))),
        RoomDef("entry", "현관", "👟", 478, 132, 94, 150, listOf(Spot("ent-shoe", "entry", "신발장", 482, 140, 20, 134), Spot("ent-box", "entry", "현관 수납", 524, 206, 42, 20))),
        RoomDef("bath2", "욕실2", "🚿", 578, 200, 92, 157, listOf(Spot("b2-shelf", "bath2", "욕실 선반", 584, 208, 44, 22), Spot("b2-cab", "bath2", "세면대 수납장", 632, 236, 32, 30))),
        RoomDef("dress", "드레스룸", "👕", 10, 278, 85, 82, listOf(Spot("dr-closet", "dress", "옷장", 70, 284, 20, 70), Spot("dr-drawer", "dress", "서랍장", 16, 330, 48, 22))),
        RoomDef("master", "안방", "🛏️", 10, 360, 227, 212, listOf(Spot("ms-side", "master", "협탁", 18, 368, 34, 22), Spot("ms-bed", "master", "침대", 22, 396, 120, 104), Spot("ms-closet", "master", "붙박이장", 184, 420, 46, 120), Spot("ms-vanity", "master", "화장대", 30, 530, 84, 26))),
        RoomDef("living", "거실", "🛋️", 160, 282, 412, 364, listOf(Spot("lv-hall", "living", "복도 수납장", 300, 290, 150, 20), Spot("lv-tv", "living", "TV장", 248, 410, 22, 150), Spot("lv-table", "living", "거실 테이블", 372, 430, 32, 110), Spot("lv-sofa", "living", "소파 옆 수납", 430, 390, 40, 30))),
        RoomDef("room2", "작은방2", "🧸", 480, 357, 190, 289, listOf(Spot("r2-desk", "room2", "책상", 614, 430, 48, 110), Spot("r2-closet", "room2", "옷장", 614, 364, 48, 44), Spot("r2-shelf", "room2", "책장", 490, 606, 100, 28))),
        RoomDef("bal2", "안방 발코니", "🪴", 88, 574, 149, 72, listOf(Spot("bal2-cab", "bal2", "수납장", 96, 582, 50, 30), Spot("bal2-shelf", "bal2", "선반", 100, 620, 120, 20))),
        RoomDef("mpantry", "안방 팬트리", "🗄️", 10, 574, 76, 72, listOf(Spot("mp-shelf", "mpantry", "선반", 16, 580, 64, 22), Spot("mp-cab", "mpantry", "수납장", 16, 616, 64, 24))),
    )
}
