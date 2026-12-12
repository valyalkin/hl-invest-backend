package com.valyalkin.hlinvest.controller

import com.valyalkin.hlinvest.config.OpenApiConfig
import com.valyalkin.hlinvest.dto.MetricPageResponse
import com.valyalkin.hlinvest.dto.toMetricPage
import com.valyalkin.hlinvest.service.MetricService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.headers.Header
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** The Metrics guide (002 US4): reference text, the same for every signed-in caller. */
@RestController
@RequestMapping(MetricController.BASE_PATH, produces = [MediaType.APPLICATION_JSON_VALUE])
@Tag(name = OpenApiConfig.TAG_METRICS)
class MetricController(
    private val metrics: MetricService,
) {
    @GetMapping
    @Operation(
        operationId = "listMetrics",
        summary = "Every financial fact's plain-language definition",
        description =
            "The Metrics guide, ordered by statement group then `sortOrder`. Paginated like every " +
                "collection; the list is under 100 entries, so the default page (100) returns all of it.",
    )
    @ApiResponse(
        responseCode = "200",
        description = "One page of definitions",
        headers = [Header(name = "X-Request-Id", ref = OpenApiConfig.REQUEST_ID_HEADER_REF)],
        content = [
            Content(
                mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = Schema(implementation = MetricPageResponse::class),
            ),
        ],
    )
    @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest")
    @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthenticated")
    @ApiResponse(responseCode = "500", ref = "#/components/responses/InternalError")
    @ApiResponse(responseCode = "503", ref = "#/components/responses/ServiceUnavailable")
    fun listMetrics(
        @Parameter(description = "Zero-based page index")
        @RequestParam(defaultValue = "0")
        @Min(0, message = "must be 0 or more")
        page: Int,
        @Parameter(description = "Page size")
        @RequestParam(defaultValue = "100")
        @Min(1, message = "must be between 1 and 100")
        @Max(MAX_PAGE, message = "must be between 1 and 100")
        size: Int,
    ): MetricPageResponse = metrics.list(page, size).toMetricPage()

    companion object {
        const val BASE_PATH: String = "/api/v1/metrics"
        private const val MAX_PAGE = 100L
    }
}
