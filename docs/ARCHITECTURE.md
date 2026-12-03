# Architecture

`llm-judge-calibration` is organized into four pure, deterministic Kotlin modules in package `io.github.trysac.llm_judge_calibration`:

1. `Models.kt`: Immutable value classes for `LabelRecord`, `JudgmentRecord`, `Finding`, `BiasMetrics`, and `CalibrationReport`.
2. `Parsers.kt`: Bounded, zero-dependency CSVparser enforcing `MAX_FILE_CHARS` and `MAX_CSV_ROWS` and raising typed `CalibrationException` subclasses on malformed input.
3. `CalibrationEngine.kt`: Pure statistical routines for quadratic/linear/unweighted Cohen's kappa, paired position-swap flip rate, Pearson score-length correlation, and Markdown rubric anchor inspection (`SK029-R01` .. `SK029-R06`).
4. `ReportFormatter.kt` and `Cli.kt`: Deterministic JSON and Markdown rendering with stable sorting of findings and exit codes `0`, `1`, and `2`.
