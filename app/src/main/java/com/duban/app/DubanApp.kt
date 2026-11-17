package com.duban.app

import android.app.Application
import android.content.Context
import com.duban.app.board.BoardService

class DubanApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
        BoardService.start(this)
    }
}

val Context.graph: AppGraph
    get() = (applicationContext as DubanApp).graph
