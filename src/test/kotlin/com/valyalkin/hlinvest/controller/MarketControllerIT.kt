package com.valyalkin.hlinvest.controller

import com.valyalkin.hlinvest.support.AbstractIntegrationTest
import com.valyalkin.hlinvest.support.MarketFixtures
import com.valyalkin.hlinvest.support.MarketFixtures.Ev
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

/** 003 US1, `GET /api/v1/companies/{id}/market-measures`: the stored rows as known on a date. */
class MarketControllerIT : AbstractIntegrationTest() {
    private val market by lazy { MarketFixtures(jdbcTemplate) }

    private val march20 = LocalDate.parse("2020-03-20")
    private val dec21 = LocalDate.parse("2026-12-21")

    private fun alphabet(): Triple<UUID, UUID, UUID> {
        val company = market.company(1652044, "Alphabet Inc.")
        val googl = market.listing(company, "GOOGL", classLabel = "Class A")
        val goog = market.listing(company, "GOOG", primary = false, classLabel = "Class C", secOrder = 2)
        market.tradingDays(listOf(march20, dec21))
        for ((day, close) in listOf(march20 to "56.200000", dec21 to "301.120000")) {
            market.listingMeasure(googl, day, close, "328.130000", LocalDate.parse("2026-10-30"), "-0.082310")
            market.listingMeasure(goog, day, close, "329.420000", LocalDate.parse("2026-10-30"), "-0.081950")
        }
        market.companyMeasure(
            company,
            march20,
            googl,
            "770000000000.00",
            Ev.value("750000000000.00", "14000000000.00", "34000000000.00", 2019),
        )
        market.companyMeasure(
            company,
            dec21,
            googl,
            "3655210000000.00",
            Ev.value("3617410000000.00", "57800000000.00", "95600000000.00", 2025),
            sharesAsOf = LocalDate.parse("2026-01-27"),
        )
        return Triple(company, googl, goog)
    }

    @Test
    fun `today returns the latest stored rows, primary listing first, each with its rule version`() {
        val (company, googl, goog) = alphabet()

        getJson(alice, "/api/v1/companies/$company/market-measures")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.tradeDate")
            .isEqualTo("2026-12-21")
            .jsonPath("$.note")
            .doesNotExist()
            .jsonPath("$.listings[0].listingId")
            .isEqualTo(googl.toString())
            .jsonPath("$.listings[0].primary")
            .isEqualTo(true)
            .jsonPath("$.listings[0].security")
            .isEqualTo(mapOf("exchange" to "XNAS", "ticker" to "GOOGL"))
            .jsonPath("$.listings[0].close")
            .isEqualTo(mapOf("amount" to "301.120000", "currency" to "USD"))
            .jsonPath("$.listings[0].drawdown")
            .isEqualTo("-0.082310")
            .jsonPath("$.listings[0].rulesVersion")
            .isEqualTo("market-rules@1.0.0")
            .jsonPath("$.listings[1].listingId")
            .isEqualTo(goog.toString())
            .jsonPath("$.listings[1].adtv.amount")
            .isEqualTo("25000000.00")
            .jsonPath("$.marketCap.amount")
            .isEqualTo("3655210000000.00")
            .jsonPath("$.sharesAsOf")
            .isEqualTo("2026-01-27")
            .jsonPath("$.enterpriseValue.status")
            .isEqualTo("VALUE")
            .jsonPath("$.enterpriseValue.value.amount")
            .isEqualTo("3617410000000.00")
            .jsonPath("$.enterpriseValue.debtFiscalYear")
            .isEqualTo(2025)
            .jsonPath("$.enterpriseValue.note")
            .isEqualTo("Excludes operating leases, preferred equity and minority interests")
            .jsonPath("$.enterpriseValue.debtReviewedNone")
            .isEqualTo(false)
            .jsonPath("$.stale")
            .isEqualTo(false)
            .jsonPath("$.rulesVersion")
            .isEqualTo("market-rules@1.0.0")
    }

    private fun alice(baseCurrency: String) {
        client
            .put()
            .uri("/api/v1/users/me")
            .auth(alice)
            .exchange()
            .expectStatus()
            .is2xxSuccessful()
        jdbcTemplate.update("UPDATE users SET base_currency = ? WHERE auth0_subject = ?", baseCurrency, ALICE)
    }

