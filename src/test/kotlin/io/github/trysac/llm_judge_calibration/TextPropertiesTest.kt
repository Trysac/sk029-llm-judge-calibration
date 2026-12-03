package io.github.trysac.llm_judge_calibration

import net.jqwik.api.ForAll
import net.jqwik.api.Property
import net.jqwik.api.constraints.AlphaChars
import net.jqwik.api.constraints.IntRange
import net.jqwik.api.constraints.Size
import net.jqwik.api.constraints.StringLength
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue

/** Property-based tests for Text normalization and Cohen's kappa invariants. */
class TextPropertiesTest {
    @Property
    fun normalizeIsIdempotent(
        @ForAll @AlphaChars @StringLength(min = 1, max = 40) core: String,
    ) {
        val once = Text.normalize("  $core  ")
        val twice = Text.normalize(once)
        assertEquals(once, twice)
        assertEquals(once, once.lowercase())
        assertTrue(once.isNotEmpty())
    }

    @Property
    fun perfectAgreementAlwaysProducesKappaOne(
        @ForAll @Size(min = 5, max = 40) scores: List<
            @IntRange(min = 1, max = 5)
            Int,
        >,
    ) {
        val levels = scores.distinct().sorted()
        val idxMap = levels.withIndex().associate { it.value to it.index }
        val k = levels.size
        val matrix = Array(k) { IntArray(k) }
        for (s in scores) {
            val idx = idxMap.getValue(s)
            matrix[idx][idx] += 1
        }
        val kappaQuad = CalibrationEngine.computeKappa(matrix, levels, scores.size, KappaWeights.QUADRATIC)
        val kappaLin = CalibrationEngine.computeKappa(matrix, levels, scores.size, KappaWeights.LINEAR)
        val kappaNone = CalibrationEngine.computeKappa(matrix, levels, scores.size, KappaWeights.NONE)
        assertEquals(1.0, kappaQuad, 1e-9)
        assertEquals(1.0, kappaLin, 1e-9)
        assertEquals(1.0, kappaNone, 1e-9)
    }

    @Property
    fun pearsonCorrelationIsBoundedBetweenMinusOneAndOne(
        @ForAll @Size(min = 3, max = 30) xs: List<
            @IntRange(min = 1, max = 5)
            Int,
        >,
        @ForAll @Size(min = 3, max = 30) ys: List<
            @IntRange(min = 10, max = 1000)
            Int,
        >,
    ) {
        val r =
            CalibrationEngine.pearsonCorrelation(
                xs.map { it.toDouble() },
                ys.map { it.toDouble() },
            )
        assertTrue(r in -1.0..1.0)
    }
}
