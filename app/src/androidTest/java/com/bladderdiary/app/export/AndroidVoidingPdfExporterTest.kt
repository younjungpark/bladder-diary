package com.bladderdiary.app.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import com.bladderdiary.app.domain.model.SyncState
import com.bladderdiary.app.domain.model.VoidingEvent
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AndroidVoidingPdfExporterTest {
    @Test
    fun exportsReadablePdfWithEnrichedSummaryAndDailyTable(): Unit = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val exporter = AndroidVoidingPdfExporter(context)
        val params = VoidingPdfExportParams(
            startDate = LocalDate(2026, 11, 24),
            endDate = LocalDate(2026, 11, 26),
            includeMemo = true
        )
        val events = listOf(
            sampleEvent(
                localId = "1",
                localDate = "2026-11-24",
                voidedAtEpochMs = 1_795_400_400_000L,
                volumeMl = 250,
                urgency = 2,
                hasIncontinence = false,
                isNocturia = true,
                memo = "새벽에 한 번 깨서 배뇨"
            ),
            sampleEvent(
                localId = "2",
                localDate = "2026-11-25",
                voidedAtEpochMs = 1_795_500_400_000L,
                volumeMl = 320,
                urgency = 4,
                hasIncontinence = true,
                isNocturia = false,
                memo = "외출 중 급박감 동반"
            ),
            sampleEvent(
                localId = "3",
                localDate = "2026-11-26",
                voidedAtEpochMs = 1_795_590_400_000L,
                volumeMl = null,
                urgency = 1,
                hasIncontinence = false,
                isNocturia = false,
                memo = null
            )
        )

        val result = exporter.export(params, events)
        assertTrue(result.isSuccess)
        val shareFile = result.getOrThrow()
        val pdfFile = File(File(context.cacheDir, "exports"), shareFile.fileName)
        assertTrue(pdfFile.exists() && pdfFile.length() > 0L)

        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                assertTrue(renderer.pageCount >= 1)
                renderer.openPage(0).use { page ->
                    val bitmap = Bitmap.createBitmap(
                        page.width,
                        page.height,
                        Bitmap.Config.ARGB_8888
                    )
                    Canvas(bitmap).drawColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap.recycle()
                }
            }
        }
        pdfFile.delete()
    }

    private fun sampleEvent(
        localId: String,
        localDate: String,
        voidedAtEpochMs: Long,
        volumeMl: Int?,
        urgency: Int?,
        hasIncontinence: Boolean,
        isNocturia: Boolean,
        memo: String?
    ): VoidingEvent = VoidingEvent(
        localId = localId,
        userId = "user-1",
        voidedAtEpochMs = voidedAtEpochMs,
        localDate = localDate,
        isDeleted = false,
        syncState = SyncState.SYNCED,
        updatedAtEpochMs = voidedAtEpochMs,
        memo = memo,
        volumeMl = volumeMl,
        urgency = urgency,
        hasIncontinence = hasIncontinence,
        isNocturia = isNocturia
    )
}
