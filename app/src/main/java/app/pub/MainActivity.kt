package app.pub

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pub.hardware.*
import app.pub.builder.BuilderModel
import app.pub.core.AiContract
import app.pub.core.ContentReport
import app.pub.core.PhoneFilesContract
import app.pub.projects.SavedProject
import app.pub.ui.*

class MainActivity : ComponentActivity() {
    private val model: HostModel by viewModels()
    private val builder: BuilderModel by viewModels()
    private var openBuildSignal by mutableIntStateOf(0)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if(intent.getBooleanExtra("open_builder",false)) openBuildSignal++
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent { PubApp(model, builder, openBuildSignal) { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) } }
    }
    override fun onNewIntent(intent:Intent) {super.onNewIntent(intent);setIntent(intent);if(intent.getBooleanExtra("open_builder",false)) openBuildSignal++}
    override fun onStart() { super.onStart(); model.setVisible(true); builder.setVisible(true) }
    override fun onStop() {
        // A configuration change (rotation, resize, theme) recreates the Activity while the ViewModels and
        // the user's session continue; only a real stop ends hardware sessions and the foreground state.
        if (!isChangingConfigurations) { model.setVisible(false); builder.setVisible(false) }
        super.onStop()
    }
}

@Composable
private fun PubApp(model: HostModel, builder: BuilderModel, openBuildSignal:Int, openAndroidSettings: () -> Unit) {
    val view = LocalView.current
    // An AI request ends when PUB leaves the screen, so the screen stays on until its answer is there.
    val keepOn = model.listening || model.aiAsking
    DisposableEffect(keepOn) {
        view.keepScreenOn = keepOn
        onDispose { view.keepScreenOn = false }
    }
    // A running app is drawn in its own style (the style guide, or PUB's default style if it does not follow it);
    // PUB's screens in the style guide.
    val style = if (model.projectOpen) model.openAppStyle else model.styleGuide
    val dark = style.dark(isSystemInDarkTheme())
    val activity = LocalActivity.current as? ComponentActivity
    LaunchedEffect(dark) {
        val transparent = android.graphics.Color.TRANSPARENT
        val bars = if (dark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent)
        activity?.enableEdgeToEdge(bars, bars)
    }
    var destination by rememberSaveable { mutableStateOf("launcher") }
    var settingsReturn by rememberSaveable { mutableStateOf("launcher") }
    var historyReturn by rememberSaveable { mutableStateOf("builder") }
    var historySession by rememberSaveable { mutableStateOf<String?>(null) }
    var historyProject by rememberSaveable { mutableStateOf<String?>(null) }
    val context=LocalContext.current
    val density=LocalDensity.current
    // Read inset values only inside the size callback: reading them here would recompose the whole app
    // on every frame of the keyboard animation.
    val imeInsets=WindowInsets.ime
    val navigationInsets=WindowInsets.navigationBars
    var pendingBuildContext by rememberSaveable {mutableStateOf<String?>(null)}
    val notificationPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        pendingBuildContext?.let {requestContext -> pendingBuildContext=null;builder.generate(requestContext)}
    }
    val requestBuild:(String)->Unit = {requestContext ->
        val prefs=context.getSharedPreferences("build.notifications",android.content.Context.MODE_PRIVATE)
        if(Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED && !prefs.getBoolean("asked",false)) {
            prefs.edit().putBoolean("asked",true).apply();pendingBuildContext=requestContext
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else builder.generate(requestContext)
    }
    LaunchedEffect(openBuildSignal) {if(openBuildSignal>0) {model.closeProject();destination="builder"}}
    var deleteTarget by remember { mutableStateOf<SavedProject?>(null) }
    // Redesign icon: the saved app whose icon is being redesigned, and the state of storing the chosen icon.
    var iconTarget by remember { mutableStateOf<SavedProject?>(null) }
    var iconSaving by remember { mutableStateOf(false) }
    var iconSaveError by remember { mutableStateOf<String?>(null) }
    var reportTarget by remember { mutableStateOf<ReportTarget?>(null) }
    val closeProject = {
        // Closing discards the preview's photos, which an in-progress save is still copying.
        if (!model.savingPreview) {
            if (!model.preview) destination = "launcher"
            model.closeProject()
        }
    }
    // Asks the builder to bring its change box into view once it is shown again.
    var revealChanges by remember { mutableIntStateOf(0) }
    // A builder preview of the current draft returns to the builder's change box.
    val requestChanges: (() -> Unit)? = if (model.preview && destination == "builder") ({
        if (!model.savingPreview) { model.closeProject(); revealChanges++ }
    }) else null
    // A saved app can be changed from its own screen, unless the builder holds another app's build.
    val runningSaved = if (model.projectOpen && !model.preview) model.projects.find { it.id == model.projectId } else null
    val editRunning: (() -> Unit)? = runningSaved
        ?.takeIf { !builder.buildInProgress && (!builder.hasBuildResult || builder.editingProject?.id == it.id) }
        ?.let { project -> { model.closeProject(); builder.beginEdit(project); destination = "builder"; revealChanges++ } }
    val openSettings = { settingsReturn = destination; destination = "settings" }
    // Saving an open preview: the saved app replaces the preview and the builder moves on to editing it.
    // An imported app was not built here: the builder's draft and conversation stay as they are, and only a builder
    // already pointed at the replaced app is moved to its new code.
    val saveOpenPreview = {
        val imported = model.previewPackage != null
        model.savePreview { historyId, saved ->
            if (imported) { if (builder.editingProject?.id == saved.id) builder.beginEdit(saved) }
            else {
                builder.markSaved(historyId, saved.id, saved.bundle.name)
                builder.beginEdit(saved)
            }
        }
    }
    // Publish (the builder's last step) goes through the same save as a preview: it opens the draft, saves it once it
    // has rendered without a failure, and the saved app stays open. A failure stays on screen in the preview.
    var publishPending by remember { mutableStateOf(false) }
    val publish: (app.pub.core.ProjectBundle) -> Unit = { bundle ->
        if (runCatching { model.previewProject(bundle, builder.editingProject, builder.draftHistoryId) }.isSuccess) publishPending = true
    }
    LaunchedEffect(publishPending, model.ui, model.failure, model.preview) {
        if (!publishPending) return@LaunchedEffect
        when {
            !model.preview || model.failure != null -> publishPending = false
            model.ui != null && !model.savingPreview -> { publishPending = false; saveOpenPreview() }
        }
    }
    val back = {
        if (model.projectOpen) closeProject()
        else { destination = when (destination) { "help", "inventory", "style" -> "settings"; "history" -> historyReturn; "settings" -> settingsReturn; else -> "launcher" } }
    }
    BackHandler(model.projectOpen || destination != "launcher", onBack = back)
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), model::androidPermissionResult)
    LaunchedEffect(model.askAndroidPermission) {
        if (model.askAndroidPermission) { model.askAndroidPermission = false; permission.launch(Manifest.permission.RECORD_AUDIO) }
    }
    var permissionEpoch by rememberSaveable { mutableStateOf(-1L) }
    val hardwarePermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { model.hardwareAndroidResult(permissionEpoch) }
    LaunchedEffect(model.hardwareAndroidRequest) {
        model.hardwareAndroidRequest?.let { permissions ->
            permissionEpoch=model.currentHardwareEpoch
            model.hardwareAndroidRequest=null
            hardwarePermissions.launch(permissions)
        }
    }
    // The system file picker (capability files). Results go to the model's pending request, which survives this Activity
    // being recreated; launched marks it so a recreated Activity does not open the picker twice.
    val openFile = rememberLauncherForActivityResult(FilePickerContracts.OpenFile()) { model.filePickerResult(it?.let(::listOf)) }
    val openFiles = rememberLauncherForActivityResult(FilePickerContracts.OpenFiles()) { model.filePickerResult(it) }
    val openFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { model.filePickerResult(it?.let(::listOf)) }
    val createFile = rememberLauncherForActivityResult(FilePickerContracts.CreateFile()) { model.filePickerResult(it?.let(::listOf)) }
    LaunchedEffect(model.filePicker) {
        val pick = model.filePicker ?: return@LaunchedEffect
        if (pick.launched) return@LaunchedEffect
        pick.launched = true
        try {
            when (pick.mode) {
                "open" -> openFile.launch(pick.mimeTypes)
                "openMultiple" -> openFiles.launch(pick.mimeTypes)
                "folder" -> openFolder.launch(null)
                else -> createFile.launch(pick.createType to pick.name)
            }
        } catch (_: ActivityNotFoundException) { model.filePickerResult(null, failed = true) }
    }
    // App packages. Import reads one document the user picks; export and the guide write one document the user creates.
    var importOpen by rememberSaveable { mutableStateOf(false) }
    var exportTarget by remember { mutableStateOf<SavedProject?>(null) }
    var exportId by rememberSaveable { mutableStateOf<String?>(null) }
    var guideAsk by remember { mutableStateOf(false) }
    val importFile = rememberLauncherForActivityResult(FilePickerContracts.OpenFile()) { uri -> uri?.let(model::importPackageFile) }
    val exportFile = rememberLauncherForActivityResult(FilePickerContracts.CreateFile()) { uri ->
        val id = exportId; exportId = null
        if (uri != null && id != null) runCatching { model.exportPackage(id, uri) }
    }
    val guideFile = rememberLauncherForActivityResult(FilePickerContracts.CreateFile()) { uri -> uri?.let(model::saveAuthoringGuide) }
    val noPicker = { model.packageNotice = "This phone has no file picker available." }
    val openImport = { model.clearPackageError(); importOpen = true }
    LaunchedEffect(model.packageImport) { if (model.packageImport != null) importOpen = false }
    // A same-named app is replaced only while the builder is not working on it; its draft would otherwise go stale.
    val canReplace: (SavedProject) -> Boolean = { project ->
        builder.busy == null && !builder.buildInProgress &&
            (builder.editingProject?.id != project.id || (!builder.hasBuildResult && !builder.lastTurnReplied))
    }
    PubTheme(style, dark) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding().fillMaxSize()) {
                if (model.projectOpen) {
                    RunningAppScreen(model, closeProject, editRunning, requestChanges) { saveOpenPreview() }
                } else {
                    // A slim top bar: back and settings as icons, the screen's name in the display face.
                    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = if (destination == "launcher") 20.dp else 6.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (destination != "launcher") {
                            IconButton(onClick = back, modifier = Modifier.testTag("back")) { Icon(PubIcons.Back, "Back", Modifier.size(22.dp)) }
                        }
                        if (destination == "launcher") {
                            LauncherBrand(Modifier.weight(1f).padding(end = 12.dp))
                        } else {
                            Text(when(destination) { "settings" -> "Settings"; "help" -> "Help & guide"; "inventory" -> "Hardware"; "style" -> "Style guide"; "history" -> "Prompt history"; else -> if (builder.editingProject != null) "Edit app" else "New app" },
                                style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 4.dp))
                        }
                        if (destination != "settings" && destination != "help" && destination != "inventory" && destination != "style" && destination != "history")
                            IconButton(onClick = openSettings, modifier = Modifier.testTag("settings")) { Icon(PubIcons.Settings, "Settings", Modifier.size(22.dp)) }
                    }
                    if(destination=="launcher" && (builder.buildInProgress || builder.hasBuildResult || builder.lastTurnReplied)) {
                        val colors = MaterialTheme.colorScheme
                        Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp).fillMaxWidth().clip(MaterialTheme.shapes.medium)
                            .background(colors.secondaryContainer.copy(alpha = .55f)).clickable(onClickLabel = "Open the builder") { destination = "builder" }
                            .padding(horizontal = 16.dp, vertical = 14.dp).testTag("resume-build"),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(colors.primary))
                            // A reply that built nothing is a reply, and a turn without a draft never claims one.
                            val replied=builder.lastTurnReplied && !builder.buildInProgress
                            Text(when { builder.buildInProgress -> "Build in progress"; replied -> "PUB replied"; builder.draft!=null -> "Draft ready to review"; else -> "Build result" }, style = MaterialTheme.typography.titleSmall,
                                color = colors.onSecondaryContainer, modifier = Modifier.weight(1f))
                            Text(when { builder.buildInProgress -> "View status"; replied -> "Read reply"; else -> "View build result" }, style = MaterialTheme.typography.labelLarge, color = colors.primary)
                            Icon(PubIcons.ChevronRight, null, Modifier.size(16.dp), tint = colors.primary)
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().onSizeChanged {
                        val keyboardInset=(imeInsets.getBottom(density)-navigationInsets.getBottom(density)).coerceAtLeast(0)
                        model.updateBuilderViewport(it.width,it.height+keyboardInset)
                    }) {
                        when (destination) {
                            "launcher" -> LauncherScreen(model,
                                onEdit = { builder.beginEdit(it); destination = "builder" },
                                onDelete = { deleteTarget = it },
                                onReport = { reportTarget = ReportTarget.app(ContentReport.Subject.APP, it.bundle) },
                                // Not while a build runs, the builder is busy, or this app has an unsaved edit draft (its save would then be stale).
                                onRedesignIcon = { project: SavedProject -> iconSaveError = null; iconTarget = project }
                                    .takeIf { !builder.buildInProgress && builder.busy == null },
                                canRedesignIcon = { !(builder.hasBuildResult && builder.editingProject?.id == it.id) },
                                onImport = openImport, onExport = { exportTarget = it }) { builder.beginCreate(); destination = "builder" }
                            "builder" -> BuilderScreen(builder, model, openSettings, { historyReturn = "builder"; historyProject = builder.editingProject?.id; historySession=builder.historySessionId; builder.refreshHistory(); destination = "history" }, onGenerate=requestBuild,
                                revealChanges = revealChanges, onChangesRevealed = { revealChanges = 0 }, onPublish = publish) { model.previewProject(it, builder.editingProject, builder.draftHistoryId) }
                            "history" -> PromptHistoryScreen(builder, historyProject, historySession)
                            "inventory" -> HardwareInventoryScreen()
                            "style" -> StyleGuideScreen(model)
                            "help" -> HelpScreen(model)
                            "settings" -> SettingsScreen(model, builder, openAndroidSettings, { destination = "help" }, { model.previewProject(HardwareDemo.bundle()) }, { destination = "inventory" }, { destination = "style" },
                                onImport = openImport, onSaveGuide = { guideAsk = true }) { deleteTarget = it }
                        }
                    }
                }
            }
            model.hardwarePrompt?.let { request -> AlertDialog(
                onDismissRequest={model.hardwareConsent(false)},
                title={Text(if(request.capability==AiContract.CAPABILITY) "Allow ${model.projectName} to use AI?" else "Allow ${model.projectName} to use ${HardwareInventory.labels[request.capability] ?: request.capability}?")},
                text={Text(if(request.capability==AiContract.CAPABILITY) "Part of this app works with ChatGPT. While it is open, it can by itself send what you entered or saved in it, photos taken in it and anything else you let it read, to OpenAI through your ChatGPT account. It never sees your sign-in. Each request uses your ChatGPT plan, up to ${model.aiDailyLimit} a day for this app. Answers can be wrong. You can change this in Settings → Access."
                    else if(request.capability!=PhoneFilesContract.CAPABILITY) "Access is limited to this app while PUB is open. You can change it in Settings → Access."
                    else if(model.preview) "You choose each file or folder in Android's file picker; this preview can use only what you pick, until you close it. Your files are never deleted when the preview closes."
                    else "You choose each file or folder in Android's file picker; the app can use only what you pick, and only while it is open in PUB. It keeps access to what you picked until you forget it in Settings → Access. Deleting the app never deletes your files.")},
                confirmButton={Column {
                    PubTextButton(onClick={model.hardwareConsent(true)}) {Text("Allow this session")}
                    if(!model.preview) PubTextButton(onClick={model.hardwareConsent(true,true)}) {Text("Always allow while open")}
                }}, dismissButton={PubTextButton(onClick={model.hardwareConsent(false)}){Text("Not now")}}
            ) }
            model.devicePicker?.let { picker -> AlertDialog(
                onDismissRequest={picker.complete(null)},title={Text("Choose a device")},
                text={Column(Modifier.heightIn(max=400.dp).verticalScroll(rememberScrollState())) {
                    if(picker.choices.isEmpty()) Text("No compatible devices found. Check Android connections and try again.")
                    picker.choices.forEach { choice -> PubTextButton(onClick={picker.complete(choice.id)},modifier=Modifier.fillMaxWidth()){Text(choice.label)} }
                }},confirmButton={PubTextButton(onClick={picker.complete(null)}){Text("Cancel")}}
            ) }
            model.cameraRequest?.let { callback -> key(callback) { CameraCaptureScreen(model.cameraDirectory, { callback(it) }, { callback(null) }) } }
            model.nfcRequest?.let { callback -> key(callback) { NfcReadDialog({callback(it)},{callback(null)}) } }
            if (model.askPermission && model.projectOpen) AlertDialog(
                onDismissRequest = model::deny,
                title = { Text("Let ${model.projectName} use the microphone?") },
                text = { Text("PUB listens and gives this app live measurements: pitch, loudness and which frequencies are sounding. The app never gets the sound itself, no audio is recorded, and nothing is uploaded. Access ends when you close it or leave PUB.") },
                confirmButton = { Column {
                    PubTextButton(onClick = model::allowSession) { Text("Allow this session") }
                    if (!model.preview) PubTextButton(onClick = model::allowProject) { Text("Always allow while open") }
                } },
                dismissButton = { PubTextButton(onClick = model::deny) { Text("Not now") } }
            )
            reportTarget?.let { ReportDialog(it) { reportTarget = null } }
            if (importOpen && model.packageImport == null) ImportAppDialog(model,
                onChooseFile = { try { importFile.launch(app.pub.projects.AppPackages.OPEN_TYPES) } catch (_: ActivityNotFoundException) { importOpen = false; noPicker() } },
                onDismiss = { importOpen = false })
            model.packageImport?.let { ImportReviewDialog(model, it, canReplace) }
            exportTarget?.let { project -> ExportAppDialog(project, onDismiss = { exportTarget = null }, onExport = {
                exportTarget = null; exportId = project.id
                try { exportFile.launch(app.pub.core.AppPackage.MIME to app.pub.core.AppPackage.fileName(project.bundle.name)) }
                catch (_: ActivityNotFoundException) { exportId = null; noPicker() }
            }) }
            if (guideAsk) SaveGuideDialog(onDismiss = { guideAsk = false }, onSave = {
                guideAsk = false
                try { guideFile.launch(app.pub.builder.AuthoringGuide.MIME to app.pub.builder.AuthoringGuide.FILE_NAME) } catch (_: ActivityNotFoundException) { noPicker() }
            })
            model.packageNotice?.let { notice -> AlertDialog(
                onDismissRequest = { model.packageNotice = null }, text = { Text(notice, modifier = Modifier.testTag("package-notice")) },
                confirmButton = { PubTextButton(onClick = { model.packageNotice = null }) { Text("OK") } }
            ) }
            iconTarget?.let { project -> IconRedesignDialog(project, builder, iconSaving, iconSaveError,
                onUse = { proposal ->
                    iconSaving = true; iconSaveError = null
                    model.useIcon(proposal.projectId, proposal.basedOn, proposal.icon) { saved, error ->
                        iconSaving = false
                        if (saved != null) { builder.projectUpdated(saved); builder.clearIconProposal(); iconTarget = null } else iconSaveError = error
                    }
                },
                onSettings = openSettings, onClose = { iconTarget = null; iconSaveError = null }) }
            deleteTarget?.let { project -> AlertDialog(
                onDismissRequest = { deleteTarget = null }, title = { Text("Delete ${project.bundle.name}?") },
                text = { Text("This removes the app and its saved data from this phone. Files and folders you picked for it elsewhere on the phone are kept; only its access to them ends.") },
                confirmButton = { PubTextButton(onClick = { model.deleteProject(project); if (builder.editingProject?.id == project.id) builder.beginCreate(); deleteTarget = null }) { Text("Delete") } },
                dismissButton = { PubTextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
            ) }
        }
    }
}

