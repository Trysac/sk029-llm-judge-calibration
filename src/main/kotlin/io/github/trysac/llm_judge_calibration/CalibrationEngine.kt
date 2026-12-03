package io.github.trysac.llm_judge_calibration

import java.util.Locale
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.sqrt

/**
 * Options for running human-judge agreement evaluation.
 *
 * @property labels Reference human labels.
 * @property judgments LLM judge outputs.
 * @property weights Weighting scheme for Cohen's kappa.
 * @property kappaThreshold Minimum acceptable kappa score.
 * @property labelsFile Source filename for human labels.
 * @property judgmentsFile Source filename for judge outputs.
 */
public data class AgreementRequest(
    public val labels: List<LabelRecord>,
    public val judgments: List<JudgmentRecord>,
    public val weights: KappaWeights = KappaWeights.QUADRATIC,
    public val kappaThreshold: Double = CalibrationEngine.DEFAULT_KAPPA_THRESHOLD,
    public val labelsFile: String = "labels.csv",
    public val judgmentsFile: String = "judgments.csv",
)

/**
 * Intermediate parameters for expected disagreement calculation.
 *
 * @property rowSums Sum of counts per level for human labels.
 * @property colSums Sum of counts per level for judge verdicts.
 * @property levels Sorted integer levels.
 * @property span Range between maximum and minimum level.
 * @property total Total sample size.
 * @property weights Weighting scheme.
 */
public data class DisagreementParams(
    public val rowSums: IntArray,
    public val colSums: IntArray,
    public val levels: List<Int>,
    public val span: Double,
    public val total: Double,
    public val weights: KappaWeights,
)

/**
 * Deterministic calibration engine implementing rules `SK029-R01` through `SK029-R06`.
 */
public object CalibrationEngine {
    /** Default minimum acceptable Cohen's kappa (`SK029-R01`). */
    public const val DEFAULT_KAPPA_THRESHOLD: Double = 0.6

    /** Maximum acceptable verdict flip rate when swapping pair order (`SK029-R02`). */
    public const val MAX_POSITION_FLIP_RATE: Double = 0.10

    /** Maximum acceptable absolute Pearson correlation between score and length (`SK029-R03`). */
    public const val MAX_LENGTH_CORRELATION: Double = 0.30

    /** Minimum recommended labeled examples (`SK029-R04`). */
    public const val MIN_SAMPLE_SIZE: Int = 30

    /** Maximum share of labels allowed in a single level (`SK029-R06`). */
    public const val MAX_SINGLE_LEVEL_SHARE: Double = 0.90

    internal const val PERCENT_SCALE: Double = 100.0
    private const val ROUNDING_FACTOR: Double = 10_000.0

    /**
     * Evaluates human-judge agreement using an [AgreementRequest].
     */
    public fun evaluateAgreement(request: AgreementRequest): CalibrationReport = AgreementEvaluator.evaluate(request)

    /**
     * Evaluates human-judge agreement and dataset health (`SK029-R01`, `SK029-R04`, `SK029-R06`).
     */
    public fun evaluateAgreement(
        labels: List<LabelRecord>,
        judgments: List<JudgmentRecord>,
        weights: KappaWeights = KappaWeights.QUADRATIC,
        kappaThreshold: Double = DEFAULT_KAPPA_THRESHOLD,
    ): CalibrationReport =
        evaluateAgreement(
            AgreementRequest(
                labels = labels,
                judgments = judgments,
                weights = weights,
                kappaThreshold = kappaThreshold,
            ),
        )

    /**
     * Evaluates position bias (`SK029-R02`) and length bias (`SK029-R03`) on `judgments.csv`.
     */
    public fun evaluateBias(
        judgments: List<JudgmentRecord>,
        requirePairs: Boolean = false,
        judgmentsFile: String = "judgments.csv",
    ): CalibrationReport = BiasEvaluator.evaluate(judgments, requirePairs, judgmentsFile)

    /**
     * Evaluates a Markdown or text rubric for missing score level anchors (`SK029-R05`).
     */
    public fun checkRubric(
        content: String,
        rubricFile: String = "rubric.md",
    ): CalibrationReport = RubricEvaluator.check(content, rubricFile)

    /**
     * Computes weighted or unweighted Cohen's kappa from a confusion matrix.
     */
    public fun computeKappa(
        matrix: Array<IntArray>,
        levels: List<Int>,
        total: Int,
        weights: KappaWeights,
    ): Double = KappaCalculator.compute(matrix, levels, total, weights)

