package com.valyalkin.hlinvest.dto

import com.valyalkin.hlinvest.model.CompanyDetail
import com.valyalkin.hlinvest.model.CompanySummary
import com.valyalkin.hlinvest.model.Listing
import com.valyalkin.hlinvest.model.ListingDetail
import com.valyalkin.hlinvest.model.Money
import com.valyalkin.hlinvest.model.Page

/** Amounts leave as exact decimal strings, never JSON numbers (Constitution money rule). */
fun Money.toResponse(): MoneyResponse = MoneyResponse(amount.toPlainString(), currency)

fun Listing.toResponse(): SecurityResponse = SecurityResponse(exchange, ticker)

fun CompanySummary.toResponse(): CompanySummaryResponse =
    CompanySummaryResponse(
        id = company.id,
        cik = company.cik,
        name = company.name,
        listings = listings.map { it.toResponse() },
        sector = company.sector,
        scorecardModel = company.scorecardModel,
        cyclical = company.cyclical,
        publicFloat = company.publicFloat?.amount?.toResponse(),
        publicFloatAsOf = company.publicFloat?.asOf,
        publicFloatSource = company.publicFloat?.source?.name,
        sizeUnknown = company.sizeUnknown,
        sizeBuffer = sizeBuffer,
        yearsAvailable = yearsAvailable,
        status = company.status,
        inactiveReason = company.inactiveReason,
        inactiveSince = company.inactiveSince,
        market = market?.toResponse(),
    )

fun Page<CompanySummary>.toCompanyPage(): CompanySummaryPageResponse =
    CompanySummaryPageResponse(items.map { it.toResponse() }, toMetadata())

fun ListingDetail.toResponse(): ListingResponse =
    ListingResponse(
        id = id,
        security = listing.toResponse(),
        currency = currency,
        primary = primary,
        listedFrom = listedFrom,
        delistedOn = delistedOn,
        formerTickers = formerTickers.map { FormerTickerResponse(it.ticker, it.validFrom, it.validTo) },
    )

/** `0927` (SEC) to `09-27`. */
private fun monthDay(value: String?): String? =
    value?.takeIf { it.length == MMDD }?.let { "${it.take(2)}-${it.drop(2)}" }

fun CompanyDetail.toResponse(): CompanyDetailResponse {
    val list = summary.toResponse()
    return CompanyDetailResponse(
        id = list.id,
        cik = list.cik,
        name = list.name,
        listings = list.listings,
        sector = list.sector,
        scorecardModel = list.scorecardModel,
        cyclical = list.cyclical,
        publicFloat = list.publicFloat,
        publicFloatAsOf = list.publicFloatAsOf,
        publicFloatSource = list.publicFloatSource,
        sizeUnknown = list.sizeUnknown,
        sizeBuffer = list.sizeBuffer,
        yearsAvailable = list.yearsAvailable,
        status = list.status,
        inactiveReason = list.inactiveReason,
        inactiveSince = list.inactiveSince,
        market = list.market,
        listingDetails = listingDetails.map { it.toResponse() },
        formerNames = formerNames,
        country = country,
        reportingStandard = reportingStandard,
        sicCode = sicCode,
        fiscalYearEnd = monthDay(fiscalYearEnd),
        universeRulesVersion = universeRulesVersion,
        factRulesVersion = factRulesVersion,
        firstSeenAt = firstSeenAt,
        factsLoadedAt = factsLoadedAt,
        secFilingsUrl = secFilingsUrl,
    )
}

private const val MMDD = 4
