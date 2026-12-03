# Security notes

## Threat model

- Defended: Malformed CSV input is caught by custom parsers, preventing buffer overflows (enforced by `MAX_FILE_CHARS` and `MAX_CSV_ROWS`). 
- Defended: Integer parsing errors are handled, preventing invalid state crashes.
- Not defended: The library assumes that the provided CSV content files (labels/judgments) come from trusted internal sources, as it reads the entire file content into memory. Memory exhaustion is mitigated by `Parsers.MAX_FILE_CHARS`.
- Not defended: The library does not sanitize output formatting. Callers must handle potentially large report outputs if processing massive inputs.