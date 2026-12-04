package com.sidra.fox.data

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Creates a native PDF transcript with right-to-left Arabic layout. */
object ConversationPdfExporter {
    fun write(title: String, messages: List<ChatMessage>, output: OutputStream) {
        val document = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 42f
        val contentWidth = (pageWidth - margin * 2).toInt()
        val bottomLimit = pageHeight - margin - 24f
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(35, 39, 48)
            textSize = 12f
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(28, 35, 48)
            textSize = 21f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(82, 91, 108)
            textSize = 10f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        var pageNumber = 0
        var page: PdfDocument.Page? = null
        var y = margin

        fun startPage() {
            page?.let(document::finishPage)
            pageNumber++
            page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
            y = margin
        }

        fun finishPage() {
            val current = page ?: return
            val footer = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.GRAY
                textSize = 9f
                textAlign = Paint.Align.CENTER
            }
            current.canvas.drawText("Sidra Fox · $pageNumber", pageWidth / 2f, pageHeight - 18f, footer)
            document.finishPage(current)
            page = null
        }

        fun drawLayout(layout: StaticLayout) {
            var firstLine = 0
            while (firstLine < layout.lineCount) {
                if (page == null) startPage()
                if (y >= bottomLimit) {
                    startPage()
                }
                val topInLayout = layout.getLineTop(firstLine)
                var lastLine = firstLine
                while (lastLine < layout.lineCount &&
                    layout.getLineBottom(lastLine) - topInLayout <= bottomLimit - y
                ) {
                    lastLine++
                }
                if (lastLine == firstLine) {
                    startPage()
                    continue
                }
                val bottomInLayout = layout.getLineBottom(lastLine - 1)
                val canvas = page!!.canvas
                canvas.save()
                canvas.translate(margin, y - topInLayout)
                canvas.clipRect(0f, topInLayout.toFloat(), contentWidth.toFloat(), bottomInLayout.toFloat())
                layout.draw(canvas)
                canvas.restore()
                y += (bottomInLayout - topInLayout) + 7f
                firstLine = lastLine
            }
        }

        try {
            startPage()
            val heading = StaticLayout.Builder.obtain(title.ifBlank { "محادثة Sidra Fox" }, 0, title.ifBlank { "محادثة Sidra Fox" }.length, titlePaint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_OPPOSITE)
                .setTextDirection(TextDirectionHeuristics.RTL)
                .setLineSpacing(3f, 1.1f)
                .build()
            drawLayout(heading)
            y += 10f
            val dateText = SimpleDateFormat("yyyy/MM/dd  HH:mm", Locale.getDefault()).format(Date())
            val dateLayout = StaticLayout.Builder.obtain(dateText, 0, dateText.length, labelPaint, contentWidth)
                .setAlignment(Layout.Alignment.ALIGN_OPPOSITE)
                .setTextDirection(TextDirectionHeuristics.RTL)
                .build()
            drawLayout(dateLayout)
            y += 14f

            val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
            messages.forEach { message ->
                val speaker = if (message.sender == "user") "أنت" else "سدرة"
                val body = buildString {
                    append(speaker)
                    append(" · ")
                    append(timeFormat.format(Date(message.timestamp)))
                    append('\n')
                    if (!message.attachmentUri.isNullOrBlank()) append("[مرفق صورة]\n")
                    append(message.text)
                    if (message.editedAt != null) append("\n(تم التعديل)")
                }
                val layout = StaticLayout.Builder.obtain(body, 0, body.length, bodyPaint, contentWidth)
                    .setAlignment(Layout.Alignment.ALIGN_OPPOSITE)
                    .setTextDirection(TextDirectionHeuristics.RTL)
                    .setLineSpacing(3f, 1.12f)
                    .build()
                drawLayout(layout)
                y += 9f
            }
            finishPage()
            document.writeTo(output)
        } finally {
            page?.let(document::finishPage)
            document.close()
        }
    }
}
