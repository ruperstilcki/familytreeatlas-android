package app.familytreeatlas.io.chart

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import app.familytreeatlas.core.layout.TreeLayout
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * PNG of a chart (SPEC §8.3): at most [MAX_SIDE] pixels on the longer side, drawn in horizontal
 * strips and written by a streaming PNG encoder, so only one strip is in memory at a time.
 */
object PngExport {
    const val MAX_SIDE = 8192

    /** Below this many pixels per layout unit the 13 pt names get hard to read: suggest PDF or SVG. */
    const val SHARP_SCALE = 0.75

    /** Never more than this many pixels per layout unit (2x is crisp on any phone). */
    private const val MAX_SCALE = 2.0
    private const val MARGIN = 24.0
    private const val TITLE = 56.0
    private const val STRIP_BYTES = 16 * 1024 * 1024

    data class Result(val width: Int, val height: Int, val scale: Double) {
        val sharp get() = scale >= SHARP_SCALE
    }

    fun write(out: OutputStream, layout: TreeLayout, painter: ChartPainter, title: String?, subtitle: String?): Result {
        val top = MARGIN + if (title != null) TITLE else 0.0
        val contentW = max(layout.width + 2 * MARGIN, 320.0)
        val contentH = layout.height + top + MARGIN
        val scale = min(MAX_SCALE, MAX_SIDE / max(contentW, contentH))
        val width = ceil(contentW * scale).toInt().coerceAtLeast(1)
        val height = ceil(contentH * scale).toInt().coerceAtLeast(1)

        val stripHeight = (STRIP_BYTES / (width * 4)).coerceIn(1, height)
        val bitmap = Bitmap.createBitmap(width, stripHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val pixels = IntArray(width * stripHeight)
        val png = StreamingPng(out, width, height)
        try {
            var y0 = 0
            while (y0 < height) {
                val rows = min(stripHeight, height - y0)
                canvas.drawColor(Color.WHITE)
                canvas.save()
                canvas.translate(0f, -y0.toFloat())
                canvas.scale(scale.toFloat(), scale.toFloat())
                if (title != null) painter.drawTitle(canvas, MARGIN.toFloat(), MARGIN.toFloat(), title, subtitle)
                canvas.translate(MARGIN.toFloat(), top.toFloat())
                // The strip in layout units, so only its boxes are drawn.
                val visibleTop = (y0 / scale - top).toFloat()
                painter.draw(canvas, RectF(-MARGIN.toFloat(), visibleTop, contentW.toFloat(), visibleTop + (rows / scale).toFloat()))
                canvas.restore()
                bitmap.getPixels(pixels, 0, width, 0, 0, width, rows)
                png.rows(pixels, rows)
                y0 += rows
            }
            png.finish()
        } finally {
            bitmap.recycle()
        }
        return Result(width, height, scale)
    }
}

/** Minimal PNG encoder (8-bit RGB, no filtering) that takes rows as they are drawn. */
class StreamingPng(private val out: OutputStream, private val width: Int, height: Int) {
    private val deflater = Deflater(6)
    private val row = ByteArray(1 + width * 3)
    private val buffer = ByteArray(64 * 1024)

    init {
        out.write(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A))
        val ihdr = java.nio.ByteBuffer.allocate(13).putInt(width).putInt(height)
            .put(8).put(2).put(0).put(0).put(0).array() // 8 bits, RGB, deflate, no filter, no interlace
        chunk("IHDR", ihdr, ihdr.size)
    }

    fun rows(pixels: IntArray, count: Int) {
        for (r in 0 until count) {
            row[0] = 0 // filter: none
            var o = 1
            val base = r * width
            for (x in 0 until width) {
                val p = pixels[base + x]
                row[o++] = (p shr 16).toByte(); row[o++] = (p shr 8).toByte(); row[o++] = p.toByte()
            }
            deflater.setInput(row)
            drain(Deflater.NO_FLUSH)
        }
    }

    fun finish() {
        deflater.finish()
        while (!deflater.finished()) {
            val n = deflater.deflate(buffer)
            if (n > 0) chunk("IDAT", buffer, n)
        }
        deflater.end()
        chunk("IEND", ByteArray(0), 0)
        out.flush()
    }

    private fun drain(flush: Int) {
        while (true) {
            val n = deflater.deflate(buffer, 0, buffer.size, flush)
            if (n > 0) chunk("IDAT", buffer, n)
            if (n == 0 && (deflater.needsInput() || deflater.finished())) break
        }
    }

    private fun chunk(type: String, data: ByteArray, length: Int) {
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        out.write(java.nio.ByteBuffer.allocate(4).putInt(length).array())
        out.write(typeBytes)
        out.write(data, 0, length)
        val crc = CRC32().apply { update(typeBytes); update(data, 0, length) }
        out.write(java.nio.ByteBuffer.allocate(4).putInt(crc.value.toInt()).array())
    }
}
