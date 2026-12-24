package com.valyalkin.hlinvest.controller

import com.valyalkin.hlinvest.config.OpenApiConfig
import com.valyalkin.hlinvest.dto.UniverseChangePageResponse
import com.valyalkin.hlinvest.dto.toResponse
import com.valyalkin.hlinvest.model.UniverseChangeKind
import com.valyalkin.hlinvest.service.UniverseChangeService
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
import java.util.UUID

/** The review list of a universe run (003 FR-014). Read-only shared data. */
@RestController
@RequestMapping(UniverseChangeController.BASE_PATH, produces = [MediaType.APPLICATION_JSON_VALUE])
@Tag(name = OpenApiConfig.TAG_UNIVERSE)
class UniverseChangeController(
    private val changes: UniverseChangeService,
) {
    @GetMapping
    @Operation(
        operationId = "listUniverseChanges",
        summary = "The review list of one universe run",
        description =
            "Defaults to the latest succeeded `universe-refresh` run. Paginated, ordered by kind then name. " +
                "A never-admitted company has a null `companyId`: it is not in the Companies list.",
    )
    @ApiResponse(
        responseCode = "200",
        description = "One page of changes",
        headers = [Header(name = "X-Request-Id", ref = OpenApiConfig.REQUEST_ID_HEADER_REF)],
        content = [
            Content(
                mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = Schema(implementation = UniverseChangePageResponse::class),
            ),
        ],
    )
    @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest")
    @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthenticated")
    @ApiResponse(responseCode = "500", ref = "#/components/responses/InternalError")
    @ApiResponse(responseCode = "503", ref = "#/components/responses/ServiceUnavailable")
    fun listUniverseChanges(
        @Parameter(description = "A universe-refresh run; default the latest succeeded one")
        @RequestParam(required = false)
        jobRunId: UUID?,
        @Parameter(schema = Schema(ref = "#/components/schemas/UniverseChangeKind"))
        @RequestParam(required = false)
        kind: UniverseChangeKind?,
        @Parameter(description = "Zero-based page index")
        @RequestParam(defaultValue = "0")
        @Min(0, message = "must be 0 or more")
        page: Int,
        @Parameter(description = "Page size")
        @RequestParam(defaultValue = "50")
        @Min(1, message = "must be between 1 and 100")
        @Max(MAX_PAGE, message = "must be between 1 and 100")
        size: Int,
    ): UniverseChangePageResponse = changes.list(jobRunId, kind, page, size).toResponse()

    companion object {
        const val BASE_PATH: String = "/api/v1/universe-changes"
        private const val MAX_PAGE = 100L
    }
}
