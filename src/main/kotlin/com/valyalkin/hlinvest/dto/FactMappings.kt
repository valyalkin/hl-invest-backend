package com.valyalkin.hlinvest.dto

import com.valyalkin.hlinvest.model.FactCell
import com.valyalkin.hlinvest.model.FactGap
import com.valyalkin.hlinvest.model.FactTable
import com.valyalkin.hlinvest.model.FactValue
import com.valyalkin.hlinvest.model.FilingRef

/** Fact values leave as exact decimal strings with their unit as reported, never converted. */
fun FilingRef.toResponse(): FilingRefResponse = FilingRefResponse(accessionNumber, form, filedOn, url)

fun FactValue.toResponse(): FactValueResponse =
    FactValueResponse(
        value = value.toPlainString(),
        unit = unit,
        currency = currency,
        concept = concept,
        fallback = fallback,
        source = source.name,
        derivedFrom = derivedFrom,
        changeKind = changeKind,
        filing = filing.toResponse(),
        adjustedValue = adjustedValue?.toPlainString(),
        splitsApplied = splitsApplied.map { SplitEventResponse(it.effectiveDate, it.ratio.toString()) },
        shareClassBasis = shareClassBasis,
    )

fun FactGap.toResponse(): FactGapResponse =
    FactGapResponse(reason, checkName, rawValue?.toPlainString(), rawUnit, filing?.toResponse())

fun FactCell.toResponse(): FactCellResponse =
    FactCellResponse(
        periodIndex = periodIndex,
        status = status,
        current = current?.toResponse(),
        restated = restated,
        splitAdjusted = splitAdjusted,
        history = history.map { it.toResponse() },
        gap = gap?.toResponse(),
    )

fun FactTable.toResponse(): FactTableResponse =
    FactTableResponse(
        companyId = companyId,
        asOf = asOf,
        currentView = currentView,
        factRulesVersion = factRulesVersion,
        periods = periods.map { FactPeriodResponse(it.fiscalYear, it.kind, it.periodStart, it.periodEnd) },
        rows = rows.map { row -> FactRowResponse(row.factKey, row.primaryConcept, row.cells.map { it.toResponse() }) },
    )
