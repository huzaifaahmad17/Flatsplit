package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeliveryDining
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.ShoppingBasket
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.domain.DeadlineStatus
import com.example.ui.theme.LocalFlatSplitColors
import com.example.util.ReceiptImageUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun sectionIconForKey(key: String): ImageVector = when (key) {
    "shopping_basket" -> Icons.Filled.ShoppingBasket
    "bolt" -> Icons.Filled.Bolt
    "water_drop" -> Icons.Filled.WaterDrop
    "local_fire_department" -> Icons.Filled.LocalFireDepartment
    "home" -> Icons.Filled.Home
    "restaurant" -> Icons.Filled.Restaurant
    "cleaning_services" -> Icons.Filled.CleaningServices
    "delivery_dining" -> Icons.Filled.DeliveryDining
    "wifi" -> Icons.Filled.Wifi
    "celebration" -> Icons.Filled.Celebration
    "shopping_bag" -> Icons.Filled.ShoppingBag
    else -> Icons.AutoMirrored.Filled.ReceiptLong
}

val SectionIconOptions: List<Pair<String, String>> = listOf(
    "shopping_basket" to "Groceries",
    "bolt" to "Electricity",
    "water_drop" to "Water",
    "local_fire_department" to "Gas",
    "home" to "Rent",
    "restaurant" to "Food",
    "delivery_dining" to "Delivery",
    "cleaning_services" to "Cleaning",
    "wifi" to "Internet",
    "celebration" to "Party",
    "shopping_bag" to "Shopping",
    "receipt" to "General",
)

val SectionAccentOptions: List<Long> = listOf(
    0xFF4F46E5L,
    0xFF10B981L,
    0xFFF59E0BL,
    0xFF0EA5E9L,
    0xFFEC4899L,
    0xFFF97316L,
    0xFF8B5CF6L,
    0xFF14B8A6L,
    0xFF64748BL,
)

private val dateFormat = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
private val dateTimeFormat = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
private val timeFormat = SimpleDateFormat("hh:mm a", Locale.getDefault())

fun formatShortDate(millis: Long): String =
    if (millis <= 0L) "Unset" else dateFormat.format(Date(millis))

fun formatShortDateTime(millis: Long): String =
    if (millis <= 0L) "Just now" else dateTimeFormat.format(Date(millis))

fun formatTimeOnly(millis: Long): String =
    if (millis <= 0L) "" else timeFormat.format(Date(millis))

@Composable
fun MemberAvatar(
    name: String,
    colorHex: Long,
    photoUrl: String? = null,
    size: Dp = 38.dp,
) {
    val bgColor = Color(colorHex)
    val initial = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    if (!photoUrl.isNullOrBlank()) {
        AsyncImage(
            model = photoUrl,
            contentDescription = "$name profile picture",
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
            contentScale = ContentScale.Crop,
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(bgColor.copy(alpha = 0.14f))
                .border(1.dp, bgColor.copy(alpha = 0.35f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = initial,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = bgColor,
            )
        }
    }
}

@Composable
fun FlatCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable () -> Unit,
) {
    val semantic = LocalFlatSplitColors.current
    val baseModifier = if (onClick != null) {
        modifier.clickable(onClick = onClick)
    } else {
        modifier
    }
    Card(
        modifier = baseModifier,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, semantic.cardBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        content()
    }
}

@Composable
fun StatusPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = containerColor,
        shape = RoundedCornerShape(999.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun DeadlinePill(status: DeadlineStatus, dueMillis: Long) {
    val semantic = LocalFlatSplitColors.current
    val (bg, fg, label) = when (status) {
        DeadlineStatus.OVERDUE -> Triple(semantic.negativeContainer, semantic.onNegativeContainer, "Overdue • ${formatShortDate(dueMillis)}")
        DeadlineStatus.DUE_SOON -> Triple(semantic.pendingContainer, semantic.onPendingContainer, "Due Soon • ${formatShortDate(dueMillis)}")
        DeadlineStatus.UPCOMING -> Triple(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, "Due ${formatShortDate(dueMillis)}")
        DeadlineStatus.PAID -> Triple(semantic.positiveContainer, semantic.onPositiveContainer, "Paid • ${formatShortDate(dueMillis)}")
        DeadlineStatus.NO_DEADLINE -> Triple(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, "No due date")
    }
    StatusPill(text = label, containerColor = bg, contentColor = fg)
}

@Composable
fun ReceiptViewerDialog(
    title: String,
    receiptBase64: String,
    onDismiss: () -> Unit,
) {
    val bitmap = remember(receiptBase64) { ReceiptImageUtils.decodeBase64ToImageBitmap(receiptBase64) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close receipt preview")
                    }
                }
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = "Receipt attachment for $title",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit,
                        )
                    } else {
                        Text(
                            text = "Unable to decode receipt image.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SectionHeaderRow(
    title: String,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        if (actionLabel != null && onActionClick != null) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onActionClick)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}
