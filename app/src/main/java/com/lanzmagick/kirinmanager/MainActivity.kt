package com.lanzmagick.kirinmanager

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lanzmagick.kirinmanager.data.CachedPatchCatalog
import com.lanzmagick.kirinmanager.data.ImportedPackage
import com.lanzmagick.kirinmanager.data.PackageImportException
import com.lanzmagick.kirinmanager.data.PackageImportRepository
import com.lanzmagick.kirinmanager.data.PatchSourceException
import com.lanzmagick.kirinmanager.data.PatchSourceRepository
import com.lanzmagick.kirinmanager.patch.api.PatchApkType
import com.lanzmagick.kirinmanager.patch.api.PatchCompatibilityResult
import com.lanzmagick.kirinmanager.patch.api.PatchCompatibilityState
import com.lanzmagick.kirinmanager.patch.api.PatchDescriptor
import com.lanzmagick.kirinmanager.patch.api.PatchFormFactor
import com.lanzmagick.kirinmanager.patch.api.PatchTargetContext
import com.lanzmagick.kirinmanager.patch.api.PatchOptionValue
import com.lanzmagick.kirinmanager.patch.api.PatchOptionValidator
import com.lanzmagick.kirinmanager.patch.api.TogglePatchOption
import com.lanzmagick.kirinmanager.patch.api.TextPatchOption
import com.lanzmagick.kirinmanager.patch.api.ChoicePatchOption
import com.lanzmagick.kirinmanager.patch.api.SliderPatchOption
import com.lanzmagick.kirinmanager.patch.api.ColorPatchOption
import com.lanzmagick.kirinmanager.patch.api.AppTargetRegistry
import com.lanzmagick.kirinmanager.patch.api.PatchSource
import com.lanzmagick.kirinmanager.patch.TargetPatchModuleRegistry
import com.lanzmagick.kirinmanager.patch.engine.PatchCompatibilityEvaluator
import com.lanzmagick.kirinmanager.patch.engine.PatchPlanResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    KirinManagerApp()
                }
            }
        }
    }
}

private data class ManagerTab(val label: String, val title: String)

private val managerTabs = listOf(
    ManagerTab("Apps", "App Library"),
    ManagerTab("Patches", "Patch Manager"),
    ManagerTab("Sources", "Patch Sources"),
    ManagerTab("Settings", "Settings"),
)

