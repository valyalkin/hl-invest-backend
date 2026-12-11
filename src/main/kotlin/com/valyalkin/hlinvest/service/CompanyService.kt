package com.valyalkin.hlinvest.service

import com.valyalkin.hlinvest.config.InvestProperties
import com.valyalkin.hlinvest.model.Company
import com.valyalkin.hlinvest.model.CompanyFilter
import com.valyalkin.hlinvest.model.CompanySort
import com.valyalkin.hlinvest.model.CompanyStatus
import com.valyalkin.hlinvest.model.CompanySummary
import com.valyalkin.hlinvest.model.Page
import com.valyalkin.hlinvest.repository.CompanyRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * The US universe for the Companies list (002 FR-001..FR-006). Shared read-only data: every
 * signed-in caller sees the same companies (FR-028). `sizeBuffer` and `yearsAvailable` are derived
 * here, for the companies on the requested page only.
 */
@Service
class CompanyService(
    private val companies: CompanyRepository,
    private val properties: InvestProperties,
) {
    @Transactional(readOnly = true)
    fun list(
        filter: CompanyFilter,
        sort: CompanySort,
        page: Int,
        size: Int,
    ): Page<CompanySummary> {
        val pageCompanies = companies.findPage(filter, sort, page.toLong() * size, size)
        val ids = pageCompanies.map { it.id }
        val listings = companies.primaryListings(ids)
        val years = companies.yearsAvailable(ids)
        val items =
            pageCompanies.map { company ->
                CompanySummary(
                    company = company,
                    listings = listOfNotNull(listings[company.id]),
                    sizeBuffer = isKeptBelowThreshold(company),
                    yearsAvailable = years[company.id],
                )
            }
        return Page(items, page, size, companies.count(filter))
    }

    private fun isKeptBelowThreshold(company: Company): Boolean {
        val float = company.publicFloat ?: return false
        return company.status == CompanyStatus.ACTIVE &&
            float.amount.amount < properties.universe.admissionThresholdUsd
    }
}