    /**
     * Computes the sample Pearson correlation coefficient `r` between [xs] and [ys].
     */
    public fun pearsonCorrelation(
        xs: List<Double>,
        ys: List<Double>,
    ): Double = Statistics.pearsonCorrelation(xs, ys)

    internal fun round4(value: Double): Double = round(value * ROUNDING_FACTOR) / ROUNDING_FACTOR

    internal fun formatDouble(value: Double): String = String.format(Locale.ROOT, "%.2f", value)
}

internal object AgreementEvaluator {
    fun evaluate(request: AgreementRequest): CalibrationReport {
        val matchedPairs = matchPairs(request.labels, request.judgments, request.labelsFile, request.judgmentsFile)
        val findings = mutableListOf<Finding>()
        val sampleSize = matchedPairs.size

        checkSampleSize(sampleSize, request.labelsFile, findings)
        checkLabelDistribution(matchedPairs, sampleSize, request.labelsFile, findings)

        val allLevels = matchedPairs.flatMap { listOf(it.first.humanScore, it.second.judgeScore) }.distinct().sorted()
        val (matrix, exactMatches) = buildConfusionMatrix(matchedPairs, allLevels)

        val simpleAgreement = CalibrationEngine.round4(exactMatches.toDouble() / sampleSize.toDouble())
        val kappa =
            CalibrationEngine.round4(
                CalibrationEngine.computeKappa(matrix, allLevels, sampleSize, request.weights),
            )

        checkKappaThreshold(kappa, request.kappaThreshold, request.judgmentsFile, findings)

        val biasReport =
            BiasEvaluator.computeBiasInternal(request.judgments, request.judgmentsFile, requirePairs = false)
        findings.addAll(biasReport.second)

        val sortedFindings = findings.sorted()
        return CalibrationReport(
            calibrated = sortedFindings.none { it.severity == "error" },
            sampleSize = sampleSize,
            kappa = kappa,
            simpleAgreement = simpleAgreement,
            levels = allLevels,
            confusionMatrix = matrix.map { it.toList() },
            bias = biasReport.first,
            findings = sortedFindings,
        )
    }

    private fun matchPairs(
        labels: List<LabelRecord>,
        judgments: List<JudgmentRecord>,
        labelsFile: String,
        judgmentsFile: String,
    ): List<Pair<LabelRecord, JudgmentRecord>> {
        val labelsEmpty = labels.isEmpty()
        if (labelsEmpty || judgments.isEmpty()) {
            val msg = if (labelsEmpty) "$labelsFile: no label records" else "$judgmentsFile: no judgment records"
            throw InvalidFormatException(msg)
        }
        val judgmentMap = BiasEvaluator.selectPrimaryJudgments(judgments).associateBy { it.id to it.criterion }
        val matchedPairs =
            labels.mapNotNull { label ->
                val match = judgmentMap[label.id to label.criterion]
                if (match != null) label to match else null
            }
        if (matchedPairs.isEmpty()) {
            throw InvalidFormatException("No matching (id, criterion) pairs between $labelsFile and $judgmentsFile")
        }
        return matchedPairs
    }

    private fun checkSampleSize(
        sampleSize: Int,
        labelsFile: String,
        findings: MutableList<Finding>,
    ) {
        if (sampleSize < CalibrationEngine.MIN_SAMPLE_SIZE) {
            findings.add(
                Finding(
                    ruleId = "SK029-R04",
                    severity = "error",
                    file = labelsFile,
                    line = 1,
                    message =
                        "Sample size $sampleSize is below the minimum of " +
                            "${CalibrationEngine.MIN_SAMPLE_SIZE} labeled examples",
                ),
            )
        }
    }

    private fun checkLabelDistribution(
        matchedPairs: List<Pair<LabelRecord, JudgmentRecord>>,
        sampleSize: Int,
        labelsFile: String,
        findings: MutableList<Finding>,
    ) {
        val labelCounts = matchedPairs.groupingBy { it.first.humanScore }.eachCount()
        val maxLevelEntry = labelCounts.maxByOrNull { it.value } ?: return
        val maxShare = maxLevelEntry.value.toDouble() / sampleSize.toDouble()
        if (maxShare > CalibrationEngine.MAX_SINGLE_LEVEL_SHARE) {
            val pct = CalibrationEngine.formatDouble(maxShare * CalibrationEngine.PERCENT_SCALE)
            findings.add(
                Finding(
                    ruleId = "SK029-R06",
                    severity = "error",
                    file = labelsFile,
                    line = 1,
                    message =
                        "Degenerate label distribution: $pct% of human labels are at level " +
                            "${maxLevelEntry.key} (threshold 90.00%)",
                ),
            )
        }
    }

