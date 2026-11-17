package com.duban.app.core

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

val zone: ZoneId = ZoneId.of("Asia/Shanghai")

/** Local Shanghai time, e.g. at("2026-11-17T13:20"). 2026-11-17 is a Tuesday. */
fun at(local: String): Instant = LocalDateTime.parse(local).atZone(zone).toInstant()

fun task(
    id: Long,
    title: String = "t$id",
    due: String? = null,
    est: Int? = null,
    started: String? = null,
    completed: String? = null,
    created: String = "2026-11-10T08:00",
) = Task(
    id = id,
    title = title,
    dueAt = due?.let(::at),
    estimateMinutes = est,
    startedAt = started?.let(::at),
    completedAt = completed?.let(::at),
    createdAt = at(created),
)
