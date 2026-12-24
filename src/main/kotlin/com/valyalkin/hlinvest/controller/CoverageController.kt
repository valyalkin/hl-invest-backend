package com.valyalkin.hlinvest.controller

import com.valyalkin.hlinvest.config.OpenApiConfig
import com.valyalkin.hlinvest.dto.CoverageCompanyPageResponse
import com.valyalkin.hlinvest.dto.CoverageListingPageResponse
import com.valyalkin.hlinvest.dto.CoverageSummaryResponse
import com.valyalkin.hlinvest.dto.toCoverageListingPage
import com.valyalkin.hlinvest.dto.toCoveragePage
import com.valyalkin.hlinvest.dto.toResponse
import com.valyalkin.hlinvest.model.CoverageIssue
import com.valyalkin.hlinvest.model.PriceIssue
import com.valyalkin.hlinvest.service.CoverageService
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
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

/** How complete and current the loaded fundamentals (002 US3) and prices (003 US5) are. Read-only shared data. */
@RestController
@RequestMapping(CoverageController.BASE_PATH, produces = [MediaType.APPLICATION_JSON_VALUE])
@Tag(name = OpenApiConfig.TAG_COVERAGE)
class CoverageController(
    private val coverage: CoverageService,
) {
    @GetMapping
    @Operation(operationId = "getCoverage", summary = "How complete and current the loaded fundamentals are")
    @ApiResponse(
        responseCode = "200",
        description = "Coverage summary over active companies",
        headers = [Header(name = "X-Request-Id", ref = OpenApiConfig.REQUEST_ID_HEADER_REF)],
        content = [
            Content(
                mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = Schema(implementation = CoverageSummaryResponse::class),
                examples = [
                    ExampleObject(name = "loaded", ref = "#/components/examples/CoverageLoaded"),
                    ExampleObject(name = "empty", ref = "#/components/examples/CoverageEmpty"),
                ],
            ),
        ],
    )
    @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthenticated")
    @ApiResponse(responseCode = "500", ref = "#/components/responses/InternalError")
    @ApiResponse(responseCode = "503", ref = "#/components/responses/ServiceUnavailable")
    fun getCoverage(): CoverageSummaryResponse = coverage.summary().toResponse()

    @GetMapping("/companies")
    @Operation(operationId = "listCoverageCompanies", summary = "Active companies with a given coverage issue")
    @ApiResponse(
        responseCode = "200",
        description = "One page, ordered by name",
        headers = [Header(name = "X-Request-Id", ref = OpenApiConfig.REQUEST_ID_HEADER_REF)],
        content = [
            Content(
                mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = Schema(implementation = CoverageCompanyPageResponse::class),
                examples = [ExampleObject(name = "stale", ref = "#/components/examples/CoverageStalePage")],
            ),
        ],
    )
    @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest")
    @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthenticated")
    @ApiResponse(responseCode = "500", ref = "#/components/responses/InternalError")
    @ApiResponse(responseCode = "503", ref = "#/components/responses/ServiceUnavailable")
    fun listCoverageCompanies(
        @Parameter(schema = Schema(ref = "#/components/schemas/CoverageIssue"), required = true)
        @RequestParam
        issue: CoverageIssue,
        @Parameter(description = "Zero-based page index")
        @RequestParam(defaultValue = "0")
        @Min(0, message = "must be 0 or more")
        page: Int,
        @Parameter(description = "Page size")
        @RequestParam(defaultValue = "50")
        @Min(1, message = "must be between 1 and 100")
        @Max(MAX_PAGE, message = "must be between 1 and 100")
        size: Int,
    ): CoverageCompanyPageResponse = coverage.companies(issue, page, size).toCoveragePage()

    @GetMapping("/listings")
    @Operation(operationId = "listCoverageListings", summary = "Live listings with a given price-data issue")
    @ApiResponse(
        responseCode = "200",
        description = "One page, ordered by company name, then ticker",
        headers = [Header(name = "X-Request-Id", ref = OpenApiConfig.REQUEST_ID_HEADER_REF)],
        content = [
            Content(
                mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = Schema(implementation = CoverageListingPageResponse::class),
            ),
        ],
    )
    @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest")
    @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthenticated")
    @ApiResponse(responseCode = "500", ref = "#/components/responses/InternalError")
    @ApiResponse(responseCode = "503", ref = "#/components/responses/ServiceUnavailable")
    fun listCoverageListings(
        @Parameter(required = true)
        @RequestParam
        issue: PriceIssue,
        @Parameter(description = "Zero-based page index")
        @RequestParam(defaultValue = "0")
        @Min(0, message = "must be 0 or more")
        page: Int,
        @Parameter(description = "Page size")
        @RequestParam(defaultValue = "50")
        @Min(1, message = "must be between 1 and 100")
        @Max(MAX_PAGE, message = "must be between 1 and 100")
        size: Int,
    ): CoverageListingPageResponse = coverage.listings(issue, page, size).toCoverageListingPage()

    companion object {
        const val BASE_PATH: String = "/api/v1/coverage"
        private const val MAX_PAGE = 100L
    }
}
