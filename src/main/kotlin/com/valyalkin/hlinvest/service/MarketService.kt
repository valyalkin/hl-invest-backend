package com.valyalkin.hlinvest.service

import com.valyalkin.hlinvest.config.InvestProperties
import com.valyalkin.hlinvest.error.AsOfInFutureException
import com.valyalkin.hlinvest.error.CompanyNotFoundException
import com.valyalkin.hlinvest.model.BaseCurrency
import com.valyalkin.hlinvest.model.CompanyMarketSnapshot
import com.valyalkin.hlinvest.repository.CompanyRepository
import com.valyalkin.hlinvest.repository.MarketMeasureRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDate
import java.util.UUID

/**
 * A company's market measures as known on a date (003 US1, FR-007a). The rows are the ones the
 * worker stored for the latest trading day on or before `asOf`: what the system showed then,
 * never recomputed here. Shared read-only data (002 FR-028).
 */
@Service
class MarketService(
    private val companies: CompanyRepository,
    private val measures: MarketMeasureRepository,
    private val fx: FxConversionService,
    private val properties: InvestProperties,
    private val clock: Clock,
) {
    @Transactional(readOnly = true)
    fun snapshot(
        companyId: UUID,
        asOf: LocalDate?,
        base: BaseCurrency = BaseCurrency.USD,
    ): CompanyMarketSnapshot {
        val today = LocalDate.now(clock)
        val date = asOf ?: today
        if (date.isAfter(today)) throw AsOfInFutureException(date, today)
        if (!companies.exists(companyId)) throw CompanyNotFoundException(companyId)
        val listings = measures.listingMeasures(companyId, date)
        val company = measures.companyMeasure(companyId, date)
        val priced = listings.firstOrNull { it.primary } ?: listings.firstOrNull()
        val stale =
            priced != null &&
                measures.tradingDaysBetween(priced.tradeDate, date) > properties.market.staleTradingDays
        return CompanyMarketSnapshot(
            companyId = companyId,
            asOf = date,
            tradeDate = company?.tradeDate ?: priced?.tradeDate,
            listings = listings,
            company = company,
            stale = stale,
            past = date.isBefore(today),
        ).converted(fx.converter(base))
    }
}