    private fun buildConfusionMatrix(
        matchedPairs: List<Pair<LabelRecord, JudgmentRecord>>,
        allLevels: List<Int>,
    ): Pair<Array<IntArray>, Int> {
        val levelIndex = allLevels.withIndex().associate { it.value to it.index }
        val k = allLevels.size
        val matrix = Array(k) { IntArray(k) }
        var exactMatches = 0
        for ((lbl, jdg) in matchedPairs) {
            val r = levelIndex.getValue(lbl.humanScore)
            val c = levelIndex.getValue(jdg.judgeScore)
            matrix[r][c] += 1
            if (r == c) exactMatches += 1
        }
        return matrix to exactMatches
    }

    private fun checkKappaThreshold(
        kappa: Double,
        kappaThreshold: Double,
        judgmentsFile: String,
        findings: MutableList<Finding>,
    ) {
        if (kappa < kappaThreshold) {
            findings.add(
                Finding(
                    ruleId = "SK029-R01",
                    severity = "error",
                    file = judgmentsFile,
                    line = 1,
                    message =
                        "Weighted kappa ${CalibrationEngine.formatDouble(kappa)} is below threshold " +
                            CalibrationEngine.formatDouble(kappaThreshold),
                ),
            )
        }
    }
}

internal object BiasEvaluator {
    private val forwardOrders = setOf("default", "ab", "forward", "1", "first", "normal", "a_first")
    private val reverseOrders = setOf("ba", "reverse", "2", "second", "swapped", "b_first")

    fun evaluate(
        judgments: List<JudgmentRecord>,
        requirePairs: Boolean,
        judgmentsFile: String,
    ): CalibrationReport {
        if (judgments.isEmpty()) throw InvalidFormatException("$judgmentsFile: no judgment records")
        val (biasMetrics, findings) = computeBiasInternal(judgments, judgmentsFile, requirePairs)
        val sortedFindings = findings.sorted()
        val uniqueIds = judgments.map { it.id to it.criterion }.distinct().size
        return CalibrationReport(
            calibrated = sortedFindings.none { it.severity == "error" },
            sampleSize = uniqueIds,
            kappa = null,
            simpleAgreement = null,
            levels = judgments.map { it.judgeScore }.distinct().sorted(),
            confusionMatrix = emptyList(),
            bias = biasMetrics,
            findings = sortedFindings,
        )
    }

    fun selectPrimaryJudgments(judgments: List<JudgmentRecord>): List<JudgmentRecord> {
        val grouped = judgments.groupBy { it.id to it.criterion }
        return grouped.values.map { list ->
            list.firstOrNull { it.order in forwardOrders } ?: list.first()
        }
    }

    fun computeBiasInternal(
        judgments: List<JudgmentRecord>,
        judgmentsFile: String,
        requirePairs: Boolean,
    ): Pair<BiasMetrics, List<Finding>> {
        val findings = mutableListOf<Finding>()
        val (pairCount, flipCount) = countPairsAndFlips(judgments)

        if (requirePairs && pairCount == 0) {
            throw InvalidFormatException(
                "$judgmentsFile: --pairs specified but no forward/reverse order pairs found",
            )
        }
        val flipRate = if (pairCount > 0) CalibrationEngine.round4(flipCount.toDouble() / pairCount.toDouble()) else 0.0
        checkPositionFlipRate(flipRate, pairCount, flipCount, judgmentsFile, findings)

        val lengthCorr = computeLengthCorrelation(judgments)
        checkLengthCorrelation(lengthCorr, judgmentsFile, findings)

        return BiasMetrics(
            positionFlipRate = flipRate,
            evaluatedPairs = pairCount,
            lengthCorrelation = lengthCorr,
        ) to findings
    }

    private fun countPairsAndFlips(judgments: List<JudgmentRecord>): Pair<Int, Int> {
        val grouped = judgments.groupBy { it.id to it.criterion }
        var pairCount = 0
        var flipCount = 0
        for ((_, records) in grouped) {
            val forward =
                records.firstOrNull { it.order in forwardOrders && it.order != "default" }
                    ?: records.firstOrNull { it.order == "default" && records.size > 1 }
            val reverse = records.firstOrNull { it.order in reverseOrders }
            if (forward != null && reverse != null) {
                pairCount += 1
                if (forward.judgeScore != reverse.judgeScore) {
                    flipCount += 1
                }
            }
        }
        return pairCount to flipCount
    }

