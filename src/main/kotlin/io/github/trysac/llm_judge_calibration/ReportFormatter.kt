package io.github.trysac.llm_judge_calibration

import java.util.Locale

/**
 * Renders a [CalibrationReport] deterministically as JSON or Markdown.
 */
public object ReportFormatter {
    /**
     * Formats [report] according to [format].
     */
    public fun format(
        report: CalibrationReport,
        format: OutputFormat,
    ): String =
        when (format) {
            OutputFormat.JSON -> toJson(report)
            OutputFormat.MD -> toMarkdown(report)
        }

    /**
     * Serializes [report] to a single-line deterministic JSON string.
     */
    public fun toJson(report: CalibrationReport): String {
        val sb = StringBuilder()
        sb.append("{")
        sb.append("\"calibrated\":").append(report.calibrated).append(",")
        sb.append("\"sampleSize\":").append(report.sampleSize).append(",")
        sb.append("\"kappa\":").append(report.kappa?.let { formatNum(it) } ?: "null").append(",")
        sb.append("\"simpleAgreement\":").append(report.simpleAgreement?.let { formatNum(it) } ?: "null").append(",")
        sb.append("\"levels\":[").append(report.levels.joinToString(",")).append("],")
        sb.append("\"confusionMatrix\":[")
        sb.append(report.confusionMatrix.joinToString(",") { row -> "[" + row.joinToString(",") + "]" })
        sb.append("],")
        if (report.bias == null) {
            sb.append("\"bias\":null,")
        } else {
            sb.append("\"bias\":{")
            sb.append("\"positionFlipRate\":").append(formatNum(report.bias.positionFlipRate)).append(",")
            sb.append("\"evaluatedPairs\":").append(report.bias.evaluatedPairs).append(",")
            sb.append("\"lengthCorrelation\":").append(formatNum(report.bias.lengthCorrelation))
            sb.append("},")
        }
        sb.append("\"findings\":[")
        sb.append(
            report.findings.joinToString(",") { f ->
                buildString {
                    append("{")
                    append("\"ruleId\":\"").append(escapeJson(f.ruleId)).append("\",")
                    append("\"severity\":\"").append(escapeJson(f.severity)).append("\",")
                    append("\"file\":\"").append(escapeJson(f.file)).append("\",")
                    append("\"line\":").append(f.line).append(",")
                    append("\"message\":\"").append(escapeJson(f.message)).append("\"")
                    append("}")
                }
            },
        )
        sb.append("]}")
        return sb.toString()
    }

    /**
     * Serializes [report] to a deterministic Markdown report.
     */
    public fun toMarkdown(report: CalibrationReport): String {
        val sb = StringBuilder()
        sb.append("# LLM Judge Calibration Report\n\n")
        sb.append("- **Verdict**: ").append(if (report.calibrated) "CALIBRATED" else "NOT CALIBRATED").append("\n")
        sb.append("- **Sample size**: ").append(report.sampleSize).append("\n")
        if (report.kappa != null) {
            sb.append("- **Weighted kappa**: ").append(formatNum(report.kappa)).append("\n")
        }
        if (report.simpleAgreement != null) {
            sb.append("- **Simple agreement**: ").append(formatNum(report.simpleAgreement)).append("\n")
        }
        if (report.bias != null) {
            sb
                .append("- **Position flip rate**: ")
                .append(formatNum(report.bias.positionFlipRate))
                .append(" (")
                .append(report.bias.evaluatedPairs)
                .append(" pairs)\n")
            sb.append("- **Length correlation (r)**: ").append(formatNum(report.bias.lengthCorrelation)).append("\n")
        }
        if (report.levels.isNotEmpty() && report.confusionMatrix.isNotEmpty()) {
            sb.append("\n## Confusion Matrix (Human rows vs Judge columns)\n\n")
            sb.append("| Human \\ Judge | ").append(report.levels.joinToString(" | ")).append(" |\n")
            sb.append("| --- | ").append(report.levels.joinToString(" | ") { "---" }).append(" |\n")
            for (i in report.levels.indices) {
                sb.append("| **").append(report.levels[i]).append("** | ")
                sb.append(report.confusionMatrix[i].joinToString(" | ")).append(" |\n")
            }
        }
        sb.append("\n## Findings (").append(report.findings.size).append(")\n\n")
        if (report.findings.isEmpty()) {
            sb.append("No calibration findings.\n")
        } else {
            for (f in report.findings) {
                sb
                    .append("- `")
                    .append(f.file)
                    .append(":")
                    .append(f.line)
                    .append(": ")
                    .append(f.ruleId)
                    .append("` [")
                    .append(f.severity)
                    .append("] ")
                    .append(f.message)
                    .append("\n")
            }
        }
        return sb.toString()
    }

    private fun formatNum(value: Double): String {
        val formatted =
            String
                .format(Locale.ROOT, "%.4f", value)
                .trimEnd('0')
                .trimEnd('.')
        return if (formatted == "-0" || formatted.isEmpty()) {
            "0.0"
        } else if ('.' !in formatted) {
            "$formatted.0"
        } else {
            formatted
        }
    }

    private fun escapeJson(text: String): String =
        buildString(text.length) {
            for (ch in text) {
                when (ch) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> append(ch)
                }
            }
        }
}
