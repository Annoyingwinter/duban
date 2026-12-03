package com.duban.app.capture

import android.app.KeyguardManager
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.duban.app.core.DueText
import com.duban.app.data.PendingItem
import com.duban.app.diag.brief
import com.duban.app.graph
import java.time.Instant
import java.time.ZoneId

/**
 * A paper card floated over whatever app is open, one suggestion at a time, with ✓ and ✗ on it.
 * It never takes focus, so typing in the app underneath carries on; it hides itself after a while,
 * and the notification stays behind for later.
 */
object SuggestionOverlay {
    private const val TAG = "float"
    private const val AUTO_HIDE_MS = 25_000L

    private val queue = ArrayDeque<PendingItem>()
    private val handler = Handler(Looper.getMainLooper())
    private var view: View? = null
    private var showingId: Long? = null
    private val hide = Runnable { close(null, "自动收起") }

    /** Main thread only. New suggestions join the queue; answered ones leave it. */
    fun update(context: Context, newItems: List<PendingItem>, stillPending: Set<Long>) {
        queue.removeAll { it.id !in stillPending }
        newItems.filter { n -> queue.none { it.id == n.id } }.forEach(queue::addLast)
        val current = showingId
        if (current != null && current !in stillPending) close(context, "已在别处处理")
        if (view == null) showNext(context)
        else updateCounter()
    }

    private fun showNext(context: Context) {
        val item = queue.firstOrNull() ?: return
        val app = context.applicationContext
        if (!Settings.canDrawOverlays(app)) {
            app.graph.diag.log(TAG, "没有“显示在其他应用上层”权限，建议只发通知，不弹悬浮卡片")
            queue.clear()
            return
        }
        if (app.getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
            app.graph.diag.log(TAG, "手机锁着，先不弹悬浮卡片（通知和锁屏看板里能看到）")
            queue.clear()
            return
        }
        val card = buildCard(app, item)
        val position = app.graph.prefs.overlayPosition
        val metrics = app.resources.displayMetrics
        val cardWidth = if (position == "top") WindowManager.LayoutParams.MATCH_PARENT
        else minOf(metrics.widthPixels - dp(app, 16), dp(app, 330))
        val params = WindowManager.LayoutParams(
            cardWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            when (position) {
                "top" -> { gravity = Gravity.TOP; y = dp(app, 40) }
                // Above the chat input bar and the gesture area, so the card never covers the send button.
                "left" -> { gravity = Gravity.BOTTOM or Gravity.START; y = dp(app, 150) }
                else -> { gravity = Gravity.BOTTOM or Gravity.END; y = dp(app, 150) }
            }
        }
        try {
            app.getSystemService(WindowManager::class.java).addView(card, params)
            view = card
            showingId = item.id
            handler.removeCallbacks(hide)
            handler.postDelayed(hide, AUTO_HIDE_MS)
            app.graph.diag.log(TAG, "弹出悬浮建议卡片（排队 ${queue.size} 条）")
        } catch (e: Exception) {
            app.graph.diag.log(TAG, "悬浮卡片弹出失败：${e.brief()}")
            queue.clear()
        }
    }

    private fun answer(context: Context, item: PendingItem, accept: Boolean) {
        val graph = context.graph
        if (accept) graph.capture.accept(item.id) else graph.capture.ignore(item.id)
        PendingPrompts.cancel(context, item.id)
        graph.diag.log(TAG, if (accept) "悬浮卡片：加入待办" else "悬浮卡片：不用")
        close(context, null)
    }

    private fun close(context: Context?, reason: String?) {
        handler.removeCallbacks(hide)
        val v = view ?: return
        val app = context?.applicationContext ?: v.context.applicationContext
        runCatching { app.getSystemService(WindowManager::class.java).removeView(v) }
            .onFailure { app.graph.diag.log(TAG, "收起悬浮卡片出错：${it.brief()}") }
        reason?.let { app.graph.diag.log(TAG, "悬浮卡片$it") }
        view = null
        showingId?.let { id -> queue.removeAll { it.id == id } }
        showingId = null
        // An auto-hidden card means the user is busy: do not chain the rest of the queue onto them.
        if (reason == "自动收起") queue.clear() else showNext(app)
    }

    private var counter: TextView? = null

    private fun updateCounter() {
        val more = (queue.size - 1).coerceAtLeast(0)
        counter?.text = if (more > 0) "还有 $more 条" else ""
    }

    private fun buildCard(context: Context, item: PendingItem): View {
        val ink = Color.parseColor("#2B2620")
        val soft = Color.parseColor("#7A6F5F")
        val seal = Color.parseColor("#C23B2A")
        val paper = GradientDrawable().apply {
            setColor(Color.parseColor("#FBF7EE"))
            cornerRadius = dp(context, 10).toFloat()
            setStroke(dp(context, 1), Color.parseColor("#B9AD96"), dp(context, 6).toFloat(), dp(context, 4).toFloat())
        }
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = paper
            elevation = dp(context, 8).toFloat()
            setPadding(dp(context, 16), dp(context, 12), dp(context, 16), dp(context, 8))
        }
        val header = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        header.addView(text(context, if (item.aiParsed) "督办 · 要加入待办吗？" else "督办 · 要把这条记成待办吗？", 12f, seal),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        counter = text(context, "", 12f, soft)
        header.addView(counter)
        card.addView(header)

        card.addView(text(context, item.title, 17f, ink, bold = true).apply {
            maxLines = 2
            setPadding(0, dp(context, 4), 0, 0)
        })

        val due = item.dueAt?.let { DueText.format(it, Instant.now(), ZoneId.systemDefault()) }
        if (due != null) {
            val timeLine = listOfNotNull("时间：$due", item.estimateMinutes?.let(DueText::estimate)).joinToString(" · ")
            card.addView(text(context, timeLine, 14f, seal, bold = true).apply {
                maxLines = 1
                setPadding(0, dp(context, 3), 0, 0)
            })
        } else {
            item.estimateMinutes?.let { est ->
                card.addView(text(context, DueText.estimate(est), 13f, soft).apply {
                    maxLines = 1
                    setPadding(0, dp(context, 2), 0, 0)
                })
            }
        }

        card.addView(text(context, "来自 ${item.origin}", 12f, soft).apply {
            maxLines = 1
            setPadding(0, dp(context, 2), 0, 0)
        })

        val buttons = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(context, 6), 0, 0)
        }
        buttons.addView(button(context, "稍后", soft) { close(context, "：用户选了稍后") })
        buttons.addView(button(context, "✗ 不用", ink) { answer(context, item, accept = false) })
        buttons.addView(button(context, "✓ 加入待办", seal, bold = true) { answer(context, item, accept = true) })
        card.addView(buttons)

        updateCounter()
        return FrameLayout(context).apply {
            setPadding(dp(context, 8), 0, dp(context, 8), dp(context, 8))
            addView(card)
        }
    }

    private fun text(context: Context, value: String, sp: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
        typeface = if (bold) Typeface.create(Typeface.SERIF, Typeface.BOLD) else Typeface.SERIF
    }

    private fun button(context: Context, label: String, color: Int, bold: Boolean = false, onClick: () -> Unit) =
        text(context, label, 15f, color, bold).apply {
            setPadding(dp(context, 14), dp(context, 10), dp(context, 14), dp(context, 10))
            setOnClickListener { onClick() }
        }

    private fun dp(context: Context, value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), context.resources.displayMetrics).toInt()
}
