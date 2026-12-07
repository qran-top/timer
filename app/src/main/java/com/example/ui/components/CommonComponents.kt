package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.R
import com.example.data.LocationHistoryEntity
import com.example.model.LocationPoint
import com.example.model.TimerSession
import com.example.util.WebIconSearchHelper
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.max

/**
 * Displays either a cached/remote internet icon URL or a clean default location pin.
 */
@Composable
fun AddressAvatar(
    imageUri: String?,
    size: Dp = 50.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isWebUrl = !imageUri.isNullOrBlank() &&
        (imageUri.startsWith("http://") || imageUri.startsWith("https://"))

    if (isWebUrl) {
        var bitmap by remember(imageUri) {
            mutableStateOf(WebIconSearchHelper.getFromMemoryCache(imageUri))
        }
        var loadFailed by remember(imageUri) { mutableStateOf(false) }

        LaunchedEffect(imageUri) {
            if (bitmap != null) return@LaunchedEffect
            loadFailed = false
            bitmap = WebIconSearchHelper.loadThumbnail(context, imageUri!!)
            if (bitmap == null) loadFailed = true
        }

        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(Color.White)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            val loaded = bitmap
            if (loaded != null) {
                Image(
                    bitmap = loaded,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (loadFailed) {
                Icon(
                    imageVector = Icons.Default.Place,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(size * 0.5f)
                )
            } else {
                CircularProgressIndicator(
                    modifier = Modifier.size(size * 0.36f),
                    strokeWidth = 2.dp
                )
            }
        }
    } else {
        val legacySymbol = imageUri?.takeIf { it.isNotBlank() && it != "📍" }
        Box(
            modifier = modifier
                .size(size)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (legacySymbol != null) {
                Text(
                    text = legacySymbol,
                    fontSize = (size.value * 0.48f).sp
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Place,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(size * 0.52f)
                )
            }
        }
    }
}

/**
 * Compact Quick Timer Card:
 * - Idle: 4 crisp one-tap buttons (1h, 2h, 3h, 4h) starting immediately from now.
 * - Active: Live HH:MM:SS countdown ticking ONLY while UI is visible (zero background battery).
 */
@Composable
fun QuickTimerCard(
    session: TimerSession,
    onStartTimer: (Int) -> Unit,
    onAdjustMinutes: (Int) -> Unit,
    onCancelTimer: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedContent(
        targetState = session.isActive,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "timer_mode",
        modifier = modifier
    ) { isActive ->
        if (!isActive) {
            IdleTimerCard(onStartTimer = onStartTimer)
        } else {
            ActiveTimerCard(
                session = session,
                onAdjustMinutes = onAdjustMinutes,
                onCancelTimer = onCancelTimer
            )
        }
    }
}

@Composable
private fun IdleTimerCard(
    onStartTimer: (Int) -> Unit
) {
    val now = remember { System.currentTimeMillis() }
    val timeFormat = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
        tonalElevation = 2.dp,
        shadowElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("timer_picker_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_timer),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "مؤقت سريع",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "تنبيه 30د • 10د • 5د",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                listOf(1, 2, 3, 4).forEach { hours ->
                    val targetStr = timeFormat.format(Date(now + hours * 3600_000L))
                    Surface(
                        onClick = { onStartTimer(hours) },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 64.dp)
                            .testTag("btn_duration_${hours}h")
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp)
                        ) {
                            Text(
                                text = when (hours) {
                                    1 -> "1 ساعة"
                                    2 -> "ساعتان"
                                    else -> "$hours ساعات"
                                },
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = targetStr,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveTimerCard(
    session: TimerSession,
    onAdjustMinutes: (Int) -> Unit,
    onCancelTimer: () -> Unit
) {
    var currentTime by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lifecycleOwner = LocalLifecycleOwner.current

    // Only tick when app is actively in foreground (zero battery in background)
    LaunchedEffect(session.isActive, session.targetEndTimeMillis, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (session.isActive) {
                currentTime = System.currentTimeMillis()
                delay(1000L)
            }
        }
    }

    val remainingMillis = max(0L, session.targetEndTimeMillis - currentTime)
    val totalDurationMillis = max(1L, session.targetEndTimeMillis - session.startTimeMillis)
    val progress = ((totalDurationMillis - remainingMillis).toFloat() / totalDurationMillis.toFloat()).coerceIn(0f, 1f)

    val remainingSec = remainingMillis / 1000L
    val hoursLeft = remainingSec / 3600L
    val minutesLeft = (remainingSec % 3600L) / 60L
    val secondsLeft = remainingSec % 60L

    val isExpired = remainingSec <= 0L
    val isUrgent = remainingSec in 1L..600L

    val endTimeStr = remember(session.targetEndTimeMillis) {
        SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date(session.targetEndTimeMillis))
    }

    val cardBg by animateColorAsState(
        targetValue = when {
            isExpired -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
            isUrgent -> Color(0xFFFEF3C7)
            else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        },
        label = "timer_bg"
    )

    val accentColor = when {
        isExpired -> MaterialTheme.colorScheme.error
        isUrgent -> Color(0xFFD97706)
        else -> MaterialTheme.colorScheme.primary
    }

    Surface(
        color = cardBg,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.3f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("active_countdown_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    color = accentColor,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = when {
                            isExpired -> "انتهى المؤقت"
                            remainingSec <= 300L -> "باقي أقل من 5 دقائق"
                            isUrgent -> "باقي أقل من 10 دقائق"
                            remainingSec <= 1800L -> "باقي أقل من 30 دقيقة"
                            else -> "مؤقت ${session.durationHours} س"
                        },
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "ينتهي: $endTimeStr",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isUrgent && !isExpired) Color(0xFF92400E) else MaterialTheme.colorScheme.onSurface
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = String.format(Locale.US, "%02d:%02d:%02d", hoursLeft, minutesLeft, secondsLeft),
                style = TextStyle(
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Black,
                    fontFeatureSettings = "tnum",
                    letterSpacing = 1.5.sp,
                    color = accentColor
                ),
                modifier = Modifier.testTag("countdown_timer_text")
            )

            Spacer(modifier = Modifier.height(10.dp))

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = accentColor,
                trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = { onAdjustMinutes(15) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("btn_add_15m")
                ) {
                    Text("+15 د", fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = { onAdjustMinutes(-15) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("btn_sub_15m")
                ) {
                    Text("-15 د", fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = onCancelTimer,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier
                        .weight(1.2f)
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("cancel_session_btn")
                ) {
                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("إيقاف", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/**
 * Address Book Item Card
 */
@Composable
fun AddressCardItem(
    location: LocationHistoryEntity,
    onOpenMaps: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onOpenMaps,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("address_item_${location.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AddressAvatar(imageUri = location.imageUri, size = 50.dp)

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = location.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(R.drawable.ic_directions),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = getDayOfWeekName(location.timestamp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            IconButton(
                onClick = onEdit,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = "تعديل العنوان",
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "حذف العنوان",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

/**
 * Clean Add / Edit Address Modal Sheet (No quick presets, features Web Icon Search like WhatsApp!)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocationEditorBottomSheet(
    existingLocation: LocationHistoryEntity? = null,
    locationPreview: LocationPoint?,
    isFetchingLocation: Boolean,
    hasLocationPermission: Boolean,
    webIconResults: List<String>,
    isSearchingWebIcons: Boolean,
    onSearchWebIcons: (String) -> Unit,
    onRequestLocationPermission: () -> Unit,
    onRetryFetchLocation: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (name: String, icon: String, manualLatLng: Pair<Double, Double>?) -> Unit
) {
    val isEdit = existingLocation != null
    var name by remember { mutableStateOf(existingLocation?.name ?: "") }
    var selectedIcon by remember {
        mutableStateOf(existingLocation?.imageUri?.takeUnless { it == "📍" } ?: "")
    }
    var webQuery by remember { mutableStateOf(existingLocation?.name ?: "") }
    var showManualCoords by remember { mutableStateOf(false) }
    var manualCoordsText by remember { mutableStateOf("") }

    val keyboardController = LocalSoftwareKeyboardController.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val parsedManual = remember(manualCoordsText) { parseCoordinatesFromText(manualCoordsText) }
    val canSave = isEdit || locationPreview != null || parsedManual != null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header with Live Icon Preview + GPS Status + Quick Top Save
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                AddressAvatar(imageUri = selectedIcon, size = 46.dp)
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isEdit) "تعديل العنوان" else "حفظ عنوان جديد",
                        style = MaterialTheme.typography.titleLarge
                    )
                    if (!isEdit) {
                        when {
                            !hasLocationPermission -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "يلزم إذن الموقع",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    TextButton(
                                        onClick = onRequestLocationPermission,
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                    ) {
                                        Text("منح الإذن", fontSize = 12.sp)
                                    }
                                }
                            }
                            isFetchingLocation -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(12.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "جاري تحديد موقعك...",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            locationPreview != null -> {
                                Text(
                                    text = if (locationPreview.addressName.isNotBlank())
                                        "✓ ${locationPreview.addressName}"
                                    else
                                        "✓ تم تحديد موقعك الحالي",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            else -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "تعذر تحديد الموقع",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    TextButton(
                                        onClick = onRetryFetchLocation,
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                    ) {
                                        Text("تحديث", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Address Name Field
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("اسم العنوان") },
                placeholder = {
                    Text(
                        locationPreview?.addressName?.takeIf { it.isNotBlank() }
                            ?: "اكتب اسم المكان..."
                    )
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("location_name_input"),
                shape = RoundedCornerShape(14.dp)
            )

            // Web Icon Search Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_globe),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "بحث صور بالإنترنت",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.weight(1f))
                if (selectedIcon.isNotBlank()) {
                    TextButton(
                        onClick = { selectedIcon = "" },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) {
                        Text("إزالة الصورة", fontSize = 12.sp)
                    }
                }
            }

            // Fixed Web Search Bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = webQuery,
                    onValueChange = { webQuery = it },
                    placeholder = { Text("ابحث: مطعم، قهوة، مسجد، شعار...") },
                    singleLine = true,
                    trailingIcon = {
                        if (webQuery.isNotEmpty()) {
                            IconButton(onClick = { webQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "مسح")
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            keyboardController?.hide()
                            onSearchWebIcons(webQuery.ifBlank { name })
                        }
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("web_icon_search_input")
                )
                FilledIconButton(
                    onClick = {
                        keyboardController?.hide()
                        val q = webQuery.ifBlank { name }
                        if (webQuery.isBlank() && name.isNotBlank()) webQuery = name
                        onSearchWebIcons(q)
                    },
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("web_icon_search_btn")
                ) {
                    Icon(Icons.Default.Search, contentDescription = "بحث بالإنترنت")
                }
            }

            // Scrollable Middle Area (bounded so bottom Save button is ALWAYS visible!)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 280.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp)
                ) {
                    when {
                        isSearchingWebIcons -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(140.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "جاري البحث في الإنترنت...",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        webIconResults.isEmpty() -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "اكتب كلمة واضغط بحث لعرض صور وأيقونات من الإنترنت",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                        else -> {
                            val rows = webIconResults.chunked(4)
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(10.dp)
                            ) {
                                rows.forEach { rowUrls ->
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        rowUrls.forEach { url ->
                                            val isSelected = selectedIcon == url
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .aspectRatio(1f)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(Color.White)
                                                    .border(
                                                        width = if (isSelected) 3.dp else 1.dp,
                                                        color = if (isSelected) MaterialTheme.colorScheme.primary
                                                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                                        shape = RoundedCornerShape(14.dp)
                                                    )
                                                    .clickable { selectedIcon = url },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                WebResultThumbnail(url = url)
                                            }
                                        }
                                        repeat(4 - rowUrls.size) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Optional manual coordinates / Google Maps link toggle
                if (!isEdit) {
                    TextButton(
                        onClick = { showManualCoords = !showManualCoords },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                    ) {
                        Text(
                            text = if (showManualCoords) "إخفاء الإحداثيات اليدوية" else "أو لصق إحداثيات / رابط خرائط جوجل",
                            fontSize = 12.sp
                        )
                    }

                    if (showManualCoords) {
                        OutlinedTextField(
                            value = manualCoordsText,
                            onValueChange = { manualCoordsText = it },
                            label = { Text("إحداثيات (مثال: 24.7136, 46.6753)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        )
                    }
                }
            }

            // Pinned Save Action Button (ALWAYS visible without scrolling!)
            Button(
                onClick = {
                    onSave(
                        name,
                        selectedIcon,
                        parsedManual
                    )
                },
                enabled = canSave,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
                    .height(52.dp)
                    .testTag("save_location_confirm_btn")
            ) {
                Icon(Icons.Default.Check, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isEdit) "حفظ التعديلات" else "حفظ العنوان",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun WebResultThumbnail(url: String) {
    val context = LocalContext.current
    var bitmap by remember(url) {
        mutableStateOf(WebIconSearchHelper.getFromMemoryCache(url))
    }

    LaunchedEffect(url) {
        if (bitmap == null) {
            bitmap = WebIconSearchHelper.loadThumbnail(context, url)
        }
    }

    val loaded = bitmap
    if (loaded != null) {
        Image(
            bitmap = loaded,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    } else {
        CircularProgressIndicator(
            modifier = Modifier.size(20.dp),
            strokeWidth = 2.dp
        )
    }
}

fun parseCoordinatesFromText(text: String): Pair<Double, Double>? {
    if (text.isBlank()) return null
    val regex = Regex("""(-?\d+\.\d+)\s*,\s*(-?\d+\.\d+)""")
    val match = regex.find(text) ?: return null
    val lat = match.groupValues[1].toDoubleOrNull() ?: return null
    val lng = match.groupValues[2].toDoubleOrNull() ?: return null
    if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return null
    return lat to lng
}

fun getDayOfWeekName(timestamp: Long): String {
    val cal = Calendar.getInstance()
    cal.timeInMillis = timestamp
    return when (cal.get(Calendar.DAY_OF_WEEK)) {
        Calendar.SATURDAY -> "السبت"
        Calendar.SUNDAY -> "الأحد"
        Calendar.MONDAY -> "الإثنين"
        Calendar.TUESDAY -> "الثلاثاء"
        Calendar.WEDNESDAY -> "الأربعاء"
        Calendar.THURSDAY -> "الخميس"
        Calendar.FRIDAY -> "الجمعة"
        else -> "أخرى"
    }
}
