package io.github.trysac.llm_judge_calibration

/** Text helpers of this library. */
public object Text {
    /** Maximum input characters accepted by text helpers. */
    public const val MAX_INPUT_CHARS: Int = 1_048_576

    /**
     * Trims surrounding whitespace and lower-cases [input].
     *
     * @throws BlankInputException when nothing is left after trimming, instead of an empty string
     * @throws InputTooLargeException when [input] exceeds [MAX_INPUT_CHARS]
     */
    public fun normalize(input: String): String {
        if (input.length > MAX_INPUT_CHARS) {
            throw InputTooLargeException("Input length exceeds $MAX_INPUT_CHARS characters")
        }
        val trimmed = input.trim()
        if (trimmed.isEmpty()) {
            throw BlankInputException()
        }
        return trimmed.lowercase()
    }
}
