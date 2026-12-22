package com.valyalkin.hlinvest.service

import com.valyalkin.hlinvest.model.Split
import com.valyalkin.hlinvest.model.SplitRatio
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.math.BigInteger
import java.time.LocalDate

/** Golden cases for the split factor: the same as the worker's T025 (research R-202, R-212). */
class SplitBasisServiceTest {
    private val service = SplitBasisService()
    private val t = LocalDate.parse("2020-08-28")
    private val d = LocalDate.parse("2026-12-18")

    private fun split(
        day: String,
        numerator: Long,
        denominator: Long = 1,
    ) = Split(LocalDate.parse(day), SplitRatio.of(numerator, denominator))

    @Test
    fun `no split is one`() {
        assertThat(service.factor(emptyList(), t, d)).isEqualTo(SplitRatio.ONE)
    }

    @Test
    fun `a four for one split between t and d is four`() {
        assertThat(service.factor(listOf(split("2020-08-31", 4)), t, d)).isEqualTo(SplitRatio.of(4, 1))
    }

    @Test
    fun `a split on t is excluded and a split on d is included`() {
        assertThat(service.factor(listOf(split("2020-08-28", 4)), t, d)).isEqualTo(SplitRatio.ONE)
        assertThat(service.factor(listOf(split("2026-12-18", 3)), t, d)).isEqualTo(SplitRatio.of(3, 1))
    }

    @Test
    fun `a split outside the window is ignored`() {
        val outside = listOf(split("2019-01-02", 2), split("2027-01-04", 5))

        assertThat(service.factor(outside, t, d)).isEqualTo(SplitRatio.ONE)
    }

    @Test
    fun `a one for ten reverse split is one tenth`() {
        assertThat(service.factor(listOf(split("2021-03-01", 1, 10)), t, d)).isEqualTo(SplitRatio.of(1, 10))
    }

    @Test
    fun `two splits multiply and awkward ratios stay exact`() {
        assertThat(service.factor(listOf(split("2021-01-04", 2), split("2023-06-01", 3)), t, d))
            .isEqualTo(SplitRatio.of(6, 1))
        assertThat(service.factor(listOf(split("2021-01-04", 3, 2), split("2022-01-03", 2, 3)), t, d))
            .isEqualTo(SplitRatio.ONE)
        assertThat(SplitRatio.of(101_375, 100_000)).isEqualTo(SplitRatio.of(811, 800))
    }

    @Test
    fun `t after d is refused`() {
        assertThatThrownBy { service.factor(emptyList(), d, t) }
            .isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("before")
    }

    @Test
    fun `an adjusted price divides and adjusted shares multiply`() {
        val four = SplitRatio.of(4, 1)

        assertThat(service.adjustPrice(BigDecimal("499.23"), four)).isEqualTo(BigDecimal("124.807500"))
        assertThat(service.adjustShares(BigInteger.valueOf(4_275_634_000), four))
            .isEqualTo(BigInteger.valueOf(17_102_536_000))
    }

    @Test
    fun `an adjusted price rounds half even to six decimals`() {
        assertThat(service.adjustPrice(BigDecimal("100"), SplitRatio.of(3, 1))).isEqualTo(BigDecimal("33.333333"))
        assertThat(service.adjustPrice(BigDecimal("0.0000025"), SplitRatio.ONE)).isEqualTo(BigDecimal("0.000002"))
    }

    @Test
    fun `adjusted shares of a reverse split round half even`() {
        val tenth = SplitRatio.of(1, 10)

        assertThat(service.adjustShares(BigInteger.valueOf(15), tenth)).isEqualTo(BigInteger.valueOf(2))
        assertThat(service.adjustShares(BigInteger.valueOf(25), tenth)).isEqualTo(BigInteger.valueOf(2))
    }

    @Test
    fun `a split needs positive ratio parts`() {
        listOf(0L to 1L, 1L to 0L, -2L to 1L).forEach { (n, m) ->
            assertThatThrownBy { SplitRatio(BigInteger.valueOf(n), BigInteger.valueOf(m)) }
                .isInstanceOf(IllegalArgumentException::class.java)
        }
    }

    @Test
    fun `a ratio prints as numerator colon denominator`() {
        assertThat(SplitRatio.of(4, 1).toString()).isEqualTo("4:1")
    }
}
