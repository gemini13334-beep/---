package org.orderarchive.pilot

import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object BatchExport {
    fun write(
        items: List<BatchItem>,
        store: ArchiveStore,
        verifier: VerifierProfile,
        format: BatchFormat,
        output: OutputStream
    ): BatchResult {
        val failed = LinkedHashSet<EventKey>()
        val review = LinkedHashSet<EventKey>()
        val seenKeys = HashSet<EventKey>()
        val usedEntries = HashSet<String>()
        var written = 0

        val zos = ZipOutputStream(
            if (output is BufferedOutputStream) output else BufferedOutputStream(output, 8192)
        )

        val uniqueItems = items.filter { seenKeys.add(it.event.key) }

        for (item in uniqueItems) {
            val event = item.event
            val key = event.key

            if (!item.confirmed) {
                review.add(key)
                continue
            }

            val editedDraft = runCatching { store.editedDraft(key) }.getOrNull()
            val latestRevision = if (editedDraft == null) {
                runCatching { store.latestRevision(key) }.getOrNull()
            } else {
                null
            }

            val draft = when {
                editedDraft != null -> {
                    if (editedDraft.body.isBlank()) {
                        review.add(key)
                        continue
                    }
                    editedDraft.withDefaultVerifier(verifier).toCoreDraft()
                }
                latestRevision != null -> {
                    if (event.source.card.searchOnly ||
                        event.entry.issue.isNotBlank() ||
                        latestRevision.body.isBlank()
                    ) {
                        review.add(key)
                        continue
                    }
                    Core.draftForEvent(
                        order = event.source.order,
                        entry = event.entry,
                        bodyOverride = latestRevision.body,
                        basisOverride = latestRevision.basis,
                        verifier = verifier
                    )
                }
                else -> {
                    if (hasBlockingIssue(event)) {
                        review.add(key)
                        continue
                    }
                    Core.draftForEvent(
                        order = event.source.order,
                        entry = event.entry,
                        bodyOverride = null,
                        basisOverride = null,
                        verifier = verifier
                    )
                }
            }

            val rendered = runCatching {
                val blocks = Core.draftLayout(draft)
                val plan = PagePlan.measure(blocks)
                val docxBytes = if (format == BatchFormat.BOTH || format == BatchFormat.DOCX_ONLY) {
                    ByteArrayOutputStream().use { out ->
                        Core.writeDocx(blocks, plan.bodyPt, plan.compact, plan.breaks, out)
                        out.toByteArray()
                    }
                } else {
                    null
                }
                val pdfBytes = if (format == BatchFormat.BOTH || format == BatchFormat.PDF_ONLY) {
                    ByteArrayOutputStream().use { out ->
                        plan.writePdf(out)
                        out.toByteArray()
                    }
                } else {
                    null
                }
                docxBytes to pdfBytes
            }

            if (rendered.isFailure) {
                failed.add(key)
                continue
            }

            val (docxBytes, pdfBytes) = rendered.getOrThrow()
            val seqPrefix = (written + 1).toString().padStart(3, '0')

            if (docxBytes != null) {
                val baseName = Core.suggestFileName(event.source.card, draft.body, "docx")
                val entryName = uniqueEntryName("${seqPrefix}_$baseName", usedEntries)
                zos.putNextEntry(ZipEntry(entryName))
                zos.write(docxBytes)
                zos.closeEntry()
            }
            if (pdfBytes != null) {
                val baseName = Core.suggestFileName(event.source.card, draft.body, "pdf")
                val entryName = uniqueEntryName("${seqPrefix}_$baseName", usedEntries)
                zos.putNextEntry(ZipEntry(entryName))
                zos.write(pdfBytes)
                zos.closeEntry()
            }
            written++
        }

        zos.finish()
        zos.flush()

        return BatchResult(
            written = written,
            failed = failed,
            review = review
        )
    }

    private fun hasBlockingIssue(event: ConfirmedEvent): Boolean {
        if (event.source.card.searchOnly) return true
        if (event.entry.issue.isNotBlank()) return true
        if (Search.personRanges(event.entry.preview()).size != 1) return true
        if (event.entry.basis.isBlank()) return true
        return false
    }

    private fun uniqueEntryName(candidate: String, used: MutableSet<String>): String {
        if (used.add(candidate)) return candidate
        val dot = candidate.lastIndexOf('.')
        val stem = if (dot > 0) candidate.substring(0, dot) else candidate
        val ext = if (dot > 0) candidate.substring(dot) else ""
        var suffix = 2
        while (true) {
            val next = "${stem}_$suffix$ext"
            if (used.add(next)) return next
            suffix++
        }
    }
}
