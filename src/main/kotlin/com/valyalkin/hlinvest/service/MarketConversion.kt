package com.valyalkin.hlinvest.service

import com.valyalkin.hlinvest.model.CompanyMarketSnapshot
import com.valyalkin.hlinvest.model.CompanyMeasure
import com.valyalkin.hlinvest.model.ListingMeasure
import com.valyalkin.hlinvest.model.MarketConversions
import com.valyalkin.hlinvest.model.MarketLatest

/**
 * The header and list amounts in the caller's base currency (003 FR-019): close, market cap,
 * typical daily traded value and enterprise value, each at the rate of its own trading day.
 * Drawdown, the 52-week high, facts and price series are never converted.
 */
private const val ADTV_CURRENCY = "USD"

fun MarketLatest.converted(by: FxConversionService.Converter): MarketLatest =
    copy(
        converted =
            MarketConversions(
                close = by.convert(close, currency, tradeDate),
                marketCap = by.convert(marketCap, currency, tradeDate),
                adtv = by.convert(adtvUsd, ADTV_CURRENCY, tradeDate),
                enterpriseValue = by.convert(enterpriseValue.value, currency, tradeDate),
            ),
    )

fun ListingMeasure.converted(by: FxConversionService.Converter): ListingMeasure =
    copy(
        converted =
            MarketConversions(
                close = by.convert(close, currency, tradeDate),
                adtv = by.convert(adtvUsd, ADTV_CURRENCY, tradeDate),
            ),
    )

fun CompanyMeasure.converted(by: FxConversionService.Converter): CompanyMeasure =
    copy(
        converted =
            MarketConversions(
                marketCap = by.convert(marketCap, currency, tradeDate),
                enterpriseValue = by.convert(enterpriseValue.value, currency, tradeDate),
            ),
    )

fun CompanyMarketSnapshot.converted(by: FxConversionService.Converter): CompanyMarketSnapshot =
    copy(listings = listings.map { it.converted(by) }, company = company?.converted(by))
