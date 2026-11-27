package com.family.myhome

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

// 물품 한 칸을 그리는 부품들
object Cards {
    // 사진이 있으면 사진, 없으면 분류 이모지를 보여 주는 네모
    fun tile(act: MainActivity, item: Item, sizeDp: Int): View {
        val ctx = act
        val frame = FrameLayout(ctx).apply { layoutParams = LinearLayout.LayoutParams(ctx.dp(sizeDp), ctx.dp(sizeDp)); fill(C.PRIMARY_SOFT, 14); outlineProvider = ViewOutlineProvider.BACKGROUND; clipToOutline = true }
        val bmp = Photos.bitmap(item.image)
        if (bmp != null) frame.addView(ImageView(ctx).apply { setImageBitmap(bmp); scaleType = ImageView.ScaleType.CENTER_CROP }, FrameLayout.LayoutParams(MATCH, MATCH))
        else frame.addView(ctx.tv(act.repo.catIcon(item.catId), sizeDp * 0.46f).apply { gravity = Gravity.CENTER }, FrameLayout.LayoutParams(MATCH, MATCH))
        return frame
    }

    private fun roundBtn(act: MainActivity, kind: Ic, onClick: () -> Unit): View = FrameLayout(act).apply {
        tappable(C.FIELD, 10); layoutParams = LinearLayout.LayoutParams(act.dp(34), act.dp(34))
        addView(IconView(act, kind, C.INK, 2.4f).apply { layoutParams = FrameLayout.LayoutParams(act.dp(16), act.dp(16), Gravity.CENTER) })
        setOnClickListener { onClick() }
    }

    // 목록용 카드: 사진, 이름, 용도, 위치, 메모, D-day, 수량 올리고 내리기
    fun item(act: MainActivity, item: Item, onOpen: () -> Unit, stepper: Boolean = true): View {
        val repo = act.repo
        val card = act.hbox(false).apply { setPadding(act.dp(12), act.dp(12), act.dp(12), act.dp(12)); tappable(C.SURFACE, 18, C.LINE, 1); elevation = act.dp(1).toFloat() }
        card.setOnClickListener { onOpen() }
        card.addView(tile(act, item, 56))
        val mid = act.vbox().apply { setPadding(act.dp(12), 0, act.dp(8), 0) }
        val nameRow = act.hbox().apply {
            addView(act.tv(item.name, 16f, C.INK, 2).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, WRAP, 1f).also { it.rightMargin = act.dp(4) })
        }
        mid.addView(nameRow)
        if (item.purpose.isNotEmpty()) mid.addView(act.pill(item.purpose, C.PRIMARY_DARK, C.PRIMARY_SOFT, 11f), act.lp(WRAP, WRAP, 0f, 0, 5, 0, 0))
        mid.addView(act.tv("${repo.placeText(item)} · ${repo.cat(item.catId).label}", 12.5f, C.MUTED), act.lp(MATCH, WRAP, 0f, 0, 5, 0, 0))
        if (item.memo.isNotEmpty()) mid.addView(act.tv(item.memo, 12.5f, C.MUTED).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; alpha = 0.85f }, act.lp(MATCH, WRAP, 0f, 0, 3, 0, 0))
        card.addView(mid, LinearLayout.LayoutParams(0, WRAP, 1f))
        val right = act.vbox().apply { gravity = Gravity.END }
        right.addView(act.ddayPill(repo, item))
        if (stepper) {
            val row = act.hbox().apply {
                addView(roundBtn(act, Ic.MINUS) { act.useOne(item) })
                addView(act.tv("${item.qty}${item.unit}", 14f, C.INK, 1).apply { gravity = Gravity.CENTER; minWidth = act.dp(46) })
                addView(roundBtn(act, Ic.PLUS) { act.bump(item, 1) })
            }
            right.addView(row, act.lp(WRAP, WRAP, 0f, 0, 10, 0, 0))
        } else right.addView(act.tv("${item.qty}${item.unit}", 13f, C.MUTED, 1), act.lp(WRAP, WRAP, 0f, 0, 8, 0, 0))
        card.addView(right)
        return card
    }

    // 홈의 "확인이 필요해요" 줄
    fun urgentRow(act: MainActivity, u: Logic.Urgent): View {
        val repo = act.repo; val i = u.item
        return act.hbox().apply {
            setPadding(act.dp(6), act.dp(10), act.dp(6), act.dp(10)); tappable(Color.TRANSPARENT, 12)
            addView(tile(act, i, 44))
            val mid = act.vbox().apply { setPadding(act.dp(12), 0, act.dp(8), 0) }
            mid.addView(act.tv(i.name, 15.5f, C.INK, 2).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            mid.addView(act.tv("${repo.cat(i.catId).label} · ${repo.placeText(i)}", 12.5f, C.MUTED).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, act.lp(MATCH, WRAP, 0f, 0, 3, 0, 0))
            addView(mid, LinearLayout.LayoutParams(0, WRAP, 1f))
            addView(act.ddayPill(repo, i))
            setOnClickListener { act.openEditor(i) }
        }
    }
}
