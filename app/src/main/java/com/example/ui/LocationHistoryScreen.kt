package com.example.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.LocationHistoryEntity
import com.example.ui.components.AddressCardItem
import com.example.ui.components.LocationEditorBottomSheet
import com.example.ui.components.QuickTimerCard
import com.example.ui.components.getDayOfWeekName
import com.example.util.LocationHelper

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MainScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val savedLocations by viewModel.savedLocations.collectAsStateWithLifecycle()
    val timerSession by viewModel.timerSession.collectAsStateWithLifecycle()
    val pendingImportUri by viewModel.pendingImportUri.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val locationPreview by viewModel.currentLocationPreview.collectAsStateWithLifecycle()
    val isFetchingLocation by viewModel.isFetchingLocation.collectAsStateWithLifecycle()
    val webIconResults by viewModel.webIconResults.collectAsStateWithLifecycle()
    val isSearchingWebIcons by viewModel.isSearchingWebIcons.collectAsStateWithLifecycle()

    var showAddSheet by remember { mutableStateOf(false) }
    var editingLocation by remember { mutableStateOf<LocationHistoryEntity?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var showSearchBar by remember { mutableStateOf(false) }
    var groupByDay by remember { mutableStateOf(false) }
    var hasLocationPermission by remember {
        mutableStateOf(LocationHelper.hasLocationPermission(context))
    }

    val snackbarHostState = remember { SnackbarHostState() }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasLocationPermission = LocationHelper.hasLocationPermission(context)
        if (hasLocationPermission && showAddSheet) {
            viewModel.fetchCurrentLocationPreview()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.setPendingImportUri(uri)
        }
    }

    LaunchedEffect(statusMessage) {
        val msg = statusMessage ?: return@LaunchedEffect
        val actionLabel = if (viewModel.canUndoDelete && msg.startsWith("تم حذف")) "تراجع" else null
        val result = snackbarHostState.showSnackbar(
            message = msg,
            actionLabel = actionLabel,
            duration = SnackbarDuration.Short
        )
        if (result == SnackbarResult.ActionPerformed) {
            viewModel.undoLastDelete()
        }
        viewModel.clearStatusMessage()
    }

    val openAddAddressFlow = {
        viewModel.clearWebIconSearch()
        hasLocationPermission = LocationHelper.hasLocationPermission(context)
        if (!hasLocationPermission) {
            val perms = mutableListOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                perms.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            permissionLauncher.launch(perms.toTypedArray())
        } else {
            viewModel.fetchCurrentLocationPreview()
        }
        showAddSheet = true
    }

    val filteredLocations = remember(savedLocations, searchQuery) {
        if (searchQuery.isBlank()) savedLocations
        else savedLocations.filter { it.name.contains(searchQuery.trim(), ignoreCase = true) }
    }

    val groupedLocations = remember(filteredLocations, groupByDay) {
        if (!groupByDay) emptyMap()
        else filteredLocations.groupBy { "أيام ${getDayOfWeekName(it.timestamp)}" }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            MishwarTopBar(
                locationCount = savedLocations.size,
                onExportClick = { viewModel.shareLocations(context) },
                onImportClick = { importLauncher.launch(arrayOf("application/json", "*/*")) }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = openAddAddressFlow,
                icon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_add_location),
                        contentDescription = null
                    )
                },
                text = { Text("حفظ عنوان", fontWeight = FontWeight.Bold) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("add_location_fab")
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 640.dp)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Quick 1h / 2h / 3h / 4h Timer Card
                QuickTimerCard(
                    session = timerSession,
                    onStartTimer = { hours ->
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                        }
                        viewModel.startTimer(hours)
                    },
                    onAdjustMinutes = { viewModel.adjustTimerMinutes(it) },
                    onCancelTimer = { viewModel.cancelTimer() }
                )

                // 2. Address Book Header Row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "سجل العناوين",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "${savedLocations.size}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    if (savedLocations.isNotEmpty()) {
                        FilterChip(
                            selected = groupByDay,
                            onClick = { groupByDay = !groupByDay },
                            label = { Text("حسب اليوم", fontSize = 12.sp) },
                            leadingIcon = if (groupByDay) {
                                { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                            } else null,
                            modifier = Modifier.height(34.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        IconButton(
                            onClick = {
                                showSearchBar = !showSearchBar
                                if (!showSearchBar) searchQuery = ""
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("search_toggle_btn")
                        ) {
                            Icon(
                                imageVector = if (showSearchBar) Icons.Default.Close else Icons.Default.Search,
                                contentDescription = "بحث في العناوين",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Optional Search Bar
                AnimatedVisibility(visible = showSearchBar && savedLocations.isNotEmpty()) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("ابحث باسم العنوان...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "مسح البحث")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("search_address_input")
                    )
                }

                // 3. Address List or Empty State
                if (savedLocations.isEmpty()) {
                    EmptyAddressesState(
                        onAddClick = openAddAddressFlow,
                        onImportClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                } else if (filteredLocations.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "لا توجد نتائج مطابقة للبحث",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 88.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .testTag("address_list")
                    ) {
                        if (groupByDay) {
                            groupedLocations.forEach { (dayHeader, locs) ->
                                stickyHeader(key = "header_$dayHeader") {
                                    Surface(
                                        color = MaterialTheme.colorScheme.background,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = dayHeader,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(vertical = 4.dp, horizontal = 4.dp)
                                        )
                                    }
                                }
                                items(
                                    items = locs,
                                    key = { it.id },
                                    contentType = { "address_item" }
                                ) { loc ->
                                    AddressCardItem(
                                        location = loc,
                                        onOpenMaps = { openMapsNavigation(context, loc) },
                                        onEdit = {
                                            viewModel.clearWebIconSearch()
                                            editingLocation = loc
                                        },
                                        onDelete = { viewModel.deleteSavedLocation(loc) }
                                    )
                                }
                            }
                        } else {
                            items(
                                items = filteredLocations,
                                key = { it.id },
                                contentType = { "address_item" }
                            ) { loc ->
                                AddressCardItem(
                                    location = loc,
                                    onOpenMaps = { openMapsNavigation(context, loc) },
                                    onEdit = {
                                        viewModel.clearWebIconSearch()
                                        editingLocation = loc
                                    },
                                    onDelete = { viewModel.deleteSavedLocation(loc) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Add Address Sheet
    if (showAddSheet) {
        LocationEditorBottomSheet(
            existingLocation = null,
            locationPreview = locationPreview,
            isFetchingLocation = isFetchingLocation,
            hasLocationPermission = hasLocationPermission,
            webIconResults = webIconResults,
            isSearchingWebIcons = isSearchingWebIcons,
            onSearchWebIcons = { viewModel.searchWebIcons(it) },
            onRequestLocationPermission = {
                permissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            },
            onRetryFetchLocation = { viewModel.fetchCurrentLocationPreview() },
            onDismiss = { showAddSheet = false },
            onSave = { name, icon, manualLatLng ->
                viewModel.saveNewLocation(name, icon, manualLatLng)
                showAddSheet = false
            }
        )
    }

    // Edit Address Sheet
    editingLocation?.let { loc ->
        LocationEditorBottomSheet(
            existingLocation = loc,
            locationPreview = null,
            isFetchingLocation = false,
            hasLocationPermission = true,
            webIconResults = webIconResults,
            isSearchingWebIcons = isSearchingWebIcons,
            onSearchWebIcons = { viewModel.searchWebIcons(it) },
            onRequestLocationPermission = {},
            onRetryFetchLocation = {},
            onDismiss = { editingLocation = null },
            onSave = { updatedName, updatedIcon, _ ->
                viewModel.updateSavedLocation(
                    loc.copy(
                        name = updatedName.trim().ifBlank { loc.name },
                        imageUri = updatedIcon.takeIf { it.isNotBlank() }
                    )
                )
                editingLocation = null
            }
        )
    }

    // Import Confirmation Dialog (Preserved 100% compatible flow)
    pendingImportUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { viewModel.setPendingImportUri(null) },
            title = { Text("استيراد العناوين", fontWeight = FontWeight.Bold) },
            text = { Text("تم اختيار ملف النسخة الاحتياطية. هل ترغب بدمج العناوين مع الحالية أم استبدالها بالكامل؟") },
            confirmButton = {
                Button(onClick = { viewModel.executeImport(context, uri, replaceExisting = false) }) {
                    Text("دمج (إضافة)")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { viewModel.executeImport(context, uri, replaceExisting = true) }) {
                    Text("استبدال بالكامل")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MishwarTopBar(
    locationCount: Int = 0,
    onExportClick: () -> Unit = {},
    onImportClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    TopAppBar(
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "مشوار",
                    fontWeight = FontWeight.Black,
                    fontSize = 23.sp,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "العناوين والمؤقت",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        },
        actions = {
            IconButton(
                onClick = onImportClick,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("import_locations_btn")
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_download),
                    contentDescription = "استيراد العناوين",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (locationCount > 0) {
                IconButton(
                    onClick = onExportClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("export_locations_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = "تصدير ومشاركة العناوين",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background
        ),
        modifier = modifier
    )
}

@Composable
private fun EmptyAddressesState(
    onAddClick: () -> Unit,
    onImportClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_add_location),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp)
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "لا توجد عناوين محفوظة بعد",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "احفظ موقعك الحالي أو استعد نسختك الاحتياطية السابقة.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onAddClick,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_my_location),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("حفظ موقعي")
            }
            OutlinedButton(
                onClick = onImportClick,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_download),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("استيراد نسخة")
            }
        }
    }
}

private fun openMapsNavigation(context: android.content.Context, loc: LocationHistoryEntity) {
    val navUri = Uri.parse("google.navigation:q=${loc.latitude},${loc.longitude}")
    val mapIntent = Intent(Intent.ACTION_VIEW, navUri).apply {
        setPackage("com.google.android.apps.maps")
    }
    if (mapIntent.resolveActivity(context.packageManager) != null) {
        context.startActivity(mapIntent)
    } else {
        val webUri = Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${loc.latitude},${loc.longitude}")
        context.startActivity(Intent(Intent.ACTION_VIEW, webUri))
    }
}