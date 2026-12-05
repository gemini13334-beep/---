package org.orderarchive.pilot

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

class ArchiveActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val runtime = (application as ArchiveApplication).runtime
        setContent {
            VypiskiTheme {
                ArchiveApp(
                    runtime = runtime,
                    onShareFile = ::shareExportFile,
                    onPrintPdf = ::printPdfFile
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val runtime = (application as ArchiveApplication).runtime
        if (runtime.importer.progress.value.active) {
            runtime.keepImportRunning()
        }
    }

    private fun shareExportFile(file: File, mime: String, title: String): Boolean {
        return runCatching {
            val sharable = ensureFileProviderReachable(file)
            val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", sharable)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TITLE, title)
                putExtra(Intent.EXTRA_SUBJECT, title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, title).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    private fun ensureFileProviderReachable(file: File): File {
        val shareDir = File(cacheDir, "share").canonicalFile
        val exportsDir = File(filesDir, "exports").canonicalFile
        val canonical = file.canonicalFile
        val inShare = canonical.path.startsWith(shareDir.path + File.separator)
        val inExports = canonical.path.startsWith(exportsDir.path + File.separator)
        if (inShare || inExports) return canonical

        shareDir.mkdirs()
        val target = File(shareDir, file.name.ifBlank { "vypiska.docx" })
        FileInputStream(file).use { input ->
            FileOutputStream(target).use { output ->
                input.copyTo(output)
                output.flush()
            }
        }
        return target
    }

    private fun printPdfFile(pdfFile: File, jobName: String): Boolean {
        if (!pdfFile.isFile || pdfFile.length() <= 0L) return false
        val printManager = getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return false
        val safeName = jobName.ifBlank { "Выписка из приказа" }
        return runCatching {
            printManager.print(
                safeName,
                PdfFilePrintDocumentAdapter(pdfFile, safeName),
                PrintAttributes.Builder().build()
            )
            true
        }.getOrDefault(false)
    }

    private class PdfFilePrintDocumentAdapter(
        private val pdfFile: File,
        private val documentName: String
    ) : PrintDocumentAdapter() {

        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes?,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback,
            extras: Bundle?
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback.onLayoutCancelled()
                return
            }
            val info = PrintDocumentInfo.Builder(
                if (documentName.endsWith(".pdf", ignoreCase = true)) documentName else "$documentName.pdf"
            )
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                .build()
            callback.onLayoutFinished(info, true)
        }

        override fun onWrite(
            pages: Array<out PageRange>?,
            destination: ParcelFileDescriptor,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback
        ) {
            try {
                FileInputStream(pdfFile).use { input ->
                    FileOutputStream(destination.fileDescriptor).use { output ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            if (cancellationSignal?.isCanceled == true) {
                                callback.onWriteCancelled()
                                return
                            }
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                }
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                callback.onWriteFailed(e.message ?: "Ошибка печати PDF")
            }
        }
    }
}
