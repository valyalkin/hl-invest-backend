package com.valyalkin.hlinvest.service

import com.valyalkin.hlinvest.model.Split
import com.valyalkin.hlinvest.model.SplitRatio
import org.springframework.stereotype.Service
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.time.LocalDate

/**
 * Puts prices and share counts on one share basis (003 research R-202, R-212; the same rule as
 * the worker's `split_factor`). Pure and exact: the factor is a reduced fraction, and only the
 * final value is rounded half-even.
 *
 * `factor(splits, t, d)` is the product of the ratios of splits with `t < effective <= d`. A price
 * from `t` on the basis of `d` is `price / factor`; a share count is `shares x factor`.
 */
@Service
class SplitBasisService {
    fun factor(
        splits: Collection<Split>,
        from: LocalDate,
        to: LocalDate,
    ): SplitRatio {
        require(!from.isAfter(to)) { "$from must be on or before $to" }
        return splits
            .filter { it.effectiveDate.isAfter(from) && !it.effectiveDate.isAfter(to) }
            .fold(SplitRatio.ONE) { product, split -> product * split.ratio }
    }

    /** `price / factor`, rounded half-even to 6 decimals (the scale of stored closes). */
    fun adjustPrice(
        price: BigDecimal,
        factor: SplitRatio,
    ): BigDecimal =
        price
            .multiply(BigDecimal(factor.denominator))
            .divide(BigDecimal(factor.numerator), PRICE_SCALE, RoundingMode.HALF_EVEN)

    /** `shares x factor`, rounded half-even to a whole share. */
    fun adjustShares(
        shares: BigInteger,
        factor: SplitRatio,
    ): BigInteger =
        BigDecimal(shares * factor.numerator)
            .divide(BigDecimal(factor.denominator), 0, RoundingMode.HALF_EVEN)
            .toBigIntegerExact()

    companion object {
        const val PRICE_SCALE: Int = 6
    }
}
