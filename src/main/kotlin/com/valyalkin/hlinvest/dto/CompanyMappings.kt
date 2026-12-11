package com.valyalkin.hlinvest.dto

import com.valyalkin.hlinvest.model.CompanySummary
import com.valyalkin.hlinvest.model.Listing
import com.valyalkin.hlinvest.model.Money
import com.valyalkin.hlinvest.model.Page

/** Amounts leave as exact decimal strings, never JSON numbers (Constitution money rule). */
fun Money.toResponse(): MoneyResponse = MoneyResponse(amount.toPlainString(), currency)

fun Listing.toResponse(): SecurityResponse = SecurityResponse(exchange, ticker)

fun CompanySummary.toResponse(): CompanySummaryResponse =
    CompanySummaryResponse(
        id = company.id,
        cik = company.cik,
        name = company.name,
        listings = listings.map { it.toResponse() },
        sector = company.sector,
        scorecardModel = company.scorecardModel,
        cyclical = company.cyclical,
        publicFloat = company.publicFloat?.amount?.toResponse(),
        publicFloatAsOf = company.publicFloat?.asOf,
        publicFloatSource = company.publicFloat?.source?.name,
        sizeUnknown = company.sizeUnknown,
        sizeBuffer = sizeBuffer,
        yearsAvailable = yearsAvailable,
        status = company.status,
        inactiveReason = company.inactiveReason,
        inactiveSince = company.inactiveSince,
    )

fun Page<CompanySummary>.toCompanyPage(): CompanySummaryPageResponse =
    CompanySummaryPageResponse(items.map { it.toResponse() }, toMetadata())
