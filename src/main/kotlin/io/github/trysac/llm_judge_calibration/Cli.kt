package io.github.trysac.llm_judge_calibration

import java.io.File

/**
 * Outcome of a CLI invocation.
 *
 * @property exitCode `0` when calibrated, `1` when findings exist, `2` on usage or input format error.
 * @property stdout Standard output text.
 * @property stderr Standard error text.
 */
public data class CliResult(
    public val exitCode: Int,
    public val stdout: String,
    public val stderr: String = "",
)

/**
 * Command-line interface for `llm-judge-calibration` (`judge-calibration`).
 */
public object Cli {
    /**
     * Executes the CLI with [args] and returns a deterministic [CliResult] without exiting the JVM.
     */
    public fun run(args: List<String>): CliResult {
        if (args.isEmpty() || args.first() in setOf("-h", "--help", "help")) {
            return CliResult(exitCode = if (args.isEmpty()) 2 else 0, stdout = usageText())
        }
        return try {
            val command = args.first()
            val rest = args.drop(1)
            when (command) {
                "agree" -> {
                    AgreeCommand.execute(rest)
                }

                "bias" -> {
                    BiasCommand.execute(rest)
                }

                "check-rubric" -> {
                    RubricCommand.execute(rest)
                }

                else -> {
                    CliResult(
                        exitCode = 2,
                        stdout = "",
                        stderr = "Unknown command '$command'\n" + usageText(),
                    )
                }
            }
        } catch (e: CalibrationException) {
            CliResult(exitCode = 2, stdout = "", stderr = "Error [${e.code}]: ${e.message}\n")
        }
    }

    internal fun parseFormat(raw: String): OutputFormat =
        when (raw.lowercase()) {
            "json" -> OutputFormat.JSON
            "md", "markdown" -> OutputFormat.MD
            else -> throw InvalidFormatException("Unsupported --format '$raw' (use json or md)")
        }

    internal fun readFileContent(path: String): String {
        val file = File(path)
        if (!file.exists() || !file.isFile) {
            throw InvalidFormatException("File not found: $path")
        }
        if (file.length() > Parsers.MAX_FILE_CHARS.toLong() * 2L) {
            throw InputTooLargeException("File exceeds maximum size: $path")
        }
        return file.readText(Charsets.UTF_8)
    }

    private fun usageText(): String =
        """
        Usage:
          judge-calibration agree --labels <labels.csv> --judgments <judgments.csv>
            [--weights quadratic|linear] [--threshold 0.6] [--format json|md]
          judge-calibration bias --judgments <judgments.csv> [--pairs] [--format json|md]
          judge-calibration check-rubric --rubric <rubric.md> [--format json|md]
        """.trimIndent()
}

internal object AgreeCommand {
    private data class Options(
        var labelsPath: String? = null,
        var judgmentsPath: String? = null,
        var weights: KappaWeights = KappaWeights.QUADRATIC,
        var threshold: Double = CalibrationEngine.DEFAULT_KAPPA_THRESHOLD,
        var format: OutputFormat = OutputFormat.JSON,
    )

    private fun parseWeights(raw: String): KappaWeights =
        when (raw.lowercase()) {
            "quadratic" -> KappaWeights.QUADRATIC
            "linear" -> KappaWeights.LINEAR
            "none", "unweighted" -> KappaWeights.NONE
            else -> throw InvalidFormatException("Unsupported --weights '$raw' (use quadratic or linear)")
        }

    private fun parseOption(
        flag: String,
        nextVal: () -> String,
        opts: Options,
    ) {
        when (flag) {
            "--labels" -> {
                opts.labelsPath = nextVal()
            }

            "--judgments" -> {
                opts.judgmentsPath = nextVal()
            }

            "--weights" -> {
                opts.weights = parseWeights(nextVal())
            }

            "--threshold" -> {
                val raw = nextVal()
                opts.threshold =
                    raw.toDoubleOrNull() ?: throw InvalidFormatException("Invalid numeric --threshold '$raw'")
            }

            "--format" -> {
                opts.format = Cli.parseFormat(nextVal())
            }

            else -> {
                throw InvalidFormatException("Unknown option '$flag' for agree")
            }
        }
    }

