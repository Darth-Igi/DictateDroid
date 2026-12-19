// Tooling for the model comparison in docs/modelltest. Does nothing unless the environment
// variables are set, so it is a no-op in normal test runs (JVM and device).
package io.github.darthigi.dictatedroid.text

import java.io.File
import kotlin.test.Test

class ModelBenchTest {
    private fun escape(text: String): String = text.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t")

    private fun unescape(text: String): String {
        val result = StringBuilder()
        var index = 0
        while (index < text.length) {
            val character = text[index]
            if (character == '\\' && index + 1 < text.length) {
                when (text[index + 1]) {
                    'n' -> result.append('\n')
                    't' -> result.append('\t')
                    else -> result.append(text[index + 1])
                }
                index += 2
            } else {
                result.append(character)
                index++
            }
        }
        return result.toString()
    }

    private fun mode(name: String): WritingMode = when (name) {
        "clean" -> WritingMode.CLEAN
        "calm" -> WritingMode.CALM
        "calm_du" -> WritingMode.CALM_INFORMAL
        "emoji" -> WritingMode.EMOJI
        else -> error("unknown mode $name")
    }

    /* BENCH_CASES (diktate.tsv) -> BENCH_REQUESTS: id, mode, system, user — exactly what the app sends. */
    @Test
    fun exportRequests() {
        val cases = System.getenv("BENCH_CASES") ?: return
        val out = System.getenv("BENCH_REQUESTS") ?: return
        val lines = File(cases).readLines().drop(1).filter { it.isNotBlank() }
        File(out).writeText(lines.joinToString("\n") { line ->
            val columns = line.split("\t")
            val request = Rewrite.request(mode(columns[1]), columns[2], swissSpelling = columns[0] == "c10")!!
            listOf(columns[0], columns[1], escape(request.system), escape(request.user)).joinToString("\t")
        } + "\n")
    }

    /* BENCH_OUTPUTS: model, id, transcript, raw output -> BENCH_VERDICTS: model, id, problem, final text. */
    @Test
    fun judgeOutputs() {
        val outputs = System.getenv("BENCH_OUTPUTS") ?: return
        val verdicts = System.getenv("BENCH_VERDICTS") ?: return
        File(verdicts).writeText(File(outputs).readLines().filter { it.isNotBlank() }.joinToString("\n") { line ->
            val columns = line.split("\t")
            val transcript = unescape(columns[2])
            val result = Rewrite.result(unescape(columns[3]), transcript, fallback = transcript, swissSpelling = columns[1] == "c10")
            val scores = LanguageGuesser.default.scores(unescape(columns[3]))
            listOf(columns[0], columns[1], result.problem?.name ?: "OK", escape(result.text), "%.2f".format(scores.german + scores.english), scores.words.toString()).joinToString("\t")
        } + "\n")
    }
}
