package com.valyalkin.hlinvest.controller

import com.valyalkin.hlinvest.support.AbstractIntegrationTest
import com.valyalkin.hlinvest.support.MarketFixtures
import com.valyalkin.hlinvest.support.MarketFixtures.Bar
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

/** 003 US1, `GET /api/v1/listings/{id}/prices`: valid closes for a chart, on the asOf share basis. */
class PriceSeriesIT : AbstractIntegrationTest() {
    private val market by lazy { MarketFixtures(jdbcTemplate) }
    private lateinit var aapl: UUID

    private fun bar(
        day: String,
        close: String,
        failed: String? = null,
    ) = Bar(LocalDate.parse(day), BigDecimal(close), checkFailed = failed)

    @BeforeEach
    fun seed() {
        val company = market.company(320193, "Apple Inc.")
        aapl = market.listing(company, "AAPL")
        market.bars(
            aapl,
            listOf(
                bar("2010-01-04", "30.000000"),
                bar("2016-01-04", "100.000000"),
                bar("2020-08-28", "499.230000"),
                bar("2020-08-31", "129.040000"),
                bar("2020-12-28", "136.690000"),
                bar("2020-12-30", "1336.720000", failed = "MAX_DAILY_MOVE"),
                bar("2020-12-31", "132.690000"),
                bar("2026-12-21", "270.000000"),
            ),
        )
        market.split(aapl, LocalDate.parse("2020-08-31"), 4, 1)
    }

    private fun points(query: String): List<Map<String, String>> {
        val body =
            getJson(alice, "/api/v1/listings/$aapl/prices?$query")
                .expectStatus()
                .isOk()
                .expectBody(Map::class.java)
                .returnResult()
                .responseBody
        @Suppress("UNCHECKED_CAST")
        return body?.get("points") as List<Map<String, String>>
    }

    @Test
    fun `adjusted puts pre-split closes on the asOf basis, excludes failed bars and counts them`() {
        getJson(alice, "/api/v1/listings/$aapl/prices?range=1Y&asOf=2020-12-31")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.listingId")
            .isEqualTo(aapl.toString())
            .jsonPath("$.security")
            .isEqualTo(mapOf("exchange" to "XNAS", "ticker" to "AAPL"))
            .jsonPath("$.currency")
            .isEqualTo("USD")
            .jsonPath("$.basis")
            .isEqualTo("ADJUSTED")
            .jsonPath("$.basisDate")
            .isEqualTo("2020-12-31")
            .jsonPath("$.range")
            .isEqualTo("1Y")
            .jsonPath("$.points")
            .isEqualTo(
                listOf(
                    mapOf("date" to "2020-08-28", "close" to "124.807500"),
                    mapOf("date" to "2020-08-31", "close" to "129.040000"),
                    mapOf("date" to "2020-12-28", "close" to "136.690000"),
                    mapOf("date" to "2020-12-31", "close" to "132.690000"),
                ),
            ).jsonPath("$.splits")
            .isEqualTo(listOf(mapOf("effectiveDate" to "2020-08-31", "ratio" to "4:1")))
            .jsonPath("$.high52w")
            .isEqualTo("136.690000")
            .jsonPath("$.high52wDate")
            .isEqualTo("2020-12-28")
            .jsonPath("$.excludedBars")
            .isEqualTo(1)
            .jsonPath("$.source")
            .isEqualTo("EODHD")
            .jsonPath("$.retrievedAt")
            .exists()
    }

    @Test
    fun `as traded leaves the printed closes unchanged`() {
        assertThat(points("range=1Y&basis=AS_TRADED&asOf=2020-12-31").first())
            .isEqualTo(mapOf("date" to "2020-08-28", "close" to "499.230000"))
    }

    @Test
    fun `a split after asOf is not applied and not listed`() {
        getJson(alice, "/api/v1/listings/$aapl/prices?range=1Y&asOf=2020-08-28")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.points[-1:]")
            .isEqualTo(listOf(mapOf("date" to "2020-08-28", "close" to "499.230000")))
            .jsonPath("$.splits.length()")
            .isEqualTo(0)
    }

    @Test
    fun `each range starts after asOf minus its years, and MAX has all history`() {
        assertThat(points("range=5Y&asOf=2020-12-31").map { it["date"] }.first()).isEqualTo("2016-01-04")
        assertThat(points("range=5Y&asOf=2020-12-31").first()["close"]).isEqualTo("25.000000")
        assertThat(points("range=10Y&asOf=2020-12-31").map { it["date"] }).doesNotContain("2010-01-04")
        assertThat(points("range=MAX&asOf=2020-12-31").first())
            .isEqualTo(mapOf("date" to "2010-01-04", "close" to "7.500000"))
        assertThat(points("range=1Y").map { it["date"] }).containsExactly("2026-12-21")
    }

    @Test
    fun `a chart holds at most 6000 points, the latest ones`() {
        val company = market.company(1000001, "Long History Corp")
        val listing = market.listing(company, "LONG")
        val closes = List(6_100) { "10.000000" }
        val bars = market.dailyBars(listing, LocalDate.parse("2003-01-01"), closes)

        val body =
            getJson(alice, "/api/v1/listings/$listing/prices?range=MAX&asOf=2026-12-21")
                .expectStatus()
                .isOk()
                .expectBody(Map::class.java)
                .returnResult()
                .responseBody

        @Suppress("UNCHECKED_CAST")
        val points = body?.get("points") as List<Map<String, String>>

        assertThat(points).hasSize(6_000)
        assertThat(points.last()["date"]).isEqualTo(bars.last().date.toString())
    }

    @Test
    fun `an unknown listing is a 404 problem and a bad range a 400`() {
        getJson(alice, "/api/v1/listings/9f8e7d6c-0000-4000-8000-0000000000aa/prices")
            .expectStatus()
            .isNotFound()
            .expectBody()
            .jsonPath("$.details.reason")
            .isEqualTo("listing-not-found")
        getJson(alice, "/api/v1/listings/$aapl/prices?range=2Y")
            .expectStatus()
            .isBadRequest()
            .expectBody()
            .jsonPath("$.errors[0].field")
            .isEqualTo("range")
    }
}
