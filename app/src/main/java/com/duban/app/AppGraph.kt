package com.duban.app

import android.app.Application
import androidx.room.Room
import com.duban.app.data.DubanDb
import com.duban.app.data.Prefs
import com.duban.app.data.TaskRepository
import com.duban.app.data.TaskStore
import com.duban.app.diag.DiagLog
import java.io.File

/** Hand-wired dependencies, created once per process. */
class AppGraph(app: Application) {
    val prefs = Prefs(app)
    val diag = DiagLog(File(app.filesDir, "diag.log"))

    private val db: DubanDb by lazy { Room.databaseBuilder(app, DubanDb::class.java, "duban.db").build() }
    val tasks: TaskStore by lazy { TaskRepository(db.taskDao()) }
}
