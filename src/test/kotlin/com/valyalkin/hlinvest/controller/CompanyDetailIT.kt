package com.valyalkin.hlinvest.controller

import com.valyalkin.hlinvest.support.AbstractIntegrationTest
import com.valyalkin.hlinvest.support.FundamentalsFixtures
import com.valyalkin.hlinvest.support.MarketFixtures
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.LocalDate

/** 002 US2, `GET /api/v1/companies/{companyId}`: the company page header. */
class CompanyDetailIT : AbstractIntegrationTest() {
    private val fixtures by lazy { FundamentalsFixtures(jdbcTemplate) }
    private val market by lazy { MarketFixtures(jdbcTemplate) }

    @BeforeEach
    fun seed() {
        fixtures.seed()
    }

    @Test
    fun `the header fields, classification, float and versions`() {
        getJson(alice, "/api/v1/companies/${fixtures.apple}")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.name")
            .isEqualTo("Apple Inc.")
            .jsonPath("$.cik")
            .isEqualTo(320193)
            .jsonPath("$.listings")
            .isEqualTo(listOf(mapOf("exchange" to "XNAS", "ticker" to "AAPL")))
            .jsonPath("$.sicCode")
            .isEqualTo(3571)
            .jsonPath("$.sector")
            .isEqualTo("Industry")
            .jsonPath("$.scorecardModel")
            .isEqualTo("GENERAL")
            .jsonPath("$.fiscalYearEnd")
            .isEqualTo("09-27")
            .jsonPath("$.formerNames")
            .isEqualTo(listOf("APPLE COMPUTER INC"))
            .jsonPath("$.country")
            .isEqualTo("US")
            .jsonPath("$.reportingStandard")
            .isEqualTo("US_GAAP")
            .jsonPath("$.publicFloat.amount")
            .isEqualTo("2628553000000.00")
            .jsonPath("$.publicFloatSource")
            .isEqualTo("EDGAR")
            .jsonPath("$.universeRulesVersion")
            .isEqualTo("universe-rules@1.0.0")
            .jsonPath("$.factRulesVersion")
            .isEqualTo("fact-rules@1.0.1")
            .jsonPath("$.factsLoadedAt")
            .isEqualTo("2026-12-08T04:00:00Z")
            .jsonPath("$.firstSeenAt")
            .isEqualTo("2026-12-01T02:00:00Z")
            .jsonPath("$.yearsAvailable")
            .isEqualTo(3)
            .jsonPath("$.secFilingsUrl")
            .isEqualTo("https://www.sec.gov/cgi-bin/browse-edgar?action=getcompany&CIK=0000320193&type=10-K")
    }

    @Test
    @Suppress("LongMethod") // one assertion per contract field of both classes
    fun `every share class with its primary reason, latest close, traded value and primary history (003)`() {
        val alphabet = market.company(1652044, "Alphabet Inc.")
        val googl = market.listing(alphabet, "GOOGL", classLabel = "Class A", secOrder = 1)
        val goog =
            market.listing(
                alphabet,
                "GOOG",
                primary = false,
                classLabel = "Class C",
                historyLoaded = false,
                secOrder = 2,
            )
        val day = LocalDate.parse("2026-12-18")
        market.listingMeasure(googl, day.minusDays(1), "170.000000", "190.000000", day, "-0.105263")
        market.listingMeasure(googl, day, "172.500000", "190.000000", day, "-0.092105", adtvUsd = "3100000000.00")
        market.listingMeasure(goog, day, "174.100000", "191.000000", day, "-0.088482", adtvUsd = null)
        market.primaryChange(alphabet, LocalDate.parse("2026-12-14"), previous = goog, new = googl)

        getJson(alice, "/api/v1/companies/$alphabet")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.sizeMeasure")
            .isEqualTo("MARKET_CAP")
            .jsonPath("$.listingDetails.length()")
            .isEqualTo(2)
            .jsonPath("$.listingDetails[0].security")
            .isEqualTo(mapOf("exchange" to "XNAS", "ticker" to "GOOGL"))
            .jsonPath("$.listingDetails[0].primary")
            .isEqualTo(true)
            .jsonPath("$.listingDetails[0].primaryReason")
            .isEqualTo("MOST_TRADED")
            .jsonPath("$.listingDetails[0].shareClass")
            .isEqualTo("Class A")
            .jsonPath("$.listingDetails[0].securityType")
            .isEqualTo("COMMON_STOCK")
            .jsonPath("$.listingDetails[0].latestClose")
            .isEqualTo(mapOf("amount" to "172.500000", "currency" to "USD"))
            .jsonPath("$.listingDetails[0].latestCloseDate")
            .isEqualTo("2026-12-18")
            .jsonPath("$.listingDetails[0].adtv")
            .isEqualTo(mapOf("amount" to "3100000000.00", "currency" to "USD"))
            .jsonPath("$.listingDetails[0].adtvAsOf")
            .isEqualTo("2026-12-18")
            .jsonPath("$.listingDetails[0].adtvRulesVersion")
            .isEqualTo(MarketFixtures.RULES_VERSION)
            .jsonPath("$.listingDetails[0].historyStatus")
            .isEqualTo("LOADED")
            .jsonPath("$.listingDetails[0].primaryHistory[0].changedOn")
            .isEqualTo("2026-12-14")
            .jsonPath("$.listingDetails[0].primaryHistory[0].previousSecurity")
            .isEqualTo(mapOf("exchange" to "XNAS", "ticker" to "GOOG"))
            .jsonPath("$.listingDetails[0].primaryHistory[0].newSecurity")
            .isEqualTo(mapOf("exchange" to "XNAS", "ticker" to "GOOGL"))
            .jsonPath("$.listingDetails[0].primaryHistory[0].newAdtv.amount")
            .isEqualTo("30000000.00")
            .jsonPath("$.listingDetails[1].security.ticker")
            .isEqualTo("GOOG")
            .jsonPath("$.listingDetails[1].primary")
            .isEqualTo(false)
            .jsonPath("$.listingDetails[1].shareClass")
            .isEqualTo("Class C")
            .jsonPath("$.listingDetails[1].historyStatus")
            .isEqualTo("LOADING")
            .jsonPath("$.listingDetails[1].adtv")
            .isEmpty()
            .jsonPath("$.listingDetails[1].adtvAsOf")
            .isEmpty()
            .jsonPath("$.listingDetails[1].adtvRulesVersion")
            .isEmpty()
            .jsonPath("$.listingDetails[1].primaryHistory.length()")
            .isEqualTo(1)
    }

