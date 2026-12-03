package io.github.trysac.llm_judge_calibration

/**
 * Weighting scheme for Cohen's kappa.
 */
public enum class KappaWeights {
    /** Quadratic weights: 1 - ((i - j) / (k - 1))^2. */
    QUADRATIC,

    /** Linear weights: 1 - |i - j| / (k - 1). */
    LINEAR,

    /** Unweighted simple Cohen's kappa. */
    NONE,
}

/**
 * Output serialization format.
 */
public enum class OutputFormat {
    /** Compact deterministic JSON output. */
    JSON,

    /** Human-readable Markdown report. */
    MD,
}

/**
 * A single human reference label row from `labels.csv`.
 *
 * @property id Unique example identifier.
 * @property criterion Criterion name being evaluated.
 * @property humanScore Integer ordinal score assigned by the human annotator.
 * @property line Source line number in `labels.csv`.
 */
public data class LabelRecord(
    public val id: String,
    public val criterion: String,
    public val humanScore: Int,
    public val line: Int = 0,
)

/**
 * A single LLM judge row from `judgments.csv`.
 *
 * @property id Unique example identifier.
 * @property criterion Criterion name being evaluated.
 * @property judgeScore Integer ordinal score or verdict assigned by the judge.
 * @property order Presentation order tag (for example `ab`, `ba`, `forward`, `reverse`, `1`, `2`).
 * @property length Optional response character or token length.
 * @property line Source line number in `judgments.csv`.
 */
public data class JudgmentRecord(
    public val id: String,
    public val criterion: String,
    public val judgeScore: Int,
    public val order: String = "default",
    public val length: Int? = null,
    public val line: Int = 0,
)

/**
 * A single calibration diagnostic finding.
 *
 * @property ruleId Stable rule identifier (`SK029-R01` .. `SK029-R06`).
 * @property severity Severity level (`error` or `warning`).
 * @property file Source file path associated with the finding.
 * @property line Source 1-based line number.
 * @property message Actionable explanation of the calibration issue.
 */
public data class Finding(
    public val ruleId: String,
    public val severity: String,
    public val file: String,
    public val line: Int,
    public val message: String,
) : Comparable<Finding> {
    override fun compareTo(other: Finding): Int =
        compareValuesBy(this, other, Finding::ruleId, Finding::file, Finding::line, Finding::message)
}

/**
 * Summary of position and length bias checks.
 *
 * @property positionFlipRate Fraction of paired forward/reverse judgments that changed verdict.
 * @property evaluatedPairs Number of examples with both orders available.
 * @property lengthCorrelation Pearson correlation between judge score and response length.
 */
public data class BiasMetrics(
    public val positionFlipRate: Double,
    public val evaluatedPairs: Int,
    public val lengthCorrelation: Double,
)

/**
 * Complete result of a calibration command.
 *
 * @property calibrated True when no error findings were triggered.
 * @property sampleSize Number of matched or evaluated examples.
 * @property kappa Computed (weighted) Cohen's kappa, or null when not applicable.
 * @property simpleAgreement Raw proportion of exact matches, or null when not applicable.
 * @property confusionMatrix Ordered levels and 2D counts `[humanIndex][judgeIndex]`.
 * @property levels Sorted integer score levels present in the evaluation.
 * @property bias Position and length bias metrics, or null when not computed.
 * @property findings Sorted list of triggered rule findings.
 */
public data class CalibrationReport(
    public val calibrated: Boolean,
    public val sampleSize: Int,
    public val kappa: Double?,
    public val simpleAgreement: Double?,
    public val levels: List<Int>,
    public val confusionMatrix: List<List<Int>>,
    public val bias: BiasMetrics?,
    public val findings: List<Finding>,
)
