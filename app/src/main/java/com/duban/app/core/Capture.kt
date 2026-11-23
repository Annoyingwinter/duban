package com.duban.app.core

/**
 * Cheap on-device check that decides whether a message is worth sending to the model.
 * It favours recall: a missed deadline costs the user more than a wasted request.
 */
object Prefilter {
    private val keywords = listOf(
        "截止", "提交", "上交", "交到", "交给", "报名", "缴费", "交费", "作业", "考试", "测验", "签到", "打卡",
        "填写", "问卷", "收集", "统计", "务必", "请于", "之前", "前完成", "前交", "前发", "开会", "班会",
        "通知", "群公告", "@所有人", "ddl", "deadline",
    )
    private val timeHints = Regex(
        "\\d{1,2}\\s*[月./-]\\s*\\d{1,2}|\\d{1,2}\\s*[:：点]\\s*\\d{0,2}|周[一二三四五六日天]|星期|今晚|明天|明早|明晚|后天|下周|本周",
    )

    fun isSuspect(text: String): Boolean {
        val lower = text.lowercase()
        return keywords.any { lower.contains(it) } || timeHints.containsMatchIn(lower)
    }
}

data class Incoming(
    val conversation: String,
    val sender: String?,
    val text: String,
    val source: TaskSource = TaskSource.WECHAT,
)

/** An app whose notifications can be read. Tasks found in it are tagged with [source]. */
data class CaptureApp(
    val packageName: String,
    val label: String,
    val source: TaskSource,
    val fullWidthColonSender: Boolean,
)

object CaptureApps {
    val WECHAT = CaptureApp("com.tencent.mm", "微信", TaskSource.WECHAT, fullWidthColonSender = false)

    val all = listOf(
        WECHAT,
        CaptureApp("com.tencent.mobileqq", "QQ", TaskSource.QQ, fullWidthColonSender = true),
        CaptureApp("com.tencent.tim", "TIM", TaskSource.QQ, fullWidthColonSender = true),
        CaptureApp("com.tencent.wework", "企业微信", TaskSource.APP, fullWidthColonSender = true),
        CaptureApp("com.alibaba.android.rimet", "钉钉", TaskSource.APP, fullWidthColonSender = true),
        CaptureApp("com.ss.android.lark", "飞书", TaskSource.APP, fullWidthColonSender = true),
        CaptureApp("com.chaoxing.mobile", "学习通", TaskSource.APP, fullWidthColonSender = true),
    )

    fun find(packageName: String): CaptureApp? = all.firstOrNull { it.packageName == packageName }
}

/**
 * Reads the title and text of a chat notification.
 * WeChat conversations keep their bare name, as the whitelist already stores them that way;
 * other apps get the app name in front, so the same group name in two apps stays apart.
 */
object NotificationParser {
    private val countPrefix = Regex("^\\[\\d+条]\\s*")
    private val countSuffix = Regex("\\s*[(（]\\d+\\s*条新消息[)）]$")

    // WeChat writes group messages as "sender: text" with an ASCII colon and a space.
    private val asciiSender = Regex("^([^\\n]{1,30}?): (.+)$", RegexOption.DOT_MATCHES_ALL)

    // QQ and others may use a full-width colon; only a short name without spaces counts as a sender.
    private val fullWidthSender = Regex("^([^\\s:：]{1,16})[:：]\\s*(.+)$", RegexOption.DOT_MATCHES_ALL)

    fun parse(app: CaptureApp, title: String?, text: String?): Incoming? {
        val name = title?.trim().orEmpty().replace(countSuffix, "")
        val body = text?.trim().orEmpty().replace(countPrefix, "")
        // A notification titled with the app's own name is a summary ("5 条新消息"), not a message.
        if (name.isEmpty() || body.isEmpty() || name == app.label) return null
        val conversation = if (app == CaptureApps.WECHAT) name else "${app.label} · $name"
        val match = asciiSender.matchEntire(body)
            ?: if (app.fullWidthColonSender) fullWidthSender.matchEntire(body) else null
        return if (match == null) {
            Incoming(conversation, null, body, app.source)
        } else {
            Incoming(conversation, match.groupValues[1].trim(), match.groupValues[2].trim(), app.source)
        }
    }
}

/** WeChat's parser, under the name the rest of the code already uses. */
object WeChatParser {
    fun parse(title: String?, text: String?): Incoming? = NotificationParser.parse(CaptureApps.WECHAT, title, text)
}

data class Batch(val conversation: String, val messages: List<Incoming>) {
    fun asText(): String = messages.joinToString("\n") { m -> if (m.sender != null) "${m.sender}: ${m.text}" else m.text }
}

/**
 * Collects suspect messages per conversation and releases them as one batch once the
 * conversation has been quiet for a while, so a burst of messages costs one request.
 */
class MessageBuffer(private val quietMillis: Long = 45_000, private val maxBatch: Int = 10) {
    private class Open(val messages: MutableList<Incoming> = mutableListOf(), var lastAt: Long = 0)

    private val open = LinkedHashMap<String, Open>()

    // WeChat re-posts the same notification as new messages arrive; remember what was already taken.
    private val seen = LinkedHashSet<Incoming>()

    /** Returns false when this exact message was already taken. */
    @Synchronized
    fun add(msg: Incoming, nowMillis: Long): Boolean {
        if (!seen.add(msg)) return false
        if (seen.size > MAX_SEEN) seen.remove(seen.first())
        val batch = open.getOrPut(msg.conversation) { Open() }
        batch.messages += msg
        batch.lastAt = nowMillis
        return true
    }

    @Synchronized
    fun takeDue(nowMillis: Long): List<Batch> {
        val due = open.filterValues { it.isDue(nowMillis) }
        due.keys.forEach(open::remove)
        return due.map { (conversation, batch) -> Batch(conversation, batch.messages.toList()) }
    }

    /** The earliest moment at which [takeDue] could return something, or null when nothing is waiting. */
    @Synchronized
    fun nextDueAt(): Long? = open.values.minOfOrNull { if (it.messages.size >= maxBatch) it.lastAt else it.lastAt + quietMillis }

    private fun Open.isDue(now: Long) = messages.size >= maxBatch || now - lastAt >= quietMillis

    private companion object {
        const val MAX_SEEN = 300
    }
}
