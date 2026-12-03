package io.github.trysac.llm_judge_calibration

/**
 * Deterministic parsers for `labels.csv`, `judgments.csv`, and rubric files.
 */
public object Parsers {
    /** Maximum file size in characters (2 MiB of BMP characters). */
    public const val MAX_FILE_CHARS: Int = 2_097_152

    /** Maximum rows allowed in a single CSV input. */
    public const val MAX_CSV_ROWS: Int = 50_000

    /**
     * Parses `labels.csv` content with columns `id,criterion,label` (or Spanish equivalents).
     *
     * @throws CalibrationException when headers are invalid, fields are missing, or scores are not integers.
     */
    public fun parseLabelsCsv(
        content: String,
        sourceName: String = "labels.csv",
    ): List<LabelRecord> = LabelCsvParser.parse(content, sourceName)

    /**
     * Parses `judgments.csv` content with columns `id,criterion,score[,order[,length]]`.
     *
     * @throws CalibrationException when headers are invalid, fields are missing, or numbers are malformed.
     */
    public fun parseJudgmentsCsv(
        content: String,
        sourceName: String = "judgments.csv",
    ): List<JudgmentRecord> = JudgmentCsvParser.parse(content, sourceName)
}

internal object CsvCommons {
    fun checkSize(
        content: String,
        sourceName: String,
    ) {
        if (content.length > Parsers.MAX_FILE_CHARS) {
            throw InputTooLargeException("$sourceName exceeds maximum size of ${Parsers.MAX_FILE_CHARS} characters")
        }
        if (content.isBlank()) {
            throw BlankInputException("$sourceName is empty or blank")
        }
    }

    fun checkRowCount(
        lines: List<String>,
        sourceName: String,
    ) {
        if (lines.size > Parsers.MAX_CSV_ROWS) {
            throw InputTooLargeException("$sourceName exceeds ${Parsers.MAX_CSV_ROWS} rows")
        }
    }

    fun validateStringField(
        value: String,
        errorMsg: String,
    ): String {
        if (value.isEmpty()) throw InvalidFormatException(errorMsg)
        return value
    }

    fun validateIntField(
        raw: String,
        errorMsg: String,
    ): Int = raw.toIntOrNull() ?: throw InvalidFormatException(errorMsg)

    fun splitCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> {
                    inQuotes = !inQuotes
                }

                ch == ',' && !inQuotes -> {
                    result.add(current.toString())
                    current.setLength(0)
                }

                else -> {
                    current.append(ch)
                }
            }
        }
        result.add(current.toString())
        return result
    }
}

internal object LabelCsvParser {
    private fun buildHeaderMap(
        cols: List<String>,
        sourceName: String,
    ): Map<String, Int> {
        val normalized = cols.map { it.trim().lowercase() }
        val idIdx = normalized.indexOfFirst { it in setOf("id", "example_id", "item_id") }
        val critIdx = normalized.indexOfFirst { it in setOf("criterion", "criterio", "metric") }
        val labelIdx =
            normalized.indexOfFirst {
                it in setOf("label", "human_label", "etiqueta", "etiqueta_humana", "score")
            }
        if (idIdx < 0 || critIdx < 0 || labelIdx < 0) {
            throw InvalidFormatException("$sourceName:1: header must include id, criterion, and label columns")
        }
        return mapOf("id" to idIdx, "criterion" to critIdx, "label" to labelIdx)
    }

    private fun parseRow(
        cols: List<String>,
        headerMap: Map<String, Int>,
        sourceName: String,
        lineNo: Int,
    ): LabelRecord {
        val idIdx = headerMap["id"] ?: 0
        val critIdx = headerMap["criterion"] ?: 1
        val scoreIdx = headerMap["label"] ?: 2
        if (cols.size <= maxOf(idIdx, critIdx, scoreIdx)) {
            throw InvalidFormatException("$sourceName:$lineNo: row has too few columns")
        }
        val id = CsvCommons.validateStringField(cols[idIdx].trim(), "$sourceName:$lineNo: missing id")
        val criterion =
            CsvCommons.validateStringField(cols[critIdx].trim(), "$sourceName:$lineNo: missing criterion for id '$id'")
        val score =
            CsvCommons.validateIntField(
                cols[scoreIdx].trim(),
                "$sourceName:$lineNo: non-integer label '${cols[scoreIdx].trim()}'",
            )
        return LabelRecord(id = id, criterion = criterion, humanScore = score, line = lineNo)
    }

