# Project record

## Objective

Design LLM-as-judge rubrics and calibrate them against human labels: agreement (kappa), position and length bias checks, and guidance to revise criteria.

## Scope

- Implementing calibration rules SK029-R01 through SK029-R06.
- Statistical metrics: Weighted Cohen's kappa, Position Flip Rate, Length Correlation.
- Input parsing: `labels.csv` and `judgments.csv`.
- Output formatting: JSON and Markdown.

## Out of scope

- Executing the LLM judge itself.
- Human annotation interface.
- Specific domain-regulated rubrics.

## Effort metrics

| Metric | Value |
|---|---|
| Tokens (input / output) | 3006543 / 73726 |
| Hours (human) | pending measurement |
| Cost (USD) | 1.5778 |

## Factory run sk029 (measured from API usage)

| Date (UTC) | Phase | Model | Batch | Input | Output | Cache write | Cache read | Cost (USD) |
|---|---|---|---|---|---|---|---|---|
| 2026-12-03 | generation | google/gemini-4-argon | yes | 8005 | 28821 | 0 | 0 | 0.6084 |
| 2026-12-03 | fix-1 | google/gemini-3.8-flash | no | 135402 | 3182 | 0 | 485512 | 0.1499 |
| 2026-12-03 | fix-2 | google/gemini-3.8-flash | no | 165604 | 14213 | 0 | 686148 | 0.2290 |
| 2026-12-03 | fix-3 | google/gemini-3.8-flash | no | 164496 | 2434 | 0 | 555888 | 0.1742 |
| 2026-12-03 | fix-4 | google/gemini-3.8-flash | no | 384992 | 24182 | 0 | 397529 | 0.4092 |
| 2026-12-03 | docs | google/gemini-3.1-flash-lite | no | 22967 | 894 | 0 | 0 | 0.0071 |

Total: $1.5778. Prices: vertex line, as measured by its adapter. Providers serve the current version of each model id, so the date tells which version answered; versions, launch stages and price sources per line are in the factory's model register (docs/MODELS.md).
