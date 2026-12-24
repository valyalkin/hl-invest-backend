package com.valyalkin.hlinvest.dto

import com.valyalkin.hlinvest.model.JobRun
import com.valyalkin.hlinvest.model.JobStatus
import com.valyalkin.hlinvest.model.Page

fun JobRun.toResponse(): JobRunResponse =
    JobRunResponse(
        id = id,
        status = status,
        startedAt = startedAt,
        finishedAt = finishedAt,
        durationMs = duration?.toMillis(),
        counts = RunCountsResponse(counts.fetched, counts.rejected, counts.written),
        failureReason = failureReason,
        workerVersion = workerVersion,
        ruleSetVersion = ruleSetVersion,
        outcomeDetail = outcomeDetail,
        providerCalls = providerCalls,
    )

fun JobStatus.toResponse(): JobStatusResponse =
    JobStatusResponse(
        id = job.id,
        name = job.name,
        displayName = job.displayName,
        staleAfter = job.staleAfter.toString(),
        stale = stale,
        latestRun = latestRun?.toResponse(),
        lastSuccessfulRun = lastSuccessfulRun?.toResponse(),
    )

fun Page<*>.toMetadata(): PageMetadata = PageMetadata(number, size, totalElements, totalPages)

fun Page<JobStatus>.toJobStatusPage(): JobStatusPageResponse =
    JobStatusPageResponse(items.map { it.toResponse() }, toMetadata())

fun Page<JobRun>.toJobRunPage(): JobRunPageResponse = JobRunPageResponse(items.map { it.toResponse() }, toMetadata())
