package com.example.ui.components

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.example.model.AddressUiItem
import com.example.model.LocationPoint
import com.example.model.TimerAlertPrefs
import com.example.model.TimerSession
import com.example.model.computeSnappedTargetMillis
import com.example.service.MishwarAlarmScheduler
import com.example.util.WebIconSearchHelper
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.max

/**
 * Lightweight avatar displaying either a cached/remote icon URL or a crisp default pin.
 * Avoids spinning progress animations inside scrolling lists for 60fps smoothness.
 */
@Composable
fun AddressAvatar(
    imageUri: String?,
    size: Dp = 48.dp,
    modifier: Modifier = Modifier
) {
    val isWebUrl = !imageUri.isNullOrBlank() &&
        (imageUri.startsWith("http://") || imageUri.startsWith("https://"))

    if (isWebUrl) {
        val url = imageUri!!
        val context = LocalContext.current
        var bitmap by remember(url) {
            mutableStateOf(WebIconSearchHelper.getFromMemoryCache(url))
        }
        val knownFailed = remember(url) { WebIconSearchHelper.isKnownFailed(url) }

        if (bitmap == null && !knownFailed) {
            LaunchedEffect(url) {
                bitmap = WebIconSearchHelper.loadThumbnail(context, url)
            }
        }

        val loaded = bitmap
        if (loaded != null) {
            Image(
                bitmap = loaded,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), CircleShape)
            )
        } else {
            Box(
                modifier = modifier
                    .size(size)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Place,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(size * 0.5f)
                )
            }
        }
    } else {
        val legacySymbol = imageUri?.takeIf { it.isNotBlank() && it != "📍" }
        Box(
            modifier = modifier
                .size(size)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (legacySymbol != null) {
                Text(
                    text = legacySymbol,
                    fontSize = (size.value * 0.46f).sp
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Place,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(size * 0.5f)
                )
            }
        }
    }
}

/**
 * Compact Quick Timer Card:
 * - Idle: 4 crisp one-tap buttons (1h, 2h, 3h, 4h) snapped to nearest :00 / :15 / :30 / :45
 *   + interactive reminder toggles (30m, 10m, 5m).
 * - Active: Live HH:MM:SS countdown ticking ONLY while UI is visible (zero background battery).
 */
@Composable
fun QuickTimerCard(
    session: TimerSession,
    alertPrefs: TimerAlertPrefs,
    onToggleAlert: (Int) -> Unit,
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
            IdleTimerCard(
                alertPrefs = alertPrefs,
                onToggleAlert = onToggleAlert,
                onStartTimer = onStartTimer
            )
        } else {
            ActiveTimerCard(
                session = session,
                onToggleAlert = onToggleAlert,
                onAdjustMinutes = onAdjustMinutes,
                onCancelTimer = onCancelTimer
            )
        }
    }
}

@Composable
private fun IdleTimerCard(
    alertPrefs: TimerAlertPrefs,
    onToggleAlert: (Int) -> Unit,
    onStartTimer: (Int) -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Update once per minute ONLY while visible so snapped targets stay exact with zero battery cost
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val current = System.currentTimeMillis()
                now = current
                val millisToNextMinute = 60_000L - (current % 60_000L) + 150L
                delay(millisToNextMinute)
            }
        }
    }

    val timeFormat = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(22.dp),
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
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
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "مؤقت سريع",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "يُقرّب تلقائياً لأقرب تمام أو ربع أو نصف",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                listOf(1, 2, 3, 4).forEach { hours ->
                    val snappedMillis = remember(now / 60_000L, hours) {
                        computeSnappedTargetMillis(now, hours)
                    }
                    val targetStr = remember(snappedMillis) {
                        timeFormat.format(Date(snappedMillis))
                    }
                    Surface(
                        onClick = { onStartTimer(hours) },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 62.dp)
                            .testTag("btn_duration_${hours}h")
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(vertical = 9.dp, horizontal = 4.dp)
                        ) {
                            Text(
                                text = when (hours) {
                                    1 -> "1 ساعة"
                                    2 -> "ساعتان"
                                    else -> "$hours ساعات"
                                },
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = targetStr,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Interactive reminder pills: 30m, 10m, 5m
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.Notifications,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "تنبيه قبل:",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AlertTogglePill(
                    label = "30 د",
                    selected = alertPrefs.alert30Min,
                    onClick = { onToggleAlert(30) },
                    testTag = "alert_toggle_30m"
                )
                AlertTogglePill(
                    label = "10 د",
                    selected = alertPrefs.alert10Min,
                    onClick = { onToggleAlert(10) },
                    testTag = "alert_toggle_10m"
                )
                AlertTogglePill(
                    label = "5 د",
                    selected = alertPrefs.alert5Min,
                    onClick = { onToggleAlert(5) },
                    testTag = "alert_toggle_5m"
                )
            }
        }
    }
}

@Composable
private fun AlertTogglePill(
    label: String,
    selected: Boolean,
    passed: Boolean = false,
    onClick: () -> Unit,
    testTag: String
) {
    val bgColor = when {
        passed -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        selected -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    }
    val contentColor = when {
        passed -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
        selected -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val borderColor = if (selected && !passed) {
        MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .heightIn(min = 30.dp)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(12.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
            }
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = contentColor
            )
        }
    }
}

