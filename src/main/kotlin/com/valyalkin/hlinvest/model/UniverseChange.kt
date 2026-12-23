package com.valyalkin.hlinvest.model

import java.util.UUID

/** One kind of row in a universe run's review list (003 FR-014, data-model.md `universe_run_changes`). */
enum class UniverseChangeKind {
    ADMITTED,
    NOT_ADMITTED,
    KEPT_BELOW_SIZE,
    KEPT_BELOW_LIQUIDITY,
    DROPPED,
    REACTIVATED,
    PRIMARY_CHANGED,
}

/** The rule behind a review-list row; values as the worker writes them. */
enum class UniverseChangeRule { SIZE_MARKET_CAP, SIZE_PUBLIC_FLOAT, LIQUIDITY, PRIMARY_MOST_TRADED }

/** A review-list row. [companyId] is null for a company that was never admitted. */
data class UniverseChange(
    val cik: Int,
    val companyId: UUID?,
    val name: String,
    val kind: UniverseChangeKind,
    val rule: UniverseChangeRule?,
    val measuredValue: Money?,
    val threshold: Money?,
    val belowSince: java.time.LocalDate?,
)

/** One page of a run's review list; [jobRunId] is null before the first succeeded universe run. */
data class UniverseChangePage(
    val jobRunId: UUID?,
    val page: Page<UniverseChange>,
)
