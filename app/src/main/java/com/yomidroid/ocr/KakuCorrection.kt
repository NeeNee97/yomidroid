package com.yomidroid.ocr

/**
 * Per-character swap proposals, ported from Kaku (BSD 3-Clause, (c) 2016 0xbad1d3a5):
 * Tesseract's own runner-up guesses, common lookalikes, and a few context fixes
 * (stray "L" -> し, a dash-like glyph after katakana -> ー, and so on).
 */
object KakuCorrection {
    private val commonLookalikes: List<List<String>> = listOf(

                // Hiragana
                listOf("あ", "ぁ", "お", "ぉ"),
                listOf("い", "ぃ"),
                listOf("う", "ぅ"),
                listOf("え", "ぇ", "z", "Z"),
                listOf("お", "ぉ", "あ", "ぁ"),

                listOf("か", "が", "カ", "ガ", "ヵ", "力"),
                listOf("き", "ぎ", "さ", "ざ"),
                listOf("く", "ぐ", "〈", "<", "＜", "("),
                listOf("け", "げ"),
                listOf("こ", "ご"),

                listOf("さ", "ざ", "き", "ぎ"),
                listOf("し", "じ", "L", "Ｌ", "U"),
                listOf("す", "ず"),
                listOf("せ", "ぜ"),
                listOf("そ", "ぞ"),

                listOf("た", "だ"),
                listOf("ち", "ぢ"),
                listOf("つ", "づ", "っ", "ウ", "ゥ", "ワ", "ヮ"),
                listOf("て", "で"),
                listOf("と", "ど"),

                listOf("な"),
                listOf("に"),
                listOf("ぬ"),
                listOf("ね"),
                listOf("の"),

                listOf("は", "ば", "ぱ"),
                listOf("ひ", "び", "ぴ"),
                listOf("ふ", "ぶ", "ぷ"),
                listOf("へ", "べ", "ぺ"),
                listOf("ほ", "ぼ", "ぽ"),

                listOf("ま"),
                listOf("み"),
                listOf("む"),
                listOf("め"),
                listOf("も"),

                listOf("や", "ゃ"),
                listOf("ゆ", "ゅ"),
                listOf("よ", "ょ"),

                listOf("ら"),
                listOf("り", "リ", "ㇼ"),
                listOf("る"),
                listOf("れ"),
                listOf("ろ"),

                listOf("わ", "ゎ"),
                listOf("を"),
                listOf("ん"),

                // Katakana
                listOf("ア", "ァ"),
                listOf("イ", "ィ"),
                listOf("ウ", "ゥ", "つ", "づ", "っ", "ワ", "ヮ"),
                listOf("エ", "ェ"),
                listOf("オ", "ォ"),

                listOf("カ", "ガ", "ヵ", "か", "が", "力"),
                listOf("キ", "ギ"),
                listOf("ク", "グ", "ㇰ"),
                listOf("ケ", "ゲ", "ヶ"),
                listOf("コ", "ゴ"),

                listOf("サ", "ザ"),
                listOf("シ", "ジ", "ㇱ"),
                listOf("ス", "ズ", "ㇲ"),
                listOf("セ", "ゼ"),
                listOf("ソ", "ゾ"),

                listOf("タ", "ダ", "夕"),
                listOf("チ", "ヂ"),
                listOf("ツ", "ヅ", "ッ"),
                listOf("テ", "デ"),
                listOf("ト", "ド", "ㇳ"),

                listOf("ナ"),
                listOf("ニ"),
                listOf("ヌ", "ㇴ"),
                listOf("ネ"),
                listOf("ノ"),

                listOf("ハ", "バ", "パ", "ㇵ"),
                listOf("ヒ", "ビ", "ピ", "ㇶ"),
                listOf("フ", "ブ", "プ", "ㇷ", "ン"), //, "\u31f7\u309a"),
                listOf("ヘ", "ベ", "ペ", "ㇸ"),
                listOf("ホ", "ボ", "ポ", "ㇹ"),

                listOf("マ"),
                listOf("ミ"),
                listOf("ム", "ㇺ"),
                listOf("メ"),
                listOf("モ"),

                listOf("ヤ", "ャ"),
                listOf("ユ", "ュ"),
                listOf("ヨ", "ョ"),

                listOf("ラ", "ㇻ"),
                listOf("リ", "ㇼ", "り"),
                listOf("ル", "ㇽ"),
                listOf("レ", "ㇾ"),
                listOf("ロ", "ㇿ", "口"),

                listOf("ワ", "ヮ", "ウ", "ゥ", "つ", "づ", "っ"),
                listOf("ヲ"),
                listOf("ン"),

                // Other
                listOf("ー", "一", "―", "‐", "—", "－", "-", "_", "|"),
                listOf("、", "`", "ヽ"),
                listOf("。", "o")
    )

