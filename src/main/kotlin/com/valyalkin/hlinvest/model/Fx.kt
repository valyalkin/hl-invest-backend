package com.valyalkin.hlinvest.model

import java.math.BigDecimal
import java.time.LocalDate

/** An amount shown in the caller's base currency (003 FR-019, R-216). Display only, never stored. */
sealed interface Conversion

/** [amount] in [currency] at [rate] (native to base, 6 decimals) on the ECB's [rateDate]. */
data class ConvertedAmount(
    val amount: BigDecimal,
    val currency: BaseCurrency,
    val rate: BigDecimal,
    val rateDate: LocalDate,
) : Conversion

/** No ECB rate within the threshold of the amount's date; [latestRateDate] is the newest one known. */
data class ConversionUnavailable(
    val currency: BaseCurrency,
    val latestRateDate: LocalDate?,
) : Conversion

/** The ECB's reference rates of one date, against EUR (`fx_rates` as published). */
data class FxDay(
    val rateDate: LocalDate,
    val eurRates: Map<String, BigDecimal>,
)

/** The conversions a market row carries; each is null when the base is the amount's own currency. */
data class MarketConversions(
    val close: Conversion? = null,
    val marketCap: Conversion? = null,
    val adtv: Conversion? = null,
    val enterpriseValue: Conversion? = null,
) {
    companion object {
        val NONE: MarketConversions = MarketConversions()
    }
}
