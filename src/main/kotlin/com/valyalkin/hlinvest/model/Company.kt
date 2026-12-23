package com.valyalkin.hlinvest.model

import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

/** Scorecard a company is judged with (data-model.md `companies.scorecard_model`, research R-107). */
enum class ScorecardModel { GENERAL, BANK, INSURANCE, REIT }

enum class CompanyStatus { ACTIVE, INACTIVE }

/** The first universe rule an inactive company fails (research R-105). */
enum class InactiveReason {
    NOT_LISTED,
    BELOW_SIZE_THRESHOLD,
    NOT_A_10K_FILER,
    NO_RECENT_ANNUAL_REPORT,
    EXCLUDED_TYPE,

    /** 003: below the typical daily traded value threshold for the whole retain period. */
    BELOW_LIQUIDITY_THRESHOLD,
}

/** What the size rule measured on the latest universe run (003 R-214). */
enum class SizeMeasure { MARKET_CAP, PUBLIC_FLOAT }

/** ISO 10383 market identifier: NYSE and Nasdaq in this feature. */
enum class ExchangeMic { XNYS, XNAS }

/** Who supplied a stored value (Constitution III). */
enum class DataSource { EDGAR, }

data class Money(
    val amount: BigDecimal,
    val currency: String,
)

data class PublicFloat(
    val amount: Money,
    val asOf: LocalDate,
    val source: DataSource,
)

data class Listing(
    val exchange: ExchangeMic,
    val ticker: String,
)

/** A company of the universe as the Companies list shows it. Written by the worker only. */
data class Company(
    val id: UUID,
    val cik: Int,
    val name: String,
    val sector: String?,
    val scorecardModel: ScorecardModel,
    val cyclical: Boolean,
    val publicFloat: PublicFloat?,
    val sizeUnknown: Boolean,
    val status: CompanyStatus,
    val inactiveReason: InactiveReason?,
    val inactiveSince: LocalDate?,
    val sizeMeasure: SizeMeasure = SizeMeasure.PUBLIC_FLOAT,
    /** First universe run with market cap below the retain threshold (003). */
    val sizeBelowSince: LocalDate? = null,
    /** First universe run with typical daily traded value below the liquidity threshold (003). */
    val liquidityBelowSince: LocalDate? = null,
)

/** A [Company] with what the list derives at read time (data-model.md "Derived by the backend"). */
data class CompanySummary(
    val company: Company,
    val listings: List<Listing>,
    /** Active, and its float is below the admission threshold: kept by the retain rule (FR-001). */
    val sizeBuffer: Boolean,
    /** Distinct fiscal years with an annual fact; null before the first fundamentals load. */
    val yearsAvailable: Int?,
    /** The latest market measures (003); null before prices are loaded. */
    val market: MarketLatest? = null,
) {
    /** Active and below the liquidity threshold, kept by the 3-month rule (003 FR-010). */
    val liquidityBuffer: Boolean
        get() = company.status == CompanyStatus.ACTIVE && company.liquidityBelowSince != null

    /** The earlier of the size and liquidity below-since dates, for an active company (003). */
    val belowSince: LocalDate?
        get() =
            if (company.status == CompanyStatus.ACTIVE) {
                listOfNotNull(company.sizeBelowSince, company.liquidityBelowSince).minOrNull()
            } else {
                null
            }
}

enum class CompanySort(
    val value: String,
) {
    NAME_ASC("name,asc"),
    NAME_DESC("name,desc"),
    FLOAT_DESC("publicFloat,desc"),
    FLOAT_ASC("publicFloat,asc"),
    DRAWDOWN_ASC("drawdown,asc"),
    DRAWDOWN_DESC("drawdown,desc"),
    MARKET_CAP_DESC("marketCap,desc"),
    MARKET_CAP_ASC("marketCap,asc"),
    EV_DESC("enterpriseValue,desc"),
    EV_ASC("enterpriseValue,asc"),
    ;

    companion object {
        val VALUES: List<String> = entries.map { it.value }

        fun of(value: String): CompanySort = entries.first { it.value == value }
    }
}

data class CompanyFilter(
    val q: String? = null,
    val exchange: ExchangeMic? = null,
    val scorecardModel: ScorecardModel? = null,
    val cyclical: Boolean? = null,
    val status: CompanyStatus = CompanyStatus.ACTIVE,
)
