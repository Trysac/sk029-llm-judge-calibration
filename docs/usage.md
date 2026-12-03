# CLI Usage (`judge-calibration`)

`llm-judge-calibration` provides three deterministic offline subcommands that inspect CSV evaluation files and Markdown rubrics without network access or model execution.

## Commands

### `agree`

Computes simple agreement, weighted Cohen's kappa, the confusion matrix, dataset health checks (`SK029-R01`, `SK029-R04`, `SK029-R06`), and bias checks (`SK029-R02`, `SK029-R03`) when order/length columns exist.

```text
judge-calibration agree --labels <labels.csv> --judgments <judgments.csv> [--weights quadratic|linear] [--threshold 0.6] [--format json|md]
```

### `bias`

Evaluates position swap verdict flip rate (`SK029-R02`) and score-length Pearson correlation (`SK029-R03`).

```text
judge-calibration bias --judgments <judgments.csv> [--pairs] [--format json|md]
```

### `check-rubric`

Validates that every criterion section in a rubric file contains explicit score anchors (`SK029-R05`).

```text
judge-calibration check-rubric --rubric <rubric.md> [--format json|md]
```

## Input schemas

- `labels.csv`: `id,criterion,label` where `label` is an integer ordinal score.
- `judgments.csv`: `id,criterion,score,order,length` where `score` is an integer ordinal score, `order` is optional (`ab`/`ba` or `forward`/`reverse`), and `length` is optional response length.

## Exit codes

- `0`: Calibrated (no findings).
- `1`: Calibration or rubric findings detected.
- `2`: Usage error, missing file, or invalid CSV/rubric syntax.
