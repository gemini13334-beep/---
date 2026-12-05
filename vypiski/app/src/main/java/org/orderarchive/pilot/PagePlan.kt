package org.orderarchive.pilot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.OutputStream
import kotlin.math.roundToInt

class PagePlan(
    val blocks: List<Core.LayoutBlock>,
    val bodyPt: Float,
    val compact: Boolean,
    val pages: List<List<Part>>,
    val breaks: Set<Int>
) {
    data class Part(
        val blockIndex: Int,
        val text: String,
        val x: Float,
        val y: Float,
        val width: Float,
        val style: Core.BlockStyle,
        val align: Core.Align
    )

    private data class RenderSlice(
        val y: Int,
        val layout: StaticLayout,
        val offset: Int,
        val height: Int
    )

    private var renderPages: List<List<RenderSlice>>? = null

    val pageCount: Int get() = pages.size

    val fallbackLabel: String = "DOCX — Times New Roman. PDF — системный шрифт с засечками."

    fun preview(pageIndex: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH * 2, HEIGHT * 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(2.0f, 2.0f)
        draw(pageIndex, canvas)
        return bitmap
    }

    fun writePdf(output: OutputStream) {
        val pdf = PdfDocument()
        try {
            for (index in pages.indices) {
                val page = pdf.startPage(
                    PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, index + 1).create()
                )
                draw(index, page.canvas)
                pdf.finishPage(page)
            }
            pdf.writeTo(output)
        } finally {
            pdf.close()
        }
    }

    private fun draw(pageIndex: Int, canvas: Canvas) {
        canvas.drawColor(Color.WHITE)
        if (pages.isEmpty()) return
        val safeIndex = pageIndex.coerceIn(0, pages.lastIndex)

        val precomputed = renderPages
        if (precomputed != null && safeIndex < precomputed.size) {
            for (slice in precomputed[safeIndex]) {
                canvas.save()
                canvas.translate(LEFT.toFloat(), (TOP + slice.y).toFloat())
                canvas.clipRect(0, 0, CONTENT_WIDTH, slice.height)
                canvas.translate(0f, -slice.offset.toFloat())
                slice.layout.draw(canvas)
                canvas.restore()
            }
            return
        }

        // Fallback when PagePlan was constructed directly without measure()
        for (part in pages[safeIndex]) {
            val block = blocks.getOrNull(part.blockIndex)
            val indent = block?.firstLineIndentPt ?: 0f
            val layout = buildStaticLayout(
                text = part.text,
                align = part.align,
                indentPt = indent,
                bodyPt = bodyPt,
                compact = compact,
                widthPx = part.width.roundToInt().coerceAtLeast(1)
            )
            canvas.save()
            canvas.translate(part.x, part.y)
            layout.draw(canvas)
            canvas.restore()
        }
    }

    companion object {
        const val WIDTH = 595
        const val HEIGHT = 842
        private const val TOP = 57
        private const val BOTTOM = 57
        private const val LEFT = 92
        private const val RIGHT = 28
        private const val CONTENT_WIDTH = WIDTH - LEFT - RIGHT // 475
        private const val CONTENT_HEIGHT = HEIGHT - TOP - BOTTOM // 728

        private val CANDIDATE_PROFILES = listOf(
            14f to false,
            14f to true,
            13f to true,
            12f to true
        )

        fun measure(blocks: List<Core.LayoutBlock>): PagePlan {
            if (blocks.isEmpty()) {
                return PagePlan(
                    blocks = emptyList(),
                    bodyPt = 14f,
                    compact = false,
                    pages = listOf(emptyList()),
                    breaks = emptySet()
                ).apply {
                    renderPages = listOf(emptyList())
                }
            }

            var lastPlan: PagePlan? = null
            for ((pt, compact) in CANDIDATE_PROFILES) {
                val plan = paginate(blocks, pt, compact)
                lastPlan = plan
                if (plan.pageCount == 1) {
                    return plan
                }
            }
            return lastPlan ?: throw IllegalStateException("Не удалось разложить выписку")
        }

        private fun paginate(
            blocks: List<Core.LayoutBlock>,
            bodyPt: Float,
            compact: Boolean
        ): PagePlan {
            val layouts = blocks.map { block ->
                buildStaticLayout(
                    text = block.text,
                    align = block.align,
                    indentPt = block.firstLineIndentPt,
                    bodyPt = bodyPt,
                    compact = compact,
                    widthPx = CONTENT_WIDTH
                )
            }

            val pages = mutableListOf<MutableList<Part>>(mutableListOf())
            val slicePages = mutableListOf<MutableList<RenderSlice>>(mutableListOf())
            val breaks = LinkedHashSet<Int>()
            var y = 0

            fun newPage() {
                if (pages.last().isEmpty()) {
                    y = 0
                    return
                }
                pages.add(mutableListOf())
                slicePages.add(mutableListOf())
                y = 0
            }

            var i = 0
            while (i < blocks.size) {
                var groupEnd = i
                while (blocks[groupEnd].keepNext && groupEnd < blocks.lastIndex) {
                    groupEnd++
                }

                var groupHeightAtCurrentY = 0
                var groupHeightAtFreshPage = 0
                for (k in i..groupEnd) {
                    val before = effectiveSpaceBeforePx(blocks[k], compact)
                    val after = effectiveSpaceAfterPx(blocks[k], compact)
                    val h = layouts[k].height
                    val beforeNow = if (k == i && y == 0) 0 else before
                    val beforeFresh = if (k == i) 0 else before
                    groupHeightAtCurrentY += beforeNow + h + after
                    groupHeightAtFreshPage += beforeFresh + h + after
                }

                if (groupEnd > i &&
                    blocks[groupEnd].align == Core.Align.RIGHT &&
                    groupHeightAtFreshPage > CONTENT_HEIGHT
                ) {
                    throw IllegalArgumentException(
                        "Печатный блок подписанта превышает высоту листа А4"
                    )
                }

                if (y > 0 &&
                    groupHeightAtFreshPage <= CONTENT_HEIGHT &&
                    y + groupHeightAtCurrentY > CONTENT_HEIGHT
                ) {
                    newPage()
                    breaks.add(i)
                }

                for (k in i..groupEnd) {
                    val block = blocks[k]
                    val layout = layouts[k]
                    // Suppress spaceBeforePt when placing at the top of a page (y == 0)
                    var before = if (y == 0) 0 else effectiveSpaceBeforePx(block, compact)
                    val firstLineHeight = if (layout.lineCount > 0) layout.getLineBottom(0) else 0

                    if (y > 0 && y + before + firstLineHeight > CONTENT_HEIGHT) {
                        newPage()
                        before = 0
                        if (k == i) {
                            breaks.add(k)
                        }
                    }

                    y += before

                    val lineCount = layout.lineCount
                    if (lineCount == 0) {
                        continue
                    }

                    var lineStart = 0
                    while (lineStart < lineCount) {
                        val sliceTop = layout.getLineTop(lineStart)
                        var lineEnd = lineStart
                        while (lineEnd < lineCount &&
                            y + (layout.getLineBottom(lineEnd) - sliceTop) <= CONTENT_HEIGHT
                        ) {
                            lineEnd++
                        }

                        if (lineEnd <= lineStart) {
                            if (y > 0) {
                                newPage()
                                continue
                            }
                            // Force at least one line on an empty page to prevent infinite loop
                            lineEnd = lineStart + 1
                        }

                        val sliceHeight = layout.getLineBottom(lineEnd - 1) - sliceTop
                        val textLen = block.text.length
                        val charStart = layout.getLineStart(lineStart).coerceIn(0, textLen)
                        val charEnd = layout.getLineEnd(lineEnd - 1).coerceIn(charStart, textLen)
                        val sliceText = block.text.substring(charStart, charEnd)

                        pages.last().add(
                            Part(
                                blockIndex = k,
                                text = sliceText,
                                x = LEFT.toFloat(),
                                y = (TOP + y).toFloat(),
                                width = CONTENT_WIDTH.toFloat(),
                                style = block.style,
                                align = block.align
                            )
                        )
                        slicePages.last().add(
                            RenderSlice(
                                y = y,
                                layout = layout,
                                offset = sliceTop,
                                height = sliceHeight
                            )
                        )

                        y += sliceHeight
                        if (lineEnd < lineCount) {
                            newPage()
                        }
                        lineStart = lineEnd
                    }

                    val after = effectiveSpaceAfterPx(block, compact)
                    if (y > 0 && after > 0) {
                        y += after
                    }
                }

                i = groupEnd + 1
            }

            return PagePlan(
                blocks = blocks,
                bodyPt = bodyPt,
                compact = compact,
                pages = pages.map { it.toList() },
                breaks = breaks
            ).apply {
                renderPages = slicePages.map { it.toList() }
            }
        }

        private fun buildStaticLayout(
            text: String,
            align: Core.Align,
            indentPt: Float,
            bodyPt: Float,
            compact: Boolean,
            widthPx: Int
        ): StaticLayout {
            val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = bodyPt
                typeface = Typeface.SERIF
            }
            val layoutAlign = when (align) {
                Core.Align.CENTER -> Layout.Alignment.ALIGN_CENTER
                Core.Align.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
                Core.Align.LEFT, Core.Align.JUSTIFY -> Layout.Alignment.ALIGN_NORMAL
            }
            val indentPx = indentPt.roundToInt().coerceAtLeast(0)
            return StaticLayout.Builder.obtain(text, 0, text.length, paint, widthPx)
                .setAlignment(layoutAlign)
                .setIncludePad(false)
                .setIndents(if (indentPx > 0) intArrayOf(indentPx, 0) else null, null)
                .setJustificationMode(
                    if (align == Core.Align.JUSTIFY) {
                        Layout.JUSTIFICATION_MODE_INTER_WORD
                    } else {
                        Layout.JUSTIFICATION_MODE_NONE
                    }
                )
                .setLineSpacing(0f, if (compact) 1.0f else 1.05f)
                .build()
        }

        private fun effectiveSpaceBeforePx(block: Core.LayoutBlock, compact: Boolean): Int {
            val pt = if (!compact) {
                block.spaceBeforePt
            } else {
                when (block.style) {
                    Core.BlockStyle.SECTION -> minOf(block.spaceBeforePt, 10f)
                    Core.BlockStyle.BODY_FIRST -> minOf(block.spaceBeforePt, 5f)
                    Core.BlockStyle.SIGNER_ROLE -> minOf(block.spaceBeforePt, 8f)
                    Core.BlockStyle.VERIFIER_TITLE -> minOf(block.spaceBeforePt, 9f)
                    else -> block.spaceBeforePt * 0.45f
                }
            }
            return pt.roundToInt().coerceAtLeast(0)
        }

        private fun effectiveSpaceAfterPx(block: Core.LayoutBlock, compact: Boolean): Int {
            val pt = if (compact) block.spaceAfterPt * 0.45f else block.spaceAfterPt
            return pt.roundToInt().coerceAtLeast(0)
        }
    }
}
