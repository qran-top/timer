package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.WasalatApp
import com.example.data.LocationHistoryEntity
import com.example.data.TripPreferences
import com.example.model.AddressSortMode
import com.example.model.AddressUiItem
import com.example.model.DayAddressGroup
import com.example.model.LocationPoint
import com.example.model.TimerAlertPrefs
import com.example.model.TimerSession
import com.example.model.computeSnappedTargetMillis
import com.example.service.MishwarAlarmScheduler
import com.example.util.LocationHelper
import com.example.util.SoundAlarmManager
import com.example.util.WebIconSearchHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.Collator
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = TripPreferences(application)
    private val locationRepository = WasalatApp.repository

    val savedLocations: StateFlow<List<LocationHistoryEntity>> = locationRepository.allLocations
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val timerSession: StateFlow<TimerSession> = prefs.timerSessionFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TimerSession(isActive = false))

    private val _sortMode = MutableStateFlow(prefs.getSortMode())
    val sortMode: StateFlow<AddressSortMode> = _sortMode.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _alertPrefs = MutableStateFlow(prefs.getAlertPrefs())
    val alertPrefs: StateFlow<TimerAlertPrefs> = _alertPrefs.asStateFlow()

    /**
     * Precomputed flat list of address UI models sorted & formatted on Dispatchers.Default
     * so LazyColumn does zero Calendar / SimpleDateFormat / Collator work while scrolling.
     */
    val addressUiItems: StateFlow<List<AddressUiItem>> = combine(
        savedLocations,
        _searchQuery,
        _sortMode
    ) { locations, query, mode ->
        val trimmed = query.trim()
        val filtered = if (trimmed.isEmpty()) {
            locations
        } else {
            locations.filter { it.name.contains(trimmed, ignoreCase = true) }
        }

        val cal = Calendar.getInstance()
        val todayYear = cal.get(Calendar.YEAR)
        val todayDayOfYear = cal.get(Calendar.DAY_OF_YEAR)
        val dateFormat = SimpleDateFormat("dd/MM", Locale.US)

        val mapped = filtered.map { loc ->
            val hasUsed = loc.lastUsedTimestamp > 0L
            val effectiveTs = if (hasUsed) loc.lastUsedTimestamp else loc.timestamp
            cal.timeInMillis = effectiveTs
            val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
            val dayName = dayOfWeekArabicName(dayOfWeek)
            val isToday = cal.get(Calendar.YEAR) == todayYear &&
                cal.get(Calendar.DAY_OF_YEAR) == todayDayOfYear
            val dateStr = dateFormat.format(Date(effectiveTs))

            val subtitle = when {
                hasUsed && isToday -> "استُخدم اليوم ($dayName)"
                hasUsed -> "آخر استخدام: $dayName • $dateStr"
                isToday -> "حُفظ اليوم ($dayName)"
                else -> "حُفظ: $dayName • $dateStr"
            }

            AddressUiItem(
                entity = loc,
                dayOfWeek = dayOfWeek,
                dayHeaderLabel = dayName,
                usageSubtitle = subtitle,
                hasBeenUsed = hasUsed
            )
        }

        when (mode) {
            AddressSortMode.NAME -> {
                val collator = Collator.getInstance(Locale("ar")).apply {
                    strength = Collator.PRIMARY
                }
                mapped.sortedWith { a, b ->
                    collator.compare(a.entity.name.trim(), b.entity.name.trim())
                }
            }
            AddressSortMode.RECENT, AddressSortMode.DAY -> {
                mapped.sortedByDescending { item ->
                    if (item.hasBeenUsed) item.entity.lastUsedTimestamp else item.entity.timestamp
                }
            }
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * Precomputed day-of-week groups (starting from today's day of the week) for DAY sort mode.
     */
    val groupedAddressItems: StateFlow<List<DayAddressGroup>> = combine(
        addressUiItems,
        _sortMode
    ) { items, mode ->
        if (mode != AddressSortMode.DAY || items.isEmpty()) {
            emptyList()
        } else {
            val todayDow = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
            val weekOrder = listOf(
                Calendar.SATURDAY,
                Calendar.SUNDAY,
                Calendar.MONDAY,
                Calendar.TUESDAY,
                Calendar.WEDNESDAY,
                Calendar.THURSDAY,
                Calendar.FRIDAY
            )
            val startIdx = weekOrder.indexOf(todayDow).coerceAtLeast(0)
            val rotatedOrder = weekOrder.drop(startIdx) + weekOrder.take(startIdx)

            val byDay = items.groupBy { it.dayOfWeek }
            rotatedOrder.mapNotNull { dow ->
                val groupItems = byDay[dow] ?: return@mapNotNull null
                val isToday = dow == todayDow
                val dayName = dayOfWeekArabicName(dow)
                DayAddressGroup(
                    dayOfWeek = dow,
                    headerTitle = if (isToday) "اليوم • $dayName (${groupItems.size})" else "أيام $dayName (${groupItems.size})",
                    isToday = isToday,
                    items = groupItems
                )
            }
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _pendingImportUri = MutableStateFlow<Uri?>(null)
    val pendingImportUri: StateFlow<Uri?> = _pendingImportUri.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _currentLocationPreview = MutableStateFlow<LocationPoint?>(null)
    val currentLocationPreview: StateFlow<LocationPoint?> = _currentLocationPreview.asStateFlow()

    private val _isFetchingLocation = MutableStateFlow(false)
    val isFetchingLocation: StateFlow<Boolean> = _isFetchingLocation.asStateFlow()

    // Internet Icon Search state
    private val _webIconResults = MutableStateFlow<List<String>>(emptyList())
    val webIconResults: StateFlow<List<String>> = _webIconResults.asStateFlow()

    private val _isSearchingWebIcons = MutableStateFlow(false)
    val isSearchingWebIcons: StateFlow<Boolean> = _isSearchingWebIcons.asStateFlow()

    private var webSearchJob: Job? = null
    private var locationFetchJob: Job? = null
    private val _lastDeletedLocation = MutableStateFlow<LocationHistoryEntity?>(null)

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun setSortMode(mode: AddressSortMode) {
        _sortMode.value = mode
        prefs.saveSortMode(mode)
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    // --- Quick Countdown Timer (Snapped to nearest :00 / :15 / :30 / :45) ---

    fun toggleAlertPreference(minutes: Int) {
        val current = _alertPrefs.value
        val updated = when (minutes) {
            30 -> current.copy(alert30Min = !current.alert30Min)
            10 -> current.copy(alert10Min = !current.alert10Min)
            5 -> current.copy(alert5Min = !current.alert5Min)
            else -> current
        }
        _alertPrefs.value = updated
        prefs.saveAlertPrefs(updated)

        // If a timer is currently running, immediately update its alarms too
        val activeSession = timerSession.value
        if (activeSession.isActive) {
            val app = getApplication<Application>()
            val updatedSession = activeSession.copy(
                alert30Min = updated.alert30Min,
                alert10Min = updated.alert10Min,
                alert5Min = updated.alert5Min
            )
            prefs.saveTimerSession(updatedSession)
            MishwarAlarmScheduler.scheduleAlarms(app, updatedSession)
        }
    }

    fun startTimer(durationHours: Int) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val target = computeSnappedTargetMillis(now, durationHours)
            val alerts = _alertPrefs.value
            val session = TimerSession(
                isActive = true,
                durationHours = durationHours,
                startTimeMillis = now,
                targetEndTimeMillis = target,
                alert30Min = alerts.alert30Min,
                alert10Min = alerts.alert10Min,
                alert5Min = alerts.alert5Min
            )
            prefs.saveTimerSession(session)
            MishwarAlarmScheduler.scheduleAlarms(app, session)
            SoundAlarmManager.triggerQuickFeedbackVibration(app)
        }
    }

    fun adjustTimerMinutes(additionalMinutes: Int) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val current = timerSession.value
            if (!current.isActive) return@launch
            val cal = Calendar.getInstance().apply {
                timeInMillis = current.targetEndTimeMillis + (additionalMinutes * 60_000L)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val newTarget = maxOf(System.currentTimeMillis() + 60_000L, cal.timeInMillis)
            val updated = current.copy(targetEndTimeMillis = newTarget)
            prefs.saveTimerSession(updated)
            MishwarAlarmScheduler.scheduleAlarms(app, updated)
            SoundAlarmManager.triggerQuickFeedbackVibration(app)
        }
    }

    fun cancelTimer() {
        val app = getApplication<Application>()
        viewModelScope.launch {
            prefs.clearTimerSession()
            MishwarAlarmScheduler.cancelAlarms(app)
            SoundAlarmManager.stopAlerts()
            SoundAlarmManager.triggerQuickFeedbackVibration(app)
        }
    }

    fun stopActiveAlert() {
        SoundAlarmManager.stopAlerts()
    }

    // --- Internet Icon Search ---

    fun searchWebIcons(query: String) {
        val clean = query.trim()
        webSearchJob?.cancel()
        if (clean.isBlank()) {
            _webIconResults.value = emptyList()
            _isSearchingWebIcons.value = false
            return
        }
        webSearchJob = viewModelScope.launch {
            _isSearchingWebIcons.value = true
            _webIconResults.value = WebIconSearchHelper.searchWebImages(clean)
            _isSearchingWebIcons.value = false
        }
    }

    fun clearWebIconSearch() {
        webSearchJob?.cancel()
        _webIconResults.value = emptyList()
        _isSearchingWebIcons.value = false
    }

    // --- Strictly On-Demand GPS (Zero background / idle battery drain) ---

    fun checkCachedLocationOnly() {
        val app = getApplication<Application>()
        locationFetchJob?.cancel()
        _currentLocationPreview.value = null
        _isFetchingLocation.value = false
        locationFetchJob = viewModelScope.launch {
            val cached = LocationHelper.getRecentCachedLocationWithoutGps(app)
            if (cached != null) {
                _currentLocationPreview.value = cached
            }
        }
    }

    fun fetchCurrentLocationPreview(forceFreshFix: Boolean = false) {
        val app = getApplication<Application>()
        locationFetchJob?.cancel()
        locationFetchJob = viewModelScope.launch {
            _isFetchingLocation.value = true
            try {
                _currentLocationPreview.value = LocationHelper.getCurrentLocation(
                    context = app,
                    forceFreshFix = forceFreshFix
                )
            } finally {
                _isFetchingLocation.value = false
            }
        }
    }

    fun cancelLocationFetch() {
        locationFetchJob?.cancel()
        locationFetchJob = null
        _isFetchingLocation.value = false
        _currentLocationPreview.value = null
    }

    override fun onCleared() {
        super.onCleared()
        locationFetchJob?.cancel()
        webSearchJob?.cancel()
    }

    // --- Address Book ---

    fun markLocationUsed(location: LocationHistoryEntity) {
        viewModelScope.launch {
            locationRepository.markUsed(location.id, System.currentTimeMillis())
        }
    }

    fun saveNewLocation(
        rawName: String,
        icon: String,
        manualLatLng: Pair<Double, Double>? = null
    ) {
        val app = getApplication<Application>()
        locationFetchJob?.cancel()
        viewModelScope.launch {
            val coords = if (manualLatLng != null) {
                LocationPoint(latitude = manualLatLng.first, longitude = manualLatLng.second)
            } else {
                _currentLocationPreview.value ?: run {
                    _isFetchingLocation.value = true
                    try {
                        LocationHelper.getCurrentLocation(app)
                    } finally {
                        _isFetchingLocation.value = false
                    }
                }
            }

            if (coords == null) {
                _statusMessage.value = "تعذر تحديد الموقع، اضغط تحديد الموقع أو فعّل الـ GPS أو أدخل الإحداثيات"
                return@launch
            }

            val finalName = rawName.trim().ifBlank {
                coords.addressName.ifBlank {
                    val dateStr = SimpleDateFormat("dd/MM HH:mm", Locale.US).format(Date())
                    "عنوان $dateStr"
                }
            }

            val now = System.currentTimeMillis()
            val entity = LocationHistoryEntity(
                name = finalName,
                latitude = coords.latitude,
                longitude = coords.longitude,
                timestamp = now,
                imageUri = icon.takeIf { it.isNotBlank() },
                lastUsedTimestamp = now
            )
            locationRepository.insert(entity)
            _currentLocationPreview.value = null
            SoundAlarmManager.triggerQuickFeedbackVibration(app)
            _statusMessage.value = "تم حفظ \"$finalName\" ✓"
        }
    }

    fun updateSavedLocation(location: LocationHistoryEntity) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            locationRepository.update(location)
            SoundAlarmManager.triggerQuickFeedbackVibration(app)
            _statusMessage.value = "تم تحديث العنوان ✓"
        }
    }

    fun deleteSavedLocation(location: LocationHistoryEntity) {
        viewModelScope.launch {
            _lastDeletedLocation.value = location
            locationRepository.deleteById(location.id)
            _statusMessage.value = "تم حذف \"${location.name}\""
        }
    }

    fun undoLastDelete() {
        val last = _lastDeletedLocation.value ?: return
        viewModelScope.launch {
            locationRepository.insert(last.copy(id = 0))
            _lastDeletedLocation.value = null
        }
    }

    val canUndoDelete: Boolean
        get() = _lastDeletedLocation.value != null

    // --- Export / Import (100% Backward Compatible JSON Format) ---

    fun shareLocations(context: Context) {
        viewModelScope.launch {
            try {
                val locations = savedLocations.value
                if (locations.isEmpty()) {
                    _statusMessage.value = "لا توجد عناوين لتصديرها"
                    return@launch
                }

                val uriForFile = withContext(Dispatchers.IO) {
                    val jsonArray = JSONArray()
                    for (loc in locations) {
                        val obj = JSONObject()
                        obj.put("name", loc.name)
                        obj.put("latitude", loc.latitude)
                        obj.put("longitude", loc.longitude)
                        obj.put("timestamp", loc.timestamp)
                        obj.put("imageUri", loc.imageUri ?: "")
                        if (loc.lastUsedTimestamp > 0L) {
                            obj.put("lastUsedTimestamp", loc.lastUsedTimestamp)
                        }
                        jsonArray.put(obj)
                    }

                    val sharedFolder = File(context.cacheDir, "shared")
                    sharedFolder.mkdirs()
                    val sharedFile = File(sharedFolder, "wasalat_locations_backup.json")
                    sharedFile.writeText(jsonArray.toString(4))

                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        sharedFile
                    )
                }

                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_STREAM, uriForFile)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }

                val chooser = Intent.createChooser(shareIntent, "مشاركة نسخة احتياطية للعناوين")
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(chooser)
            } catch (e: Exception) {
                _statusMessage.value = "فشل في تجهيز التصدير: ${e.message}"
            }
        }
    }

    fun setPendingImportUri(uri: Uri?) {
        _pendingImportUri.value = uri
    }

    fun executeImport(context: Context, uri: Uri, replaceExisting: Boolean) {
        viewModelScope.launch {
            try {
                val importedEntities = withContext(Dispatchers.IO) {
                    val jsonString = context.contentResolver.openInputStream(uri)?.use { inputStream ->
                        inputStream.bufferedReader().use { it.readText() }
                    } ?: return@withContext emptyList<LocationHistoryEntity>()

                    val jsonArray = JSONArray(jsonString)
                    buildList {
                        for (i in 0 until jsonArray.length()) {
                            val obj = jsonArray.getJSONObject(i)
                            add(
                                LocationHistoryEntity(
                                    name = obj.optString("name", "بدون اسم"),
                                    latitude = obj.optDouble("latitude", 0.0),
                                    longitude = obj.optDouble("longitude", 0.0),
                                    timestamp = obj.optLong("timestamp", System.currentTimeMillis()),
                                    imageUri = obj.optString("imageUri", "").takeIf { it.isNotEmpty() },
                                    lastUsedTimestamp = obj.optLong("lastUsedTimestamp", 0L)
                                )
                            )
                        }
                    }
                }

                if (replaceExisting) {
                    locationRepository.replaceAll(importedEntities)
                } else {
                    locationRepository.insertAll(importedEntities)
                }
                _statusMessage.value = "تم استيراد ${importedEntities.size} عنوان بنجاح ✓"
            } catch (e: Exception) {
                _statusMessage.value = "فشل في استيراد الملف: ${e.message}"
            } finally {
                _pendingImportUri.value = null
            }
        }
    }

    private fun dayOfWeekArabicName(dayOfWeek: Int): String = when (dayOfWeek) {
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
