package com.valyalkin.hlinvest.model

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

/** 002 T059: grouping, columns, history and the current vs as-of view (research R-116). */
class FactTableAssemblerTest {
    private val company = UUID.fromString("a0000000-0000-4000-8000-000000000001")
    private val today = LocalDate.parse("2026-12-10")

    private fun filing(
        accession: String,
        filed: String,
    ) = FilingRef(accession, "10-K", LocalDate.parse(filed), 320193)

    @Suppress("LongParameterList")
    private fun value(
        key: String,
        year: Int,
        value: String,
        accession: String,
        filed: String,
        start: String? = "${year - 1}-10-01",
        end: String = "$year-09-30",
        kind: PeriodKind = PeriodKind.ANNUAL,
        concept: String = "us-gaap:Revenues",
        change: ChangeKind = ChangeKind.ORIGINAL,
    ) = FactValue(
        factKey = key,
        periodKind = kind,
        fiscalYear = year,
        periodStart = start?.let(LocalDate::parse),
        periodEnd = LocalDate.parse(end),
        value = BigDecimal(value),
        unit = "USD",
        currency = "USD",
        concept = concept,
        fallback = false,
        derivedFrom = null,
        source = DataSource.EDGAR,
        changeKind = change,
        filing = filing(accession, filed),
    )

    private fun gap(
        key: String,
        year: Int,
    ) = FactGap(key, year, GapReason.NO_MAPPED_LINE, null, null, null, null)

    private fun assemble(
        values: List<FactValue>,
        gaps: List<FactGap> = emptyList(),
        currentView: Boolean = true,
    ) = FactTableAssembler.assemble(company, today, currentView, "fact-rules@1.0.1", values, gaps)

    @Test
    fun `columns are fiscal years newest first, transition periods kept apart`() {
        val table =
            assemble(
                listOf(
                    value("revenue", 2023, "1", "a", "2023-11-01"),
                    value("revenue", 2024, "2", "b", "2024-11-01"),
                    value("revenue", 2024, "3", "c", "2025-01-15", "2024-10-01", "2024-12-31", PeriodKind.TRANSITION),
                    value("cash", 2024, "9", "b", "2024-11-01", start = null),
                ),
            )

        assertThat(table.periods.map { Triple(it.kind, it.fiscalYear, it.periodEnd.toString()) }).containsExactly(
            Triple(PeriodKind.TRANSITION, 2024, "2024-12-31"),
            Triple(PeriodKind.ANNUAL, 2024, "2024-09-30"),
            Triple(PeriodKind.ANNUAL, 2023, "2023-09-30"),
        )
        // A balance-sheet value shares its year's column, dated by the year's duration facts.
        assertThat(table.periods[1].periodStart).isEqualTo(LocalDate.parse("2023-10-01"))
        assertThat(table.rows.map { it.factKey }).containsExactly("cash", "revenue")
        assertThat(
            table.rows
                .first { it.factKey == "cash" }
                .cells
                .map { it.periodIndex },
        ).containsExactly(1)
    }

    @Test
    fun `a per-class value replaces the estimate from the same filing`() {
        val estimate = value("diluted_shares", 2026, "1900000000", "v26", "2026-11-05").copy(fallback = true)
        val perClass =
            value("diluted_shares", 2026, "1907000000", "v26", "2026-11-05")
                .copy(shareClassBasis = "Class A equivalents")
        val reported = value("diluted_shares", 2025, "1950000000", "v25", "2025-11-06")

        val cells = assemble(listOf(perClass, estimate, reported)).rows.single().cells

        assertThat(cells[0].current).isEqualTo(perClass)
        assertThat(cells[0].history).isEmpty()
        assertThat(cells[1].current).isEqualTo(reported)
    }