    private fun checkPositionFlipRate(
        flipRate: Double,
        pairCount: Int,
        flipCount: Int,
        judgmentsFile: String,
        findings: MutableList<Finding>,
    ) {
        if (pairCount > 0 && flipRate > CalibrationEngine.MAX_POSITION_FLIP_RATE) {
            val pct = CalibrationEngine.formatDouble(flipRate * CalibrationEngine.PERCENT_SCALE)
            findings.add(
                Finding(
                    ruleId = "SK029-R02",
                    severity = "error",
                    file = judgmentsFile,
                    line = 1,
                    message =
                        "Position bias verdict flip rate is $pct% ($flipCount/$pairCount pairs), " +
                            "exceeding 10.00% threshold",
                ),
            )
        }
    }

    private fun computeLengthCorrelation(judgments: List<JudgmentRecord>): Double {
        val withLength = selectPrimaryJudgments(judgments).filter { it.length != null }
        return if (withLength.size >= 2) {
            CalibrationEngine.round4(
                CalibrationEngine.pearsonCorrelation(
                    withLength.map { it.judgeScore.toDouble() },
                    withLength.map { it.length!!.toDouble() },
                ),
            )
        } else {
            0.0
        }
    }

    private fun checkLengthCorrelation(
        lengthCorr: Double,
        judgmentsFile: String,
        findings: MutableList<Finding>,
    ) {
        if (abs(lengthCorr) > CalibrationEngine.MAX_LENGTH_CORRELATION) {
            findings.add(
                Finding(
                    ruleId = "SK029-R03",
                    severity = "error",
                    file = judgmentsFile,
                    line = 1,
                    message =
                        "Score-length Pearson correlation is ${CalibrationEngine.formatDouble(lengthCorr)}, " +
                            "exceeding threshold 0.30",
                ),
            )
        }
    }
}

internal object RubricEvaluator {
    private const val MIN_ANCHOR_COUNT: Int = 2

    private data class Section(
        val title: String,
        val line: Int,
        val bodyLines: MutableList<String> = mutableListOf(),
    )

    fun check(
        content: String,
        rubricFile: String,
    ): CalibrationReport {
        if (content.length > Parsers.MAX_FILE_CHARS) {
            throw InputTooLargeException("$rubricFile exceeds maximum allowed size")
        }
        if (content.isBlank()) {
            throw BlankInputException("$rubricFile is blank")
        }
        val lines = content.lines()
        val sections = parseRubricSections(lines)
        val anchorRegex =
            Regex("(?i)(?:^|\\s|[-*])(?:level|score|anchor|nivel|puntaje|ancla)?\\s*[0-5]\\s*[:=-]\\s*\\S+")
        val findings = checkRubricAnchors(sections, lines, anchorRegex, rubricFile)
        val sortedFindings = findings.sorted()
        return CalibrationReport(
            calibrated = sortedFindings.none { it.severity == "error" },
            sampleSize = if (sections.isEmpty()) 1 else sections.size,
            kappa = null,
            simpleAgreement = null,
            levels = emptyList(),
            confusionMatrix = emptyList(),
            bias = null,
            findings = sortedFindings,
        )
    }

    private fun isSectionHeader(trimmed: String): Boolean {
        val lower = trimmed.lowercase()
        return trimmed.startsWith("## ") ||
            trimmed.startsWith("### ") ||
            lower.startsWith("criterion:") ||
            lower.startsWith("criterio:")
    }

    private fun parseRubricSections(lines: List<String>): List<Section> {
        val sections = mutableListOf<Section>()
        var current: Section? = null
        for ((idx, rawLine) in lines.withIndex()) {
            val lineNo = idx + 1
            val trimmed = rawLine.trim()
            if (isSectionHeader(trimmed)) {
                val title = trimmed.removePrefix("### ").removePrefix("## ").trim()
                val sec = Section(title = title, line = lineNo)
                sections.add(sec)
                current = sec
            } else {
                current?.bodyLines?.add(trimmed)
            }
        }
        return sections
    }

