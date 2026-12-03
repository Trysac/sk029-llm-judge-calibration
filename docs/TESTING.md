# Testing

## Coverage

- `TextPropertiesTest.kt`: Property-based testing for text normalization idempotence and statistical invariants (kappa, correlation).
- `TextTest.kt`: End-to-end tests for rules SK029-R01 (Kappa), SK029-R02 (Position Bias), SK029-R03 (Length Bias), SK029-R04 (Sample Size), SK029-R05 (Rubric Anchors), and SK029-R06 (Distribution).

## Execution

Tests are executed via standard Gradle:

```bash
./gradlew test
```