private data class PatchCatalogEntry(
    val source: PatchSource,
    val patch: PatchDescriptor,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KirinManagerApp() {
    val context = LocalContext.current
    val packageRepository = remember(context) { PackageImportRepository(context.applicationContext) }
    val sourceRepository = remember(context) { PatchSourceRepository(context.applicationContext) }
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableIntStateOf(0) }
    var importedPackages by remember { mutableStateOf<List<ImportedPackage>>(emptyList()) }
    var sources by remember { mutableStateOf<List<PatchSource>>(emptyList()) }
    var cachedCatalogs by remember { mutableStateOf<List<CachedPatchCatalog>>(emptyList()) }
    var isLoadingPackages by remember { mutableStateOf(true) }
    var isImporting by remember { mutableStateOf(false) }
    var refreshingSourceId by remember { mutableStateOf<String?>(null) }
    var sourceStatus by remember { mutableStateOf<String?>(null) }
    var importStatus by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(packageRepository, sourceRepository) {
        importedPackages = packageRepository.listImportedPackages()
        sources = sourceRepository.getSources()
        cachedCatalogs = sourceRepository.loadCachedCatalogs()
        isLoadingPackages = false
    }

    val apkPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isImporting = true
                importStatus = null
                try {
                    val imported = packageRepository.importApk(uri)
                    importedPackages = packageRepository.listImportedPackages()
                    importStatus = "Imported " + imported.appName + " successfully."
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: PackageImportException) {
                    importStatus = failure.message ?: "The APK could not be imported."
                } catch (failure: Exception) {
                    importStatus = "Import failed: " + (failure.message ?: "Unknown error")
                } finally {
                    isImporting = false
                }
            }
        }
    }

    val currentTab = managerTabs[selectedTab]
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("KirinManager")
                        Text(
                            text = currentTab.title,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                managerTabs.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = {},
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { contentPadding ->
        when (selectedTab) {
            0 -> AppLibraryScreen(
                modifier = Modifier.fillMaxSize().padding(contentPadding),
                packages = importedPackages,
                isLoading = isLoadingPackages,
                isImporting = isImporting,
                statusMessage = importStatus,
                onImport = {
                    apkPicker.launch(
                        arrayOf(
                            "application/vnd.android.package-archive",
                            "application/octet-stream",
                        ),
                    )
                },
                onRemove = { importedPackage ->
                    scope.launch {
                        packageRepository.removeImportedPackage(importedPackage.fileName)
                        importedPackages = packageRepository.listImportedPackages()
                        importStatus = "Removed " + importedPackage.appName + " from the library."
                    }
                },
            )

            1 -> PatchManagerScreen(
                modifier = Modifier.fillMaxSize().padding(contentPadding),
                packages = importedPackages,
                catalogs = cachedCatalogs,
            )

            2 -> PatchSourcesScreen(
                modifier = Modifier.fillMaxSize().padding(contentPadding),
                sources = sources,
                statusMessage = sourceStatus,
                refreshingSourceId = refreshingSourceId,
                onAddSource = { name, url ->
                    try {
                        sourceRepository.addSource(name, url)
                        sources = sourceRepository.getSources()
                        sourceStatus = "Catalog source added."
                        true
                    } catch (failure: Exception) {
                        sourceStatus = failure.message ?: "Could not add catalog source."
                        false
                    }
                },
                onToggleSource = { sourceId, enabled ->
                    sourceRepository.setSourceEnabled(sourceId, enabled)
                    sources = sourceRepository.getSources()
                    cachedCatalogs = sourceRepository.loadCachedCatalogs()
                    sourceStatus = if (enabled) "Catalog source enabled." else "Catalog source disabled."
                },
                onRefreshSource = { sourceId ->
                    scope.launch {
                        refreshingSourceId = sourceId
                        sourceStatus = null
                        try {
                            val result = sourceRepository.refreshSource(sourceId)
                            sources = sourceRepository.getSources()
                            cachedCatalogs = sourceRepository.loadCachedCatalogs()
                            sourceStatus = "Loaded " + result.catalog.patches.size +
                                " patch(es) from " + result.catalog.name + "."
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: PatchSourceException) {
                            sourceStatus = failure.message ?: "Catalog refresh failed."
                        } catch (failure: Exception) {
                            sourceStatus = "Catalog refresh failed: " + (failure.message ?: "Unknown error")
                        } finally {
                            refreshingSourceId = null
                        }
                    }
                },
                onRemoveSource = { sourceId ->
                    sourceRepository.removeSource(sourceId)
                    sources = sourceRepository.getSources()
                    cachedCatalogs = sourceRepository.loadCachedCatalogs()
                    sourceStatus = "Catalog source removed."
                },
            )

            else -> SettingsScreen(
                modifier = Modifier.fillMaxSize().padding(contentPadding),
            )
        }
    }
}

