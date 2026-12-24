package com.valyalkin.hlinvest.service

import com.valyalkin.hlinvest.config.InvestProperties
import com.valyalkin.hlinvest.error.CompanyNotFoundException
import com.valyalkin.hlinvest.model.BaseCurrency
import com.valyalkin.hlinvest.model.Company
import com.valyalkin.hlinvest.model.CompanyDetail
import com.valyalkin.hlinvest.model.CompanyFilter
import com.valyalkin.hlinvest.model.CompanySort
import com.valyalkin.hlinvest.model.CompanyStatus
import com.valyalkin.hlinvest.model.CompanySummary
import com.valyalkin.hlinvest.model.MarketLatest
import com.valyalkin.hlinvest.model.Page
import com.valyalkin.hlinvest.model.SizeMeasure
import com.valyalkin.hlinvest.repository.CompanyRepository
import com.valyalkin.hlinvest.repository.MarketMeasureRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDate
import java.util.UUID

/**
 * The US universe for the Companies list (002 FR-001..FR-006). Shared read-only data: every
 * signed-in caller sees the same companies (FR-028). `sizeBuffer` and `yearsAvailable` are derived
 * here, for the companies on the requested page only.
 */
@Service
class CompanyService(
    private val companies: CompanyRepository,
    private val measures: MarketMeasureRepository,
    private val fx: FxConversionService,
    private val properties: InvestProperties,
    private val clock: Clock,
) {
    @Transactional(readOnly = true)
    fun list(
        filter: CompanyFilter,
        sort: CompanySort,
        page: Int,
        size: Int,
        base: BaseCurrency = BaseCurrency.USD,
    ): Page<CompanySummary> {
        val pageCompanies = companies.findPage(filter, sort, page.toLong() * size, size)
        val ids = pageCompanies.map { it.id }
        val listings = companies.primaryListings(ids)
        val years = companies.yearsAvailable(ids)
        val market = latestMarket(ids, base)
        val items =
            pageCompanies.map { company ->
                CompanySummary(
                    company = company,
                    listings = listOfNotNull(listings[company.id]),
                    sizeBuffer = isKeptBelowThreshold(company),
                    yearsAvailable = years[company.id],
                    market = market[company.id],
                )
            }
        return Page(items, page, size, companies.count(filter))
    }

    @Transactional(readOnly = true)
    fun detail(
        id: UUID,
        base: BaseCurrency = BaseCurrency.USD,
    ): CompanyDetail {
        val record = companies.findById(id) ?: throw CompanyNotFoundException(id)
        val company = record.company
        val listings = companies.listingDetails(id)
        val summary =
            CompanySummary(
                company = company,
                listings = listings.filter { it.primary }.map { it.listing },
                sizeBuffer = isKeptBelowThreshold(company),
                yearsAvailable = companies.yearsAvailable(listOf(id))[id],
                market = latestMarket(listOf(id), base)[id],
            )
        return CompanyDetail(
            summary = summary,
            listingDetails = listings,
            formerNames = record.formerNames,
            country = record.country,
            reportingStandard = record.reportingStandard,
            sicCode = record.sicCode,
            fiscalYearEnd = record.fiscalYearEnd,
            universeRulesVersion = record.universeRulesVersion,
            factRulesVersion = record.factRulesVersion,
            firstSeenAt = record.firstSeenAt,
            factsLoadedAt = record.factsLoadedAt,
        )
    }

    private fun latestMarket(
        ids: List<UUID>,
        base: BaseCurrency,
    ): Map<UUID, MarketLatest> {
        val latest = measures.latest(ids, LocalDate.now(clock), properties.market.staleTradingDays)
        val converter = fx.converter(base)
        return latest.mapValues { (_, market) -> market.converted(converter) }
    }

    /**
     * Kept by the size retain rule. On market cap the worker records the first run below the retain
     * threshold (003 R-214); on public float it is 002's rule: below the admission threshold.
     */
    private fun isKeptBelowThreshold(company: Company): Boolean =
        company.status == CompanyStatus.ACTIVE &&
            when (company.sizeMeasure) {
                SizeMeasure.MARKET_CAP -> {
                    company.sizeBelowSince != null
                }

                SizeMeasure.PUBLIC_FLOAT -> {
                    company.publicFloat?.let { it.amount.amount < properties.universe.admissionThresholdUsd } ?: false
                }
            }
}
