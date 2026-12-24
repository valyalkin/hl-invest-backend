package com.valyalkin.hlinvest.controller

import com.valyalkin.hlinvest.config.OpenApiConfig
import com.valyalkin.hlinvest.dto.CompanyMarketMeasuresResponse
import com.valyalkin.hlinvest.dto.PriceSeriesResponse
import com.valyalkin.hlinvest.dto.toResponse
import com.valyalkin.hlinvest.model.PriceBasis
import com.valyalkin.hlinvest.model.PriceRange
import com.valyalkin.hlinvest.model.VerifiedIdentity
import com.valyalkin.hlinvest.service.MarketService
import com.valyalkin.hlinvest.service.PriceSeriesService
import com.valyalkin.hlinvest.service.UserService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.headers.Header
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.ExampleObject
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.constraints.Pattern
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.http.MediaType
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.LocalDate
import java.util.UUID

/**
 * Prices and market measures (003 US1). Read-only shared data: every signed-in caller sees the
 * same values, and nothing here changes them.
 */
@RestController
@Tag(name = OpenApiConfig.TAG_MARKET)
class MarketController(
    private val market: MarketService,
    private val users: UserService,
    private val prices: PriceSeriesService,
) {
    @GetMapping("/api/v1/companies/{companyId}/market-measures", produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(
        operationId = "getCompanyMarketMeasures",
        summary = "Price, drawdown, market cap and EV of a company on a trading day",
        description = MEASURES,
    )
    @ApiResponse(
        responseCode = "200",
        description = "The snapshot",
        headers = [Header(name = "X-Request-Id", ref = OpenApiConfig.REQUEST_ID_HEADER_REF)],
        content = [
            Content(
                mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = Schema(implementation = CompanyMarketMeasuresResponse::class),
                examples = [ExampleObject(name = "alphabet", ref = "#/components/examples/MarketMeasuresAlphabet")],
            ),
        ],
    )
    @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest")
    @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthenticated")
    @ApiResponse(responseCode = "404", ref = "#/components/responses/CompanyNotFound")
    @ApiResponse(responseCode = "422", ref = "#/components/responses/AsOfInFuture")
    @ApiResponse(responseCode = "500", ref = "#/components/responses/InternalError")
    @ApiResponse(responseCode = "503", ref = "#/components/responses/ServiceUnavailable")
    fun getCompanyMarketMeasures(
        @PathVariable companyId: UUID,
        @Parameter(description = "Trading date to look back to (not in the future)", example = "2020-03-23")
        @RequestParam(required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        asOf: LocalDate?,
        @Parameter(hidden = true) identity: VerifiedIdentity,
    ): CompanyMarketMeasuresResponse = market.snapshot(companyId, asOf, users.baseCurrency(identity)).toResponse()

    @GetMapping("/api/v1/listings/{listingId}/prices", produces = [MediaType.APPLICATION_JSON_VALUE])
    @Operation(
        operationId = "getListingPrices",
        summary = "Daily closing prices of one listing for a chart",
        description = PRICES,
    )
    @ApiResponse(
        responseCode = "200",
        description = "The series",
        headers = [Header(name = "X-Request-Id", ref = OpenApiConfig.REQUEST_ID_HEADER_REF)],
        content = [
            Content(
                mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = Schema(implementation = PriceSeriesResponse::class),
                examples = [ExampleObject(name = "apple", ref = "#/components/examples/PriceSeriesApple")],
            ),
        ],
    )
    @ApiResponse(responseCode = "400", ref = "#/components/responses/BadRequest")
    @ApiResponse(responseCode = "401", ref = "#/components/responses/Unauthenticated")
    @ApiResponse(responseCode = "404", ref = "#/components/responses/ListingNotFound")
    @ApiResponse(responseCode = "422", ref = "#/components/responses/AsOfInFuture")
    @ApiResponse(responseCode = "500", ref = "#/components/responses/InternalError")
    @ApiResponse(responseCode = "503", ref = "#/components/responses/ServiceUnavailable")
    fun getListingPrices(
        @PathVariable listingId: UUID,
        @Parameter(schema = Schema(type = "string", allowableValues = ["1Y", "5Y", "10Y", "MAX"], defaultValue = "1Y"))
        @RequestParam(defaultValue = "1Y")
        @Pattern(regexp = "1Y|5Y|10Y|MAX", message = "must be one of 1Y 5Y 10Y MAX")
        range: String,
        @Parameter(
            schema = Schema(type = "string", allowableValues = ["ADJUSTED", "AS_TRADED"], defaultValue = "ADJUSTED"),
        )
        @RequestParam(defaultValue = "ADJUSTED")
        basis: PriceBasis,
        @Parameter(description = "Basis and end date of the series (not in the future)", example = "2020-12-31")
        @RequestParam(required = false)
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        asOf: LocalDate?,
    ): PriceSeriesResponse = prices.series(listingId, PriceRange.of(range), basis, asOf).toResponse()

    private companion object {
        const val MEASURES =
            "The stored measures for the latest trading day on or before `asOf` (default: today): what the " +
                "system showed then (FR-007a). Prices are taken by trading date; `note` says so when `asOf` is " +
                "in the past. One entry per live listing, primary first. `stale` is true when the last valid " +
                "price is more than 3 trading days old."

        const val PRICES =
            "Valid bars only (bars that failed a check are left out and counted in `excludedBars`). " +
                "`basis=ADJUSTED` puts every close on the share basis of `asOf` using the splits effective by " +
                "then; `AS_TRADED` returns prices as printed. A bounded resource, not a paginated collection: " +
                "the points of one chart, capped by `range` (at most 6,000)."
    }
}