    fun parse(
        content: String,
        sourceName: String,
    ): List<LabelRecord> {
        CsvCommons.checkSize(content, sourceName)
        val lines = content.lines()
        CsvCommons.checkRowCount(lines, sourceName)
        val meaningfulLines =
            lines
                .withIndex()
                .map { it.index + 1 to it.value.trim() }
                .filter { it.second.isNotEmpty() && !it.second.startsWith("#") }

        if (meaningfulLines.isEmpty()) {
            throw InvalidFormatException("$sourceName: contains no data rows")
        }

        val headerCols = CsvCommons.splitCsvLine(meaningfulLines.first().second)
        val headerMap = buildHeaderMap(headerCols, sourceName)
        val records =
            meaningfulLines.drop(1).map { (lineNo, lineText) ->
                val cols = CsvCommons.splitCsvLine(lineText)
                parseRow(cols, headerMap, sourceName, lineNo)
            }

        if (records.isEmpty()) {
            throw InvalidFormatException("$sourceName: contains no data rows")
        }
        return records
    }
}

internal object JudgmentCsvParser {
    private fun buildHeaderMap(
        cols: List<String>,
        sourceName: String,
    ): Map<String, Int> {
        val normalized = cols.map { it.trim().lowercase() }
        val idIdx = normalized.indexOfFirst { it in setOf("id", "example_id", "item_id") }
        val critIdx = normalized.indexOfFirst { it in setOf("criterion", "criterio", "metric") }
        val scoreIdx = normalized.indexOfFirst { it in setOf("score", "puntaje", "judge_score", "verdict") }
        if (idIdx < 0 || critIdx < 0 || scoreIdx < 0) {
            throw InvalidFormatException("$sourceName:1: header must include id, criterion, and score columns")
        }
        val result = mutableMapOf("id" to idIdx, "criterion" to critIdx, "score" to scoreIdx)
        val orderIdx = normalized.indexOfFirst { it in setOf("order", "orden", "position") }
        if (orderIdx >= 0) result["order"] = orderIdx
        val lengthIdx = normalized.indexOfFirst { it in setOf("length", "longitud", "chars", "tokens") }
        if (lengthIdx >= 0) result["length"] = lengthIdx
        return result
    }

    private fun parseOrder(
        cols: List<String>,
        orderIdx: Int?,
    ): String =
        if (orderIdx != null && orderIdx < cols.size && cols[orderIdx].trim().isNotEmpty()) {
            cols[orderIdx].trim().lowercase()
        } else {
            "default"
        }

    private fun parseLength(
        cols: List<String>,
        lengthIdx: Int?,
        sourceName: String,
        lineNo: Int,
    ): Int? {
        if (lengthIdx == null || lengthIdx >= cols.size || cols[lengthIdx].trim().isEmpty()) {
            return null
        }
        return cols[lengthIdx].trim().toIntOrNull()
            ?: throw InvalidFormatException("$sourceName:$lineNo: non-integer length '${cols[lengthIdx]}'")
    }

    private fun parseRow(
        cols: List<String>,
        headerMap: Map<String, Int>,
        sourceName: String,
        lineNo: Int,
    ): JudgmentRecord {
        val idIdx = headerMap["id"] ?: 0
        val critIdx = headerMap["criterion"] ?: 1
        val scoreIdx = headerMap["score"] ?: 2
        if (cols.size <= maxOf(idIdx, critIdx, scoreIdx)) {
            throw InvalidFormatException("$sourceName:$lineNo: row has too few columns")
        }
        val id = CsvCommons.validateStringField(cols[idIdx].trim(), "$sourceName:$lineNo: missing id")
        val criterion =
            CsvCommons.validateStringField(cols[critIdx].trim(), "$sourceName:$lineNo: missing criterion for id '$id'")
        val score =
            CsvCommons.validateIntField(
                cols[scoreIdx].trim(),
                "$sourceName:$lineNo: non-integer score '${cols[scoreIdx].trim()}'",
            )
        val order = parseOrder(cols, headerMap["order"])
        val length = parseLength(cols, headerMap["length"], sourceName, lineNo)
        return JudgmentRecord(
            id = id,
            criterion = criterion,
            judgeScore = score,
            order = order,
            length = length,
            line = lineNo,
        )
    }

    fun parse(
        content: String,
        sourceName: String,
    ): List<JudgmentRecord> {
        CsvCommons.checkSize(content, sourceName)
        val lines = content.lines()
        CsvCommons.checkRowCount(lines, sourceName)
        val meaningfulLines =
            lines
                .withIndex()
                .map { it.index + 1 to it.value.trim() }
                .filter { it.second.isNotEmpty() && !it.second.startsWith("#") }

        if (meaningfulLines.isEmpty()) {
            throw InvalidFormatException("$sourceName: contains no data rows")
        }

        val headerCols = CsvCommons.splitCsvLine(meaningfulLines.first().second)
        val headerMap = buildHeaderMap(headerCols, sourceName)
        val records =
            meaningfulLines.drop(1).map { (lineNo, lineText) ->
                val cols = CsvCommons.splitCsvLine(lineText)
                parseRow(cols, headerMap, sourceName, lineNo)
            }

        if (records.isEmpty()) {
            throw InvalidFormatException("$sourceName: contains no data rows")
        }
        return records
    }
}
