package com.valyalkin.hlinvest.dto

import com.valyalkin.hlinvest.model.CompanyMarketSnapshot
import com.valyalkin.hlinvest.model.EnterpriseValue
import com.valyalkin.hlinvest.model.ListingMeasure
import com.valyalkin.hlinvest.model.MarketLatest
import com.valyalkin.hlinvest.model.Money
import com.valyalkin.hlinvest.model.PriceSeries
import java.math.BigDecimal

private const val SOURCE = "EODHD"
private const val USD = "USD"

private fun BigDecimal.money(currency: String): MoneyResponse = Money(this, currency).toResponse()

fun EnterpriseValue.toResponse(currency: String): EnterpriseValueResponse =
    EnterpriseValueResponse(
        status = status.name,
        value = value?.money(currency),
        reason = reason?.name,
        totalDebt = totalDebt?.money(currency),
        cash = cash?.money(currency),
        debtFiscalYear = debtFiscalYear,
        cashFiscalYear = cashFiscalYear,
    )

fun MarketLatest.toResponse(): MarketSnapshotResponse =
    MarketSnapshotResponse(
        tradeDate = tradeDate,
        close = close.money(currency),
        drawdown = drawdown.toPlainString(),
        high52w = high52w.money(currency),
        high52wDate = high52wDate,
        highWindow = highWindow.name,
        marketCap = marketCap?.money(currency),
        marketCapPartial = marketCapPartial,
        enterpriseValue = enterpriseValue.toResponse(currency),
        adtv = adtvUsd?.money(USD),
        stale = stale,
        source = SOURCE,
        retrievedAt = updatedAt,
        rulesVersion = rulesVersion,
    )

fun ListingMeasure.toResponse(): ListingMeasuresResponse =
    ListingMeasuresResponse(
        listingId = listingId,
        security = listing.toResponse(),
        primary = primary,
        tradeDate = tradeDate,
        close = close.money(currency),
        drawdown = drawdown.toPlainString(),
        high52w = high52w.money(currency),
        high52wDate = high52wDate,
        highWindow = highWindow.name,
        adtv = adtvUsd?.money(USD),
        rulesVersion = rulesVersion,
    )

fun CompanyMarketSnapshot.toResponse(): CompanyMarketMeasuresResponse =
    CompanyMarketMeasuresResponse(
        companyId = companyId,
        asOf = asOf,
        tradeDate = tradeDate,
        listings = listings.map { it.toResponse() },
        marketCap = company?.let { c -> c.marketCap?.money(c.currency) },
        marketCapPartial = company?.partial ?: false,
        missingClasses = company?.missingClasses.orEmpty(),
        sharesAsOf = company?.sharesAsOf,
        enterpriseValue = company?.let { it.enterpriseValue.toResponse(it.currency) },
        stale = stale,
        rulesVersion = company?.rulesVersion ?: listings.firstOrNull()?.rulesVersion,
        note = if (past) PAST_PRICES_NOTE else null,
    )

fun PriceSeries.toResponse(): PriceSeriesResponse =
    PriceSeriesResponse(
        listingId = listing.id,
        security = listing.listing.toResponse(),
        currency = listing.currency,
        basis = basis.name,
        basisDate = basisDate,
        range = range.value,
        points = points.map { PricePointResponse(it.date, it.close.toPlainString()) },
        splits = splits.map { SplitEventResponse(it.effectiveDate, it.ratio.toString()) },
        high52w = high52w?.toPlainString(),
        high52wDate = high52wDate,
        excludedBars = excludedBars,
        source = SOURCE,
        retrievedAt = retrievedAt,
    )