    @Test
    fun `in CAD the market cap, EV, close and traded value carry their conversion, drawdown does not`() {
        val (company, _, _) = alphabet()
        market.fx("USD", LocalDate.parse("2026-12-18"), "1.1836")
        market.fx("CAD", LocalDate.parse("2026-12-18"), "1.6243")
        alice("CAD")

        getJson(alice, "/api/v1/companies/$company/market-measures")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.marketCap.amount")
            .isEqualTo("3655210000000.00")
            .jsonPath("$.marketCapConverted")
            .isEqualTo(
                mapOf(
                    "amount" to "5016187236190.00",
                    "currency" to "CAD",
                    "rate" to "1.372339",
                    "rateDate" to "2026-12-18",
                    "source" to "ECB",
                ),
            ).jsonPath("$.enterpriseValue.converted.amount")
            .isEqualTo("4964312821990.00")
            .jsonPath("$.listings[0].closeConverted.amount")
            .isEqualTo("413.24")
            .jsonPath("$.listings[0].adtvConverted.amount")
            .isEqualTo("34308475.00")
            .jsonPath("$.listings[0].drawdown")
            .isEqualTo("-0.082310")
    }

    @Test
    fun `in CAD without a rate within 5 days the conversion says so, and in USD there is none`() {
        val (company, _, _) = alphabet()
        market.fx("USD", LocalDate.parse("2026-12-14"), "1.1836")
        market.fx("CAD", LocalDate.parse("2026-12-14"), "1.6243")
        alice("CAD")

        getJson(alice, "/api/v1/companies/$company/market-measures")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.marketCapConverted")
            .isEqualTo(
                mapOf(
                    "reason" to "NO_RATE_WITHIN_THRESHOLD",
                    "latestRateDate" to "2026-12-14",
                    "currency" to "CAD",
                ),
            )

        alice("USD")
        getJson(alice, "/api/v1/companies/$company/market-measures")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.marketCapConverted")
            .doesNotExist()
            .jsonPath("$.enterpriseValue.converted")
            .doesNotExist()
            .jsonPath("$.listings[0].closeConverted")
            .doesNotExist()
    }

    @Test
    fun `debt counted as zero for a reviewed debt-free company is marked`() {
        val (company, _, _) = alphabet()
        jdbcTemplate.update(
            "UPDATE company_market_measures SET total_debt = 0, debt_reviewed_none = true WHERE company_id = ?",
            company,
        )

        getJson(alice, "/api/v1/companies/$company/market-measures")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.enterpriseValue.debtReviewedNone")
            .isEqualTo(true)
            .jsonPath("$.enterpriseValue.totalDebt.amount")
            .isEqualTo("0.00")
    }

    @Test
    fun `a past asOf returns the stored row of the latest trading day on or before it, with the note`() {
        val (company, _, _) = alphabet()

        getJson(alice, "/api/v1/companies/$company/market-measures?asOf=2020-03-23")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.asOf")
            .isEqualTo("2020-03-23")
            .jsonPath("$.tradeDate")
            .isEqualTo("2020-03-20")
            .jsonPath("$.listings[0].tradeDate")
            .isEqualTo("2020-03-20")
            .jsonPath("$.listings[0].close.amount")
            .isEqualTo("56.200000")
            .jsonPath("$.marketCap.amount")
            .isEqualTo("770000000000.00")
            .jsonPath("$.enterpriseValue.debtFiscalYear")
            .isEqualTo(2019)
            .jsonPath("$.note")
            .isEqualTo("Prices by trading date; may include later provider corrections")
    }

    @Test
    fun `before any stored row the snapshot is empty, not an error`() {
        val (company, _, _) = alphabet()

        getJson(alice, "/api/v1/companies/$company/market-measures?asOf=2019-01-02")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.tradeDate")
            .doesNotExist()
            .jsonPath("$.listings.length()")
            .isEqualTo(0)
            .jsonPath("$.marketCap")
            .doesNotExist()
            .jsonPath("$.enterpriseValue")
            .doesNotExist()
            .jsonPath("$.stale")
            .isEqualTo(false)
    }

