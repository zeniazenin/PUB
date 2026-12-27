package app.pub.ui

import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import app.pub.HostModel
import app.pub.builder.AuthoringGuide
import app.pub.core.AppPackage
import app.pub.hardware.HardwareInventory
import app.pub.projects.SavedProject

/** Where an app to import comes from: a package file, or package text copied from a chat. */
@Composable
fun ImportAppDialog(host: HostModel, onChooseFile: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = { if (!host.packageBusy) onDismiss() },
        title = { Text("Import an app") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Add an app from a ${AppPackage.EXTENSION} file, or from app text an assistant gave you. PUB checks it and shows a preview; nothing is saved until you choose to.")
            Text("An imported app can do only what any PUB app can. Your rules in Settings → Access apply to it; unless you changed them, PUB asks before an app uses the microphone, camera, location, files, other hardware or your ChatGPT account.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (host.packageBusy) Text("Reading…", style = MaterialTheme.typography.bodySmall)
            host.packageError?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("import-error")) }
        } },
        confirmButton = { Column {
            PubTextButton(onClick = onChooseFile, enabled = !host.packageBusy, modifier = Modifier.testTag("import-choose-file")) { Text("Choose file") }
            PubTextButton(enabled = !host.packageBusy, modifier = Modifier.testTag("import-paste"), onClick = {
                // Read only on this tap; Android tells the user that PUB read the clipboard.
                val text = runCatching { context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString() }.getOrNull()
                host.importPackageText(text)
            }) { Text("Paste from clipboard") }
        } },
        dismissButton = { PubTextButton(onClick = onDismiss, enabled = !host.packageBusy) { Text("Cancel") } }
    )
}

/**
 * What the chosen package is, before any of it is shown: its name, what it says it does, the access it will ask for,
 * how its own behavior checks went and anything PUB left out. [canReplace] says whether the same-named saved app may be
 * replaced now (not while the builder is working on it).
 */
@Composable
fun ImportReviewDialog(host: HostModel, review: HostModel.PackageImport, canReplace: (SavedProject) -> Boolean) {
    val pkg = review.pkg
    val colors = MaterialTheme.colorScheme
    val replaceable = review.replaceable?.takeIf(canReplace)
    AlertDialog(
        onDismissRequest = host::dismissPackageImport,
        title = { Text("Import ${pkg.app.name}?") },
        text = { Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()).testTag("import-review"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(pkg.app.description)
            val asked = pkg.app.capabilities.filterNot { it.startsWith("storage.") }.sorted()
            Text(when {
                pkg.app.capabilities.isEmpty() -> "Uses nothing on your phone beyond its own screen."
                asked.isEmpty() -> "Keeps its own data on this phone and asks for no other access."
                else -> "Wants to use: " + asked.joinToString("; ") { accessLabel(it) } + ". Your rules in Settings → Access apply; unless you changed them, PUB asks you first." +
                    if (asked.size < pkg.app.capabilities.size) " It also keeps its own data on this phone." else ""
            })
            val checks = host.packageChecks
            Text(when {
                pkg.tests.isEmpty -> "It comes with no behavior checks, so nothing was tested. Try it carefully."
                host.packageChecking -> "Running its ${pkg.tests.tests.size} behavior checks…"
                checks == null -> "Its behavior checks could not be run."
                checks.allPassed() -> "All ${checks.total} of its behavior checks passed on this phone."
                else -> "${checks.passed} of ${checks.total} behavior checks passed. Failed: " + checks.failures().joinToString("; ") { it.name } + "."
            }, color = if (checks != null && !checks.allPassed()) colors.error else colors.onSurface, modifier = Modifier.testTag("import-checks"))
            pkg.notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
            Text((pkg.madeWith?.let { "Made with $it. " } ?: "") + "PUB did not write or review this app. Import apps only from a source you trust, and test what it calculates before relying on it.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            if (replaceable != null) Text("You already have an app named ${replaceable.bundle.name}. Replacing it keeps that app's data, files, photos and the access you gave it.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            if (review.replaceable != null && replaceable == null) Text("You already have an app named ${review.replaceable.bundle.name}. It can't be replaced while the builder is working on it, so this would be added beside it.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        } },
        confirmButton = { Column {
            PubTextButton(onClick = { host.previewPackageImport(replace = false) }, modifier = Modifier.testTag("import-try")) {
                Text(if (review.replaceable == null) "Try it" else "Try it as a new app")
            }
            replaceable?.let {
                PubTextButton(onClick = { host.previewPackageImport(replace = true) }, modifier = Modifier.testTag("import-replace")) {
                    Text("Try it as a replacement for ${it.bundle.name}")
                }
            }
        } },
        dismissButton = { PubTextButton(onClick = host::dismissPackageImport) { Text("Cancel") } }
    )
}

private fun accessLabel(capability: String) =
    if (capability == "microphone.pitch") "Microphone (measurements only)" else HardwareInventory.labels[capability] ?: capability

/** What an exported file holds and leaves out, before the user picks where it goes. */
@Composable
fun ExportAppDialog(project: SavedProject, onExport: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export ${project.bundle.name}?") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("PUB writes one ${AppPackage.EXTENSION} file with the app's code, graphics, icon and behavior checks. You choose where it is saved. Anyone you give it to can import it into PUB, read its code and change it.")
            Text("Not in the file: anything you entered or saved in the app, its files and photos, its access to your phone, and what you asked PUB while building it.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } },
        confirmButton = { PubTextButton(onClick = onExport, modifier = Modifier.testTag("export-confirm")) { Text("Choose where to save") } },
        dismissButton = { PubTextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** What the saved guide says about this phone, before the user picks where it goes. */
@Composable
fun SaveGuideDialog(onSave: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save the authoring guide?") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("The guide is one text file that tells an assistant on your computer, such as ChatGPT, Claude or Antigravity, how to write a PUB app for this phone. Give it the file, ask for an app, then import what it writes.")
            Text(AuthoringGuide.DISCLOSURE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } },
        confirmButton = { PubTextButton(onClick = onSave, modifier = Modifier.testTag("guide-confirm")) { Text("Choose where to save") } },
        dismissButton = { PubTextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
