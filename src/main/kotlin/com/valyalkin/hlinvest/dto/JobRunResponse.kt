package com.valyalkin.hlinvest.dto

import com.valyalkin.hlinvest.model.JobRunStatus
import com.valyalkin.hlinvest.model.RunOutcomeDetail
import io.swagger.v3.oas.annotations.media.Schema
import java.time.Instant
import java.util.UUID

@Schema(name = "RunCounts", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class RunCountsResponse(
    @field:Schema(description = "Records fetched from providers", minimum = "0", example = "0")
    val fetched: Int,
    @field:Schema(description = "Records that failed validation", minimum = "0", example = "0")
    val rejected: Int,
    @field:Schema(description = "Records stored", minimum = "0", example = "0")
    val written: Int,
)

@Schema(name = "JobRun", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class JobRunResponse(
    @field:Schema(example = "5f0a3c2e-8d41-4b7e-9c3a-1e2d3f4a5b6c")
    val id: UUID,
    @field:Schema(ref = "#/components/schemas/JobRunStatus")
    val status: JobRunStatus,
    @field:Schema(example = "2026-12-08T06:00:02Z")
    val startedAt: Instant,
    @field:Schema(
        description = "Null while the run is `RUNNING` or `TIMED_OUT`",
        example = "2026-12-08T06:00:03Z",
        types = ["string", "null"],
        format = "date-time",
    )
    val finishedAt: Instant?,
    @field:Schema(
        description = "Milliseconds from start to finish; null when not finished",
        example = "812",
        minimum = "0",
        types = ["integer", "null"],
        format = "int64",
    )
    val durationMs: Long?,
    val counts: RunCountsResponse,
    @field:Schema(
        description = "Short, non-technical reason; set only for `FAILED` and `TIMED_OUT`",
        maxLength = 500,
        types = ["string", "null"],
    )
    val failureReason: String?,
    @field:Schema(description = "Version (image tag) of the worker that ran the job", example = "12-a1b2c3d")
    val workerVersion: String,
    @field:Schema(
        description = "Rule file version(s) the run used; null for jobs without rule files (heartbeat)",
        example = "universe-rules@1.0.0",
        maxLength = 48,
        types = ["string", "null"],
    )
    val ruleSetVersion: String?,
    @field:Schema(
        description =
            "Why a `SUCCEEDED` run stopped early or warned: the call budget ran out (`BUDGET_REACHED`, the " +
                "next run continues), no provider key (`NO_PROVIDER_KEY`), or a daily run spent more than half " +
                "the budget (`OVER_HALF_BUDGET`). Null otherwise",
        allowableValues = ["BUDGET_REACHED", "NO_PROVIDER_KEY", "OVER_HALF_BUDGET"],
        types = ["string", "null"],
    )
    val outcomeDetail: RunOutcomeDetail? = null,
    @field:Schema(
        description = "Calls charged by a paid data provider; null for jobs that make none",
        minimum = "0",
        example = "700",
        types = ["integer", "null"],
    )
    val providerCalls: Int? = null,
)

@Schema(name = "JobStatus", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class JobStatusResponse(
    @field:Schema(
        description = "Opaque job identifier, used in `/api/v1/jobs/{jobId}/runs`",
        example = "3f6c1a9e-2b47-4d8a-9e15-7c0b2d4f6a18",
    )
    val id: UUID,
    @field:Schema(description = "Stable job name (informational)", example = "heartbeat")
    val name: String,
    @field:Schema(example = "Heartbeat")
    val displayName: String,
    @field:Schema(
        description = "ISO 8601 duration without a success after which the job is stale",
        type = "string",
        format = "duration",
        example = "PT48H",
    )
    val staleAfter: String,
    @field:Schema(description = "True when the job has not succeeded within `staleAfter`")
    val stale: Boolean,
    @field:Schema(
        description = "Most recent run by `startedAt`; null when the job has never run",
        oneOf = [JobRunResponse::class, Void::class],
    )
    val latestRun: JobRunResponse?,
    @field:Schema(
        description = "Most recent `SUCCEEDED` run; null when there is none",
        oneOf = [JobRunResponse::class, Void::class],
    )
    val lastSuccessfulRun: JobRunResponse?,
)

@Schema(name = "PageMetadata", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class PageMetadata(
    @field:Schema(minimum = "0", example = "0")
    val number: Int,
    @field:Schema(minimum = "1", example = "20")
    val size: Int,
    @field:Schema(minimum = "0", example = "1")
    val totalElements: Long,
    @field:Schema(minimum = "0", example = "1")
    val totalPages: Int,
)

@Schema(name = "JobStatusPage", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class JobStatusPageResponse(
    val items: List<JobStatusResponse>,
    val page: PageMetadata,
)

@Schema(name = "JobRunPage", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
data class JobRunPageResponse(
    val items: List<JobRunResponse>,
    val page: PageMetadata,
)
