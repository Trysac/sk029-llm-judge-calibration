# llm-judge-calibration

Design LLM-as-judge rubrics and calibrate them against human labels: agreement (kappa), position and length bias checks, and guidance to revise criteria.

## Install

Build using the Gradle wrapper:

```bash
./gradlew build
```

## Usage

Programmatic Kotlin usage:

```kotlin
import io.github.trysac.llm_judge_calibration.Cli

val res = Cli.run(
    listOf("agree", "--labels", "labels.csv", "--judgments", "judgments.csv", "--format", "json"),
)
println(res.stdout)
```

## Exit codes

| Code | Meaning |
| --- | --- |
| `0` | Calibrated: no error findings triggered. |
| `1` | Not calibrated: one or more calibration rules (SK029-R01 .. SK029-R06) triggered. |
| `2` | Usage error or invalid/malformed input file. |

For security details, see [docs/SECURITY.md](docs/SECURITY.md).