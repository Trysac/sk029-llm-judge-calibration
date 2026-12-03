# Calibration Rules (`SK029`)

## SK029-R01 — Agreement kappa below threshold

- **What**: Weighted Cohen's kappa between human labels and LLM judge scores is below `0.60` (default).
- **Why**: Raw percent agreement is inflated by chance; low kappa means the judge does not share human decision boundaries.
- **Fix**: Inspect the confusion matrix for adjacent-level confusion, tighten ambiguous level anchors, and add few-shot calibration examples.
- **Heuristic caveat**: Kappa can be depressed even when simple agreement is high if the label distribution is heavily skewed (see `SK029-R06`).

## SK029-R02 — Position bias verdict flip rate above 10%

- **What**: More than `10%` of paired judgments (`ab` vs `ba` or `forward` vs `reverse`) change score when candidate order is swapped.
- **Why**: Uncalibrated LLM judges systematically favor the first or last option presented.
- **Fix**: Randomize candidate order, require the judge to cite evidence before scoring, and average or adjudicate swapped runs.
- **Heuristic caveat**: Requires both forward and reverse rows per `(id, criterion)` in `judgments.csv`.

## SK029-R03 — Score-length Pearson correlation above 0.30

- **What**: The absolute Pearson correlation `|r|` between judge score and response length exceeds `0.30`.
- **Why**: LLM judges frequently reward verbose, repetitive answers regardless of factual accuracy.
- **Fix**: Add an explicit conciseness constraint to the rubric and penalize padding in level anchors.
- **Heuristic caveat**: If longer responses in the gold set genuinely contain more required facts, verify whether human labels show the same correlation.

## SK029-R04 — Fewer than 30 labeled examples

- **What**: Fewer than `30` matched `(id, criterion)` examples were provided.
- **Why**: Small samples produce wide confidence intervals on Cohen's kappa and unstable bias estimates.
- **Fix**: Label at least 30 diverse examples across all rubric levels before freezing the judge prompt.
- **Heuristic caveat**: Early smoke tests may intentionally run on smaller batches during prompt drafting.

## SK029-R05 — Criterion without explicit score anchors

- **What**: A rubric criterion section defines fewer than 2 explicit score/level anchor descriptions.
- **Why**: Asking an LLM to "score from 1 to 5" without per-level descriptions yields arbitrary drift across runs.
- **Fix**: Define concrete observable behavior for each score level (for example `Level 1: ...`, `Level 3: ...`, `Level 5: ...`).
- **Heuristic caveat**: Binary pass/fail rubrics still require two anchors (`0` and `1`).

## SK029-R06 — Degenerate human label distribution

- **What**: More than `90%` of human labels fall into a single score level.
- **Why**: Near-constant reference labels make kappa unstable (the kappa paradox) and leave failure modes untested.
- **Fix**: Stratify the calibration sample to include hard negative, borderline, and strong positive examples.
- **Heuristic caveat**: Production traffic may be skewed, so build a stratified calibration set rather than uniform random sampling.
