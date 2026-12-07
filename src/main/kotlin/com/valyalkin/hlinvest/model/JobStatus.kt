package com.valyalkin.hlinvest.model

/** What the Data status page shows for one job (FR-027). */
data class JobStatus(
    val job: Job,
    val latestRun: JobRun?,
    val lastSuccessfulRun: JobRun?,
    val stale: Boolean,
)

/** A page of anything, with the paging facts the API returns. */
data class Page<T>(
    val items: List<T>,
    val number: Int,
    val size: Int,
    val totalElements: Long,
) {
    val totalPages: Int get() = if (totalElements == 0L) 0 else ((totalElements + size - 1) / size).toInt()
}
