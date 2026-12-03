package com.duban.app

import android.app.Application
import androidx.room.Room
import com.duban.app.ai.DeepSeekClient
import com.duban.app.capture.CaptureEngine
import com.duban.app.capture.CaptureRunner
import com.duban.app.capture.PendingPrompts
import com.duban.app.data.ConversationStore
import com.duban.app.data.DubanDb
import com.duban.app.data.MIGRATION_1_2
import com.duban.app.data.MIGRATION_2_3
import com.duban.app.data.MIGRATION_3_4
import com.duban.app.data.RoomScheduleStore
import com.duban.app.data.ScheduleStore
import com.duban.app.data.SemesterStore
import com.duban.app.data.scheduleSnapshots
import com.duban.app.data.PendingStore
import com.duban.app.data.RoomConversationStore
import com.duban.app.data.RoomPendingStore
import com.duban.app.data.SecretStore
import com.duban.app.schedule.ScheduleImporter
import com.duban.app.data.Prefs
import com.duban.app.data.TaskRepository
import com.duban.app.data.TaskStore
import com.duban.app.diag.DiagLog
import java.io.File

/** Hand-wired dependencies, created once per process. */
class AppGraph(app: Application) {
    val prefs = Prefs(app)
    val diag = DiagLog(File(app.filesDir, "diag.log"), maxLines = 2000)

    val secrets = SecretStore(app)

    private val db: DubanDb by lazy {
        Room.databaseBuilder(app, DubanDb::class.java, "duban.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .build()
    }
    val tasks: TaskStore by lazy { TaskRepository(db.taskDao(), log = { diag.log("task", it) }) }
    val pending: PendingStore by lazy { RoomPendingStore(db.pendingDao()) }
    val conversations: ConversationStore by lazy { RoomConversationStore(db.conversationDao()) }
    val schedule: ScheduleStore by lazy { RoomScheduleStore(db.scheduleDao()) }
    val semester = SemesterStore(app)
    val scheduleSnapshots by lazy { scheduleSnapshots(schedule, semester) }

    val ai by lazy { DeepSeekClient({ secrets.apiKey }, { diag.log("ai", it) }) }
    val scheduleImporter by lazy { ScheduleImporter(ai) }
    val captureEngine: CaptureEngine by lazy {
        CaptureEngine(
            ai, pending, conversations, tasks,
            captureEnabled = { prefs.wechatCaptureEnabled },
            whitelistOnly = { prefs.whitelistOnly },
            log = { diag.log("cap", it) },
            onPendingAdded = { PendingPrompts.syncNow(app) },
        )
    }
    val capture: CaptureRunner by lazy {
        val log: (String) -> Unit = { diag.log("cap", it) }
        CaptureRunner(captureEngine, log, context = app)
    }
}