/** While the open app may use AI: that it does, on whose plan, and how to stop it. Generated UI cannot cover it. */
@Composable
private fun AiStatus(model: HostModel) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(horizontal=16.dp).testTag("ai-status"),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(if (model.aiAsking) "AI is working…" else if (model.aiFailure == "usage_limit") "ChatGPT usage limit reached" else "Using ChatGPT plan",style=MaterialTheme.typography.labelMedium)
            Text("${model.aiUsedByOpenApp} of ${model.aiDailyLimit} AI requests today · AI answers can be wrong",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        when {
            model.aiAsking -> PubTextButton(onClick=model::cancelAi,modifier=Modifier.testTag("ai-cancel")){Text("Cancel")}
            model.aiFailure == "usage_limit" -> PubTextButton(onClick={ runCatching { context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://chatgpt.com/settings/usage"))) } }){Text("Manage usage")}
            else -> PubTextButton(onClick=model::stopAi){Text("Stop access")}
        }
    }
}

/**
 * [edit] (a saved app) opens the builder to change it; [requestChanges] (a builder preview) returns to the builder's
 * change box. Both are absent where they do not apply.
 */
@Composable
private fun ColumnScope.RunningAppScreen(model: HostModel, close: () -> Unit, edit: (() -> Unit)?, requestChanges: (() -> Unit)?, save: () -> Unit) {
    // Pinned host controls stay outside the generated UI and cannot be hidden by an app.
    Row(Modifier.fillMaxWidth().heightIn(min=60.dp).padding(start=20.dp,end=6.dp), verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement=Arrangement.spacedBy(2.dp)) {
            if(model.preview) Eyebrow("Preview", color=MaterialTheme.colorScheme.primary)
            Text(model.projectName, style=MaterialTheme.typography.titleLarge, maxLines=1, overflow=TextOverflow.Ellipsis)
        }
        edit?.let { PubTextButton(onClick=it, modifier=Modifier.testTag("edit-app")) {
            Icon(PubIcons.Edit, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Edit")
        } }
        IconButton(onClick=close, enabled=!model.savingPreview, modifier=Modifier.testTag("close-app").semantics { contentDescription="Close app" }) {
            Icon(PubIcons.Close, null, Modifier.size(22.dp))
        }
    }
    HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
    if (model.hardwareAccessEnabled) Row(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically) {
        val filesOnly = model.onlyFileAccessActive
        Text(if (filesOnly) "Phone file access enabled" else "Device access enabled",modifier=Modifier.weight(1f),style=MaterialTheme.typography.labelMedium)
        PubTextButton(onClick=model::stopHardware){Text(if (filesOnly) "Stop access" else "Stop hardware")}
    }
    if (model.aiActive) AiStatus(model)
    if (model.listening) Surface(color=MaterialTheme.colorScheme.primaryContainer) {
        Row(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically) {
            Text(model.microphoneMessage, modifier=Modifier.weight(1f), style=MaterialTheme.typography.labelMedium)
            PubTextButton(onClick=model::stop) { Text("Stop") }
        }
    }
    if (model.preview) Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(horizontal=20.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Text(if (model.previewEditTarget != null) "Save changes updates the app code. Your existing saved data, files and photos are kept; changes made in this preview are discarded." else "Try it before saving. Closing discards preview changes, including its files.",
            style=MaterialTheme.typography.bodySmall, color=MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            requestChanges?.let { PubOutlinedButton(onClick=it,enabled=!model.savingPreview,modifier=Modifier.weight(1f).testTag("request-changes")) { Text("Request changes") } }
            PubButton(onClick=save,enabled=model.ui!=null && model.failure==null && !model.savingPreview,modifier=Modifier.weight(1f).testTag("save-preview")) {
                Text(if (model.savingPreview) "Saving…" else if (model.previewEditTarget != null) "Save changes" else "Save locally")
            }
        }
    }
    if (model.preview) HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
    key(model.projectId) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp).testTag("running-app"),verticalArrangement=Arrangement.spacedBy(16.dp)) {
            val dictation = rememberAppDictation(blocked = model.globalBlocked)
            model.ui?.let { NativeRenderer(it,model::action,model::input,model::resolveImage,model::graphicAsset,dictation) } ?: Text(model.failure ?: "Opening app…")
            if(model.failure!=null) {
                Text(model.failure!!,color=MaterialTheme.colorScheme.error)
                PubButton(onClick=model::restart) { Text("Restart app") }
            }
        }
    }
}
