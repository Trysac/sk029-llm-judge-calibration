# Offline deterministic calibration engine with weighted Cohen's kappa and POSIX awk Lite companion

Status: accepted (generated, pending human review)

## Context

Evaluation teams need to verify that LLM-as-judge scores align with human annotations and do not suffer from position or length bias, without invoking external models, reading environment variables, or making network requests.

## Decision

Implement a zero-dependency Kotlin library and CLI (`Cli`, `CalibrationEngine`, `Parsers`, `ReportFormatter`) that computes unweighted, linear, and quadratic weighted Cohen's kappa, pairwise order flip rates, Pearson score-length correlation, and rubric anchor checks (`SK029-R01` .. `SK029-R06`), paired with a zero-build POSIX awk script in `skill/llm-judge-calibration/scripts/agree.awk`.

## Consequences

The CLI and Lite skill run deterministically offline with byte-identical JSON and Markdown output, full test coverage across all six rules, and strict input size bounds.
