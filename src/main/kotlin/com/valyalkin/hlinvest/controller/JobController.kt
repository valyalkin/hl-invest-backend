package com.valyalkin.hlinvest.controller

import com.valyalkin.hlinvest.config.OpenApiConfig
import com.valyalkin.hlinvest.dto.JobRunPageResponse
import com.valyalkin.hlinvest.dto.JobStatusPageResponse
import com.valyalkin.hlinvest.dto.toJobRunPage
import com.valyalkin.hlinvest.dto.toJobStatusPage
import com.valyalkin.hlinvest.service.JobStatusService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.headers.Header
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.ExampleObject
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.util.UUID

/**
 * Scheduled jobs and their runs (FR-027). Read-only shared system data: every signed-in caller
 * sees the same thing, and nothing here changes it.
 */
@RestController
@RequestMapping(JobController.BASE_PATH, produces = [MediaType.APPLICATION_JSON_VALUE])
@Tag(name = OpenApiConfig.TAG_JOBS)
class JobController(
    private val jobs: JobStatusService,
) {
    @GetMapping
    @Operation(operationId = "listJobs", summary = "Status of every scheduled job", description = LIST_JOBS)
    @ApiResponse(
        responseCode = "200",
        description = "Job statuses",
        headers = [Header(name = "X-Request-Id", ref = OpenApiConfig.REQUEST_ID_HEADER_REF)],
        content = [
            Content(
                mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = Schema(implementation = JobStatusPageResponse::class),
                examples = [
                    ExampleObject(name = "healthy", ref = "#/components/examples/JobsHealthy"),
                    ExampleObject(name = "failedThenStale", ref = "#/components/examples/JobsStaleAfterFailure"),
                    ExampleObject(name = "noRunsYet", ref = "#/components/examples/JobsNoRunsYet"),
                ],
            ),
        ],
    )
    @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest")
    @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthenticated")
    @ApiResponse(responseCode = "500", ref = "#/components/responses/InternalError")
    @ApiResponse(responseCode = "503", ref = "#/components/responses/ServiceUnavailable")
    fun listJobs(
        @Parameter(description = "Zero-based page index")
        @RequestParam(defaultValue = "0")
        @Min(0, message = "must be 0 or more")
        page: Int,
        @Parameter(description = "Page size")
        @RequestParam(defaultValue = "20")
        @Min(1, message = "must be between 1 and 50")
        @Max(MAX_JOBS_PAGE, message = "must be between 1 and 50")
        size: Int,
    ): JobStatusPageResponse = jobs.listJobs(page, size).toJobStatusPage()

    @GetMapping("/{jobId}/runs")
    @Operation(operationId = "listJobRuns", summary = "Recent runs of one job, newest first")
    @ApiResponse(
        responseCode = "200",
        description = "Runs ordered by `startedAt` descending",
        headers = [Header(name = "X-Request-Id", ref = OpenApiConfig.REQUEST_ID_HEADER_REF)],
        content = [
            Content(
                mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = Schema(implementation = JobRunPageResponse::class),
                examples = [ExampleObject(name = "history", ref = "#/components/examples/HeartbeatRuns")],
            ),
        ],
    )
    @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest")
    @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthenticated")
    @ApiResponse(responseCode = "404", ref = "#/components/responses/NotFound")
    @ApiResponse(responseCode = "500", ref = "#/components/responses/InternalError")
    @ApiResponse(responseCode = "503", ref = "#/components/responses/ServiceUnavailable")
    fun listJobRuns(
        @Parameter(description = "The job's id, as returned by `GET /api/v1/jobs`", example = HEARTBEAT_ID)
        @PathVariable
        jobId: UUID,
        @Parameter(description = "Zero-based page index")
        @RequestParam(defaultValue = "0")
        @Min(0, message = "must be 0 or more")
        page: Int,
        @Parameter(description = "Page size (at most 20)")
        @RequestParam(defaultValue = "20")
        @Min(1, message = "must be between 1 and 20")
        @Max(MAX_RUNS_PAGE, message = "must be between 1 and 20")
        size: Int,
    ): JobRunPageResponse = jobs.listRuns(jobId, page, size).toJobRunPage()

    companion object {
        const val BASE_PATH: String = "/api/v1/jobs"
        private const val MAX_JOBS_PAGE = 50L
        private const val MAX_RUNS_PAGE = 20L
        private const val HEARTBEAT_ID = "3f6c1a9e-2b47-4d8a-9e15-7c0b2d4f6a18"

        private const val LIST_JOBS =
            "One entry per registered job, ordered by `name`, with its latest run, its last successful run " +
                "and whether it is stale. A job is stale when it has had no successful run within `staleAfter`; " +
                "a job that has never run becomes stale once `staleAfter` has passed since it was registered. " +
                "A run still `RUNNING` beyond the job's maximum duration is reported as `TIMED_OUT`."
    }
}
