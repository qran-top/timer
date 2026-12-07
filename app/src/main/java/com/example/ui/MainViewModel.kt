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
import com.example.model.LocationPoint
import com.example.model.TimerSession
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = TripPreferences(application)
    private val locationRepository = WasalatApp.repository

    val savedLocations: StateFlow<List<LocationHistoryEntity>> = locationRepository.allLocations
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val timerSession: StateFlow<TimerSession> = prefs.timerSessionFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TimerSession(isActive = false))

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
    private val _lastDeletedLocation = MutableStateFlow<LocationHistoryEntity?>(null)

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    // --- Quick Countdown Timer (1h, 2h, 3h, 4h) ---

    fun startTimer(durationHours: Int) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val target = now + (durationHours * 3600_000L)
            val session = TimerSession(
                isActive = true,
                durationHours = durationHours,
                startTimeMillis = now,
                targetEndTimeMillis = target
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
            val newTarget = maxOf(
                System.currentTimeMillis() + 60_000L,
                current.targetEndTimeMillis + (additionalMinutes * 60_000L)
            )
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

    // --- Address Book (Lightweight & Fast) ---

    fun fetchCurrentLocationPreview() {
        val app = getApplication<Application>()
        viewModelScope.launch {
            _isFetchingLocation.value = true
            _currentLocationPreview.value = LocationHelper.getCurrentLocation(app)
            _isFetchingLocation.value = false
        }
    }

    fun saveNewLocation(
        rawName: String,
        icon: String,
        manualLatLng: Pair<Double, Double>? = null
    ) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val coords = manualLatLng?.let {
                LocationPoint(latitude = it.first, longitude = it.second)
            } ?: _currentLocationPreview.value ?: LocationHelper.getCurrentLocation(app)

            if (coords == null) {
                _statusMessage.value = "تعذر تحديد الموقع، يرجى تفعيل الـ GPS أو إدخال الإحداثيات"
                return@launch
            }

            val finalName = rawName.trim().ifBlank {
                coords.addressName.ifBlank {
                    val dateStr = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date())
                    "عنوان $dateStr"
                }
            }

            val entity = LocationHistoryEntity(
                name = finalName,
                latitude = coords.latitude,
                longitude = coords.longitude,
                timestamp = System.currentTimeMillis(),
                imageUri = icon.takeIf { it.isNotBlank() }
            )
            locationRepository.insert(entity)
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
                                    imageUri = obj.optString("imageUri", "").takeIf { it.isNotEmpty() }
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
}
