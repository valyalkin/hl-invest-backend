package com.valyalkin.hlinvest.service

import com.valyalkin.hlinvest.model.Page
import com.valyalkin.hlinvest.model.UniverseChangeKind
import com.valyalkin.hlinvest.model.UniverseChangePage
import com.valyalkin.hlinvest.repository.UniverseChangeRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

/**
 * The review list of a universe run (003 FR-014): who was admitted, refused on size or liquidity,
 * kept below a threshold, dropped, reactivated, or switched primary class. Shared read-only data.
 */
@Service
class UniverseChangeService(
    private val changes: UniverseChangeRepository,
) {
    /** Defaults to the latest succeeded universe run; an unknown run id gives an empty page. */
    @Transactional(readOnly = true)
    fun list(
        jobRunId: UUID?,
        kind: UniverseChangeKind?,
        page: Int,
        size: Int,
    ): UniverseChangePage {
        val run = jobRunId ?: changes.latestRunId() ?: return UniverseChangePage(null, Page(emptyList(), page, size, 0))
        val items = changes.findPage(run, kind, page.toLong() * size, size)
        return UniverseChangePage(run, Page(items, page, size, changes.count(run, kind)))
    }
}
