package com.valyalkin.hlinvest.service

import com.valyalkin.hlinvest.config.InvestProperties
import com.valyalkin.hlinvest.model.CoverageCompany
import com.valyalkin.hlinvest.model.CoverageIssue
import com.valyalkin.hlinvest.model.CoverageListing
import com.valyalkin.hlinvest.model.CoverageSummary
import com.valyalkin.hlinvest.model.FxCoverage
import com.valyalkin.hlinvest.model.Page
import com.valyalkin.hlinvest.model.PriceIssue
import com.valyalkin.hlinvest.repository.CoverageRepository
import com.valyalkin.hlinvest.repository.FxRateRepository
import com.valyalkin.hlinvest.repository.PriceCoverageRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDate

/** Coverage on the Data status page (002 FR-021, 003 FR-021). Shared read-only data, like the companies. */
@Service
class CoverageService(
    private val coverage: CoverageRepository,
    private val prices: PriceCoverageRepository,
    private val fxRates: FxRateRepository,
    private val properties: InvestProperties,
    private val clock: Clock,
) {
    @Transactional(readOnly = true)
    fun summary(): CoverageSummary {
        val today = today()
        val latestRate = fxRates.latestDate()
        return coverage.summary(today).copy(
            gapsByFact = coverage.gapsByFact(),
            prices = prices.summary(staleDays()),
            fx =
                FxCoverage(
                    latestRateDate = latestRate,
                    stale = latestRate == null || latestRate < today.minusDays(properties.market.fxStaleDays.toLong()),
                ),
        )
    }

    @Transactional(readOnly = true)
    fun companies(
        issue: CoverageIssue,
        page: Int,
        size: Int,
    ): Page<CoverageCompany> {
        val today = today()
        return Page(
            coverage.findPage(issue, today, page.toLong() * size, size),
            page,
            size,
            coverage.count(issue, today),
        )
    }

    @Transactional(readOnly = true)
    fun listings(
        issue: PriceIssue,
        page: Int,
        size: Int,
    ): Page<CoverageListing> =
        Page(
            prices.findPage(issue, staleDays(), page.toLong() * size, size),
            page,
            size,
            prices.count(issue, staleDays()),
        )

    private fun staleDays(): Int = properties.market.staleTradingDays

    private fun today(): LocalDate = LocalDate.now(clock)
}
