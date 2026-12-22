package com.valyalkin.hlinvest.service

import com.valyalkin.hlinvest.config.InvestProperties
import com.valyalkin.hlinvest.error.AsOfInFutureException
import com.valyalkin.hlinvest.error.ListingNotFoundException
import com.valyalkin.hlinvest.model.PriceBasis
import com.valyalkin.hlinvest.model.PricePoint
import com.valyalkin.hlinvest.model.PriceRange
import com.valyalkin.hlinvest.model.PriceSeries
import com.valyalkin.hlinvest.repository.CorporateActionRepository
import com.valyalkin.hlinvest.repository.PriceBarRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.RoundingMode
import java.time.Clock
import java.time.LocalDate
import java.util.UUID

/**
 * One listing's daily closes for a chart (003 US1, FR-003/FR-004). Only bars that passed every
 * check are returned; the rest are counted. `ADJUSTED` puts each close on the share basis of
 * `asOf` using the splits effective by then, so a split never shows as a cliff; `AS_TRADED`
 * returns the printed prices. Splitting is a display conversion of stored values (plan.md
 * constitution notes); the measures themselves are the worker's.
 */
@Service
class PriceSeriesService(
    private val bars: PriceBarRepository,
    private val actions: CorporateActionRepository,
    private val basis: SplitBasisService,
    private val properties: InvestProperties,
    private val clock: Clock,
) {
    @Transactional(readOnly = true)
    fun series(
        listingId: UUID,
        range: PriceRange,
        priceBasis: PriceBasis,
        asOf: LocalDate?,
    ): PriceSeries {
        val today = LocalDate.now(clock)
        val date = asOf ?: today
        if (date.isAfter(today)) throw AsOfInFutureException(date, today)
        val listing = bars.listing(listingId) ?: throw ListingNotFoundException(listingId)
        val after = range.years?.let { date.minusYears(it) }
        val splits = actions.splits(listingId, date)
        val traded = bars.validCloses(listingId, after, date).takeLast(MAX_POINTS)
        val adjusted =
            traded.map { bar ->
                PricePoint(bar.date, basis.adjustPrice(bar.close, basis.factor(splits, bar.date, date)))
            }
        val windowStart = date.minusDays(properties.market.highWindowDays)
        val high = adjusted.filter { !it.date.isBefore(windowStart) }.maxWithOrNull(HIGHEST_THEN_LATEST)
        val points =
            when (priceBasis) {
                PriceBasis.ADJUSTED -> {
                    adjusted
                }

                PriceBasis.AS_TRADED -> {
                    traded.map {
                        it.copy(
                            close = it.close.setScale(SplitBasisService.PRICE_SCALE, RoundingMode.UNNECESSARY),
                        )
                    }
                }
            }
        val excluded = bars.excluded(listingId, after, date)
        return PriceSeries(
            listing = listing,
            basis = priceBasis,
            basisDate = date,
            range = range,
            points = points,
            splits = splits.filter { after == null || it.effectiveDate.isAfter(after) },
            high52w = high?.close,
            high52wDate = high?.date,
            excludedBars = excluded.count,
            retrievedAt = excluded.retrievedAt,
        )
    }

    private companion object {
        /** The bound of one chart (contracts/openapi.yaml `PriceSeries.points.maxItems`). */
        const val MAX_POINTS = 6_000

        /** The highest close, the latest date on a tie (the worker's rule, research R-209). */
        val HIGHEST_THEN_LATEST: Comparator<PricePoint> = compareBy<PricePoint> { it.close }.thenBy { it.date }
    }
}
