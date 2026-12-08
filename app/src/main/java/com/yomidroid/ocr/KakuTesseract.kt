package com.yomidroid.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.util.Log
import com.googlecode.leptonica.android.Convert
import com.googlecode.leptonica.android.GrayQuant
import com.googlecode.leptonica.android.ReadFile
import com.googlecode.leptonica.android.WriteFile
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import java.io.FileOutputStream

/**
 * Kaku's recognition path: crop of the box -> optional black/white filter -> Tesseract (jpn)
 * in single-block mode (vertical variant for tategaki) -> one OcrResult per text line with a
 * bounding box for every character.
 */
object KakuTesseract {
    private const val TAG = "KakuTesseract"
    private const val ASSET = "tessdata/jpn.traineddata"
    private val lock = Any()
    private var api: TessBaseAPI? = null

    private fun dataRoot(context: Context): String {
        val root = context.filesDir
        val dir = File(root, "tessdata")
        val target = File(dir, "jpn.traineddata")
        if (!target.exists() || target.length() == 0L) {
            dir.mkdirs()
            val tmp = File(dir, "jpn.traineddata.tmp")
            context.assets.open(ASSET).use { input ->
                FileOutputStream(tmp).use { out -> input.copyTo(out) }
            }
            if (!tmp.renameTo(target)) throw IllegalStateException("Could not install Japanese OCR data")
        }
        return root.absolutePath
    }

    /** Black-and-white version of [src] (Leptonica threshold), as Kaku's image filter does. */
    private fun binarized(src: Bitmap, threshold: Int): Bitmap {
        val pix = ReadFile.readBitmap(src)
        val pix8 = Convert.convertTo8(pix)
        val pixT = GrayQuant.pixThresholdToBinary(pix8, threshold)
        val out = WriteFile.writeBitmap(pixT)
        pix.recycle()
        pix8.recycle()
        pixT.recycle()
        return out
    }

    /** Returns text lines with per-character boxes, in [source] pixel coordinates. */
    fun recognize(
        context: Context,
        source: Bitmap,
        vertical: Boolean,
        binarize: Boolean,
        threshold: Int
    ): List<OcrResult> {
        synchronized(lock) {
            var engine = api
            if (engine == null) {
                val fresh = TessBaseAPI()
                if (!fresh.init(dataRoot(context), "jpn")) {
                    fresh.end()
                    throw IllegalStateException("Tesseract could not start")
                }
                api = fresh
                engine = fresh
            }
            engine.pageSegMode = if (vertical) {
                TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK_VERT_TEXT
            } else {
                TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK
            }

            val prepared = if (binarize) binarized(source, threshold) else source
            try {
                engine.setImage(prepared)
                engine.getHOCRText(0)
                val iterator = engine.resultIterator ?: return emptyList()

                val lines = ArrayList<OcrResult>()
                var text = StringBuilder()
                var boxes = ArrayList<Rect>()
                var choicesPerChar = ArrayList<List<String>>()

                fun flush() {
                    if (text.isEmpty()) return
                    val union = Rect(boxes[0])
                    for (b in boxes) union.union(b)
                    val (lineText, choices) = KakuCorrection.fixIsolated(text.toString(), choicesPerChar)
                    lines.add(OcrResult(lineText, union, boxes, KakuCorrection.build(lineText, choices)))
                    text = StringBuilder()
                    boxes = ArrayList()
                    choicesPerChar = ArrayList()
                }

                val level = TessBaseAPI.PageIteratorLevel.RIL_SYMBOL
                iterator.begin()
                do {
                    if (iterator.isAtBeginningOf(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)) flush()
                    var ranked = iterator.symbolChoicesAndConfidence.mapNotNull { it.first }
                    var best = ranked.firstOrNull() ?: iterator.getUTF8Text(level) ?: ""
                    if (isBarLike(best, text.lastOrNull())) {
                        // A vertical stroke in Japanese text is almost always the long vowel mark.
                        ranked = listOf("ー") + ranked.filter { it != "ー" }
                        best = "ー"
                    }
                    val box = iterator.getBoundingRect(level)
                    if (best.isNotBlank() && box != null) {
                        text.append(best)
                        // One box per UTF-16 char so text indices and boxes always line up.
                        for (i in best.indices) {
                            boxes.add(Rect(box))
                            choicesPerChar.add(if (best.length == 1) ranked else emptyList())
                        }
                    }
                } while (iterator.next(level))
                flush()
                iterator.delete()
                Log.d(TAG, "Recognized ${lines.size} line(s)")
                return lines
            } finally {
                engine.clear()
                if (prepared !== source) prepared.recycle()
            }
        }
    }

    /**
     * Lays [text] out inside [region] with evenly spaced characters. Used after the user edits
     * the recognized text, so lookups, popups and highlights keep working on corrected text.
     */
    private val bars = setOf("|", "｜", "│", "┃", "丨", "ǀ", "∣", "¦")
    private val dashes = setOf("—", "―", "–", "−", "-", "‐", "－", "_")

    private fun isBarLike(c: String, prev: Char?): Boolean {
        if (c in bars) return true
        val afterKatakana = prev != null && prev in '\u30A0'..'\u30FF'
        return afterKatakana && (c in dashes || c == "l" || c == "I")
    }

    fun layoutText(text: String, region: Rect, vertical: Boolean): List<OcrResult> {
        val rows = text.split('\n').filter { it.isNotEmpty() }
        if (rows.isEmpty()) return emptyList()
        val out = ArrayList<OcrResult>()
        for ((j, row) in rows.withIndex()) {
            val boxes = ArrayList<Rect>()
            if (vertical) {
                // Columns run right to left.
                val colW = region.width() / rows.size
                val right = region.right - j * colW
                val left = right - colW
                val cellH = region.height().toFloat() / row.length
                for (i in row.indices) {
                    boxes.add(
                        Rect(left, (region.top + i * cellH).toInt(), right, (region.top + (i + 1) * cellH).toInt())
                    )
                }
            } else {
                val rowH = region.height() / rows.size
                val top = region.top + j * rowH
                val cellW = region.width().toFloat() / row.length
                for (i in row.indices) {
                    boxes.add(
                        Rect((region.left + i * cellW).toInt(), top, (region.left + (i + 1) * cellW).toInt(), top + rowH)
                    )
                }
            }
            val union = Rect(boxes[0])
            for (b in boxes) union.union(b)
            out.add(OcrResult(row, union, boxes))
        }
        return out
    }
}
