package com.valyalkin.hlinvest.dto

import com.valyalkin.hlinvest.model.MetricDefinition
import com.valyalkin.hlinvest.model.Page

fun MetricDefinition.toResponse(): MetricResponse =
    MetricResponse(
        key,
        name,
        statementGroup,
        sortOrder,
        shortMeaning,
        explanation,
        feeds,
        scorecards,
        unitKind,
        optional,
    )

fun Page<MetricDefinition>.toMetricPage(): MetricPageResponse =
    MetricPageResponse(
        items.map {
            it.toResponse()
        },
        toMetadata(),
    )
