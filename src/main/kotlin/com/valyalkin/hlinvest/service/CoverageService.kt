package com.valyalkin.hlinvest.service

import com.valyalkin.hlinvest.model.CoverageCompany
import com.valyalkin.hlinvest.model.CoverageIssue
import com.valyalkin.hlinvest.model.CoverageSummary
import com.valyalkin.hlinvest.model.Page
import com.valyalkin.hlinvest.repository.CoverageRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDate

/** Coverage on the Data status page (002 FR-021). Shared read-only data, like the companies. */
@Service
class CoverageService(
    private val coverage: CoverageRepository,
    private val clock: Clock,
) {
    @Transactional(readOnly = true)
    fun summary(): CoverageSummary = coverage.summary(today()).copy(gapsByFact = coverage.gapsByFact())

    @Transactional(readOnly = true)
    fun companies(
        issue: CoverageIssue,
        page: Int,
        size: Int,
    ): Page<CoverageCompany> {
        val today = today()
        return Page(
            coverage.findPage(issue, today, page.toLong() * size, size),
            page,
            size,
            coverage.count(issue, today),
        )
    }

    private fun today(): LocalDate = LocalDate.now(clock)
}
