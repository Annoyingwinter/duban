package com.duban.app

import android.app.Application
import com.duban.app.data.Prefs
import com.duban.app.diag.DiagLog
import java.io.File

/** Hand-wired dependencies, created once per process. */
class AppGraph(app: Application) {
    val prefs = Prefs(app)
    val diag = DiagLog(File(app.filesDir, "diag.log"))
}
