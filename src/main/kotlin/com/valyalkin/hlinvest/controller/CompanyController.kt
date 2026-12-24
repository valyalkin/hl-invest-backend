package com.valyalkin.hlinvest.controller

import com.valyalkin.hlinvest.config.OpenApiConfig
import com.valyalkin.hlinvest.dto.CompanyDetailResponse
import com.valyalkin.hlinvest.dto.CompanySummaryPageResponse
import com.valyalkin.hlinvest.dto.FactTableResponse
import com.valyalkin.hlinvest.dto.toCompanyPage
import com.valyalkin.hlinvest.dto.toResponse
import com.valyalkin.hlinvest.model.CompanyFilter
import com.valyalkin.hlinvest.model.CompanySort
import com.valyalkin.hlinvest.model.CompanyStatus
import com.valyalkin.hlinvest.model.ExchangeMic
import com.valyalkin.hlinvest.model.ScorecardModel
import com.valyalkin.hlinvest.model.VerifiedIdentity
import com.valyalkin.hlinvest.service.CompanyService
import com.valyalkin.hlinvest.service.FactService
import com.valyalkin.hlinvest.service.UserService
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
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Size
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.LocalDate
import java.util.UUID

/**
 * The US company universe (002 US1). Read-only shared data: every signed-in caller sees the same
 * companies, and nothing here changes them (FR-028).
 */
