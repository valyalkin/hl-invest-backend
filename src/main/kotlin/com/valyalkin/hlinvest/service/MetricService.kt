package com.valyalkin.hlinvest.service

import com.valyalkin.hlinvest.model.MetricDefinition
import com.valyalkin.hlinvest.model.Page
import com.valyalkin.hlinvest.repository.FactDefinitionRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/** The Metrics guide (002 FR-022). */
@Service
class MetricService(
    private val definitions: FactDefinitionRepository,
) {
    @Transactional(readOnly = true)
    fun list(
        page: Int,
        size: Int,
    ): Page<MetricDefinition> = Page(definitions.findPage(page.toLong() * size, size), page, size, definitions.count())
}