    @Test
    fun `a listing the price provider does not carry, before any prices (003)`() {
        jdbcTemplate.update("UPDATE listings SET provider_symbol = NULL WHERE company_id = ?", fixtures.apple)
        getJson(alice, "/api/v1/companies/${fixtures.apple}")
            .expectBody()
            .jsonPath("$.listingDetails[0].historyStatus")
            .isEqualTo("NOT_IN_PRICE_PROVIDER")
            .jsonPath("$.listingDetails[0].latestClose")
            .isEmpty()
            .jsonPath("$.listingDetails[0].primaryReason")
            .isEqualTo("SEC_FIRST_LISTED")
            .jsonPath("$.listingDetails[0].primaryHistory")
            .isEmpty()
            .jsonPath("$.sizeMeasure")
            .isEqualTo("PUBLIC_FLOAT")
            .jsonPath("$.liquidityBuffer")
            .isEqualTo(false)
            .jsonPath("$.belowSince")
            .isEmpty()
    }

    @Test
    fun `listings carry their former tickers`() {
        getJson(alice, "/api/v1/companies/${fixtures.renamed}")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.listingDetails.length()")
            .isEqualTo(1)
            .jsonPath("$.listingDetails[0].security.ticker")
            .isEqualTo("META")
            .jsonPath("$.listingDetails[0].primary")
            .isEqualTo(true)
            .jsonPath("$.listingDetails[0].currency")
            .isEqualTo("USD")
            .jsonPath("$.listingDetails[0].formerTickers")
            .isEqualTo(listOf(mapOf("ticker" to "FB", "validFrom" to "2012-05-18", "validTo" to "2022-06-08")))
            .jsonPath("$.sizeBuffer")
            .isEqualTo(true)
            .jsonPath("$.cyclical")
            .isEqualTo(true)
    }

    @Test
    fun `an inactive company keeps its reason and date, and a missing float stays null`() {
        getJson(alice, "/api/v1/companies/${fixtures.delisted}")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.status")
            .isEqualTo("INACTIVE")
            .jsonPath("$.inactiveReason")
            .isEqualTo("NOT_LISTED")
            .jsonPath("$.inactiveSince")
            .isEqualTo("2026-12-08")
            .jsonPath("$.listingDetails[0].delistedOn")
            .isEqualTo("2026-11-01")
        getJson(alice, "/api/v1/companies/${fixtures.berkshire}")
            .expectStatus()
            .isOk()
            .expectBody()
            .jsonPath("$.publicFloat")
            .doesNotExist()
            .jsonPath("$.sizeUnknown")
            .isEqualTo(true)
            .jsonPath("$.factRulesVersion")
            .doesNotExist()
    }

    @Test
    fun `an unknown or malformed id`() {
        getJson(alice, "/api/v1/companies/6b1f0c52-7d0e-4f4a-9c55-2f2a8a1d3e10")
            .expectStatus()
            .isNotFound()
            .expectBody()
            .jsonPath("$.details.reason")
            .isEqualTo("company-not-found")
        getJson(alice, "/api/v1/companies/123")
            .expectStatus()
            .isBadRequest()
    }
}