    @Test
    fun `the latest filed row is current and earlier rows are history oldest first`() {
        val table =
            assemble(
                listOf(
                    value("revenue", 2023, "950", "c", "2025-02-01", change = ChangeKind.RESTATEMENT),
                    value("revenue", 2023, "1000", "a", "2023-11-01"),
                    value("revenue", 2023, "990", "b", "2024-11-01", change = ChangeKind.RESTATEMENT),
                ),
            )

        val cell =
            table.rows
                .single()
                .cells
                .single()
        assertThat(cell.status).isEqualTo(CellStatus.VALUE)
        assertThat(cell.current?.value).isEqualTo(BigDecimal("950"))
        assertThat(cell.history.map { it.value }).containsExactly(BigDecimal("1000"), BigDecimal("990"))
        assertThat(cell.restated).isTrue()
        assertThat(cell.splitAdjusted).isFalse()
    }

    @Test
    fun `a split adjustment is not a restatement`() {
        val cell =
            assemble(
                listOf(
                    value("diluted_shares", 2019, "4648913000", "a", "2019-10-31"),
                    value("diluted_shares", 2019, "18595651000", "b", "2020-10-30", change = ChangeKind.SPLIT),
                ),
            ).rows
                .single()
                .cells
                .single()

        assertThat(cell.splitAdjusted).isTrue()
        assertThat(cell.restated).isFalse()
        assertThat(cell.current?.changeKind).isEqualTo(ChangeKind.SPLIT)
    }

    @Test
    fun `primary concept is the most common among current values`() {
        val row =
            assemble(
                listOf(
                    value("operating_income", 2022, "1", "a", "2022-11-01", concept = "us-gaap:OperatingIncomeLoss"),
                    value("operating_income", 2023, "1", "b", "2023-11-01", concept = "us-gaap:OperatingIncomeLoss"),
                    value("operating_income", 2024, "1", "c", "2024-11-01", concept = "us-gaap:Other"),
                ),
            ).rows.single()

        assertThat(row.primaryConcept).isEqualTo("us-gaap:OperatingIncomeLoss")
    }

    @Test
    fun `gaps appear in the current view only, in their annual column`() {
        val values =
            listOf(value("revenue", 2023, "1", "a", "2023-11-01"), value("revenue", 2024, "2", "b", "2024-11-01"))
        val gaps = listOf(gap("net_income", 2023), gap("net_income", 2019))

        val current = assemble(values, gaps)
        val netIncome = current.rows.first { it.factKey == "net_income" }
        assertThat(netIncome.cells.map { it.periodIndex to it.status }).containsExactly(1 to CellStatus.GAP)
        assertThat(netIncome.primaryConcept).isNull()
        // In the current view a fact with neither value nor gap has no cell (not applicable).
        assertThat(current.rows.first { it.factKey == "revenue" }.cells).hasSize(2)

        val past = assemble(values, gaps, currentView = false)
        assertThat(past.rows.map { it.factKey }).containsExactly("revenue")
    }

    @Test
    fun `in an as-of view a missing value in a shown column is unknown`() {
        val table =
            assemble(
                listOf(
                    value("revenue", 2023, "1", "a", "2023-11-01"),
                    value("revenue", 2024, "2", "b", "2024-11-01"),
                    value("net_income", 2024, "5", "b", "2024-11-01"),
                ),
                currentView = false,
            )

        val netIncome = table.rows.first { it.factKey == "net_income" }
        assertThat(netIncome.cells.map { it.periodIndex to it.status })
            .containsExactly(0 to CellStatus.VALUE, 1 to CellStatus.UNKNOWN_AS_OF)
    }

    @Test
    fun `no values means no columns`() {
        val table = assemble(emptyList(), listOf(gap("revenue", 2024)))

        assertThat(table.periods).isEmpty()
        assertThat(table.rows.single().cells).isEmpty()
    }

    @Test
    fun `filing url drops the dashes`() {
        assertThat(filing("0000320193-24-000123", "2024-11-01").url)
            .isEqualTo("https://www.sec.gov/Archives/edgar/data/320193/000032019324000123/")
    }
}
