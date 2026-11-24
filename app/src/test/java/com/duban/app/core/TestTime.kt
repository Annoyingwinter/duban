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
    completed: String? = null,
    created: String = "2026-11-10T08:00",
    order: Long = 0L,
) = Task(
    id = id,
    title = title,
    dueAt = due?.let(::at),
    estimateMinutes = est,
    completedAt = completed?.let(::at),
    createdAt = at(created),
    sortOrder = order,
)