@Composable
private fun AppLibraryScreen(
    modifier: Modifier = Modifier,
    packages: List<ImportedPackage>,
    isLoading: Boolean,
    isImporting: Boolean,
    statusMessage: String?,
    onImport: () -> Unit,
    onRemove: (ImportedPackage) -> Unit,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = "Manager + Patcher",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Import an APK, inspect its package details, and prepare it for compatible patches.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(onClick = onImport, enabled = !isImporting) {
                        Text(if (isImporting) "Importing…" else "Import APK")
                    }
                }
            }
        }
        if (statusMessage != null) {
            item {
                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Imported packages", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = packages.size.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        when {
            isLoading -> item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            packages.isEmpty() -> item {
                InfoCard(
                    "No APKs imported",
                    "Download an APK from your chosen source, then select it here to inspect the package.",
                )
            }
            else -> items(packages, key = ImportedPackage::fileName) { importedPackage ->
                ImportedPackageCard(importedPackage) { onRemove(importedPackage) }
            }
        }
        item {
            Text(
                text = "APK files are copied into KirinManager's private storage. Importing does not modify or install the original app.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ImportedPackageCard(
    importedPackage: ImportedPackage,
    onRemove: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(importedPackage.appName, style = MaterialTheme.typography.titleMedium)
            val targetProfile = AppTargetRegistry.findByPackageName(importedPackage.packageName)
            Text(
                text = targetProfile?.let { "Initial target · ${it.variantLabel}" }
                    ?: "Outside the initial target set",
                style = MaterialTheme.typography.labelMedium,
                color = if (targetProfile != null) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                importedPackage.packageName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "Version " + importedPackage.versionName + " (" + importedPackage.versionCode +
                    ") · " + formatFileSize(importedPackage.fileSizeBytes),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                if (importedPackage.splitNames.isEmpty()) "Single APK"
                else "Contains " + importedPackage.splitNames.size + " split component(s)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val certificateText = importedPackage.certificateSha256.firstOrNull()
                ?.chunked(2)
                ?.joinToString(":")
                ?: "Unavailable"
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                "Signer SHA-256: " + certificateText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onRemove) { Text("Remove") }
            }
        }
    }
}

