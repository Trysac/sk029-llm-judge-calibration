---
name: llm-judge-calibration
description: "Design LLM-as-judge rubrics and calibrate them against human labels: agreement (kappa), position and length bias checks, and guidance to revise criteria."
metadata:
  version: "1.0.0"
---

# LLM Judge Calibration (Lite)

Use this skill when designing an LLM-as-judge rubric or verifying whether judge scores match human annotations before trusting automated evaluations.

## When to activate

- "Design a rubric for an LLM judge"
- "Does my judge agree with human labels?"
- "Check position or length bias in judge outputs"
- "Compute Cohen's kappa between judge and human raters"

## When NOT to use

- No human labels yet: collect a labeled sample first; agreement cannot be computed without one.
- Building the golden case set and regression comparison: use skill-evals.
- Evaluating tool-call trajectories deterministically: use agent-trajectory-evals, which needs no judge.
- Running the judge model: the skill computes agreement from exported labels and never calls a provider.
- Choosing a model or cutting judge cost: use llm-finops.

## Agent workflow

1. Define the evaluation task and write rubric criteria with explicit anchors per score level (see `references/rubric-guide.md`).
2. Collect at least 30 human-labeled examples in `labels.csv` (`id,criterion,label`).
3. Run the judge and record `judgments.csv` (`id,criterion,score,order,length`).
4. Run the zero-build POSIX awk script `scripts/agree.awk` to compute simple agreement, Cohen's kappa, sample size checks, and label distribution checks.
5. Inspect disagreements, rewrite ambiguous anchors, and repeat until kappa reaches `>= 0.60`.

## Running the Lite script without compiling

```sh
awk -f skill/llm-judge-calibration/scripts/agree.awk labels.csv judgments.csv
```

Exit codes:
- `0`: Calibrated (`kappa >= 0.60`, at least 30 examples, non-degenerate labels).
- `1`: One or more calibration findings (`SK029-R01`, `SK029-R04`, `SK029-R06`).
- `2`: Usage or CSV format error.
