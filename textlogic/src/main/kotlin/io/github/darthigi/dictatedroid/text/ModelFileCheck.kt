package io.github.darthigi.dictatedroid.text

/**
 * Judges a picked language-model file by name, size and checksum against the models the app knows. A
 * file named like the recommended one (or exactly its size) but with another checksum is a damaged or
 * incomplete download — not another model, and not a phone that computes wrongly.
 */
object ModelFileCheck {

    data class KnownModel(val checksum: String, val fileName: String, val bytes: Long, val label: String)

    sealed class Verdict {
        data class Ok(val model: KnownModel) : Verdict()
        /** smaller than the published file: the download stopped early */
        data class Incomplete(val bytes: Long, val model: KnownModel) : Verdict()
        /** the published name or size, other contents */
        data class Damaged(val model: KnownModel) : Verdict()
        object Unknown : Verdict()
    }

    fun judge(name: String, bytes: Long?, checksum: String?, known: List<KnownModel>): Verdict {
        known.firstOrNull { it.checksum.equals(checksum, ignoreCase = true) }?.let { return Verdict.Ok(it) }
        val normalized: String = normalize(name)
        val byName: KnownModel? = known.firstOrNull { normalize(it.fileName) == normalized }
        if (byName != null) {
            if (bytes != null && bytes < byName.bytes) return Verdict.Incomplete(bytes, byName)
            return if (checksum == null) Verdict.Unknown else Verdict.Damaged(byName)
        }
        val bySize: KnownModel? = known.firstOrNull { bytes != null && it.bytes == bytes }
        if (bySize != null && checksum != null) return Verdict.Damaged(bySize)
        return Verdict.Unknown
    }

    /* "Gemma-3-4b-it-Q4_K_M (1).GGUF" and "gemma-3-4b-it-Q4_K_M-1.gguf" (copies a browser numbers) → the plain name */
    private fun normalize(name: String): String =
        name.trim().lowercase().replace(Regex("""\s*\(\d+\)(?=\.[a-z0-9]+$|$)"""), "").replace(Regex("""-\d+(?=\.gguf$)"""), "")
}
