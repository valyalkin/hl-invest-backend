package com.valyalkin.hlinvest.service

import com.valyalkin.hlinvest.error.AsOfInFutureException
import com.valyalkin.hlinvest.error.CompanyNotFoundException
import com.valyalkin.hlinvest.model.FactTable
import com.valyalkin.hlinvest.model.FactTableAssembler
import com.valyalkin.hlinvest.repository.CompanyRepository
import com.valyalkin.hlinvest.repository.FactRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDate
import java.util.UUID

/**
 * A company's facts as known on a date (002 FR-008..FR-013, research R-116). Without `asOf` it
 * is today's view, the only one with gaps.
 */
@Service
class FactService(
    private val companies: CompanyRepository,
    private val facts: FactRepository,
    private val clock: Clock,
) {
    @Transactional(readOnly = true)
    fun table(
        companyId: UUID,
        asOf: LocalDate?,
    ): FactTable {
        val today = LocalDate.now(clock)
        val date = asOf ?: today
        if (date.isAfter(today)) throw AsOfInFutureException(date, today)
        val record = companies.findById(companyId) ?: throw CompanyNotFoundException(companyId)
        val cik = record.company.cik
        val currentView = date == today
        return FactTableAssembler.assemble(
            companyId = companyId,
            asOf = date,
            currentView = currentView,
            factRulesVersion = record.factRulesVersion,
            values = facts.valuesAsOf(companyId, cik, date),
            gaps = if (currentView) facts.gaps(companyId, cik) else emptyList(),
        )
    }
}