@Composable
private fun PatchSourcesScreen(
    modifier: Modifier = Modifier,
    sources: List<PatchSource>,
    statusMessage: String?,
    refreshingSourceId: String?,
    onAddSource: (String, String) -> Boolean,
    onToggleSource: (String, Boolean) -> Unit,
    onRefreshSource: (String) -> Unit,
    onRemoveSource: (String) -> Unit,
) {
    var sourceName by remember { mutableStateOf("") }
    var sourceUrl by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            InfoCard(
                "Patch Sources",
                "Add a raw GitHub JSON catalog. Only HTTPS links from raw.githubusercontent.com are accepted.",
            )
        }
        item {
            TextField(
                value = sourceName,
                onValueChange = { sourceName = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Source name") },
                singleLine = true,
            )
        }
        item {
            TextField(
                value = sourceUrl,
                onValueChange = { sourceUrl = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("GitHub Raw catalog URL") },
                placeholder = { Text("https://raw.githubusercontent.com/user/repo/main/catalog.json") },
                singleLine = true,
            )
        }
        item {
            Button(
                onClick = {
                    if (onAddSource(sourceName, sourceUrl)) {
                        sourceName = ""
                        sourceUrl = ""
                    }
                },
                enabled = refreshingSourceId == null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Add catalog source")
            }
        }
        if (statusMessage != null) {
            item {
                Text(
                    statusMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
        item {
            Text("Configured sources (" + sources.size + ")", style = MaterialTheme.typography.titleLarge)
        }
        if (sources.isEmpty()) {
            item {
                InfoCard(
                    "No sources configured",
                    "Add a catalog URL to load patch metadata. The included example catalog is empty.",
                )
            }
        } else {
            items(sources, key = PatchSource::id) { source ->
                PatchSourceCard(
                    source = source,
                    isRefreshing = refreshingSourceId == source.id,
                    isBusy = refreshingSourceId != null,
                    onToggle = { onToggleSource(source.id, it) },
                    onRefresh = { onRefreshSource(source.id) },
                    onRemove = { onRemoveSource(source.id) },
                )
            }
        }
        item {
            Text(
                "Catalogs are metadata only. Refreshing a source cannot execute patch code or modify an APK.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PatchSourceCard(
    source: PatchSource,
    isRefreshing: Boolean,
    isBusy: Boolean,
    onToggle: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onRemove: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(source.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        source.url,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Checkbox(
                    checked = source.enabled,
                    onCheckedChange = onToggle,
                    enabled = !isBusy,
                )
            }
            Text(
                source.lastFetchedAt?.let(::formatTimestamp) ?: "Not refreshed yet",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(
                    onClick = onRefresh,
                    enabled = source.enabled && !isBusy,
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator()
                    } else {
                        Text("Refresh")
                    }
                }
                TextButton(onClick = onRemove, enabled = !isBusy) {
                    Text("Remove")
                }
            }
        }
    }
}

@Composable
private fun PatchManagerScreen(
    modifier: Modifier = Modifier,
    packages: List<ImportedPackage>,
    catalogs: List<CachedPatchCatalog>,
) {
    var targetPackage by remember(packages) {
        mutableStateOf(packages.firstOrNull()?.packageName.orEmpty())
    }
    var targetMenuExpanded by remember { mutableStateOf(false) }
    var expertMode by remember { mutableStateOf(false) }
    var planResult by remember { mutableStateOf<com.lanzmagick.kirinmanager.patch.engine.PatchPlanResult?>(null) }
    var optionValues by remember {
        mutableStateOf<Map<String, Map<String, PatchOptionValue>>>(emptyMap())
    }

    val targetPatchModule = remember(targetPackage) {
        TargetPatchModuleRegistry.findByPackageName(targetPackage)
    }
    val entries = remember(catalogs, targetPatchModule) {
        val remoteEntries = catalogs.flatMap { cached ->
            cached.catalog.patches.map { patch -> PatchCatalogEntry(cached.source, patch) }
        }
        val module = targetPatchModule
        val builtInEntries = module?.let { targetModule ->
            val descriptor = targetModule.descriptor
            val source = PatchSource(
                id = "builtin:" + descriptor.id,
                name = "Built-in · " + descriptor.displayName,
                url = "builtin://modules/" + descriptor.id,
            )
            descriptor.patches.map { patch -> PatchCatalogEntry(source, patch) }
        }.orEmpty()
        builtInEntries + remoteEntries
    }
    val duplicates = remember(entries) {
        entries.groupBy { it.patch.id }.filterValues { it.size > 1 }.keys
    }

    var targetPackage by remember(packages) {
        mutableStateOf(packages.firstOrNull()?.packageName.orEmpty())
    }
    var targetMenuExpanded by remember { mutableStateOf(false) }
    var expertMode by remember { mutableStateOf(false) }
    var planResult by remember { mutableStateOf<com.lanzmagick.kirinmanager.patch.engine.PatchPlanResult?>(null) }
    var optionValues by remember {
        mutableStateOf<Map<String, Map<String, PatchOptionValue>>>(emptyMap())
    }

    val target = packages.firstOrNull { it.packageName == targetPackage }
    val configuration = LocalConfiguration.current
    val targetContext = target?.let { imported ->
        PatchTargetContext(
            packageName = imported.packageName,
            versionName = imported.versionName.takeUnless { it.equals("Unknown", ignoreCase = true) }.orEmpty(),
            versionCode = imported.versionCode,
            signerSha256 = imported.certificateSha256.toSet(),
            androidSdk = Build.VERSION.SDK_INT,
            supportedAbis = Build.SUPPORTED_ABIS.toSet(),
            apkType = PatchApkType.APK_FILE,
            formFactor = if (configuration.smallestScreenWidthDp >= 600) {
                PatchFormFactor.TABLET
            } else {
                PatchFormFactor.PHONE
            },
        )
    }
    val targetEntries = entries.filter { it.patch.targetPackage == targetPackage }
    val compatibilityResults = remember(targetEntries, targetContext) {
        targetContext?.let { context ->
            targetEntries.associate { entry ->
                (entry.source.id + ":" + entry.patch.id) to
                    PatchCompatibilityEvaluator.evaluate(entry.patch, context)
            }
        }.orEmpty()
    }
    val compatibleEntries = targetEntries.filter { entry ->
        compatibilityResults[entry.source.id + ":" + entry.patch.id]?.isCompatible == true
    }
    var selectedIds by remember(targetEntries, compatibilityResults) {
        mutableStateOf(
            compatibleEntries.filter { it.patch.enabledByDefault }
                .map { it.patch.id }
                .toSet(),
        )
    }
    LaunchedEffect(targetPackage, targetContext) {
        planResult = null
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            InfoCard(
                "Patch Manager",
                "Select metadata patches for an imported APK. The planner checks compatibility and dependencies before any future patch execution.",
            )
        }
        if (packages.isEmpty()) {
            item {
                InfoCard("No target APK", "Import an APK in App Library before selecting patches.")
            }
        } else {
            item {
                Text("Target application", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { targetMenuExpanded = true }) {
                    Text(target?.appName ?: "Select application")
                }
                DropdownMenu(
                    expanded = targetMenuExpanded,
                    onDismissRequest = { targetMenuExpanded = false },
                ) {
                    packages.forEach { app ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(app.appName)
                                    Text(
                                        app.packageName,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            },
                            onClick = {
                                targetPackage = app.packageName
                                targetMenuExpanded = false
                            },
                        )
                    }
                }
            }
            item {
                val module = targetPatchModule
                if (TargetPatchModuleRegistry.validationErrors.isNotEmpty()) {
                    InfoCard(
                        "Patch module registry failed validation",
                        TargetPatchModuleRegistry.validationErrors.joinToString("; "),
                    )
                } else if (module == null) {
                    InfoCard(
                        "No app-specific patch module",
                        "This package has no dedicated patch module registered in KirinManager.",
                    )
                } else {
                    val descriptor = module.descriptor
                    InfoCard(
                        descriptor.displayName + " patch module",
                        "Registered for this target · " + descriptor.patches.size +
                            " patch definition(s). " +
                            if (descriptor.patches.isEmpty()) {
                                "No executable patch definitions are available yet."
                            } else {
                                "Patch metadata is ready for compatibility checks."
                            },
                    )
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !expertMode,
                        onClick = { expertMode = false },
                        label = { Text("Simple Mode") },
                    )
                    FilterChip(
                        selected = expertMode,
                        onClick = { expertMode = true },
                        label = { Text("Expert Mode") },
                    )
                }
            }
            item {
                Text(
                    "Compatible patches (" + compatibleEntries.size + " / " + targetEntries.size + ")",
                    style = MaterialTheme.typography.titleLarge,
                )
                val blockedCount = targetEntries.size - compatibleEntries.size
                if (blockedCount > 0) {
                    Text(
                        "$blockedCount patch(es) are hidden from selection because their compatibility checks failed or could not be verified.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            if (targetEntries.isEmpty()) {
                item {
                    InfoCard(
                        "No target catalog entries",
                        "Refresh an enabled source or add a catalog containing patches for " + targetPackage + ".",
                    )
                }
            } else {
                items(
                    targetEntries,
                    key = { entry -> entry.source.id + ":" + entry.patch.id },
                ) { entry ->
                    val compatibility = compatibilityResults[entry.source.id + ":" + entry.patch.id]
                    PatchSelectionCard(
                        entry = entry,
                        selected = entry.patch.id in selectedIds,
                        expertMode = expertMode,
                        compatibilityResult = compatibility,
                        optionValues = optionValues[entry.source.id + ":" + entry.patch.id].orEmpty(),
                        onOptionValueChanged = { optionId, value ->
                            val entryKey = entry.source.id + ":" + entry.patch.id
                            optionValues = optionValues + (
                                entryKey to (optionValues[entryKey].orEmpty() + (optionId to value))
                            )
                            planResult = null
                        },
                        onCheckedChange = { checked ->
                            if (compatibility?.isCompatible == true) {
                                selectedIds = if (checked) selectedIds + entry.patch.id
                                else selectedIds - entry.patch.id
                                planResult = null
                            }
                        },
                    )
                }
            }
            if (duplicates.isNotEmpty()) {
                item {
                    Text(
                        "Duplicate patch IDs across sources: " + duplicates.sorted().joinToString(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            item {
                Button(
                    onClick = {
                        if (target != null) {
                            targetContext?.let { context ->
                                val resolvedPlan = PatchPlanResolver.resolve(
                                    availablePatches = targetEntries.map(PatchCatalogEntry::patch),
                                    selectedIds = selectedIds,
                                    target = context,
                                )
                                val optionErrors = resolvedPlan.orderedPatches.flatMap { patch ->
                                    val sourceEntry = targetEntries.firstOrNull { it.patch.id == patch.id }
                                    val entryKey = sourceEntry?.let { it.source.id + ":" + it.patch.id }
                                    val values = entryKey?.let(optionValues::get).orEmpty()
                                    PatchOptionValidator.validateValues(patch.options, values).errors.map {
                                        "Patch '" + patch.id + "': " + it
                                    }
                                }
                                planResult = resolvedPlan.copy(
                                    errors = (resolvedPlan.errors + optionErrors).distinct(),
                                )
                            }
                        }
                    },
                    enabled = targetContext != null && selectedIds.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Preview patch plan")
                }
            }
            planResult?.let { result ->
                item {
                    PatchPlanCard(result)
                }
            }
        }
        item {
            Text(
                "Preview only: no DEX/resource changes, APK rebuild, signing, or installation are performed yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PatchSelectionCard(
    entry: PatchCatalogEntry,
    selected: Boolean,
    expertMode: Boolean,
    compatibilityResult: PatchCompatibilityResult?,
    optionValues: Map<String, PatchOptionValue>,
    onOptionValueChanged: (String, PatchOptionValue) -> Unit,
    onCheckedChange: (Boolean) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Checkbox(
                checked = selected,
                onCheckedChange = onCheckedChange,
                enabled = compatibilityResult?.isCompatible == true,
            )
            Column(modifier = Modifier.weight(1f).padding(top = 10.dp)) {
                Text(entry.patch.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    entry.patch.category + " · " + entry.source.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(entry.patch.description, style = MaterialTheme.typography.bodyMedium)
                compatibilityResult?.takeIf { !it.isCompatible }?.let { result ->
                    Text(
                        if (result.state == PatchCompatibilityState.INDETERMINATE) {
                            "Compatibility not verified"
                        } else {
                            "Not compatible with this APK/device"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    result.reasons.take(3).forEach { reason ->
                        Text(
                            reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                if (expertMode) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("ID: " + entry.patch.id, style = MaterialTheme.typography.labelSmall)
                    Text("Version: " + entry.patch.version, style = MaterialTheme.typography.labelSmall)
                    if (entry.patch.author.isNotBlank()) {
                        Text("Author: " + entry.patch.author, style = MaterialTheme.typography.labelSmall)
                    }
                    if (entry.patch.supportedAppVersions.isNotEmpty()) {
                        Text(
                            "Supported app versions: " + entry.patch.supportedAppVersions.sorted().joinToString(),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    if (entry.patch.dependencies.isNotEmpty()) {
                        Text(
                            "Dependencies: " + entry.patch.dependencies.sorted().joinToString(),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    if (entry.patch.conflicts.isNotEmpty()) {
                        Text(
                            "Conflicts: " + entry.patch.conflicts.sorted().joinToString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (entry.patch.changelog.isNotBlank()) {
                        Text("Changelog: " + entry.patch.changelog, style = MaterialTheme.typography.labelSmall)
                    }
                    if (entry.patch.options.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Patch options", style = MaterialTheme.typography.titleSmall)
                        entry.patch.options.forEach { option ->
                            PatchOptionEditor(
                                option = option,
                                value = optionValues[option.id] ?: PatchOptionValidator.defaultValueFor(option),
                                onValueChanged = { value -> onOptionValueChanged(option.id, value) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PatchOptionEditor(
    option: com.lanzmagick.kirinmanager.patch.api.PatchOptionDefinition,
    value: PatchOptionValue,
    onValueChanged: (PatchOptionValue) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        when (option) {
            is TogglePatchOption -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(option.label, style = MaterialTheme.typography.bodyMedium)
                        if (option.description.isNotBlank()) {
                            Text(option.description, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Checkbox(
                        checked = (value as? PatchOptionValue.Toggle)?.value ?: option.defaultValue,
                        onCheckedChange = { onValueChanged(PatchOptionValue.Toggle(it)) },
                    )
                }
            }

            is TextPatchOption -> {
                TextField(
                    value = (value as? PatchOptionValue.Text)?.value ?: option.defaultValue,
                    onValueChange = { onValueChanged(PatchOptionValue.Text(it)) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(option.label) },
                    supportingText = {
                        Text(option.description.ifBlank { "Length: ${option.minLength}–${option.maxLength}" })
                    },
                    singleLine = true,
                )
            }

            is ChoicePatchOption -> {
                var expanded by remember(option.id) { mutableStateOf(false) }
                val selectedValue = (value as? PatchOptionValue.Choice)?.value ?: option.defaultValue
                val selectedLabel = option.choices.firstOrNull { it.value == selectedValue }?.label
                    ?: option.defaultValue
                Text(option.label, style = MaterialTheme.typography.bodyMedium)
                if (option.description.isNotBlank()) {
                    Text(option.description, style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = { expanded = true }) {
                    Text(selectedLabel)
                }
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                ) {
                    option.choices.forEach { choice ->
                        DropdownMenuItem(
                            text = { Text(choice.label) },
                            onClick = {
                                onValueChanged(PatchOptionValue.Choice(choice.value))
                                expanded = false
                            },
                        )
                    }
                }
            }

            is SliderPatchOption -> {
                val sliderValue = (value as? PatchOptionValue.Slider)?.value ?: option.defaultValue
                Text(option.label + ": " + sliderValue.toString(), style = MaterialTheme.typography.bodyMedium)
                if (option.description.isNotBlank()) {
                    Text(option.description, style = MaterialTheme.typography.bodySmall)
                }
                Slider(
                    value = sliderValue.toFloat(),
                    onValueChange = { onValueChanged(PatchOptionValue.Slider(it.toDouble())) },
                    valueRange = option.minValue.toFloat()..option.maxValue.toFloat(),
                    steps = (((option.maxValue - option.minValue) / option.step).toInt() - 1)
                        .coerceAtLeast(0),
                )
            }

            is ColorPatchOption -> {
                TextField(
                    value = (value as? PatchOptionValue.Color)?.value ?: option.defaultValue,
                    onValueChange = { onValueChanged(PatchOptionValue.Color(it)) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(option.label) },
                    supportingText = {
                        Text(option.description.ifBlank { "Use #RRGGBB or #AARRGGBB." })
                    },
                    singleLine = true,
                )
            }
        }
    }
}

@Composable
private fun PatchPlanCard(
    result: com.lanzmagick.kirinmanager.patch.engine.PatchPlanResult,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (result.isValid) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.errorContainer,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                if (result.isValid) "Plan is valid" else "Plan needs attention",
                style = MaterialTheme.typography.titleMedium,
            )
            if (result.errors.isNotEmpty()) {
                result.errors.forEach { error ->
                    Text("• " + error, style = MaterialTheme.typography.bodySmall)
                }
            } else {
                result.orderedPatches.forEachIndexed { index, patch ->
                    Text((index + 1).toString() + ". " + patch.name)
                }
                if (result.autoIncludedIds.isNotEmpty()) {
                    Text(
                        "Automatically included dependencies: " +
                            result.autoIncludedIds.sorted().joinToString(),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                "This is a dependency plan only. It does not apply patches.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun SettingsScreen(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        InfoCard("Settings", "Signing, storage, and installation preferences will be added after patch execution is implemented.")
        InfoCard("Signing security", "Private signing keys will remain on the device and will never be committed to this repository.")
    }
}

@Composable
private fun InfoCard(title: String, description: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun formatFileSize(sizeBytes: Long): String {
    if (sizeBytes < 1024L) return "$sizeBytes B"
    val units = listOf("KB", "MB", "GB")
    var size = sizeBytes.toDouble() / 1024.0
    var unitIndex = 0
    while (size >= 1024.0 && unitIndex < units.lastIndex) {
        size /= 1024.0
        unitIndex++
    }
    return String.format(Locale.getDefault(), "%.1f %s", size, units[unitIndex])
}

private fun formatTimestamp(timestamp: Long): String {
    val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
    return "Last refreshed: " + formatter.format(Date(timestamp))
}
