package com.ngareader.ui.common

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import coil.ImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import coil.request.SuccessResult
import com.ngareader.core.model.PostImage
import com.ngareader.ui.theme.NGAReaderTheme
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ReaderImageGalleryTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun opensTheSelectedOriginalAndArbitratesPagingAndZoomGestures() {
        val context = compose.activity
        val loaded = CopyOnWriteArrayList<String>()
        val bitmap = Bitmap.createBitmap(480, 320, Bitmap.Config.ARGB_8888).apply {
            Canvas(this).drawRect(0f, 80f, 480f, 240f, Paint().apply { color = android.graphics.Color.GREEN })
        }
        val imageLoader = ImageLoader.Builder(context).components {
            add(Interceptor { chain ->
                loaded += chain.request.data.toString()
                SuccessResult(BitmapDrawable(context.resources, bitmap), chain.request, DataSource.MEMORY)
            })
        }.build()
        val images = (1..3).map { index ->
            val original = "https://img.nga.cn/attachments/image$index.png"
            PostImage("$original.thumb.jpg", original)
        }
        try {
            compose.setContent {
                NGAReaderTheme { ReaderImageGrid(images, imageLoader) }
            }
            compose.onAllNodesWithContentDescription("帖子图片")[1].performClick()
            compose.onNodeWithText("2 / 3").assertIsDisplayed()
            compose.waitUntil(5_000) { images[1].originalUrl in loaded }

            val dialog = compose.onNode(isDialog())
            dialog.performTouchInput { swipeLeft() }
            compose.onNodeWithText("3 / 3").assertIsDisplayed()
            dialog.performTouchInput { swipeRight() }
            compose.onNodeWithText("2 / 3").assertIsDisplayed()
            compose.waitUntil(5_000) { centerGreen() }

            assertFalse(upperImageGreen())
            dialog.performTouchInput { doubleClick(center) }
            assertTrue(upperImageGreen())
            dialog.performTouchInput { swipeLeft() }
            compose.onNodeWithText("2 / 3").assertIsDisplayed()
            dialog.performTouchInput { doubleClick(center) }
            assertFalse(upperImageGreen())

            dialog.performTouchInput {
                pinch(
                    start0 = Offset(center.x - width * 0.08f, center.y),
                    end0 = Offset(center.x - width * 0.25f, center.y),
                    start1 = Offset(center.x + width * 0.08f, center.y),
                    end1 = Offset(center.x + width * 0.25f, center.y),
                )
            }
            assertTrue(upperImageGreen())
            compose.onNodeWithText("2 / 3").assertIsDisplayed()
            dialog.performTouchInput {
                pinch(
                    start0 = Offset(center.x - width * 0.25f, center.y),
                    end0 = Offset(center.x - width * 0.06f, center.y),
                    start1 = Offset(center.x + width * 0.25f, center.y),
                    end1 = Offset(center.x + width * 0.06f, center.y),
                )
            }
            assertFalse(upperImageGreen())
            dialog.performTouchInput { swipeRight() }
            compose.onNodeWithText("1 / 3").assertIsDisplayed()
            compose.onNodeWithText("关闭").performClick()
            dialog.assertDoesNotExist()
        } finally {
            imageLoader.shutdown()
        }
    }

    private fun centerGreen() = imageGreenAboveCenter(0f)
    private fun upperImageGreen() = imageGreenAboveCenter(0.375f)

    private fun imageGreenAboveCenter(fraction: Float): Boolean {
        val pixels = compose.onNode(isDialog()).captureToImage().toPixelMap()
        val fittedHeight = minOf(pixels.height.toFloat(), pixels.width * (320f / 480f))
        val y = (pixels.height / 2f - fittedHeight * fraction).toInt()
        return pixels[pixels.width / 2, y].green > 0.8f
    }
}
