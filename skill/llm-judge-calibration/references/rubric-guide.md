# Rubric Design & Calibration Checklist

## 1. Per-level anchor checklist (`SK029-R05`)

- Split multi-dimensional prompts into single-criterion rubrics (for example separate *Factuality* from *Tone*).
- Prefer 3-point (`1, 2, 3`) or 5-point (`1..5`) integer scales with explicit observable criteria at every level.
- Avoid vague adjectives (`good`, `reasonable`, `adequate`); state what must be present or absent in the response.

## 2. Dataset stratification checklist (`SK029-R04`, `SK029-R06`)

- Include at least 30 human-labeled examples (`labels.csv`).
- Ensure no single score level exceeds 90% of the calibration dataset.
- Include adversarial neighbors: long but wrong answers, short but complete answers, and borderline middle-score cases.

## 3. Agreement & revision loop (`SK029-R01`)

- Target Cohen's kappa `>= 0.60` (`>= 0.75` for high-stakes release gates).
- When the judge over-scores verbose outputs, add an explicit length-neutral anchor.
- Freeze the rubric version string alongside the calibration report.
