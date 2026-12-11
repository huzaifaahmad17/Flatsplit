package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import kotlin.math.roundToLong

private const val TAG = "OrderScreenshotScanner"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class ExtractedOrderProduct(
    val name: String,
    val pricePaise: Long,
)

data class ExtractedOrderResult(
    val orderTitle: String,
    val platform: String?,
    val orderId: String?,
    val products: List<ExtractedOrderProduct>,
)

class OrderScreenshotScanner {

    private val orderSchema = Schema.obj(
        properties = mapOf(
            "orderTitle" to Schema.string(
                description = "Short descriptive title for the order/bill, e.g. 'Zepto Grocery Order' or 'Swiggy Dinner'",
            ),
            "platform" to Schema.string(
                description = "Platform/store name if visible (Swiggy, Zomato, Zepto, Blinkit, Instamart, or Other)",
            ),
            "orderId" to Schema.string(
                description = "Order ID if visible on the screenshot, or empty string if absent",
            ),
            "products" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string(
                            description = "Individual product or food item name with quantity/weight if shown (e.g. '5kg Basmati Rice', 'Egg Tray (30 pcs)', '2x Paneer Bowl')",
                        ),
                        "priceRupees" to Schema.double(
                            description = "Final price in Indian Rupees (₹) for this specific product line item",
                        ),
                    ),
                ),
                description = "All individual products/items in the order. Never merge multiple distinct items into one grand total.",
            ),
        ),
        optionalProperties = listOf("platform", "orderId"),
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = orderSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T,
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun extractProductsFromScreenshot(bitmap: Bitmap): ExtractedOrderResult {
        val prompt = content {
            image(bitmap)
            text(
                """
                Analyze this food delivery or grocery/shopping order screenshot or bill receipt carefully.
                Focus strictly on extracting EVERY individual product or line item inside the order (do NOT collapse the order into a single total entry).
                For each product/item:
                - Extract the exact product name (and quantity/pack size if visible, e.g. '5kg Rice', 'Egg Tray 30 pcs', 'Amul Gold Milk').
                - Extract the item's price in INR (₹) as priceRupees. If delivery fee, platform fee, handling charge, or GST is shown as a distinct chargeable line item and not already included in item prices, include it as a separate item (e.g., 'Delivery & Taxes') so the sum of items reflects the payable bill accurately. If a discount applies, prefer the discounted net item price if displayed.
                Ignore 0-rupee promotional lines or 'Free' badges.
                Return valid JSON matching the schema.
                """.trimIndent()
            )
        }

        val jsonText = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("Could not read items from this screenshot. Please try a clearer image.")
        }

        val obj = JSONObject(jsonText)
        val orderTitle = obj.optString("orderTitle", "").trim().ifBlank { "Order Bill" }
        val platformRaw = obj.optString("platform", "").trim().takeIf { it.isNotBlank() }
        val orderIdRaw = obj.optString("orderId", "").trim().takeIf { it.isNotBlank() }
        val arr = obj.optJSONArray("products")
            ?: throw IllegalStateException("No individual products were found in this screenshot.")

        val products = buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val name = item.optString("name", "").trim()
                val priceRupees = item.optDouble("priceRupees", 0.0)
                val pricePaise = (priceRupees * 100.0).roundToLong()
                if (name.isNotBlank() && pricePaise > 0L) {
                    add(ExtractedOrderProduct(name = name.take(80), pricePaise = pricePaise))
                }
            }
        }

        if (products.isEmpty()) {
            throw IllegalStateException("No priced products could be detected in this screenshot.")
        }

        return ExtractedOrderResult(
            orderTitle = orderTitle.take(80),
            platform = platformRaw,
            orderId = orderIdRaw,
            products = products,
        )
    }
}