@Composable
private fun ActiveTimerCard(
    session: TimerSession,
    onToggleAlert: (Int) -> Unit,
    onAdjustMinutes: (Int) -> Unit,
    onCancelTimer: () -> Unit
) {
    val context = LocalContext.current
    var currentTime by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var canExactAlarm by remember { mutableStateOf(MishwarAlarmScheduler.canScheduleExactAlarms(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current

    // Only tick when app is actively in foreground (zero battery in background)
    LaunchedEffect(session.isActive, session.targetEndTimeMillis, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            canExactAlarm = MishwarAlarmScheduler.canScheduleExactAlarms(context)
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
                .padding(14.dp),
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

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = String.format(Locale.US, "%02d:%02d:%02d", hoursLeft, minutesLeft, secondsLeft),
                style = TextStyle(
                    fontSize = 38.sp,
                    fontWeight = FontWeight.Black,
                    fontFeatureSettings = "tnum",
                    letterSpacing = 1.5.sp,
                    color = accentColor
                ),
                modifier = Modifier.testTag("countdown_timer_text")
            )

            Spacer(modifier = Modifier.height(8.dp))

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = accentColor,
                trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Active reminder status / toggles
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "التنبيهات:",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AlertTogglePill(
                    label = "30 د",
                    selected = session.alert30Min,
                    passed = remainingSec <= 1800L,
                    onClick = { onToggleAlert(30) },
                    testTag = "active_alert_30m"
                )
                AlertTogglePill(
                    label = "10 د",
                    selected = session.alert10Min,
                    passed = remainingSec <= 600L,
                    onClick = { onToggleAlert(10) },
                    testTag = "active_alert_10m"
                )
                AlertTogglePill(
                    label = "5 د",
                    selected = session.alert5Min,
                    passed = remainingSec <= 300L,
                    onClick = { onToggleAlert(5) },
                    testTag = "active_alert_5m"
                )
            }

            if (!canExactAlarm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !isExpired) {
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(
                    onClick = {
                        try {
                            val intent = Intent(
                                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                Uri.parse("package:${context.packageName}")
                            )
                            context.startActivity(intent)
                        } catch (_: Exception) {
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.height(30.dp)
                ) {
                    Text(
                        text = "فعّل التنبيه الدقيق لضمان وصول التنبيه في وقته",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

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
 * Lightweight, shadow-free Address Book Item Card optimized for zero-jank LazyColumn scrolling.
 */
@Composable
fun AddressCardItem(
    item: AddressUiItem,
    onOpenMaps: (LocationHistoryEntity) -> Unit,
    onEdit: (LocationHistoryEntity) -> Unit,
    onDelete: (LocationHistoryEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val location = item.entity
    Surface(
        onClick = { onOpenMaps(location) },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.38f)),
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
            AddressAvatar(imageUri = location.imageUri, size = 48.dp)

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
                        tint = if (item.hasBeenUsed) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        },
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = item.usageSubtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (item.hasBeenUsed) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            IconButton(
                onClick = { onEdit(location) },
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Default.Edit,
                    contentDescription = "تعديل العنوان",
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            IconButton(
                onClick = { onDelete(location) },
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
 * Clean Add / Edit Address Modal Sheet.
 * GPS is strictly OFF unless the user taps "تحديد موقعي" or taps Save without coordinates.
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
    onFetchLocationClick: (forceFresh: Boolean) -> Unit,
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
    val canSave = isEdit || parsedManual != null || locationPreview != null || hasLocationPermission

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
            // Header with Live Icon Preview + On-Demand GPS Control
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
                            parsedManual != null -> {
                                Text(
                                    text = "✓ سيتم استخدام الإحداثيات اليدوية (بدون GPS)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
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
                                        text = "جاري التقاط الموقع لمرة واحدة...",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            locationPreview != null -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = if (locationPreview.addressName.isNotBlank())
                                            "✓ ${locationPreview.addressName}"
                                        else
                                            "✓ تم التقاط موقعك (الـ GPS متوقف)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.secondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    TextButton(
                                        onClick = { onFetchLocationClick(true) },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                        modifier = Modifier.height(28.dp)
                                    ) {
                                        Text("تحديث", fontSize = 11.sp)
                                    }
                                }
                            }
                            else -> {
                                Text(
                                    text = "الـ GPS متوقف لتوفير البطارية",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Explicit On-Demand GPS Capture Button (only when adding and not yet captured)
            if (!isEdit && hasLocationPermission && locationPreview == null && parsedManual == null) {
                OutlinedButton(
                    onClick = { onFetchLocationClick(false) },
                    enabled = !isFetchingLocation,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .testTag("capture_gps_btn")
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_my_location),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isFetchingLocation) "جاري تحديد الموقع..." else "تحديد موقعي الآن (GPS)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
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
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 110.dp)
                ) {
                    when {
                        isSearchingWebIcons -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(130.dp),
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
                                    .padding(16.dp),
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
                            val rows = remember(webIconResults) { webIconResults.chunked(4) }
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
                enabled = canSave && !isFetchingLocation,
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
                    text = when {
                        isEdit -> "حفظ التعديلات"
                        locationPreview == null && parsedManual == null -> "تحديد الموقع وحفظ العنوان"
                        else -> "حفظ العنوان"
                    },
                    fontSize = 15.sp,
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
        Icon(
            imageVector = Icons.Default.Place,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.size(22.dp)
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
