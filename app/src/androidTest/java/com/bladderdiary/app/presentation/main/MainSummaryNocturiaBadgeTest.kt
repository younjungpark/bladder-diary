package com.bladderdiary.app.presentation.main

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.bladderdiary.app.ui.theme.BladderDiaryTheme
import org.junit.Rule
import org.junit.Test
import java.io.File

class MainSummaryNocturiaBadgeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun showsNocturiaBadgeWhenRecordsExist() {
        setSummaryContent(nocturiaCount = 2)

        composeRule.onNode(hasContentDescription("야간뇨 2회")).assertIsDisplayed()
        saveScreenshot()
    }

    @Test
    fun hidesNocturiaBadgeWhenNoRecordsExist() {
        setSummaryContent(nocturiaCount = 0)

        composeRule.onAllNodes(hasContentDescription("야간뇨 0회")).assertCountEquals(0)
    }

    @Test
    fun showsDashAndSelectedDateTitleWhenVolumeMissing() {
        setSummaryContent(
            nocturiaCount = 0,
            dailyVolumeMl = null,
            title = "선택한 날짜의 요약"
        )

        composeRule.onNodeWithText("선택한 날짜의 요약").assertIsDisplayed()
        composeRule.onNodeWithText("-").assertIsDisplayed()
    }

    private fun setSummaryContent(
        nocturiaCount: Int,
        dailyVolumeMl: Int? = 1_650,
        title: String = "오늘의 요약"
    ) {
        composeRule.setContent {
            BladderDiaryTheme {
                val palette = rememberHomePalette()
                val compact = LocalConfiguration.current.screenWidthDp <= 390
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.backgroundTop)
                        .padding(20.dp)
                ) {
                    SummarySection(
                        palette = palette,
                        dailyVolumeMl = dailyVolumeMl,
                        dailyCount = 9,
                        nocturiaCount = nocturiaCount,
                        averageIntervalMillis = 3_600_000L,
                        compact = compact,
                        title = title
                    )
                }
            }
        }
    }

    private fun saveScreenshot() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val outputDirectory = InstrumentationRegistry.getArguments()
            .getString("additionalTestOutputDir")
            ?.let(::File)
            ?: instrumentation.targetContext.cacheDir
        val output = File(outputDirectory, SCREENSHOT_FILE_NAME)
        output.parentFile?.mkdirs()
        output.outputStream().use { stream ->
            composeRule.onRoot().captureToImage().asAndroidBitmap().compress(
                Bitmap.CompressFormat.PNG,
                100,
                stream
            )
        }
    }

    private companion object {
        const val SCREENSHOT_FILE_NAME = "main-summary-nocturia.png"
    }
}