    private fun checkRubricAnchors(
        sections: List<Section>,
        lines: List<String>,
        anchorRegex: Regex,
        rubricFile: String,
    ): List<Finding> {
        val findings = mutableListOf<Finding>()
        if (sections.isEmpty()) {
            val anchorMatches = lines.count { anchorRegex.containsMatchIn(it) }
            if (anchorMatches < MIN_ANCHOR_COUNT) {
                findings.add(
                    Finding(
                        ruleId = "SK029-R05",
                        severity = "error",
                        file = rubricFile,
                        line = 1,
                        message =
                            "Rubric defines fewer than $MIN_ANCHOR_COUNT explicit level anchors (found $anchorMatches)",
                    ),
                )
            }
        } else {
            for (sec in sections) {
                val anchorMatches = sec.bodyLines.count { anchorRegex.containsMatchIn(it) }
                if (anchorMatches < MIN_ANCHOR_COUNT) {
                    findings.add(
                        Finding(
                            ruleId = "SK029-R05",
                            severity = "error",
                            file = rubricFile,
                            line = sec.line,
                            message =
                                "Criterion '${sec.title}' lacks explicit score level anchors " +
                                    "(found $anchorMatches, need at least $MIN_ANCHOR_COUNT)",
                        ),
                    )
                }
            }
        }
        return findings
    }
}

internal object KappaCalculator {
    fun compute(
        matrix: Array<IntArray>,
        levels: List<Int>,
        total: Int,
        weights: KappaWeights,
    ): Double {
        val k = levels.size
        if (k <= 1 || total <= 0) return 1.0

        val rowSums = IntArray(k)
        val colSums = IntArray(k)
        for (i in 0 until k) {
            rowSums[i] = matrix[i].sum()
            for (j in 0 until k) {
                colSums[j] += matrix[i][j]
            }
        }

        val span = (levels.last() - levels.first()).coerceAtLeast(1).toDouble()
        val nDouble = total.toDouble()
        val observedDisagreement = computeObservedDisagreement(matrix, levels, span, nDouble, weights)
        val params = DisagreementParams(rowSums, colSums, levels, span, nDouble, weights)
        val expectedDisagreement = computeExpectedDisagreement(params)

        return if (expectedDisagreement == 0.0) {
            if (observedDisagreement == 0.0) 1.0 else 0.0
        } else {
            1.0 - (observedDisagreement / expectedDisagreement)
        }
    }

    private fun computeDisagreementWeight(
        levelI: Int,
        levelJ: Int,
        span: Double,
        weights: KappaWeights,
    ): Double {
        val dist = abs(levelI - levelJ).toDouble() / span
        return when (weights) {
            KappaWeights.QUADRATIC -> dist * dist
            KappaWeights.LINEAR -> dist
            KappaWeights.NONE -> if (levelI == levelJ) 0.0 else 1.0
        }
    }

    private fun computeExpectedDisagreement(params: DisagreementParams): Double {
        val k = params.levels.size
        var expectedDisagreement = 0.0
        for (i in 0 until k) {
            val rowProb = params.rowSums[i].toDouble() / params.total
            for (j in 0 until k) {
                val weight = computeDisagreementWeight(params.levels[i], params.levels[j], params.span, params.weights)
                val expProb = rowProb * (params.colSums[j].toDouble() / params.total)
                expectedDisagreement += weight * expProb
            }
        }
        return expectedDisagreement
    }

    private fun computeObservedDisagreement(
        matrix: Array<IntArray>,
        levels: List<Int>,
        span: Double,
        nDouble: Double,
        weights: KappaWeights,
    ): Double {
        val k = levels.size
        var observedDisagreement = 0.0
        for (i in 0 until k) {
            for (j in 0 until k) {
                val weight = computeDisagreementWeight(levels[i], levels[j], span, weights)
                val obsProb = matrix[i][j].toDouble() / nDouble
                observedDisagreement += weight * obsProb
            }
        }
        return observedDisagreement
    }
}

internal object Statistics {
    fun pearsonCorrelation(
        xs: List<Double>,
        ys: List<Double>,
    ): Double {
        val n = minOf(xs.size, ys.size)
        if (n < 2) return 0.0
        val meanX = xs.take(n).average()
        val meanY = ys.take(n).average()
        var num = 0.0
        var denX = 0.0
        var denY = 0.0
        for (i in 0 until n) {
            val dx = xs[i] - meanX
            val dy = ys[i] - meanY
            num += dx * dy
            denX += dx * dx
            denY += dy * dy
        }
        val denom = sqrt(denX * denY)
        return if (denom == 0.0) 0.0 else (num / denom).coerceIn(-1.0, 1.0)
    }
}