    private val commonMistakes: List<Pair<List<String>, String>> = listOf(

                Pair(listOf("〈", "<", "＜"), "く"),
                Pair(listOf("L", "Ｌ"), "し"),
                Pair(listOf("z", "Z"), "え"),
                Pair(listOf("U"), "じ"),
                Pair(listOf("`", "ヽ"), "、"),
                Pair(listOf("o"), "。"),

                // Special cases for multiple mappings
                Pair(listOf("ー", "一", "―", "‐", "—", "－", "-", "_", "|"), "")
    )

    private val similar: Map<String, List<String>> by lazy {
        val out = HashMap<String, MutableList<String>>()
        for (group in commonLookalikes) {
            for (c in group) {
                val list = out.getOrPut(c) { ArrayList() }
                for (o in group) if (o != c && !list.contains(o)) list.add(o)
            }
        }
        out
    }

    private val mistakeTarget: Map<String, String> by lazy {
        val out = HashMap<String, String>()
        for ((chars, target) in commonMistakes) for (c in chars) out[c] = target
        out
    }

    private fun isHiragana(c: Char) = c in '\u3040'..'\u309F'
    private fun isKatakana(c: Char) = c in '\u30A0'..'\u30FF'
    private fun isKanji(c: Char) = c in '\u4E00'..'\u9FFF' || c in '\u3400'..'\u4DBF'
    private fun isJapanese(c: Char) = isHiragana(c) || isKatakana(c) || isKanji(c)

    private fun isAsciiAlnum(c: Char?) = c != null && (c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9')

    /**
     * Blanket rule: a lone Latin letter or look-alike symbol (L, U, z, 〈, <, ...) with no Latin
     * letters or digits next to it is almost always a misread kana here. Swap it for Tesseract's
     * best Japanese guess, or Kaku's known mistake table. The original stays as a proposal.
     */
    fun fixIsolated(text: String, choices: List<List<String>>): Pair<String, List<List<String>>> {
        val sb = StringBuilder()
        val outChoices = ArrayList<List<String>>(text.length)
        for (i in text.indices) {
            val c = text[i]
            val s = c.toString()
            val own = choices.getOrNull(i) ?: emptyList()
            var out = s
            val suspect = c in 'A'..'Z' || c in 'a'..'z' || mistakeTarget.containsKey(s)
            if (suspect && !isAsciiAlnum(text.getOrNull(i - 1)) && !isAsciiAlnum(text.getOrNull(i + 1))) {
                val target = own.firstOrNull { it.length == 1 && isJapanese(it[0]) && it != s }
                    ?: mistakeTarget[s]?.takeIf { it.isNotEmpty() }
                if (target != null) out = target
            }
            sb.append(out)
            outChoices.add(if (out != s) listOf(s) + own.filter { it != out } else own)
        }
        return Pair(sb.toString(), outChoices)
    }

    /**
     * @param text the recognized line
     * @param tessChoices Tesseract's ranked guesses for each character (may be shorter than [text])
     * @return for each character, proposals other than the character itself
     */
    fun build(text: String, tessChoices: List<List<String>>): List<List<String>> {
        val out = ArrayList<List<String>>(text.length)
        for (i in text.indices) {
            val c = text[i].toString()
            val prev = text.getOrNull(i - 1)
            val next = text.getOrNull(i + 1)
            val result = LinkedHashSet<String>()

            // Context fixes first: these are the likeliest corrections.
            val target = mistakeTarget[c]
            if (target != null) {
                if (target.isNotEmpty() && ((prev != null && isJapanese(prev)) || (next != null && isJapanese(next)))) {
                    result.add(target)
                }
                if (next != null && (isKanji(next) || isHiragana(next))) result.add("\u4E00")
                if (prev != null && isKatakana(prev)) result.add("\u30FC")
            }
            tessChoices.getOrNull(i)?.forEach { result.add(it) }
            similar[c]?.forEach { result.add(it) }

            result.remove(c)
            out.add(result.filter { it.length == 1 }.take(14))
        }
        return out
    }
}
