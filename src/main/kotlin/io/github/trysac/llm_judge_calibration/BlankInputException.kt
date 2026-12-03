package io.github.trysac.llm_judge_calibration

/** Maximum length of exception message. */
public const val MAX_ERROR_MESSAGE_LEN: Int = 200

/**
 * Base exception for invalid or malformed calibration inputs.
 *
 * @property code Stable machine-readable error code.
 */
public open class CalibrationException(
    public val code: String,
    message: String,
) : IllegalArgumentException(message.take(MAX_ERROR_MESSAGE_LEN))

/**
 * Thrown when a text input or required field is blank.
 */
public class BlankInputException(
    message: String = "input is blank",
) : CalibrationException("BLANK_INPUT", message)

/**
 * Thrown when an input exceeds the configured size limit.
 */
public class InputTooLargeException(
    message: String = "input exceeds maximum allowed size",
) : CalibrationException("INPUT_TOO_LARGE", message)

/**
 * Thrown when CSV or rubric syntax is invalid or missing required columns.
 */
public class InvalidFormatException(
    message: String,
) : CalibrationException("INVALID_FORMAT", message)