@RestController
@RequestMapping(CompanyController.BASE_PATH, produces = [MediaType.APPLICATION_JSON_VALUE])
@Tag(name = OpenApiConfig.TAG_COMPANIES)
class CompanyController(
    private val companies: CompanyService,
    private val facts: FactService,
    private val users: UserService,
) {
    @GetMapping
    @Operation(
        operationId = "listCompanies",
        summary = "List companies in the universe",
        description = LIST_COMPANIES,
    )
    @ApiResponse(
        responseCode = "200",
        description = "One page of companies",
        headers = [Header(name = "X-Request-Id", ref = OpenApiConfig.REQUEST_ID_HEADER_REF)],
        content = [
            Content(
                mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = Schema(implementation = CompanySummaryPageResponse::class),
                examples = [ExampleObject(name = "applePage", ref = "#/components/examples/CompanyPageApple")],
            ),
        ],
    )
    @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest")
    @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthenticated")
    @ApiResponse(responseCode = "500", ref = "#/components/responses/InternalError")
    @ApiResponse(responseCode = "503", ref = "#/components/responses/ServiceUnavailable")
    @Suppress("LongParameterList")
    fun listCompanies(
        @Parameter(description = "Name or ticker text", example = "apple")
        @RequestParam(required = false)
        @Size(min = 1, max = MAX_QUERY, message = "must be 1 to 64 characters")
        q: String?,
        @Parameter(schema = Schema(ref = "#/components/schemas/ExchangeMic"))
        @RequestParam(required = false)
        exchange: ExchangeMic?,
        @Parameter(schema = Schema(ref = "#/components/schemas/ScorecardModel"))
        @RequestParam(required = false)
        scorecardModel: ScorecardModel?,
        @RequestParam(required = false)
        cyclical: Boolean?,
        @Parameter(schema = Schema(ref = "#/components/schemas/CompanyStatus", defaultValue = "ACTIVE"))
        @RequestParam(defaultValue = "ACTIVE")
        status: CompanyStatus,
        @Parameter(
            schema =
                Schema(
                    type = "string",
                    allowableValues = [
                        "name,asc", "name,desc", "publicFloat,desc", "publicFloat,asc", "drawdown,asc",
                        "drawdown,desc", "marketCap,desc", "marketCap,asc", "enterpriseValue,desc",
                        "enterpriseValue,asc",
                    ],
                    defaultValue = "name,asc",
                ),
        )
        @RequestParam(defaultValue = "name,asc")
        @Pattern(regexp = SORT_PATTERN, message = SORT_MESSAGE)
        sort: String,
        @Parameter(description = "Zero-based page index")
        @RequestParam(defaultValue = "0")
        @Min(0, message = "must be 0 or more")
        page: Int,
        @Parameter(description = "Page size")
        @RequestParam(defaultValue = "50")
        @Min(1, message = "must be between 1 and 100")
        @Max(MAX_PAGE, message = "must be between 1 and 100")
        size: Int,
        @Parameter(hidden = true) identity: VerifiedIdentity,
    ): CompanySummaryPageResponse =
        companies
            .list(
                CompanyFilter(q?.trim(), exchange, scorecardModel, cyclical, status),
                CompanySort.of(sort),
                page,
                size,
                users.baseCurrency(identity),
            ).toCompanyPage()

    @GetMapping("/{companyId}")
    @Operation(operationId = "getCompany", summary = "One company's details")
    @ApiResponse(
        responseCode = "200",
        description = "The company",
        headers = [Header(name = "X-Request-Id", ref = OpenApiConfig.REQUEST_ID_HEADER_REF)],
        content = [
            Content(
                mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = Schema(implementation = CompanyDetailResponse::class),
            ),
        ],
    )
    @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest")
    @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthenticated")
    @ApiResponse(responseCode = "404", ref = "#/components/responses/CompanyNotFound")
    @ApiResponse(responseCode = "500", ref = "#/components/responses/InternalError")
    @ApiResponse(responseCode = "503", ref = "#/components/responses/ServiceUnavailable")
    fun getCompany(
        @PathVariable companyId: UUID,
        @Parameter(hidden = true) identity: VerifiedIdentity,
    ): CompanyDetailResponse = companies.detail(companyId, users.baseCurrency(identity)).toResponse()

    @GetMapping("/{companyId}/facts")
    @Operation(
        operationId = "getCompanyFacts",
        summary = "Annual financial facts with provenance, as known on a date",
        description = GET_FACTS,
    )
    @ApiResponse(
        responseCode = "200",
        description = "The facts table",
        headers = [Header(name = "X-Request-Id", ref = OpenApiConfig.REQUEST_ID_HEADER_REF)],
        content = [
            Content(
                mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = Schema(implementation = FactTableResponse::class),
            ),
        ],
    )
    @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest")
    @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthenticated")
    @ApiResponse(responseCode = "404", ref = "#/components/responses/CompanyNotFound")
    @ApiResponse(responseCode = "422", ref = "#/components/responses/AsOfInFuture")
    @ApiResponse(responseCode = "500", ref = "#/components/responses/InternalError")
    @ApiResponse(responseCode = "503", ref = "#/components/responses/ServiceUnavailable")
    fun getCompanyFacts(
        @PathVariable companyId: UUID,
        @Parameter(
            description = "Use only filings made on or before this date (not in the future)",
            example = "2019-06-30",
        )
        @RequestParam(required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        asOf: LocalDate?,
    ): FactTableResponse = facts.table(companyId, asOf).toResponse()

    companion object {
        const val BASE_PATH: String = "/api/v1/companies"
        private const val MAX_PAGE = 100L
        private const val MAX_QUERY = 64
        private const val SORT_PATTERN =
            "name,asc|name,desc|publicFloat,desc|publicFloat,asc|drawdown,asc|drawdown,desc|marketCap,desc|" +
                "marketCap,asc|enterpriseValue,desc|enterpriseValue,asc"
        private const val SORT_MESSAGE =
            "must be one of name,asc name,desc publicFloat,desc publicFloat,asc drawdown,asc drawdown,desc " +
                "marketCap,desc marketCap,asc enterpriseValue,desc enterpriseValue,asc"

        private const val GET_FACTS =
            "Every fact value is the latest one filed on or before `asOf` (default: today), so `asOf` " +
                "reproduces what was known on that date (point-in-time). Each value carries its reported " +
                "line, whether it is a fallback, its filing and earlier values for the same period " +
                "(`history`, oldest first). Gaps are returned only for the current view. Periods are " +
                "newest first. Fact keys refer to `/api/v1/metrics`."

        private const val LIST_COMPANIES =
            "Paginated. Defaults to active companies sorted by name, never by drawdown (003 FR-020). `q` " +
                "matches, case-insensitively, part of the company name, a current ticker or a former ticker. " +
                "Every item carries `market` (null before prices are loaded); items without the sorted value " +
                "come last."
    }
}
