package com.intelligentgallery.app

import com.intelligentgallery.app.ml.WordPieceTokenizer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class WordPieceTokenizerTest {

    private fun miniTokenizer(): WordPieceTokenizer {
        val vocab = mapOf(
            "[PAD]" to 0,
            "[UNK]" to 100,
            "[CLS]" to 101,
            "[SEP]" to 102,
            "mountain" to 15616,
            "lake" to 27476,
            "landscape" to 42402,
            "cup" to 24729,
            "of" to 10108,
            "coffee" to 48009,
            "on" to 10135,
            "a" to 169,
            "table" to 16565,
            "من" to 16545,
            "##ظر" to 59609,
            "##ه" to 10474,
            "دریاچه" to 69568,
            "کوه" to 49474,
            "##ستانی" to 46874,
            "ف" to 819,
            "##نج" to 41580,
            "##ان" to 10722,
            "ق" to 820,
            "##هو" to 50120,
            "روی" to 19866,
            "میز" to 72340,
            "," to 117,
        )
        return WordPieceTokenizer(vocab = vocab, maxLength = 128)
    }

    @Test
    fun tokenizesEnglishAndPersianWithSubwordsAndSpecialTokens() {
        val tok = miniTokenizer()

        val en = tok.encode("mountain lake landscape")
        assertArrayEquals(longArrayOf(101, 15616, 27476, 42402, 102), en.inputIds)
        assertArrayEquals(longArrayOf(1, 1, 1, 1, 1), en.attentionMask)

        val fa = tok.encode("منظره دریاچه کوهستانی")
        assertArrayEquals(longArrayOf(101, 16545, 59609, 10474, 69568, 49474, 46874, 102), fa.inputIds)
        assertEquals(fa.inputIds.size, fa.attentionMask.size)
    }

    @Test
    fun splitsPunctuationStripsZwnjAndUsesUnkForUnknownWords() {
        val tok = miniTokenizer()
        // Punctuation split + unknown token fallback
        val encoded = tok.encode("cup, unknownword")
        assertArrayEquals(longArrayOf(101, 24729, 117, 100, 102), encoded.inputIds)

        // Respects maxLength truncation
        val shortTok = WordPieceTokenizer(
            vocab = mapOf("[PAD]" to 0, "[UNK]" to 100, "[CLS]" to 101, "[SEP]" to 102, "cup" to 10),
            maxLength = 4,
        )
        val trunc = shortTok.encode("cup cup cup cup")
        assertArrayEquals(longArrayOf(101, 10, 10, 102), trunc.inputIds)
    }
}
