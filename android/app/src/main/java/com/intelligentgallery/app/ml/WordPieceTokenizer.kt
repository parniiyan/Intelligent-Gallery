package com.intelligentgallery.app.ml

import java.io.File

data class TokenizedInput(
    val inputIds: LongArray,
    val attentionMask: LongArray,
)

/**
 * Pure Kotlin WordPiece tokenizer matching Hugging Face
 * sentence-transformers/clip-ViT-B-32-multilingual-v1 (do_lower_case=false, strip_accents=null).
 */
class WordPieceTokenizer(
    private val vocab: Map<String, Int>,
    private val maxLength: Int = 128,
) {
    private val clsId = vocab["[CLS]"]?.toLong() ?: 101L
    private val sepId = vocab["[SEP]"]?.toLong() ?: 102L
    private val unkId = vocab["[UNK]"]?.toLong() ?: 100L

    fun encode(text: String): TokenizedInput {
        val basicTokens = basicTokenize(text)
        val ids = ArrayList<Long>(minOf(maxLength, basicTokens.size * 2 + 2))
        ids.add(clsId)

        val contentLimit = (maxLength - 2).coerceAtLeast(0)
        for (token in basicTokens) {
            val pieces = wordPieceTokenize(token)
            for (pieceId in pieces) {
                if (ids.size - 1 >= contentLimit) break
                ids.add(pieceId)
            }
            if (ids.size - 1 >= contentLimit) break
        }
        ids.add(sepId)

        val idArray = ids.toLongArray()
        val maskArray = LongArray(idArray.size) { 1L }
        return TokenizedInput(inputIds = idArray, attentionMask = maskArray)
    }

    private fun basicTokenize(text: String): List<String> {
        val cleaned = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val charCount = Character.charCount(cp)
            when {
                cp == 0 || cp == 0xFFFD || isControl(cp) -> Unit
                isWhitespace(cp) -> cleaned.append(' ')
                isChineseChar(cp) -> cleaned.append(' ').appendCodePoint(cp).append(' ')
                else -> cleaned.appendCodePoint(cp)
            }
            i += charCount
        }

        val out = ArrayList<String>()
        for (rawWord in cleaned.toString().trim().split(Regex("\\s+"))) {
            if (rawWord.isEmpty()) continue
            splitOnPunctuation(rawWord, out)
        }
        return out
    }

    private fun splitOnPunctuation(word: String, out: MutableList<String>) {
        val current = StringBuilder()
        var i = 0
        while (i < word.length) {
            val cp = word.codePointAt(i)
            val count = Character.charCount(cp)
            if (isPunctuation(cp)) {
                if (current.isNotEmpty()) {
                    out.add(current.toString())
                    current.setLength(0)
                }
                out.add(String(Character.toChars(cp)))
            } else {
                current.appendCodePoint(cp)
            }
            i += count
        }
        if (current.isNotEmpty()) out.add(current.toString())
    }

    private fun wordPieceTokenize(token: String): List<Long> {
        if (token.length > 200) return listOf(unkId)
        val result = ArrayList<Long>()
        var start = 0
        while (start < token.length) {
            var end = token.length
            var matchedId: Int? = null
            while (start < end) {
                val sub = if (start > 0) "##${token.substring(start, end)}" else token.substring(start, end)
                val id = vocab[sub]
                if (id != null) {
                    matchedId = id
                    break
                }
                end--
            }
            if (matchedId == null) {
                return listOf(unkId)
            }
            result.add(matchedId.toLong())
            start = end
        }
        return result
    }

    private fun isWhitespace(cp: Int): Boolean {
        return cp == ' '.code || cp == '\t'.code || cp == '\n'.code || cp == '\r'.code ||
            Character.getType(cp) == Character.SPACE_SEPARATOR.toInt()
    }

    private fun isControl(cp: Int): Boolean {
        if (cp == '\t'.code || cp == '\n'.code || cp == '\r'.code) return false
        val type = Character.getType(cp)
        return type == Character.CONTROL.toInt() || type == Character.FORMAT.toInt()
    }

    private fun isPunctuation(cp: Int): Boolean {
        if ((cp in 33..47) || (cp in 58..64) || (cp in 91..96) || (cp in 123..126)) return true
        return when (Character.getType(cp)) {
            Character.CONNECTOR_PUNCTUATION.toInt(),
            Character.DASH_PUNCTUATION.toInt(),
            Character.START_PUNCTUATION.toInt(),
            Character.END_PUNCTUATION.toInt(),
            Character.INITIAL_QUOTE_PUNCTUATION.toInt(),
            Character.FINAL_QUOTE_PUNCTUATION.toInt(),
            Character.OTHER_PUNCTUATION.toInt(),
            -> true
            else -> false
        }
    }

    private fun isChineseChar(cp: Int): Boolean {
        return (cp in 0x4E00..0x9FFF) || (cp in 0x3400..0x4DBF) ||
            (cp in 0x20000..0x2A6DF) || (cp in 0x2A700..0x2B73F) ||
            (cp in 0x2B740..0x2B81F) || (cp in 0x2B820..0x2CEAF) ||
            (cp in 0xF900..0xFAFF) || (cp in 0x2F800..0x2FA1F)
    }

    companion object {
        fun fromVocabFile(vocabFile: File, maxLength: Int = 128): WordPieceTokenizer {
            val map = HashMap<String, Int>(130_000)
            vocabFile.bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.forEachIndexed { idx, line ->
                    val token = line.trimEnd('\r', '\n')
                    if (token.isNotEmpty()) map[token] = idx
                }
            }
            return WordPieceTokenizer(vocab = map, maxLength = maxLength)
        }
    }
}
