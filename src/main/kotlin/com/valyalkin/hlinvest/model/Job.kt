package com.valyalkin.hlinvest.model

import java.time.Duration
import java.time.Instant
import java.util.UUID

/**
 * A kind of scheduled worker work, registered by a migration (data-model.md `jobs`). [id] is what
 * the API exposes; [name] is the worker's key. The schedule itself lives in the chart.
 */
data class Job(
    val id: UUID,
    val name: String,
    val displayName: String,
    val staleAfter: Duration,
    val maxDuration: Duration,
    val registeredAt: Instant,
)
