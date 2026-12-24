package com.valyalkin.hlinvest.service

import com.valyalkin.hlinvest.config.InvestProperties
import com.valyalkin.hlinvest.model.BaseCurrency
import com.valyalkin.hlinvest.model.Conversion
import com.valyalkin.hlinvest.model.ConversionUnavailable
import com.valyalkin.hlinvest.model.ConvertedAmount
import com.valyalkin.hlinvest.model.FxDay
import com.valyalkin.hlinvest.repository.FxRateRepository
import org.springframework.stereotype.Service
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Amounts in the caller's base currency (003 FR-019, R-216, rule-files.md "FX"). A display
 * conversion only: facts, prices, drawdown and charts are never converted (FR-019).
 *
 * The rate is the ECB cross rate of the latest ECB date on or before the amount's date (a
 * Saturday uses Friday's), e.g. USD→CAD = EUR→CAD ÷ EUR→USD, rounded half-even to 6 decimals;
 * the amount is the native amount times that shown rate, half-even to 2 decimals (4 under 1.00).
 * A rate more than `fxStaleDays` older than the amount's date is not used.
 */
@Service
class FxConversionService(
    private val rates: FxRateRepository,
    private val properties: InvestProperties,
) {
    /** A converter for one request: rates are read once per (date, currency pair). */
    fun converter(base: BaseCurrency): Converter = Converter(base)

    inner class Converter(
        val base: BaseCurrency,
    ) {
        private val days = mutableMapOf<Pair<LocalDate, Set<String>>, FxDay?>()

        fun convert(
            amount: BigDecimal?,
            currency: String,
            on: LocalDate,
        ): Conversion? {
            if (amount == null || currency == base.name) return null
            val quotes = setOf(currency, base.name) - EUR
            val day = days.getOrPut(on to quotes) { rates.latestOnOrBefore(on, quotes) }
            return convert(amount, currency, base, on, day, properties.market.fxStaleDays)
                ?: ConversionUnavailable(base, day?.rateDate ?: rates.latestDate())
        }
    }

    companion object {
        private const val EUR = "EUR"
        private const val RATE_SCALE = 6
        private const val AMOUNT_SCALE = 2
        private const val SMALL_AMOUNT_SCALE = 4

        private fun FxDay.eurRate(currency: String): BigDecimal? =
            if (currency ==
                EUR
            ) {
                BigDecimal.ONE
            } else {
                eurRates[currency]
            }

        /**
         * The pure conversion: null when [day] is missing, too old, or lacks a currency (the
         * caller then reports it unavailable).
         */
        fun convert(
            amount: BigDecimal,
            currency: String,
            base: BaseCurrency,
            on: LocalDate,
            day: FxDay?,
            staleDays: Int,
        ): ConvertedAmount? {
            val native = day?.eurRate(currency)
            val target = day?.eurRate(base.name)
            if (native == null || target == null || ChronoUnit.DAYS.between(day.rateDate, on) > staleDays) return null
            val rate = target.divide(native, RATE_SCALE, RoundingMode.HALF_EVEN)
            val scale = if (amount.abs() < BigDecimal.ONE) SMALL_AMOUNT_SCALE else AMOUNT_SCALE
            return ConvertedAmount((amount * rate).setScale(scale, RoundingMode.HALF_EVEN), base, rate, day.rateDate)
        }
    }
}
