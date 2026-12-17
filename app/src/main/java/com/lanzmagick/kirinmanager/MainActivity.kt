package com.lanzmagick.kirinmanager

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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.lanzmagick.kirinmanager.data.ImportedPackage
import com.lanzmagick.kirinmanager.data.PackageImportException
import com.lanzmagick.kirinmanager.data.PackageImportRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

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

private data class ManagerTab(
    val label: String,
    val title: String,
    val description: String,
)

private val managerTabs = listOf(
    ManagerTab("Apps", "App Library", "Imported APK packages stored privately on this device."),
    ManagerTab("Patches", "Patch Manager", "Compatible patches will appear after patch sources are configured."),
    ManagerTab("Sources", "Patch Sources", "Manage trusted patch catalogs and their update state."),
    ManagerTab("Settings", "Settings", "Signing, storage, and installation preferences."),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KirinManagerApp() {
    val context = LocalContext.current
    val repository = remember(context) {
        PackageImportRepository(context.applicationContext)
    }
    val coroutineScope = rememberCoroutineScope()

    var selectedTab by remember { mutableIntStateOf(0) }
    var importedPackages by remember { mutableStateOf<List<ImportedPackage>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var isImporting by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(repository) {
        importedPackages = repository.listImportedPackages()
        isLoading = false
    }

    val apkPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                isImporting = true
                statusMessage = null

                try {
                    val imported = repository.importApk(uri)
                    importedPackages = repository.listImportedPackages()
                    statusMessage = "Imported ${imported.appName} successfully."
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: PackageImportException) {
                    statusMessage = failure.message ?: "The APK could not be imported."
                } catch (failure: Exception) {
                    statusMessage = "Import failed: ${failure.message ?: "Unknown error"}"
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
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding),
                packages = importedPackages,
                isLoading = isLoading,
                isImporting = isImporting,
                statusMessage = statusMessage,
                onImport = {
                    apkPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream"))
                },
                onRemove = { importedPackage ->
                    coroutineScope.launch {
                        repository.removeImportedPackage(importedPackage.fileName)
                        importedPackages = repository.listImportedPackages()
                        statusMessage = "Removed ${importedPackage.appName} from the library."
                    }
                },
            )

            else -> PlaceholderScreen(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding),
                title = currentTab.title,
                description = currentTab.description,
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
                    Button(
                        onClick = onImport,
                        enabled = !isImporting,
                    ) {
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator()
                }
            }

            packages.isEmpty() -> item {
                InfoCard(
                    title = "No APKs imported",
                    description = "Download an APK from your chosen source, then select it here to inspect the package.",
                )
            }

            else -> items(packages, key = ImportedPackage::fileName) { importedPackage ->
                ImportedPackageCard(
                    importedPackage = importedPackage,
                    onRemove = { onRemove(importedPackage) },
                )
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
            Text(
                text = importedPackage.appName,
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = importedPackage.packageName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Version ${importedPackage.versionName} (${importedPackage.versionCode}) · ${formatFileSize(importedPackage.fileSizeBytes)}",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = if (importedPackage.splitNames.isEmpty()) {
                    "Single APK"
                } else {
                    "Contains ${importedPackage.splitNames.size} split component(s)"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            val certificateText = importedPackage.certificateSha256.firstOrNull()
                ?.chunked(2)
                ?.joinToString(":")
                ?: "Unavailable"

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Signer SHA-256: $certificateText",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onRemove) {
                    Text("Remove")
                }
            }
        }
    }
}

@Composable
private fun PlaceholderScreen(
    modifier: Modifier = Modifier,
    title: String,
    description: String,
) {
    Column(
        modifier = modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        InfoCard(title, description)
        InfoCard(
            title = "Not implemented yet",
            description = "This section will be connected after the package import and inspection workflow is verified.",
        )
    }
}

@Composable
private fun InfoCard(title: String, description: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = description,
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

    return String.format("%.1f %s", size, units[unitIndex])
}