    private fun parseArgs(args: List<String>): Options {
        val opts = Options()
        var i = 0
        while (i < args.size) {
            val flag = args[i]
            parseOption(
                flag,
                { args.getOrNull(++i) ?: throw InvalidFormatException("Missing value for $flag") },
                opts,
            )
            i += 1
        }
        return opts
    }

    fun execute(args: List<String>): CliResult {
        val opts = parseArgs(args)
        val lblPath = opts.labelsPath ?: throw InvalidFormatException("--labels is required for agree")
        val jdgPath = opts.judgmentsPath ?: throw InvalidFormatException("--judgments is required for agree")
        val labels = Parsers.parseLabelsCsv(Cli.readFileContent(lblPath), File(lblPath).name)
        val judgments = Parsers.parseJudgmentsCsv(Cli.readFileContent(jdgPath), File(jdgPath).name)
        val report =
            CalibrationEngine.evaluateAgreement(
                AgreementRequest(
                    labels = labels,
                    judgments = judgments,
                    weights = opts.weights,
                    kappaThreshold = opts.threshold,
                    labelsFile = File(lblPath).name,
                    judgmentsFile = File(jdgPath).name,
                ),
            )
        val rendered = ReportFormatter.format(report, opts.format)
        return CliResult(exitCode = if (report.calibrated) 0 else 1, stdout = rendered)
    }
}

internal object BiasCommand {
    private data class Options(
        var judgmentsPath: String? = null,
        var requirePairs: Boolean = false,
        var format: OutputFormat = OutputFormat.JSON,
    )

    private fun parseArgs(args: List<String>): Options {
        val opts = Options()
        var i = 0
        while (i < args.size) {
            val flag = args[i]
            val missingVal = i + 1 >= args.size
            if (flag in setOf("--judgments", "--format") && missingVal) {
                throw InvalidFormatException("Missing value for $flag")
            }
            when (flag) {
                "--judgments" -> opts.judgmentsPath = args[++i]
                "--pairs" -> opts.requirePairs = true
                "--format" -> opts.format = Cli.parseFormat(args[++i])
                else -> throw InvalidFormatException("Unknown option '$flag' for bias")
            }
            i += 1
        }
        return opts
    }

    fun execute(args: List<String>): CliResult {
        val opts = parseArgs(args)
        val jdgPath = opts.judgmentsPath ?: throw InvalidFormatException("--judgments is required for bias")
        val judgments = Parsers.parseJudgmentsCsv(Cli.readFileContent(jdgPath), File(jdgPath).name)
        val report =
            CalibrationEngine.evaluateBias(
                judgments = judgments,
                requirePairs = opts.requirePairs,
                judgmentsFile = File(jdgPath).name,
            )
        val rendered = ReportFormatter.format(report, opts.format)
        return CliResult(exitCode = if (report.calibrated) 0 else 1, stdout = rendered)
    }
}

internal object RubricCommand {
    private data class Options(
        var rubricPath: String? = null,
        var format: OutputFormat = OutputFormat.JSON,
    )

    private fun parseArgs(args: List<String>): Options {
        val opts = Options()
        var i = 0
        while (i < args.size) {
            val flag = args[i]
            if (i + 1 >= args.size && (flag == "--rubric" || flag == "--format")) {
                throw InvalidFormatException("Missing value for $flag")
            }
            when (flag) {
                "--rubric" -> opts.rubricPath = args[++i]
                "--format" -> opts.format = Cli.parseFormat(args[++i])
                else -> throw InvalidFormatException("Unknown option '$flag' for check-rubric")
            }
            i += 1
        }
        return opts
    }

    fun execute(args: List<String>): CliResult {
        val opts = parseArgs(args)
        val rPath = opts.rubricPath ?: throw InvalidFormatException("--rubric is required for check-rubric")
        val report = CalibrationEngine.checkRubric(Cli.readFileContent(rPath), File(rPath).name)
        val rendered = ReportFormatter.format(report, opts.format)
        return CliResult(exitCode = if (report.calibrated) 0 else 1, stdout = rendered)
    }
}
