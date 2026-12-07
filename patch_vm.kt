    fun shareLocations(context: Context) {
        viewModelScope.launch {
            try {
                val locations = savedLocations.value
                val jsonArray = org.json.JSONArray()
                for (loc in locations) {
                    val obj = org.json.JSONObject()
                    obj.put("name", loc.name)
                    obj.put("latitude", loc.latitude)
                    obj.put("longitude", loc.longitude)
                    obj.put("timestamp", loc.timestamp)
                    obj.put("imageUri", loc.imageUri ?: "")
                    jsonArray.put(obj)
                }
                
                val sharedFolder = java.io.File(context.cacheDir, "shared")
                sharedFolder.mkdirs()
                val sharedFile = java.io.File(sharedFolder, "wasalat_locations_backup.json")
                sharedFile.writeText(jsonArray.toString(4))
                
                val uri = androidx.core.content.FileProvider.getUriForFile(
                    context, 
                    "${context.packageName}.fileprovider", 
                    sharedFile
                )
                
                val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(android.content.Intent.EXTRA_STREAM, uri)
                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                
                val chooser = android.content.Intent.createChooser(shareIntent, "مشاركة نسخة احتياطية للأماكن")
                chooser.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(chooser)
                
                addLog("تم تجهيز ملف الأماكن للمشاركة.")
            } catch (e: Exception) {
                addLog("فشل في تحضير المشاركة: ${e.message}")
            }
        }
    }

    private val _pendingImportUri = kotlinx.coroutines.flow.MutableStateFlow<android.net.Uri?>(null)
    val pendingImportUri: kotlinx.coroutines.flow.StateFlow<android.net.Uri?> = _pendingImportUri.asStateFlow()

    fun setPendingImportUri(uri: android.net.Uri?) {
        _pendingImportUri.value = uri
    }

    fun executeImport(context: Context, uri: android.net.Uri, replaceExisting: Boolean) {
        viewModelScope.launch {
            try {
                val jsonString = context.contentResolver.openInputStream(uri)?.use { inputStream ->
                    inputStream.bufferedReader().use { it.readText() }
                }
                
                if (jsonString != null) {
                    val jsonArray = org.json.JSONArray(jsonString)
                    
                    if (replaceExisting) {
                        val currentList = savedLocations.value
                        for (loc in currentList) {
                            locationRepository.deleteById(loc.id)
                        }
                    }
                    
                    var count = 0
                    for (i in 0 until jsonArray.length()) {
                        val obj = jsonArray.getJSONObject(i)
                        val entity = com.example.data.LocationHistoryEntity(
                            name = obj.optString("name", "بدون اسم"),
                            latitude = obj.optDouble("latitude", 0.0),
                            longitude = obj.optDouble("longitude", 0.0),
                            timestamp = obj.optLong("timestamp", System.currentTimeMillis()),
                            imageUri = obj.optString("imageUri", "").takeIf { it.isNotEmpty() }
                        )
                        locationRepository.insert(entity)
                        count++
                    }
                    addLog("تم استيراد $count مكان بنجاح.")
                }
            } catch (e: Exception) {
                addLog("فشل في استيراد السجل: ${e.message}")
            } finally {
                _pendingImportUri.value = null
            }
        }
    }
