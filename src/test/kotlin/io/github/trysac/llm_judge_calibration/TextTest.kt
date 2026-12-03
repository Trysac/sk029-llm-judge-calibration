package io.github.trysac.llm_judge_calibration

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import java.io.File
import java.nio.file.Path

/** Tests of the public API and all SK029 calibration rules. */
class TextTest {
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = ["'  Hello World '|hello world", "ABC|abc", "'\tx\n'|x"])
    fun trimsAndLowercases(
        input: String,
        want: String,
    ) {
        assertEquals(want, Text.normalize(input))
    }

    @ParameterizedTest
    @ValueSource(strings = ["", "   ", "\t\n"])
    fun rejectsBlankInput(input: String) {
        val error = assertThrows<BlankInputException> { Text.normalize(input) }
        assertEquals("input is blank", error.message)
        assertEquals("BLANK_INPUT", error.code)
    }

    @Test
    fun rejectsOversizedTextInput() {
        val huge = "a".repeat(Text.MAX_INPUT_CHARS + 1)
        val error = assertThrows<InputTooLargeException> { Text.normalize(huge) }
        assertEquals("INPUT_TOO_LARGE", error.code)
    }

    private fun fixtureText(name: String): String =
        requireNotNull(javaClass.getResourceAsStream("/fixtures/$name")) { "Missing fixture $name" }
            .bufferedReader()
            .readText()

    @Test
    fun case1PerfectAgreementGivesKappaOneAndPassesAllRules() {
        val labels = Parsers.parseLabelsCsv(fixtureText("calibrated_labels.csv"))
        val judgments = Parsers.parseJudgmentsCsv(fixtureText("calibrated_judgments.csv"))
        val report = CalibrationEngine.evaluateAgreement(labels, judgments, KappaWeights.QUADRATIC)
        assertEquals(1.0, report.kappa)
        assertEquals(1.0, report.simpleAgreement)
        assertTrue(report.calibrated)
        assertTrue(report.findings.isEmpty())
    }

    @Test
    fun case2RandomAgreementGivesKappaNearZeroAndTriggersR01() {
        val labels = Parsers.parseLabelsCsv(fixtureText("calibrated_labels.csv"))
        val judgments = Parsers.parseJudgmentsCsv(fixtureText("random_judgments.csv"))
        val report = CalibrationEngine.evaluateAgreement(labels, judgments, KappaWeights.LINEAR)
        assertFalse(report.calibrated)
        assertTrue(report.kappa!! < 0.25)
        assertTrue(report.findings.any { it.ruleId == "SK029-R01" })
    }

    @Test
    fun case3PositionFlipRate25PercentTriggersR02() {
        val judgments = Parsers.parseJudgmentsCsv(fixtureText("position_bias_judgments.csv"))
        val report = CalibrationEngine.evaluateBias(judgments, requirePairs = true)
        assertEquals(0.25, report.bias?.positionFlipRate)
        assertEquals(4, report.bias?.evaluatedPairs)
        assertFalse(report.calibrated)
        assertTrue(report.findings.any { it.ruleId == "SK029-R02" })
    }

    @Test
    fun case4ScoreCorrelatedWithLengthTriggersR03() {
        val judgments = Parsers.parseJudgmentsCsv(fixtureText("length_bias_judgments.csv"))
        val report = CalibrationEngine.evaluateBias(judgments, requirePairs = false)
        assertTrue(report.bias!!.lengthCorrelation > 0.9)
        assertFalse(report.calibrated)
        assertTrue(report.findings.any { it.ruleId == "SK029-R03" })
    }

    @Test
    fun case5TwelveExamplesTriggerR04() {
        val labels = Parsers.parseLabelsCsv(fixtureText("small_12_labels.csv"))
        val judgments = Parsers.parseJudgmentsCsv(fixtureText("small_12_judgments.csv"))
        val report = CalibrationEngine.evaluateAgreement(labels, judgments)
        assertEquals(12, report.sampleSize)
        assertFalse(report.calibrated)
        assertTrue(report.findings.any { it.ruleId == "SK029-R04" })
    }

    @Test
    fun case6RubricAnchorsPositiveAndNegativeR05() {
        val good = CalibrationEngine.checkRubric(fixtureText("rubric_good.md"))
        assertTrue(good.calibrated)
        assertTrue(good.findings.isEmpty())

        val bad = CalibrationEngine.checkRubric(fixtureText("rubric_bad.md"))
        assertFalse(bad.calibrated)
        assertTrue(bad.findings.any { it.ruleId == "SK029-R05" })

        val noSectionBad = CalibrationEngine.checkRubric("Just a plain text prompt without levels.")
        assertFalse(noSectionBad.calibrated)
        assertTrue(noSectionBad.findings.any { it.ruleId == "SK029-R05" })
    }

    @Test
    fun case7DegenerateLabelsTriggerR06() {
        val labels = Parsers.parseLabelsCsv(fixtureText("degenerate_labels.csv"))
        val judgments = Parsers.parseJudgmentsCsv(fixtureText("calibrated_judgments.csv"))
        val report = CalibrationEngine.evaluateAgreement(labels, judgments)
        assertFalse(report.calibrated)
        assertTrue(report.findings.any { it.ruleId == "SK029-R06" })
    }

    @Test
    fun case8MissingIdInCsvReturnsExitCode2(
        @TempDir tempDir: Path,
    ) {
        val badLabels = tempDir.resolve("missing_id.csv").toFile()
        badLabels.writeText(fixtureText("missing_id.csv"))
        val goodJudgments = tempDir.resolve("calibrated_judgments.csv").toFile()
        goodJudgments.writeText(fixtureText("calibrated_judgments.csv"))

        val res =
            Cli.run(
                listOf(
                    "agree",
                    "--labels",
                    badLabels.absolutePath,
                    "--judgments",
                    goodJudgments.absolutePath,
                ),
            )
        assertEquals(2, res.exitCode)
        assertTrue(res.stderr.contains("missing id"))
    }

    private data class FixtureFiles(
        val labelsFile: File,
        val judgmentsFile: File,
        val rubricGood: File,
        val rubricBad: File,
    )

    private fun prepareFixtures(tempDir: Path): FixtureFiles {
        val labelsFile = tempDir.resolve("labels.csv").toFile()
        labelsFile.writeText(fixtureText("calibrated_labels.csv"))
        val judgmentsFile = tempDir.resolve("judgments.csv").toFile()
        judgmentsFile.writeText(fixtureText("calibrated_judgments.csv"))
        val rubricGood = tempDir.resolve("rubric_good.md").toFile()
        rubricGood.writeText(fixtureText("rubric_good.md"))
        val rubricBad = tempDir.resolve("rubric_bad.md").toFile()
        rubricBad.writeText(fixtureText("rubric_bad.md"))
        return FixtureFiles(labelsFile, judgmentsFile, rubricGood, rubricBad)
    }

    @Test
    fun cliEndToEndAgreementByteIdenticalAcrossRuns(
        @TempDir tempDir: Path,
    ) {
        val fixtures = prepareFixtures(tempDir)
        val lbl = fixtures.labelsFile
        val jdg = fixtures.judgmentsFile
        val cmd =
            listOf(
                "agree",
                "--labels",
                lbl.absolutePath,
                "--judgments",
                jdg.absolutePath,
                "--weights",
                "quadratic",
                "--format",
                "json",
            )
        val run1 = Cli.run(cmd)
        val run2 = Cli.run(cmd)
        assertEquals(0, run1.exitCode)
        assertEquals(run1.stdout, run2.stdout)
        assertTrue(run1.stdout.contains("\"kappa\":1.0"))

        val mdRun =
            Cli.run(
                listOf("agree", "--labels", lbl.absolutePath, "--judgments", jdg.absolutePath, "--format", "md"),
            )
        assertEquals(0, mdRun.exitCode)
        assertTrue(mdRun.stdout.contains("# LLM Judge Calibration Report"))
    }

    @Test
    fun cliEndToEndBiasAndRubric(
        @TempDir tempDir: Path,
    ) {
        val fixtures = prepareFixtures(tempDir)
        val jdg = fixtures.judgmentsFile
        val rubricGood = fixtures.rubricGood
        val rubricBad = fixtures.rubricBad
        val biasRun = Cli.run(listOf("bias", "--judgments", jdg.absolutePath, "--pairs", "--format", "json"))
        assertEquals(0, biasRun.exitCode)

        val rubricOkRun = Cli.run(listOf("check-rubric", "--rubric", rubricGood.absolutePath, "--format", "md"))
        assertEquals(0, rubricOkRun.exitCode)

        val rubricFailRun = Cli.run(listOf("check-rubric", "--rubric", rubricBad.absolutePath, "--format", "md"))
        assertEquals(1, rubricFailRun.exitCode)
        assertTrue(rubricFailRun.stdout.contains("SK029-R05"))
    }

    @Test
    fun cliUsageAndValidationErrorsReturnExitCode2(
        @TempDir tempDir: Path,
    ) {
        assertEquals(2, Cli.run(emptyList()).exitCode)
        assertEquals(0, Cli.run(listOf("--help")).exitCode)
        assertEquals(2, Cli.run(listOf("unknown-cmd")).exitCode)
        assertEquals(2, Cli.run(listOf("agree")).exitCode)
        assertEquals(2, Cli.run(listOf("bias")).exitCode)
        assertEquals(2, Cli.run(listOf("check-rubric")).exitCode)

        val missingFile = tempDir.resolve("does_not_exist.csv").toFile().absolutePath
        assertEquals(2, Cli.run(listOf("bias", "--judgments", missingFile)).exitCode)
    }

    @Test
    fun parserRejectsMalformedHeadersAndRows() {
        assertThrows<InvalidFormatException> {
            Parsers.parseLabelsCsv("wrong,headers,only\n1,2,3")
        }
        assertThrows<InvalidFormatException> {
            Parsers.parseJudgmentsCsv("wrong,headers,only\n1,2,3")
        }
        assertThrows<InvalidFormatException> {
            Parsers.parseLabelsCsv("id,criterion,label\nex1,acc,not_an_int")
        }
        assertThrows<InvalidFormatException> {
            Parsers.parseJudgmentsCsv("id,criterion,score,order,length\nex1,acc,3,ab,not_an_int")
        }
    }
}
