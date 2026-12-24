package com.valyalkin.hlinvest.service

import com.valyalkin.hlinvest.error.AsOfInFutureException
import com.valyalkin.hlinvest.error.CompanyNotFoundException
import com.valyalkin.hlinvest.model.FactTable
import com.valyalkin.hlinvest.model.FactTableAssembler
import com.valyalkin.hlinvest.model.FactValue
import com.valyalkin.hlinvest.model.Split
import com.valyalkin.hlinvest.repository.CompanyRepository
import com.valyalkin.hlinvest.repository.CorporateActionRepository
import com.valyalkin.hlinvest.repository.FactRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Clock
import java.time.LocalDate
import java.util.UUID

/**
 * A company's facts as known on a date (002 FR-008..FR-013, research R-116). Without `asOf` it
 * is today's view, the only one with gaps. Share facts also get their value on the share basis of
 * that date (003 FR-015, research R-212): a unit change like a currency conversion, `value` stays
 * as filed.
 */
@Service
class FactService(
    private val companies: CompanyRepository,
    private val facts: FactRepository,
    private val corporateActions: CorporateActionRepository,
    private val splitBasis: SplitBasisService,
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
            values = onBasis(companyId, facts.valuesAsOf(companyId, cik, date), date),
            gaps = if (currentView) facts.gaps(companyId, cik) else emptyList(),
        )
    }

    private fun onBasis(
        companyId: UUID,
        values: List<FactValue>,
        date: LocalDate,
    ): List<FactValue> {
        val shareKeys = facts.shareFactKeys()
        if (values.none { it.factKey in shareKeys }) return values
        val splits = facts.basisListing(companyId)?.let { corporateActions.splits(it, date) }.orEmpty()
        if (splits.isEmpty()) return values
        return values.map { if (it.factKey in shareKeys) adjusted(it, splits, date) else it }
    }

    private fun adjusted(
        value: FactValue,
        splits: List<Split>,
        date: LocalDate,
    ): FactValue {
        val filedOn = value.filing.filedOn
        val applied = splits.filter { it.effectiveDate.isAfter(filedOn) && !it.effectiveDate.isAfter(date) }
        if (applied.isEmpty()) return value
        val factor = splitBasis.factor(applied, filedOn, date)
        val adjusted =
            value.value
                .multiply(BigDecimal(factor.numerator))
                .divide(BigDecimal(factor.denominator), maxOf(value.value.scale(), 0), RoundingMode.HALF_EVEN)
        return value.copy(adjustedValue = adjusted.stripTrailingZeros(), splitsApplied = applied)
    }
}
