package com.valyalkin.hlinvest.dto

import com.valyalkin.hlinvest.model.CompanyMarketSnapshot
import com.valyalkin.hlinvest.model.Conversion
import com.valyalkin.hlinvest.model.ConversionUnavailable
import com.valyalkin.hlinvest.model.ConvertedAmount
import com.valyalkin.hlinvest.model.EnterpriseValue
import com.valyalkin.hlinvest.model.ListingMeasure
import com.valyalkin.hlinvest.model.MarketLatest
import com.valyalkin.hlinvest.model.Money
import com.valyalkin.hlinvest.model.PriceSeries
import java.math.BigDecimal

private const val SOURCE = "EODHD"
private const val USD = "USD"

private fun BigDecimal.money(currency: String): MoneyResponse = Money(this, currency).toResponse()

fun Conversion.toResponse(): ConvertedResponse =
    when (this) {
        is ConvertedAmount -> {
            ConvertedMoneyResponse(
                amount.toPlainString(),
                currency.name,
                rate.toPlainString(),
                rateDate,
            )
        }

        is ConversionUnavailable -> {
            ConversionUnavailableResponse(NO_RATE, latestRateDate, currency.name)
        }
    }

private const val NO_RATE = "NO_RATE_WITHIN_THRESHOLD"

fun EnterpriseValue.toResponse(
    currency: String,
    converted: Conversion? = null,
): EnterpriseValueResponse =
    EnterpriseValueResponse(
        status = status.name,
        value = value?.money(currency),
        reason = reason?.name,
        totalDebt = totalDebt?.money(currency),
        cash = cash?.money(currency),
        debtFiscalYear = debtFiscalYear,
        cashFiscalYear = cashFiscalYear,
        debtReviewedNone = debtReviewedNone,
        converted = converted?.toResponse(),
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
        marketCapAssumed = marketCapAssumed,
        enterpriseValue = enterpriseValue.toResponse(currency, converted.enterpriseValue),
        adtv = adtvUsd?.money(USD),
        stale = stale,
        source = SOURCE,
        retrievedAt = updatedAt,
        rulesVersion = rulesVersion,
        closeConverted = converted.close?.toResponse(),
        marketCapConverted = converted.marketCap?.toResponse(),
        adtvConverted = converted.adtv?.toResponse(),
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
        closeConverted = converted.close?.toResponse(),
        adtvConverted = converted.adtv?.toResponse(),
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
        assumedClasses = company?.assumedClasses.orEmpty(),
        sharesAsOf = company?.sharesAsOf,
        enterpriseValue = company?.let { it.enterpriseValue.toResponse(it.currency, it.converted.enterpriseValue) },
        stale = stale,
        rulesVersion = company?.rulesVersion ?: listings.firstOrNull()?.rulesVersion,
        note = if (past) PAST_PRICES_NOTE else null,
        marketCapConverted = company?.converted?.marketCap?.toResponse(),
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