    @Test
    fun `a last valid price more than 3 trading days old is stale`() {
        val company = market.company(21344, "Coca-Cola Co")
        val ko = market.listing(company, "KO", exchange = "XNYS")
        val last = LocalDate.parse("2026-12-10")
        market.listingMeasure(ko, last, "70.000000", "75.000000", LocalDate.parse("2026-11-02"), "-0.066667")
        // 4 trading days after the last price (> 3); the 3-day threshold is stale_trading_days.
        market.tradingDays(
            listOf("2026-12-10", "2026-12-11", "2026-12-14", "2026-12-15", "2026-12-16").map(LocalDate::parse),
        )

        getJson(alice, "/api/v1/companies/$company/market-measures")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.stale")
            .isEqualTo(true)
            .jsonPath("$.tradeDate")
            .isEqualTo("2026-12-10")
    }

    @Test
    fun `a market cap with an unlisted class at the listed price names it`() {
        val company = market.company(1048286, "Hershey Co")
        val hsy = market.listing(company, "HSY", exchange = "XNYS")
        market.listingMeasure(hsy, dec21, "174.740000", "200.000000", LocalDate.parse("2026-09-01"), "-0.126300")
        market.companyMeasure(
            company,
            dec21,
            hsy,
            "36500000000.00",
            Ev.notMeaningful("INSURANCE"),
            assumedClasses = listOf("us-gaap:CommonClassBMember"),
        )

        getJson(alice, "/api/v1/companies/$company/market-measures")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.marketCapPartial")
            .isEqualTo(false)
            .jsonPath("$.assumedClasses")
            .isEqualTo(listOf("us-gaap:CommonClassBMember"))
    }

    @Test
    fun `a partial market cap names its missing classes`() {
        val company = market.company(1067983, "Berkshire Hathaway Inc")
        val brk = market.listing(company, "BRK-B", exchange = "XNYS")
        market.listingMeasure(brk, dec21, "480.000000", "500.000000", LocalDate.parse("2026-09-01"), "-0.040000")
        market.companyMeasure(
            company,
            dec21,
            brk,
            "690000000000.00",
            Ev.notMeaningful("INSURANCE"),
            partial = true,
            missingClasses = listOf("Class A"),
        )

        getJson(alice, "/api/v1/companies/$company/market-measures")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.marketCapPartial")
            .isEqualTo(true)
            .jsonPath("$.missingClasses")
            .isEqualTo(listOf("Class A"))
            .jsonPath("$.enterpriseValue.status")
            .isEqualTo("NOT_MEANINGFUL")
            .jsonPath("$.enterpriseValue.reason")
            .isEqualTo("INSURANCE")
            .jsonPath("$.enterpriseValue.value")
            .doesNotExist()
    }

    @Test
    fun `an unavailable EV carries its reason and no value`() {
        val company = market.company(21344, "Coca-Cola Co")
        val ko = market.listing(company, "KO", exchange = "XNYS")
        market.listingMeasure(ko, dec21, "70.000000", "75.000000", LocalDate.parse("2026-11-02"), "-0.066667")
        market.companyMeasure(company, dec21, ko, null, Ev.unavailable("NO_MARKET_CAP"), sharesAsOf = null)

        getJson(alice, "/api/v1/companies/$company/market-measures")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.marketCap")
            .doesNotExist()
            .jsonPath("$.enterpriseValue.status")
            .isEqualTo("UNAVAILABLE")
            .jsonPath("$.enterpriseValue.reason")
            .isEqualTo("NO_MARKET_CAP")
    }

    @Test
    fun `asOf in the future is a 422 problem`() {
        val (company, _, _) = alphabet()
        val tomorrow = LocalDate.now(ZoneOffset.UTC).plusDays(1)

        getJson(alice, "/api/v1/companies/$company/market-measures?asOf=$tomorrow")
            .expectStatus()
            .isEqualTo(422)
            .expectHeader()
            .contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
            .expectBody()
            .jsonPath("$.details.reason")
            .isEqualTo("as-of-in-future")
    }

    @Test
    fun `an unknown company is a 404 problem`() {
        getJson(alice, "/api/v1/companies/6b1f0c52-7d0e-4f4a-9c55-2f2a8a1d3e10/market-measures")
            .expectStatus()
            .isNotFound()
            .expectBody()
            .jsonPath("$.details.reason")
            .isEqualTo("company-not-found")
    }

    @Test
    fun `without a token it is a 401 problem`() {
        client
            .get()
            .uri("/api/v1/companies/6b1f0c52-7d0e-4f4a-9c55-2f2a8a1d3e10/market-measures")
            .exchange()
            .expectStatus()
            .isUnauthorized()
    }
}
