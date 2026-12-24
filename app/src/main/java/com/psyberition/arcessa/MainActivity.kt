package com.psyberition.arcessa

import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import com.psyberition.arcessa.ui.dockHeight
import com.psyberition.arcessa.ui.TagBannerHeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.core.view.WindowCompat
import com.psyberition.arcessa.data.HandOrder
import com.psyberition.arcessa.data.DockRows
import com.psyberition.arcessa.data.IconPacks
import com.psyberition.arcessa.data.Wallpapers
import kotlinx.coroutines.launch
import com.psyberition.arcessa.ui.WallpaperTargetDialog
import com.psyberition.arcessa.data.SurfaceStyle
import com.psyberition.arcessa.data.SearchButtonTap
import com.psyberition.arcessa.data.searchButtonTap
import com.psyberition.arcessa.ui.DefaultSearchDialog
import com.psyberition.arcessa.ui.RoundButtonGlyph
import com.psyberition.arcessa.ui.rememberDefaultSearchApp
import com.psyberition.arcessa.ui.rememberSearchApps
import com.psyberition.arcessa.ui.rememberEnabledSearchApps
import com.psyberition.arcessa.ui.rememberEnabledSearchAppList
import com.psyberition.arcessa.ui.SearchAppsDialog
import com.psyberition.arcessa.ui.AppInfo
import com.psyberition.arcessa.ui.AppListViewModel
import com.psyberition.arcessa.ui.AppDrawerScreen
import com.psyberition.arcessa.ui.HiddenAppsScreen
import com.psyberition.arcessa.ui.HiddenAppsAuthenticator
import com.psyberition.arcessa.ui.isDeviceSecure
import com.psyberition.arcessa.data.HiddenAppsLock
import com.psyberition.arcessa.data.ShortcutChoices
import com.psyberition.arcessa.data.HiddenLockMode
import androidx.biometric.BiometricManager
import com.psyberition.arcessa.ui.HiddenLockActions
import com.psyberition.arcessa.ui.PinEntryDialog
import com.psyberition.arcessa.ui.HistoryExcludedDialog
import com.psyberition.arcessa.ui.BottomBar
import com.psyberition.arcessa.ui.LauncherDefaultDialog
import com.psyberition.arcessa.ui.ASK_LABEL
import com.psyberition.arcessa.data.ContactAction
import com.psyberition.arcessa.data.ActionOption
import com.psyberition.arcessa.ui.HistoryScreen
import com.psyberition.arcessa.ui.CardIconSize
import com.psyberition.arcessa.ui.CardIconSizeLarge
import com.psyberition.arcessa.ui.cardHeight
import com.psyberition.arcessa.ui.SearchBarBottomMargin
import com.psyberition.arcessa.ui.DockGap
import com.psyberition.arcessa.ui.AboutWindow
import com.psyberition.arcessa.ui.ProvideAreaSurface
import com.psyberition.arcessa.ui.LocalSurfaceChoices
import com.psyberition.arcessa.ui.CategoryDockBar
import com.psyberition.arcessa.ui.CategoryDockDots
import com.psyberition.arcessa.ui.CategoryDockDotsState
import com.psyberition.arcessa.ui.rememberCategoryDockPager
import com.psyberition.arcessa.ui.dockRowHeight
import com.psyberition.arcessa.ui.FeedbackWindow
import com.psyberition.arcessa.ui.GridSizeWindow
import com.psyberition.arcessa.ui.DynamicDockToggle
import com.psyberition.arcessa.ui.NameTagsWindow
import com.psyberition.arcessa.ui.SurfaceStyleWindow
import com.psyberition.arcessa.ui.UpdatesWindow
import com.psyberition.arcessa.ui.WallpaperWindow
import com.psyberition.arcessa.ui.settingsOf
import com.psyberition.arcessa.data.AreaStyle
import com.psyberition.arcessa.data.CategoryDock
import com.psyberition.arcessa.data.Feedback
import com.psyberition.arcessa.data.SearchAppStar
import com.psyberition.arcessa.data.SettingsCategory
import com.psyberition.arcessa.data.SurfaceArea
import com.psyberition.arcessa.data.SurfaceAreas
import com.psyberition.arcessa.data.SurfaceChoices
import com.psyberition.arcessa.update.Distribution
import com.psyberition.arcessa.data.StoreLink
import com.psyberition.arcessa.ui.installingPackage
import com.psyberition.arcessa.update.AppUpdater
import com.psyberition.arcessa.update.Updaters
import com.psyberition.arcessa.ui.ProvideMotion
import com.psyberition.arcessa.ui.ResetHistoryDialog
import com.psyberition.arcessa.ui.FactoryResetDialog
import com.psyberition.arcessa.data.AppLifecycle
import com.psyberition.arcessa.data.SettingsBackup
import com.psyberition.arcessa.data.SettingsBackupStore
import com.psyberition.arcessa.data.FactoryReset
import com.psyberition.arcessa.ui.IconPackDialog
import com.psyberition.arcessa.ui.IconShapeDialog
import com.psyberition.arcessa.ui.ArcessaTheme
import com.psyberition.arcessa.ui.LocalSurface
import com.psyberition.arcessa.ui.LocalCardBackground
import com.psyberition.arcessa.ui.CardBackgroundChoice
import com.psyberition.arcessa.ui.CardBackgroundDialog
import com.psyberition.arcessa.ui.LocalHandedness
import com.psyberition.arcessa.ui.Handedness
import com.psyberition.arcessa.ui.rememberSurfacePalette
import com.psyberition.arcessa.ui.withBorder
import com.psyberition.arcessa.ui.SurfaceStyleDialog
import com.psyberition.arcessa.ui.DockOrderDialog
import com.psyberition.arcessa.ui.HomeModeDialog
import com.psyberition.arcessa.ui.SettingsNoRequestedPage
import com.psyberition.arcessa.ui.settingsCategoryAfterSettle
import com.psyberition.arcessa.ui.settingsCategoryOpenedByTap
import com.psyberition.arcessa.ui.settingsCategoryPage
import com.psyberition.arcessa.ui.settingsPagerAnimates
import com.psyberition.arcessa.ui.settingsRequestedPageAfterSwipe
import com.psyberition.arcessa.ui.settingsTapStillPending
import com.psyberition.arcessa.ui.DockFullSnackbar
import com.psyberition.arcessa.data.GridEnv
import com.psyberition.arcessa.data.GridSize
import com.psyberition.arcessa.data.MinimalHome
import com.psyberition.arcessa.data.GridSurface
import com.psyberition.arcessa.data.ScreenSpecs
import com.psyberition.arcessa.ui.HomeItem
import com.psyberition.arcessa.ui.HomeOverlays
import com.psyberition.arcessa.ui.ContactItem
import com.psyberition.arcessa.ui.AppItem
import com.psyberition.arcessa.ui.ShortcutItem
import com.psyberition.arcessa.ui.Overlay
import com.psyberition.arcessa.ui.ResultActions
import com.psyberition.arcessa.ui.ResultList
import com.psyberition.arcessa.ui.searchBarHeight
import com.psyberition.arcessa.ui.ListPageFrame
import com.psyberition.arcessa.ui.SettingId
import com.psyberition.arcessa.ui.SettingKind
import com.psyberition.arcessa.ui.SettingsDialog
import com.psyberition.arcessa.ui.ImportExportStep
import com.psyberition.arcessa.ui.ImportExportWindow
import com.psyberition.arcessa.ui.TagManagerDialog
import com.psyberition.arcessa.ui.SettingsHandlers
import com.psyberition.arcessa.ui.SettingsList
import com.psyberition.arcessa.ui.buildSettingEntries
import com.psyberition.arcessa.ui.filterSettings
import com.psyberition.arcessa.ui.rememberIconPacks
import com.psyberition.arcessa.data.DeviceProfile
import com.psyberition.arcessa.data.SettingAvailability

/** What the home menu's Wallpaper asked for (#145). */
private enum class HomeWallpaper { Gallery, System }

private enum class Page { Home, Drawer, Settings, Hidden, Shortcuts }

/** A PIN prompt waiting for the user: [message] says why, [onResult] gets true once the PIN (or the device lock) was right. */
private class PinRequest(val message: String, val onResult: (Boolean) -> Unit)

/**
 * The HOME activity over the wallpaper: the history page (main screen), the app drawer, Settings
 * and the credits page.
 */
/** FragmentActivity, because the hidden-apps screen-lock prompt (androidx BiometricPrompt) needs one. */
class MainActivity : FragmentActivity() {

    private val viewModel: AppListViewModel by viewModels()

    /** Self-updater in the GitHub build, a no-op in the Play build. */
    private val updater by lazy { Updaters.get(this) }

    /** Bumped whenever the launcher comes back to the foreground or Home is pressed again. */
    private val homeResetCount = mutableIntStateOf(0)

    /** Run in onStop for anything but a system screen: home is reset right then, out of sight (#39). */
    private val stopResets = MinimalHome.StopResets()

    /** Bumped on every resume, so screens can refresh state such as "is the default launcher". */
    private val resumeTick = mutableIntStateOf(0)

    /** Set before sending the user to a system screen, so coming back doesn't jump to the app list. */
    private var skipNextHomeReset = false

    private var hiddenListSecure = false

    /**
     * Keeps the Hidden apps list out of the Recents thumbnail while it is showing. Android 13+ has a
     * switch for just Recents (normal screenshots keep working); older versions only have FLAG_SECURE,
     * which also blocks screenshots, so it is set for that page only.
     */
    private fun setHiddenListSecure(secure: Boolean) {
        if (secure == hiddenListSecure) return
        hiddenListSecure = secure
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(!secure)
        } else if (secure) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    /** Bumped when the launcher leaves the foreground, so the hidden-apps list locks again. */
    private val backgroundCount = mutableIntStateOf(0)

    /** Result of the legacy (Android 8.0 to 10) confirm-credential screen for hidden apps. */
    internal var legacyAuthResult: ((Boolean) -> Unit)? = null

    private val legacyCredentialRequest =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val callback = legacyAuthResult
            legacyAuthResult = null
            callback?.invoke(result.resultCode == android.app.Activity.RESULT_OK)
        }

    /** The widget host (#139): made in onCreate, listening while the launcher is started. */
    private lateinit var widgetHost: com.psyberition.arcessa.ui.WidgetHostController

    override fun onStart() {
        super.onStart()
        widgetHost.startListening()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        widgetHost.save(outState)
    }

    // The widget host starts a widget's configure activity with a request code, so its answer comes here.
    @Deprecated("Deprecated in ComponentActivity")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!widgetHost.onActivityResult(requestCode, resultCode)) super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onStop() {
        super.onStop()
        widgetHost.stopListening()
        if (!isChangingConfigurations) viewModel.factoryResetAuthorized = false
        // A rotation or other configuration change is not leaving the app.
        if (!isChangingConfigurations) {
            // Locked right here, not only from the composition: nothing may show the list for a frame on return.
            viewModel.hiddenAppsUnlocked = false
            backgroundCount.intValue++
        }
        // An app was launched or the launcher left the foreground: collapse the history, drop the search
        // focus, keyboard and query now, so coming back shows Home as it is, with nothing animating away.
        if (MinimalHome.resetsOnStop(isChangingConfigurations, skipNextHomeReset || viewModel.isLeavingForSystemScreen())) {
            stopResets.run()
        }
    }

    private val roleRequest =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { resumeTick.intValue++ }

    private val contactsPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                viewModel.setContactsEnabled(true)
            } else {
                viewModel.setContactsEnabled(false)
                Toast.makeText(
                    this,
                    "Contacts stay off: Arcessa needs permission to read your contacts",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }

    /** Switches contacts search on (asking for READ_CONTACTS first if needed) or off. */
    private fun toggleContacts() {
        if (viewModel.contactsEnabled.value) {
            viewModel.setContactsEnabled(false)
        } else if (viewModel.hasContactsPermission()) {
            viewModel.setContactsEnabled(true)
        } else {
            skipNextHomeReset = true
            contactsPermission.launch(android.Manifest.permission.READ_CONTACTS)
        }
    }

    private fun toggleShortcuts() {
        val on = !viewModel.shortcutsEnabled.value
        viewModel.setShortcutsEnabled(on)
        if (on && !isDefaultLauncher()) {
            Toast.makeText(this, "Shortcuts need Arcessa to be your default launcher", Toast.LENGTH_LONG).show()
        }
    }

    /** The tutorial's shortcuts button: switches the setting on, and asks for the home role the shortcuts need. */
    private fun turnOnShortcutsFromTutorial() {
        if (!viewModel.shortcutsEnabled.value) viewModel.setShortcutsEnabled(true)
        if (!isDefaultLauncher()) openDefaultLauncherSettings()
    }

    /** Locks the launcher to portrait, or lets the system decide when [forcePortrait] is off. */
    private fun applyOrientation(forcePortrait: Boolean) {
        requestedOrientation = if (forcePortrait) {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    /** Set when the user picked the Device lock without a screen lock and was sent to Android's setup. */
    private var pendingDeviceLockSetup = false

    override fun onResume() {
        super.onResume()
        if (pendingDeviceLockSetup) {
            // Back from Android's setup: if a screen lock exists now, finish what the user picked.
            pendingDeviceLockSetup = false
            if (isDeviceSecure(this)) {
                viewModel.setHiddenLockDevice()
                Toast.makeText(this, "Hidden apps lock: Device", Toast.LENGTH_SHORT).show()
            }
        }
        keepSystemBarIconsLight()
        viewModel.refreshSources()
        viewModel.refreshSingleColumnDefault()
        updater.onResume()
        resumeTick.intValue++
        // Coming back from the uninstall prompt or App info is not "coming home": stay on the current page.
        val fromSystemScreen = viewModel.consumeReturningFromSystemScreen()
        if (skipNextHomeReset || fromSystemScreen) skipNextHomeReset = false else homeResetCount.intValue++
    }

    private fun isDefaultLauncher(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roles = getSystemService(RoleManager::class.java)
            if (roles.isRoleAvailable(RoleManager.ROLE_HOME)) return roles.isRoleHeld(RoleManager.ROLE_HOME)
        }
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return packageManager.resolveActivity(home, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName == packageName
    }

    /**
     * Opens the system's choose-default-home flow: the role dialog on Android 10+, otherwise (or
     * if Arcessa already is the default, to let the user change it) the Home settings screen.
     */
    /** Opens Android's screen-lock setup, for choosing the Device lock on a phone that has none. */
    private fun openDeviceLockSetup() {
        skipNextHomeReset = true
        pendingDeviceLockSetup = true
        val enroll = if (android.os.Build.VERSION.SDK_INT >= 30) {
            Intent(Settings.ACTION_BIOMETRIC_ENROLL).putExtra(
                Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED,
                BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            )
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
        try {
            startActivity(enroll)
        } catch (_: ActivityNotFoundException) {
            try {
                startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(this, "Couldn't open the screen lock settings", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun openDefaultLauncherSettings() {
        skipNextHomeReset = true
        val asked = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && runCatching {
            val roles = getSystemService(RoleManager::class.java)
            if (roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
                roleRequest.launch(roles.createRequestRoleIntent(RoleManager.ROLE_HOME))
                true
            } else {
                false
            }
        }.getOrDefault(false)
        if (asked) return
        try {
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            skipNextHomeReset = false
            Toast.makeText(this, "Couldn't open the home app settings", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Home pressed while already on the home screen (singleTask).
        homeResetCount.intValue++
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) keepSystemBarIconsLight()
    }

    /** Forces light status/navigation bar icons and disables the system's contrast scrims. */
    private fun keepSystemBarIconsLight() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.setSystemBarsAppearance(
                0,
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Draw edge to edge without androidx's enableEdgeToEdge, so nothing it installs (such as
        // its API 35 protection layout or its configuration-change re-setup) can touch the bars.
        // The theme pins light icons and turns off contrast enforcement (see themes.xml).
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        keepSystemBarIconsLight()
        applyOrientation(viewModel.forcePortrait.value)
        widgetHost = com.psyberition.arcessa.ui.WidgetHostController(this) { viewModel.toast(it) }
        widgetHost.restore(savedInstanceState)
        widgetHost.place = { id, info, surface, page ->
            viewModel.placeNewWidget(id, info.provider.flattenToString(), { grid -> widgetHost.defaultSpan(info, grid) }, surface, page)
        }
        viewModel.deleteWidgetId = widgetHost::delete
        // Ids left behind (a crash mid-add, a reset, a restore from another phone) go back to the system.
        if (savedInstanceState == null) widgetHost.cleanOrphans(viewModel.keptWidgetIds())

        setContent {
            ArcessaTheme {
              ProvideMotion {
                // Wallpaper from the home's empty-space menu (#145): the gallery picker and its target choice live
                // here, next to Home, since Settings has its own.
                val homeContext = LocalContext.current
                val homeScope = rememberCoroutineScope()
                var homeWallpaperRequest by remember { mutableStateOf<HomeWallpaper?>(null) }
                var homePickedWallpaper by rememberSaveable { mutableStateOf<Uri?>(null) }
                val homePhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
                    if (uri != null) homePickedWallpaper = uri
                }
                LaunchedEffect(homeWallpaperRequest) {
                    when (homeWallpaperRequest) {
                        HomeWallpaper.Gallery -> try {
                            homePhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        } catch (_: ActivityNotFoundException) {
                            Toast.makeText(homeContext, "No photo picker found", Toast.LENGTH_SHORT).show()
                        }
                        HomeWallpaper.System -> try {
                            homeContext.startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Change wallpaper"))
                        } catch (_: ActivityNotFoundException) {
                            Toast.makeText(homeContext, "No wallpaper picker found", Toast.LENGTH_SHORT).show()
                        }
                        null -> Unit
                    }
                    homeWallpaperRequest = null
                }
                homePickedWallpaper?.let { uri ->
                    WallpaperTargetDialog(
                        onSelect = { target ->
                            homePickedWallpaper = null
                            homeScope.launch {
                                val result = Wallpapers.set(homeContext, uri, target)
                                Toast.makeText(homeContext, if (result.isSuccess) "Wallpaper set" else "Couldn't set the wallpaper", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onDismiss = { homePickedWallpaper = null },
                    )
                }
                val surfaceStyle by viewModel.surfaceStyle.collectAsState()
                val surfaceBorder by viewModel.surfaceBorder.collectAsState()
                val cardIconStyle by viewModel.iconStyle.collectAsState()
                val customCardColor by viewModel.customCardColor.collectAsState()
                val topCustomColor by viewModel.surfaceCustomColor.collectAsState()
                val topAreas by viewModel.areaSurfaces.collectAsState()
                val leftHanded by viewModel.leftHanded.collectAsState()
                CompositionLocalProvider(
                    LocalSurface provides rememberSurfacePalette(surfaceStyle, topCustomColor).withBorder(surfaceBorder),
                    LocalSurfaceChoices provides SurfaceChoices(surfaceStyle, topCustomColor, surfaceBorder, topAreas),
                    LocalHandedness provides if (leftHanded) Handedness.Left else Handedness.Right,
                    LocalCardBackground provides CardBackgroundChoice(cardIconStyle.cardBackground, customCardColor, topAreas[SurfaceArea.Cards]?.border),
                    com.psyberition.arcessa.ui.LocalWidgetHost provides widgetHost,
                ) {
                // The widget picker (#139), asked for by the home's empty-space long-press menu (#145).
                val widgetPick by viewModel.widgetPick.collectAsState()
                widgetPick?.let { pick ->
                    com.psyberition.arcessa.ui.WidgetPickerDialog(
                        grid = viewModel.widgetGrid(pick.surface),
                        onPick = { info ->
                            viewModel.closeWidgetPicker()
                            widgetHost.add(info, pick.surface, pick.page)
                        },
                        onDismiss = viewModel::closeWidgetPicker,
                    )
                }
                val focusManager = LocalFocusManager.current
                val keyboard = LocalSoftwareKeyboardController.current
                var page by rememberSaveable { mutableStateOf(Page.Home) }
                // One drag-onto-Home source for Home and the drawer: a drag that starts in the drawer switches to
                // Home and goes on there, carried by the box around the pages (#92).
                val homeDrag = remember(viewModel) {
                    com.psyberition.arcessa.ui.HomeDragSource(
                        keyOf = { com.psyberition.arcessa.data.HomeLayout.canonicalKey(it.historyKey, viewModel.directory.value.links) },
                        canStart = viewModel::canAddToHome,
                    )
                }
                homeDrag.onCarryStart = {
                    focusManager.clearFocus(force = true)
                    keyboard?.hide()
                    page = Page.Home
                }
                val pagesCoords = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
                val hiddenBack = Page.Settings
                // Screen lock for hidden apps. "Unlocked" lives in the ViewModel, so a rotation keeps
                // it but a recreated process never shows the list without asking again.
                val hiddenLockMode by viewModel.hiddenLockMode.collectAsState()
                val hiddenPinSet by viewModel.hiddenPinSet.collectAsState()
                val resumeForLock = resumeTick.intValue
                val deviceSecure = remember(resumeForLock) { isDeviceSecure(this@MainActivity) }
                val effectiveLock = HiddenAppsLock.effectiveMode(hiddenLockMode, deviceSecure, hiddenPinSet)
                val hiddenLockActive = effectiveLock != HiddenLockMode.None
                // Unlocked only for the "background count" it was unlocked in, so going to the background
                // locks it on the very next composition, even before any effect has run.
                var hiddenUnlockedAt by remember { mutableIntStateOf(if (viewModel.hiddenAppsUnlocked) backgroundCount.intValue else -1) }
                val hiddenUnlocked = hiddenUnlockedAt == backgroundCount.intValue
                fun setHiddenUnlocked(unlocked: Boolean) {
                    hiddenUnlockedAt = if (unlocked) backgroundCount.intValue else -1
                    viewModel.hiddenAppsUnlocked = unlocked
                }
                val hiddenAuth = remember {
                    HiddenAppsAuthenticator(this@MainActivity) { intent ->
                        try {
                            legacyCredentialRequest.launch(intent)
                        } catch (_: ActivityNotFoundException) {
                            legacyAuthResult?.invoke(false)
                        }
                    }
                }
                legacyAuthResult = { ok -> hiddenAuth.onLegacyResult(ok) }
                // The legacy prompt is its own screen, which stops this activity; that is not "going to the background".
                var legacyPromptOpen by remember { mutableStateOf(false) }
                fun authenticateHidden(subtitle: String, onResult: (Boolean) -> Unit) {
                    legacyPromptOpen = hiddenAuth.usesLegacyPrompt
                    hiddenAuth.authenticate("Hidden apps", subtitle) { ok ->
                        legacyPromptOpen = false
                        onResult(ok)
                    }
                }
                var pinRequest by remember { mutableStateOf<PinRequest?>(null) }
                // Asks for the lock that applies now: the device prompt, or the PIN dialog.
                fun verifyHiddenLock(subtitle: String, onResult: (Boolean) -> Unit) {
                    when (effectiveLock) {
                        HiddenLockMode.None -> onResult(true)
                        HiddenLockMode.Device -> authenticateHidden(subtitle, onResult)
                        HiddenLockMode.Pin -> pinRequest = PinRequest(subtitle, onResult)
                    }
                }
                pinRequest?.let { request ->
                    PinEntryDialog(
                        message = request.message,
                        deviceFallback = deviceSecure,
                        verify = viewModel::verifyHiddenPin,
                        waitMs = viewModel::hiddenPinWaitMs,
                        onSuccess = {
                            pinRequest = null
                            request.onResult(true)
                        },
                        onUseDeviceLock = {
                            authenticateHidden(request.message) { ok ->
                                if (ok) {
                                    pinRequest = null
                                    request.onResult(true)
                                }
                            }
                        },
                        onDismiss = {
                            pinRequest = null
                            request.onResult(false)
                        },
                    )
                }
                val openHidden = {
                    if (!hiddenLockActive) {
                        page = Page.Hidden
                    } else {
                        verifyHiddenLock("Unlock to see your hidden apps") { ok ->
                            if (ok) {
                                setHiddenUnlocked(true)
                                page = Page.Hidden
                            }
                        }
                    }
                }
                val iconStyle by viewModel.iconStyle.collectAsState()
                val iconEpoch by viewModel.iconEpoch.collectAsState()
                val forcePortrait by viewModel.forcePortrait.collectAsState()
                LaunchedEffect(forcePortrait) { applyOrientation(forcePortrait) }
                val barHeight = searchBarHeight(iconStyle.large)
                val appInfo = remember {
                    val info = packageManager.getPackageInfo(packageName, 0)
                    AppInfo(
                        name = getString(R.string.app_name),
                        versionName = info.versionName.orEmpty(),
                        versionCode = androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(info),
                        packageName = packageName,
                    )
                }

                val resetCount = homeResetCount.intValue
                // Leaving the foreground locks the hidden-apps list again and returns to Settings.
                val backgrounded = backgroundCount.intValue
                LaunchedEffect(backgrounded) {
                    if (backgrounded > 0 && !legacyPromptOpen) {
                        setHiddenUnlocked(false)
                        pinRequest = null
                        if (page == Page.Hidden) page = Page.Settings
                    }
                }
                // Never show the list while the lock applies and it has not been unlocked this visit
                // (for example after the activity was recreated).
                val hiddenVisible = HiddenAppsLock.canShow(hiddenLockMode, deviceSecure, hiddenPinSet, hiddenUnlocked)
                LaunchedEffect(page, hiddenVisible) {
                    if (page == Page.Hidden && !hiddenVisible) page = Page.Settings
                }
                // Leaving the list any other way (Home pressed, tag editing) also locks it again.
                LaunchedEffect(page) {
                    if (page != Page.Hidden) setHiddenUnlocked(false)
                }
                // The hidden list stays out of the Recents preview (and, before Android 13, screenshots)
                // while it is on screen. Every other page leaves normal screenshots alone.
                val listOnScreen = page == Page.Hidden && hiddenVisible
                SideEffect { setHiddenListSecure(listOnScreen) }
                var query by rememberSaveable { mutableStateOf("") }
                // Choosing a tag to edit (from Settings or an app's tag dialog) opens the app drawer in edit mode.
                val editingTag by viewModel.editingTag.collectAsState()
                LaunchedEffect(editingTag) {
                    if (editingTag != null && page != Page.Drawer) {
                        page = Page.Drawer
                        query = ""
                    }
                }
                // Opening a folder (Home or dock) opens the app drawer filtered to its tag (#143 review).
                val drawerFolderTag by viewModel.drawerFolderTag.collectAsState()
                LaunchedEffect(drawerFolderTag) {
                    if (drawerFolderTag != null && page != Page.Drawer) {
                        page = Page.Drawer
                        query = ""
                    }
                }
                // Leaving the drawer any other way also ends its folder view.
                LaunchedEffect(page) { if (page != Page.Drawer) viewModel.closeFolder() }
                // Reset in onStop itself (not from an effect), so the first frame back is already reset.
                DisposableEffect(Unit) {
                    stopResets.register(this) {
                        query = MinimalHome.onStop.query
                        focusManager.clearFocus(force = true)
                        keyboard?.hide()
                    }
                    onDispose { stopResets.unregister(this) }
                }
                LaunchedEffect(resetCount) {
                    if (resetCount > 0) {
                        viewModel.stopTagEdit()
                        page = Page.Home
                        query = ""
                        focusManager.clearFocus(force = true)
                        keyboard?.hide()
                    }
                }

                Box(
                    Modifier
                        .onGloballyPositioned { pagesCoords[0] = it }
                        // Sees every pointer first, without taking it: the page the drag began on (the drawer) is
                        // gone, but this box stays in the gesture, so it carries the finger to Home (#92).
                        .pointerInput(homeDrag) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                    if (!homeDrag.carried) continue
                                    val change = event.changes.firstOrNull() ?: continue
                                    val window = pagesCoords[0]?.takeIf { it.isAttached }?.localToWindow(change.position) ?: change.position
                                    if (change.pressed) homeDrag.move(window) else homeDrag.endCarried(cancel = false)
                                }
                            }
                        },
                ) {
                AnimatedContent(
                    targetState = page,
                    transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
                    label = "page",
                ) { target ->
                when (target) {
                    Page.Home -> ProvideAreaSurface(SurfaceArea.Home) { HistoryScreen(
                        viewModel = viewModel,
                        query = query,
                        onQueryChange = { query = it },
                        resetTick = resetCount,
                        stopResets = stopResets,
                        iconEpoch = iconEpoch,
                        iconLarge = iconStyle.large,
                        searchBarHeight = barHeight,
                        sharedHomeDrag = homeDrag,
                        onOpenDrawer = {
                            focusManager.clearFocus(force = true)
                            keyboard?.hide()
                            page = Page.Drawer
                        },
                        onOpenSettings = {
                            focusManager.clearFocus(force = true)
                            keyboard?.hide()
                            page = Page.Settings
                        },
                        // Wallpaper from the home menu (#145): gallery or system picker, as in Settings > Wallpaper.
                        onWallpaperGallery = {
                            skipNextHomeReset = true
                            homeWallpaperRequest = HomeWallpaper.Gallery
                        },
                        onWallpaperSystem = {
                            skipNextHomeReset = true
                            homeWallpaperRequest = HomeWallpaper.System
                        },
                    ) }
                    Page.Drawer -> ProvideAreaSurface(SurfaceArea.Drawer) { AppDrawerScreen(
                        viewModel = viewModel,
                        iconEpoch = iconEpoch,
                        iconLarge = iconStyle.large,
                        searchBarHeight = barHeight,
                        onBack = { page = Page.Home },
                        homeDrag = homeDrag,
                        onOpenSettings = {
                            focusManager.clearFocus(force = true)
                            keyboard?.hide()
                            page = Page.Settings
                        },
                    ) }
                    Page.Hidden -> if (!hiddenVisible) Unit else ProvideAreaSurface(SurfaceArea.Drawer) { HiddenAppsScreen(
                        viewModel = viewModel,
                        iconEpoch = iconEpoch,
                        iconLarge = iconStyle.large,
                        searchBarHeight = barHeight,
                        lock = HiddenLockActions(
                            mode = effectiveLock,
                            deviceSecure = deviceSecure,
                            verifyCurrent = ::verifyHiddenLock,
                            // The page is open, so it stays unlocked after the lock changes.
                            setNone = {
                                viewModel.setHiddenLockNone()
                                setHiddenUnlocked(true)
                            },
                            setDevice = {
                                viewModel.setHiddenLockDevice()
                                setHiddenUnlocked(true)
                            },
                            setPin = { pin ->
                                viewModel.setHiddenLockPin(pin)
                                setHiddenUnlocked(true)
                            },
                            setUpDeviceLock = ::openDeviceLockSetup,
                            unhideAll = {
                                // The lock goes with the hidden list; a lock that is set was verified first.
                                viewModel.unhideAllApps()
                                setHiddenUnlocked(true)
                            },
                            needsLockForUnhideAll = HiddenAppsLock.unhideAllNeedsLock(hiddenLockMode, deviceSecure, hiddenPinSet),
                        ),
                        onBack = {
                            setHiddenUnlocked(false)
                            page = hiddenBack
                        },
                    ) }
                    Page.Settings -> {
                        val resume = resumeTick.intValue
                        SettingsScreen(
                            viewModel = viewModel,
                            app = appInfo,
                            isDefaultLauncher = remember(resume) { isDefaultLauncher() },
                            resumeTick = resume,
                            onBack = { page = Page.Home },
                            onSetDefault = ::openDefaultLauncherSettings,
                            onToggleContacts = ::toggleContacts,
                            onOpenShortcuts = { page = Page.Shortcuts },
                            onLeaveForSystemScreen = { skipNextHomeReset = true },
                            onOpenHidden = openHidden,
                            // A hidden-apps lock (Device or Custom PIN) has to be passed first, also when the
                            // row was reached through Settings search. With None, nothing changes.
                            verifyHiddenLock = ::verifyHiddenLock,
                            hiddenLockMode = hiddenLockMode,
                            hiddenPinSet = hiddenPinSet,
                            deviceSecureForReset = deviceSecure,
                            backgroundCount = backgroundCount.intValue,
                            barHeight = barHeight,
                            surfaceStyle = surfaceStyle,
                            surfaceBorder = surfaceBorder,
                            updater = updater,
                        )
                    }
                    Page.Shortcuts -> com.psyberition.arcessa.ui.ShortcutsScreen(
                        viewModel = viewModel,
                        searchBarHeight = barHeight,
                        onToggleGlobal = ::toggleShortcuts,
                        onBack = { page = Page.Settings },
                    )
                }
                }
                // A Home card being dragged is drawn here, above Home, the dock and the bar, which it would
                // otherwise be drawn behind.
                ProvideAreaSurface(SurfaceArea.Home) {
                    com.psyberition.arcessa.ui.DragGhostLayer(homeDrag.ghost) {
                        pagesCoords[0]?.takeIf { it.isAttached }?.localToWindow(androidx.compose.ui.geometry.Offset.Zero) ?: androidx.compose.ui.geometry.Offset.Zero
                    }
                }
                // Keep the update prompt above the search pill, the dock spot above it and the keyboard / navigation bar.
                val promptBottomInset = WindowInsets.ime.union(WindowInsets.navigationBars)
                    .asPaddingValues().calculateBottomPadding()
                val promptDockReserve = cardHeight(if (iconStyle.large) CardIconSizeLarge else CardIconSize) + DockGap
                updater.Prompt(
                    bottomClearance = promptBottomInset + SearchBarBottomMargin + barHeight + promptDockReserve,
                )
                // A favorite that didn't fit the full dock: the snackbar goes straight to the Dock grid size card.
                val dockFullPrompt by viewModel.dockFullPrompt.collectAsState()
                DockFullSnackbar(
                    prompt = dockFullPrompt,
                    bottomClearance = promptBottomInset + SearchBarBottomMargin + barHeight + promptDockReserve,
                    onAction = {
                        viewModel.dismissDockFullPrompt()
                        viewModel.openSettingsAt(SettingId.gridCard(GridSurface.Dock))
                        focusManager.clearFocus(force = true)
                        keyboard?.hide()
                        page = Page.Settings
                    },
                    onDismiss = viewModel::dismissDockFullPrompt,
                )
                val tutorial by viewModel.tutorial.collectAsState()
                LaunchedEffect(Unit) { viewModel.showTutorialIfUnseen(com.psyberition.arcessa.data.TutorialStore.BASICS) }
                val contactsOn by viewModel.contactsEnabled.collectAsState()
                val shortcutsOn by viewModel.shortcutsEnabled.collectAsState()
                // The tutorial's "Choose favorites" and "Choose icon pack" pickers, shown over the tutorial.
                var tutorialPicker by rememberSaveable { mutableStateOf<com.psyberition.arcessa.ui.TutorialAction?>(null) }
                val tutorialPacks = if (tutorial != null) {
                    rememberIconPacks(resumeTick.intValue, viewModel::cachedIconPacks) { viewModel.installedIconPacks() }
                } else null
                val tutorialFavorites by viewModel.favorites.collectAsState()
                val tutorialIconPack by viewModel.iconPack.collectAsState()
                // The low controls a tutorial step can explain: the search bar, plus the favorites dock on
                // Home or the tag banner while editing a tag. Measured from the bottom of the safe area.
                val tutorialGrid by viewModel.gridSettings.collectAsState()
                val tutorialDockRowsChosen by viewModel.dockRows.collectAsState()
                val tutorialDockRowsAuto by viewModel.dockRowsAuto.collectAsState()
                val tutorialDockRowsMax by viewModel.dockRowsMax.collectAsState()
                val tutorialDockRows = DockRows.effective(tutorialDockRowsChosen, tutorialDockRowsAuto, tutorialDockRowsMax)
                val tutorialFavoritesList by viewModel.favorites.collectAsState()
                val tutorialDockSpec = tutorialGrid[com.psyberition.arcessa.data.GridSurface.Dock]
                val tutorialIconSize = if (iconStyle.large) CardIconSizeLarge else CardIconSize
                val tutorialDockIcon = tutorialIconSize * com.psyberition.arcessa.data.GridSize.dockIconScale(
                    tutorialDockSpec.columns,
                )
                val tutorialDock = if (page == Page.Home && tutorialFavoritesList.isNotEmpty()) {
                    dockHeight(tutorialDockIcon, tutorialDockSpec.labels, tutorialDockRows) + DockGap
                } else 0.dp
                val tutorialBanner = if (editingTag != null) TagBannerHeight + DockGap else 0.dp
                val tutorialBottomControls = SearchBarBottomMargin + barHeight + maxOf(tutorialDock, tutorialBanner)
                tutorial?.let { id ->
                    com.psyberition.arcessa.ui.TutorialOverlay(
                        id = id,
                        onFinish = { tutorialPicker = null; viewModel.finishTutorial() },
                        contactsOn = contactsOn,
                        shortcutsOn = shortcutsOn,
                        onTurnOn = { action ->
                            when (action) {
                                com.psyberition.arcessa.ui.TutorialAction.Contacts -> if (!contactsOn) toggleContacts()
                                com.psyberition.arcessa.ui.TutorialAction.Shortcuts -> turnOnShortcutsFromTutorial()
                                com.psyberition.arcessa.ui.TutorialAction.Favorites,
                                com.psyberition.arcessa.ui.TutorialAction.IconPack -> tutorialPicker = action
                            }
                        },
                        favoritesCount = tutorialFavorites.size,
                        iconPacksAvailable = !tutorialPacks.isNullOrEmpty(),
                        iconPackLabel = tutorialIconPack?.let { IconPacks.label(this@MainActivity, it) },
                        bottomControlsHeight = tutorialBottomControls,
                    )
                    if (tutorialPicker == com.psyberition.arcessa.ui.TutorialAction.Favorites) {
                        val directory by viewModel.directory.collectAsState()
                        val favoriteKeys by viewModel.favoriteKeys.collectAsState()
                        val apps = remember(directory) { directory.appResults("") }
                        com.psyberition.arcessa.ui.FavoritesPickerDialog(
                            apps = apps,
                            isFavorite = { viewModel.isFavorite(it, favoriteKeys) },
                            onToggle = { if (viewModel.isFavorite(it, favoriteKeys)) viewModel.removeFavorite(it) else viewModel.addFavorite(it) },
                            onDismiss = { tutorialPicker = null },
                            vm = viewModel,
                            iconEpoch = iconEpoch,
                        )
                    } else if (tutorialPicker == com.psyberition.arcessa.ui.TutorialAction.IconPack) {
                        IconPackDialog(
                            packs = tutorialPacks,
                            selected = tutorialIconPack,
                            onSelect = {
                                viewModel.setIconPack(it)
                                tutorialPicker = null
                            },
                            onDismiss = { tutorialPicker = null },
                        )
                    }
                }
                }
                }
              }
            }
        }
    }
}

/**
 * The settings page. Laid out exactly like the apps page (same grid, cards, frost and bottom
 * bar); the search filters the settings and the round button goes back to the history page.
 */
@Composable
private fun SettingsScreen(
    viewModel: AppListViewModel,
    app: AppInfo,
    isDefaultLauncher: Boolean,
    resumeTick: Int,
    onBack: () -> Unit,
    onSetDefault: () -> Unit,
    onToggleContacts: () -> Unit,
    onOpenShortcuts: () -> Unit,
    onLeaveForSystemScreen: () -> Unit,
    onOpenHidden: () -> Unit,
    /** Asks for the hidden-apps lock that applies now; the result is true when it was passed (or none applies). */
    verifyHiddenLock: (subtitle: String, onResult: (Boolean) -> Unit) -> Unit,
    hiddenLockMode: HiddenLockMode,
    hiddenPinSet: Boolean,
    deviceSecureForReset: Boolean,
    backgroundCount: Int,
    barHeight: Dp,
    surfaceStyle: SurfaceStyle,
    surfaceBorder: Boolean,
    updater: AppUpdater,
) {
    val context = LocalContext.current
    val updateRows = updater.settingRows()
    val style by viewModel.iconStyle.collectAsState()
    val customCardColor by viewModel.customCardColor.collectAsState()
    val contactsOn by viewModel.contactsEnabled.collectAsState()
    val shortcutsOn by viewModel.shortcutsEnabled.collectAsState()
    val shortcutsAccess by viewModel.shortcutsAccess.collectAsState()
    val allShortcuts by viewModel.allShortcuts.collectAsState()
    val shortcutChoices by viewModel.shortcutChoices.collectAsState()
    val shortcutsSummary = remember(shortcutsOn, shortcutsAccess, allShortcuts, shortcutChoices) {
        val (appsOff, shortcutsOff) = shortcutChoices.offCounts(allShortcuts.map { it.key })
        ShortcutChoices.summary(shortcutsOn, shortcutsAccess, appsOff, shortcutsOff)
    }
    val deviceSettingsOn by viewModel.deviceSettingsEnabled.collectAsState()
    val iconPack by viewModel.iconPack.collectAsState()
    val iconPackLabel = remember(iconPack) { iconPack?.let { IconPacks.label(context, it) } ?: "System icons" }
    val defaultSearchTarget = rememberDefaultSearchApp(viewModel)
    val defaultSearchLabel = defaultSearchTarget?.label ?: "None"
    val searchCatalog = rememberSearchApps(viewModel)
    val enabledSearchApps = rememberEnabledSearchApps(viewModel)
    val enabledSearchAppList = rememberEnabledSearchAppList(viewModel)
    val searchAppsSummary = "${enabledSearchAppList.size} of ${searchCatalog.size} shown"

    var query by rememberSaveable { mutableStateOf("") }
    var dialog by rememberSaveable { mutableStateOf<SettingsDialog?>(null) }
    // #124: the Factory reset dialog is only the confirmation and is shown before any lock, so it may be
    // restored or kept when the app leaves the foreground: confirming Reset still asks for the lock.
    val gridState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // The photo picked for the wallpaper, waiting for the Home / Lock / Both choice.
    var pickedWallpaper by rememberSaveable { mutableStateOf<Uri?>(null) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            pickedWallpaper = uri
            dialog = SettingsDialog.WallpaperTarget
        }
    }
    val packs = rememberIconPacks(resumeTick, viewModel::cachedIconPacks) { viewModel.installedIconPacks() }

    val excludeFavorites by viewModel.excludeFavorites.collectAsState()
    val dockSort by viewModel.dockSort.collectAsState()
    val homeMode by viewModel.homeMode.collectAsState()
    val addNewAppsToHistory by viewModel.addNewAppsToHistory.collectAsState()
    val launcherDefaults by viewModel.launcherDefaults.collectAsState()
    val callDefaultLabel = remember(launcherDefaults.call) { launcherDefaults.call?.let(viewModel::packageLabel) ?: ASK_LABEL }
    val messageDefaultLabel = remember(launcherDefaults.message) { launcherDefaults.message?.let(viewModel::packageLabel) ?: ASK_LABEL }
    var defaultChoices by remember { mutableStateOf<List<ActionOption>?>(null) }
    val forcePortrait by viewModel.forcePortrait.collectAsState()
    val autoSingleColumn by viewModel.autoSingleColumn.collectAsState()
    val gridSettings by viewModel.gridSettings.collectAsState()
    val dockRows by viewModel.dockRows.collectAsState()
    val dockRowsMax by viewModel.dockRowsMax.collectAsState()
    val smallestWidth = LocalConfiguration.current.smallestScreenWidthDp
    // Settings is one column on every screen; it no longer follows the App drawer.
    val settingsColumns = ScreenSpecs.listColumns(GridSurface.Settings, gridSettings[GridSurface.Settings], autoSingleColumn, smallestWidth)
    val dockRowsAuto by viewModel.dockRowsAuto.collectAsState()
    // What fits one dock row, the dock's Auto and default columns: from the screen and the icon size only, never the chosen dock size.
    val configuration = LocalConfiguration.current
    val dockFitPerRow = remember(configuration, style.large) { viewModel.favoriteRowCapacity() }
    // The sizes drawn on screen, which a wheel leaving Auto starts from.
    val homeShownColumns by viewModel.homeShownColumns.collectAsState()
    val homeShownCapacity by viewModel.homeShownCapacity.collectAsState()
    val homeShownRows = if (homeShownCapacity == Int.MAX_VALUE || homeShownColumns < 1) null else (homeShownCapacity / homeShownColumns).coerceAtLeast(1)
    val dockShown = viewModel.dockShownSize
    val dockShownColumns = dockShown?.first
    val dockShownRows = dockShown?.second
    val gridEnv = remember(smallestWidth, autoSingleColumn, dockRows, dockRowsAuto, dockRowsMax, dockFitPerRow, homeShownColumns, homeShownRows, dockShownColumns, dockShownRows, style.large) {
        GridEnv(
            maxColumns = viewModel.maxGridColumns(),
            smallestWidthDp = smallestWidth,
            autoSingleColumn = autoSingleColumn,
            dockRows = dockRows,
            dockRowsAuto = dockRowsAuto,
            dockRowsMax = dockRowsMax,
            dockFitPerRow = dockFitPerRow,
            homeShownColumns = homeShownColumns,
            homeShownRows = homeShownRows,
            dockShownColumns = dockShownColumns,
            dockShownRows = dockShownRows,
            largeIcons = style.large,
        )
    }
    val leftHanded by viewModel.leftHanded.collectAsState()
    val tagBook by viewModel.tagBook.collectAsState()
    val tagsSummary = when (val n = tagBook.names.size) { 0 -> "None yet"; 1 -> "1 tag"; else -> "$n tags" }
    val directory by viewModel.directory.collectAsState()
    val hiddenSummary = when (val n = directory.hiddenCount) { 0 -> "None"; 1 -> "1 hidden"; else -> "$n hidden" }
    val excludedSummary = when (val n = directory.historyExcludedCount) { 0 -> "None"; 1 -> "1 app"; else -> "$n apps" }
    // Device capabilities that decide whether a setting can work. LocalConfiguration changes when the
    // screen changes (a foldable folds or unfolds, the window is resized), so this is recomputed then.
    val smallestWidthDp = LocalConfiguration.current.smallestScreenWidthDp
    val forcePortraitUnavailable = remember(smallestWidthDp) {
        SettingAvailability.forcePortraitUnavailableReason(
            DeviceProfile(Build.VERSION.SDK_INT, context.applicationInfo.targetSdkVersion, smallestWidthDp),
        )
    }
    val surfaceCustomColor by viewModel.surfaceCustomColor.collectAsState()
    val areaSurfaces by viewModel.areaSurfaces.collectAsState()
    val drawerExcludeFavorites by viewModel.drawerExcludeFavorites.collectAsState()
    val dockDynamic by viewModel.dockDynamic.collectAsState()
    // The category dock's icons take the favorites dock's Auto icon size (#164, #190). A chosen dock
    // column count does not shrink them.
    val categoryDockBaseIcon = if (style.large) CardIconSizeLarge else CardIconSize
    val categoryDockIconSize = categoryDockBaseIcon * GridSize.dockIconScale()
    val surfaces = remember(surfaceStyle, surfaceCustomColor, surfaceBorder, areaSurfaces, customCardColor) {
        SurfaceChoices(surfaceStyle, surfaceCustomColor, surfaceBorder, areaSurfaces)
    }
    val updatesSummary = "Version " + app.versionName + "  ·  " + Distribution.NAME
    val starredSearch = defaultSearchTarget?.label
    val searchAppsLine = searchAppsSummary + (if (starredSearch != null) "  ·  ★ " + starredSearch else "")
    val all = remember(tagsSummary, isDefaultLauncher, iconPackLabel, style, app, contactsOn, shortcutsOn, shortcutsAccess, shortcutsSummary, deviceSettingsOn, forcePortrait, gridSettings, gridEnv, leftHanded, excludeFavorites, surfaces, defaultSearchLabel, searchAppsLine, callDefaultLabel, messageDefaultLabel, hiddenSummary, excludedSummary, forcePortraitUnavailable, addNewAppsToHistory, dockSort, homeMode, drawerExcludeFavorites, dockDynamic) {
        buildSettingEntries(
            isDefaultLauncher = isDefaultLauncher, iconPackLabel = iconPackLabel, style = style, app = app,
            contactsEnabled = contactsOn, shortcutsEnabled = shortcutsOn, shortcutsAccess = shortcutsAccess, shortcutsSummary = shortcutsSummary,
            deviceSettingsEnabled = deviceSettingsOn, forcePortrait = forcePortrait, gridSettings = gridSettings, leftHanded = leftHanded,
            excludeFavorites = excludeFavorites, surfaceStyle = surfaceStyle, defaultSearchLabel = defaultSearchLabel,
            searchAppsSummary = searchAppsLine, updatesSummary = updatesSummary,
            callDefaultLabel = callDefaultLabel, messageDefaultLabel = messageDefaultLabel, tagsSummary = tagsSummary,
            hiddenAppsSummary = hiddenSummary, historyExcludedSummary = excludedSummary,
            forcePortraitUnavailableReason = forcePortraitUnavailable, addNewAppsToHistory = addNewAppsToHistory,
            dockOrderLabel = dockSort.label, homeModeLabel = homeMode.label, gridEnv = gridEnv, surfaceBorder = surfaceBorder,
            surfaces = surfaces, drawerExcludeFavorites = drawerExcludeFavorites, dockDynamic = dockDynamic,
            importExport = true,
        )
    }
    // Browsing shows one category; searching searches every category, filtered by the categories tapped.
    var browseId by rememberSaveable { mutableStateOf(SettingsCategory.General.id) }
    val browse = SettingsCategory.byId(browseId) ?: SettingsCategory.General
    // The page a category tap asked for, until the pager settles there (#195).
    var requestedPage by rememberSaveable { mutableIntStateOf(SettingsNoRequestedPage) }
    var filterIds by rememberSaveable { mutableStateOf(listOf<String>()) }
    val filters = remember(filterIds) { filterIds.mapNotNull { SettingsCategory.byId(it) }.toSet() }
    val searching = query.isNotBlank()
    val visible = remember(all, query, browse, filters) { if (query.isBlank()) settingsOf(all, browse) else filterSettings(all, query, filters) }
    // The row whose context window is open (Surface style, Name tags, Grid size, Wallpaper, Updates, Send feedback, About).
    var windowId by rememberSaveable { mutableStateOf<String?>(null) }
    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    val topSetting = remember(visible, query) {
        if (query.isBlank()) null else visible.firstOrNull { it.kind != SettingKind.Header }
    }


    // The search-options dialog is its own window and handles Back itself.
    BackHandler(onBack = onBack)
    val categoryListStates = remember { SettingsCategory.entries.associate { it.id to LazyListState() } }
    LaunchedEffect(query) {
        gridState.scrollToItem(0)
        categoryListStates.values.forEach { it.scrollToItem(0) }
    }
    // Opened from a prompt (the dock is full): scroll to the row it names, then forget it.
    val settingsFocus by viewModel.settingsFocus.collectAsState()
    LaunchedEffect(settingsFocus, visible) {
        val target = settingsFocus ?: return@LaunchedEffect
        val focused = all.firstOrNull { it.id == target }
        focused?.let {
            if (query.isBlank() && it.category != browse) {
                browseId = it.category.id
                requestedPage = settingsCategoryPage(it.category)
            }
        }
        val index = visible.indexOfFirst { it.id == target }
        if (index >= 0) {
            if (query.isBlank()) categoryListStates[focused?.category?.id ?: browse.id]?.scrollToItem(index) else gridState.scrollToItem(index)
        }
        if (index >= 0 || query.isNotBlank()) viewModel.consumeSettingsFocus()
    }

    when (dialog) {
        SettingsDialog.IconPack -> IconPackDialog(
            packs = packs,
            selected = iconPack,
            onSelect = {
                viewModel.setIconPack(it)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        SettingsDialog.DefaultCall, SettingsDialog.DefaultMessage -> {
            val action = if (dialog == SettingsDialog.DefaultCall) ContactAction.Call else ContactAction.Message
            LaunchedEffect(action) {
                defaultChoices = null
                defaultChoices = viewModel.launcherDefaultChoices(action)
            }
            LauncherDefaultDialog(
                action = action,
                selected = launcherDefaults.packageFor(action),
                choices = defaultChoices,
                vm = viewModel,
                onSelect = {
                    viewModel.setLauncherDefault(action, it)
                    dialog = null
                },
                onDismiss = { dialog = null },
            )
        }
        SettingsDialog.IconShape -> IconShapeDialog(
            selected = style.shape,
            onSelect = {
                viewModel.setIconShape(it)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        SettingsDialog.SurfaceStyle -> SurfaceStyleDialog(
            selected = surfaceStyle,
            onSelect = {
                viewModel.setSurfaceStyle(it)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        SettingsDialog.CardBackground -> CardBackgroundDialog(
            selected = style.cardBackground,
            customColor = customCardColor,
            onSelect = { viewModel.setCardBackground(it) },
            onCustomColor = { viewModel.setCustomCardColor(it) },
            onDismiss = { dialog = null },
        )
        SettingsDialog.DockOrder -> DockOrderDialog(
            selected = dockSort,
            onSelect = {
                viewModel.setDockSort(it)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        SettingsDialog.HomeMode -> HomeModeDialog(
            selected = homeMode,
            onSelect = {
                viewModel.setHomeMode(it)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        SettingsDialog.ResetHistory -> ResetHistoryDialog(
            onConfirm = {
                viewModel.clearHistory()
                dialog = null
                Toast.makeText(context, "History cleared", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { dialog = null },
        )
        SettingsDialog.FactoryReset -> FactoryResetDialog(
            forgotPinHint = HiddenAppsLock.factoryResetForgotPinHint(hiddenLockMode, deviceSecureForReset, hiddenPinSet),
            onConfirm = {
                // #124: the confirmation comes first; the lock is asked only after Reset is confirmed.
                // Cancelling the lock prompt resets nothing.
                dialog = null
                if (HiddenAppsLock.factoryResetNeedsLock(hiddenLockMode, deviceSecureForReset, hiddenPinSet)) {
                    verifyHiddenLock("Confirm it's you to factory reset Arcessa") { ok ->
                        if (ok) {
                            FactoryReset.wipeAll(context)
                            AppLifecycle.restart(context)
                        }
                    }
                } else {
                    FactoryReset.wipeAll(context)
                    AppLifecycle.restart(context)
                }
            },
            onDismiss = { dialog = null },
        )
        SettingsDialog.DefaultSearch -> DefaultSearchDialog(
            apps = enabledSearchAppList,
            vm = viewModel,
            selectedKey = defaultSearchTarget?.key,
            onSelect = {
                viewModel.setDefaultSearch(it.key)
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        SettingsDialog.SearchApps -> SearchAppsDialog(
            apps = searchCatalog,
            enabled = enabledSearchApps,
            vm = viewModel,
            onToggle = { app, on ->
                val reason = SearchAppStar.disableBlockedReason(app.packageName, on, defaultSearchTarget?.takeIf { it.key == app.key }?.let { app.packageName })
                if (reason != null) toast(reason) else viewModel.setSearchAppEnabled(app.packageName, on)
            },
            onDismiss = { dialog = null },
            starredKey = defaultSearchTarget?.key,
            onStar = { app ->
                if (SearchAppStar.enableOnStar(app.packageName, enabledSearchApps)) viewModel.setSearchAppEnabled(app.packageName, true)
                viewModel.setDefaultSearch(app.key)
            },
        )
        SettingsDialog.HistoryExcluded -> HistoryExcludedDialog(
            // Hidden apps are left out: this dialog is reachable without the hidden-apps lock.
            apps = directory.apps.filter { it.key !in directory.hiddenAppKeys },
            excluded = directory.historyExcludedAppKeys,
            vm = viewModel,
            onToggle = { app, on -> viewModel.setHistoryExcluded(app, on) },
            onDismiss = { dialog = null },
        )
        SettingsDialog.Tags -> TagManagerDialog(
            book = tagBook,
            onCreate = viewModel::createTag,
            onRename = viewModel::renameTag,
            onDelete = viewModel::deleteTag,
            onEdit = { tag ->
                dialog = null
                viewModel.startTagEdit(tag)
            },
            onDismiss = { dialog = null },
        )
        SettingsDialog.WallpaperTarget -> WallpaperTargetDialog(
            onSelect = { target ->
                val uri = pickedWallpaper
                dialog = null
                pickedWallpaper = null
                if (uri != null) {
                    scope.launch {
                        val result = Wallpapers.set(context, uri, target)
                        val message = if (result.isSuccess) "Wallpaper set" else "Couldn't set the wallpaper"
                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onDismiss = {
                dialog = null
                pickedWallpaper = null
            },
        )
        null -> Unit
    }

    // System > Import / Export (#72): the system file picker saves and opens the settings file. No permission needed.
    val backupStore = remember { SettingsBackupStore(context) }
    // The text of a settings file that was read and checked, waiting for the import to be confirmed.
    var pendingImport by rememberSaveable { mutableStateOf<String?>(null) }
    var importStep by rememberSaveable { mutableStateOf<ImportExportStep?>(null) }
    fun backupFailed(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    val exportSettings = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(SettingsBackup.MIME)) { uri ->
        if (uri != null) {
            try {
                val json = backupStore.export(app.versionName)
                val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("can't open")
                out.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                Toast.makeText(context, "Settings exported", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
                backupFailed("Couldn't save the settings file")
            }
        }
    }
    val importSettings = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    // A settings file is small; stop reading one byte past the limit instead of loading a huge file.
                    readAtMost(stream, MAX_BACKUP_BYTES)?.let { String(it, Charsets.UTF_8) }
                }
            } catch (_: Exception) {
                null
            } catch (_: StackOverflowError) {
                null
            }
            val checked = text?.let { SettingsBackup.check(it) }
            if (text == null || checked == SettingsBackup.ReadResult.NotBackup) {
                backupFailed("This isn't an Arcessa settings file, or it's damaged. Nothing was changed.")
            } else if (checked == SettingsBackup.ReadResult.Empty) {
                backupFailed("This file has no settings in it. Nothing was changed.")
            } else {
                pendingImport = text
                importStep = ImportExportStep.ConfirmImport
                windowId = SettingId.ImportExport
            }
        }
    }
    val handlers = SettingsHandlers(
        onGrid = { surface, spec ->
            if (surface == GridSurface.Dock) {
                // The dock's rows keep their own saved value (dock_rows) and an Auto flag; the grid size keys hold the columns.
                // The default stop reads "Auto" and picks Auto; any other stop is the number picked, so the
                // card's spec is saved as it is.
                val frozen = spec
                viewModel.setGridSpec(surface, frozen.copy(rows = null))
                val rows = frozen.rows
                if (rows == null) {
                    viewModel.setDockRowsAuto(true)
                } else {
                    viewModel.setDockRows(rows)
                    viewModel.setDockRowsAuto(false)
                }
            } else {
                viewModel.setGridSpec(surface, spec)
            }
        },
        onTri = { id, value ->
            val borderArea = SettingId.surfaceBorderArea(id)
            val tagsSurface = SettingId.nameTagsSurface(id)
            when {
                borderArea != null -> viewModel.setAreaBorder(borderArea, value)
                tagsSurface != null -> viewModel.setNameTags(tagsSurface, value)
            }
        },
        onClick = { id ->
            when (id) {
                SettingId.Reload -> AppLifecycle.restart(context)
                // #124: show the "Factory reset?" confirmation first; the lock is asked after Reset is confirmed.
                SettingId.FactoryReset -> dialog = SettingsDialog.FactoryReset
                SettingId.ReplayTutorial -> {
                    viewModel.replayBasicsTutorial()
                    onBack()
                }
                SettingId.DefaultLauncher -> onSetDefault()
                SettingId.IconPack -> dialog = SettingsDialog.IconPack
                SettingId.IconShape -> dialog = SettingsDialog.IconShape
                SettingId.DefaultCall -> dialog = SettingsDialog.DefaultCall
                SettingId.DefaultMessage -> dialog = SettingsDialog.DefaultMessage
                SettingId.SurfaceStyle -> windowId = id
                SettingId.SurfaceBorder -> viewModel.setSurfaceBorder(!surfaceBorder)
                SettingId.DefaultSearch -> dialog = SettingsDialog.DefaultSearch
                SettingId.SearchApps -> dialog = SettingsDialog.SearchApps
                SettingId.Tags -> dialog = SettingsDialog.Tags
                SettingId.ForceShape -> viewModel.setForceShape(!style.force)
                SettingId.CardBackground -> windowId = id
                // Ignored while the device can't support it (the row is shown disabled).
                SettingId.ForcePortrait -> if (forcePortraitUnavailable == null) viewModel.setForcePortrait(!forcePortrait) else toast(forcePortraitUnavailable)
                SettingId.LeftHanded -> viewModel.setLeftHanded(!leftHanded)
                SettingId.ChangeWallpaper -> {
                    onLeaveForSystemScreen()
                    try {
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Change wallpaper"))
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(context, "No wallpaper picker found", Toast.LENGTH_SHORT).show()
                    }
                }
                SettingId.PickWallpaper -> {
                    onLeaveForSystemScreen()
                    try {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(context, "No photo picker found", Toast.LENGTH_SHORT).show()
                    }
                }
                SettingId.ExcludeFavorites -> viewModel.setExcludeFavorites(!excludeFavorites)
                SettingId.DockOrder -> dialog = SettingsDialog.DockOrder
                SettingId.HomeMode -> dialog = SettingsDialog.HomeMode
                SettingId.AddNewApps -> viewModel.setAddNewAppsToHistory(!addNewAppsToHistory)
                SettingId.HistoryExcluded -> dialog = SettingsDialog.HistoryExcluded
                SettingId.HiddenApps -> onOpenHidden()
                SettingId.ResetHistory -> dialog = SettingsDialog.ResetHistory
                SettingId.Contacts -> onToggleContacts()
                SettingId.Shortcuts -> onOpenShortcuts()
                SettingId.DeviceSettings -> viewModel.setDeviceSettingsEnabled(!deviceSettingsOn)
                SettingId.About, SettingId.Wallpaper, SettingId.Updates, SettingId.SendFeedback -> windowId = id
                SettingId.ImportExport -> {
                    importStep = if (backupStore.noticeHidden()) ImportExportStep.Menu else ImportExportStep.Notice
                    windowId = id
                }
                SettingId.CardsNameTags -> viewModel.setCardsNameTags(!gridSettings.cardsLabels)
                SettingId.DrawerExcludeFavorites -> viewModel.setDrawerExcludeFavorites(!drawerExcludeFavorites)
                else -> {
                    val borderArea = SettingId.surfaceBorderArea(id)
                    when {
                        // #96: a Name tags row disabled at 3+ columns explains why instead of opening.
                        SettingId.nameTagsSurface(id) != null && all.firstOrNull { it.id == id }?.unavailableReason != null ->
                            toast(all.first { it.id == id }.unavailableReason!!)
                        // Border and Name tags rows carry their own three-position toggle (#102); the row itself does nothing.
                        borderArea != null || SettingId.nameTagsSurface(id) != null -> Unit
                        SettingId.gridSurface(id) != null || SettingId.surfaceStyleArea(id) != null -> windowId = id
                        else -> updater.onSettingClick(id)
                    }
                }
            }
        },
    )

    // The context windows of the rows that have several options.
    val openWindow = windowId
    val closeWindow = { windowId = null }
    when {
        openWindow == null -> Unit
        openWindow == SettingId.SurfaceStyle -> SurfaceStyleWindow(
            area = null,
            selected = when (surfaceStyle) {
                SurfaceStyle.Dark -> AreaStyle.Dark
                SurfaceStyle.Transparent -> AreaStyle.Transparent
                SurfaceStyle.ForYou -> AreaStyle.ForYou
                SurfaceStyle.Custom -> AreaStyle.Custom
            },
            customColor = surfaceCustomColor,
            onSelect = { it.style?.let(viewModel::setSurfaceStyle) },
            onColor = viewModel::setSurfaceCustomColor,
            onDismiss = closeWindow,
        )
        SettingId.surfaceStyleArea(openWindow) != null -> {
            val area = SettingId.surfaceStyleArea(openWindow)!!
            val cards = area == SurfaceArea.Cards
            SurfaceStyleWindow(
                area = area,
                selected = if (cards) SurfaceAreas.cardsStyle(style.cardBackground) else surfaces[area].style,
                customColor = if (cards) customCardColor else surfaces[area].customColor,
                onSelect = { if (cards) viewModel.setCardBackground(SurfaceAreas.cardBackground(it)) else viewModel.setAreaStyle(area, it) },
                onColor = { if (cards) viewModel.setCustomCardColor(it) else viewModel.setAreaCustomColor(area, it) },
                onDismiss = closeWindow,
            )
        }
        SettingId.nameTagsSurface(openWindow) != null -> {
            val surface = SettingId.nameTagsSurface(openWindow)!!
            NameTagsWindow(
                title = all.firstOrNull { it.id == openWindow }?.title ?: "Name tags",
                choice = gridSettings.labelChoice(surface),
                cardsDefault = gridSettings.cardsLabels,
                onSelect = { viewModel.setNameTags(surface, it); windowId = null },
                onDismiss = closeWindow,
            )
        }
        SettingId.gridSurface(openWindow) != null -> {
            val entry = all.firstOrNull { it.id == openWindow }
            val state = entry?.grid
            if (entry != null && state != null) {
                val isDock = state.surface == GridSurface.Dock
                GridSizeWindow(
                    entry = entry,
                    state = state,
                    onChange = { handlers.onGrid(state.surface, it) },
                    onDismiss = closeWindow,
                    wheelsEnabled = true,
                    onWheelsBlocked = {},
                    extra = if (isDock) {
                        { DynamicDockToggle(dockDynamic) { viewModel.setDockDynamic(!dockDynamic) } }
                    } else null,
                )
            } else {
                windowId = null
            }
        }
        openWindow == SettingId.Wallpaper -> WallpaperWindow(
            onGallery = { windowId = null; handlers.onClick(SettingId.PickWallpaper) },
            onSystem = { windowId = null; handlers.onClick(SettingId.ChangeWallpaper) },
            onDismiss = closeWindow,
        )
        openWindow == SettingId.Updates -> UpdatesWindow(
            app, updateRows,
            onRow = { updater.onSettingClick(it) },
            onStorePage = {
                val installer = if (StoreLink.usesInstaller(Distribution.NAME)) installingPackage(context) else null
                val page = StoreLink.page(Distribution.NAME, installer)
                val opened = StoreLink.urls(page).any { url ->
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        true
                    } catch (_: ActivityNotFoundException) {
                        false
                    }
                }
                if (!opened) toast(page.failureToast)
            },
            onDismiss = closeWindow,
        )
        openWindow == SettingId.About -> AboutWindow(app, onDismiss = closeWindow)
        openWindow == SettingId.SendFeedback -> FeedbackWindow(
            onBug = {
                windowId = null
                val details = feedbackDetails(app)
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Feedback.issueUrl(details))))
                } catch (_: ActivityNotFoundException) {
                    toast("No browser found to open GitHub")
                }
            },
            onEmail = {
                windowId = null
                val details = feedbackDetails(app)
                try {
                    context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse(Feedback.mailto(details))))
                } catch (_: ActivityNotFoundException) {
                    toast("No email app found. You can write to " + Feedback.EMAIL)
                }
            },
            onDismiss = closeWindow,
        )
        openWindow == SettingId.ImportExport -> ImportExportWindow(
            step = importStep ?: ImportExportStep.Menu,
            onNoticeContinue = { dontShowAgain ->
                if (dontShowAgain) backupStore.hideNotice()
                importStep = ImportExportStep.Menu
            },
            onExport = {
                windowId = null
                onLeaveForSystemScreen()
                try {
                    exportSettings.launch(SettingsBackup.FILE_NAME)
                } catch (_: ActivityNotFoundException) {
                    toast("No file picker found")
                }
            },
            onImport = {
                windowId = null
                onLeaveForSystemScreen()
                try {
                    importSettings.launch(arrayOf(SettingsBackup.MIME, "text/plain", "application/octet-stream"))
                } catch (_: ActivityNotFoundException) {
                    toast("No file picker found")
                }
            },
            onConfirmImport = {
                windowId = null
                val text = pendingImport
                pendingImport = null
                when (text?.let { backupStore.import(it) }) {
                    SettingsBackupStore.ImportResult.Ok -> AppLifecycle.restart(context)
                    SettingsBackupStore.ImportResult.Empty -> backupFailed("This file has no settings in it. Nothing was changed.")
                    else -> backupFailed("This isn't an Arcessa settings file, or it's damaged. Nothing was changed.")
                }
            },
            onDismiss = { pendingImport = null; closeWindow() },
        )
        else -> windowId = null
    }

    // The category dock's pager, shared with its page dots in the gap under the dock (#149).
    val categoryDots = remember { CategoryDockDotsState() }
    val categoryPager = rememberCategoryDockPager(categoryDots)

    ListPageFrame(
        searchBarHeight = barHeight,
        bottomBar = {
            BottomBar(
                query = query,
                onQueryChange = {
                    // A new search starts with no category filter.
                    if (query.isBlank() && it.isNotBlank()) filterIds = emptyList()
                    query = it
                },
                onSearch = {
                    when (searchButtonTap(query, hasTopResult = topSetting != null, searchAppWhenEmpty = false)) {
                        SearchButtonTap.OpenTopResult -> topSetting?.let { handlers.onClick(it.id) }
                        SearchButtonTap.DefaultSearchApp, SearchButtonTap.Nothing -> Unit
                    }
                },
                hint = "Search settings",
                buttonDescription = "Back",
                onButton = onBack,
                idleIcon = { RoundButtonGlyph(R.drawable.ic_back) },
                searchDescription = "Open top setting",
            )
        },
        // One dock row, the height the category dock draws, so content clears it exactly as on Home (#185).
        dockHeight = dockRowHeight(categoryDockIconSize, false),
        // The category dock's page dots, centred in the gap under it and on the thumb's side (#149).
        pageIndicator = { CategoryDockDots(categoryDots) },
        dock = {
            // The Dock area's own Surface style and Border, as on the favorites dock.
            ProvideAreaSurface(SurfaceArea.Dock) { CategoryDockBar(
                selected = if (searching) filters else setOf(browse),
                focus = if (searching) null else browse,
                iconStyle = style,
                dockIconSize = categoryDockIconSize,
                pager = categoryPager,
                dots = categoryDots,
                onTap = { tapped ->
                    if (searching) {
                        filterIds = CategoryDock.toggle(filters, tapped).map { it.id }
                    } else {
                        val opened = settingsCategoryOpenedByTap(tapped)
                        browseId = opened.id
                        requestedPage = settingsCategoryPage(opened)
                    }
                },
            ) }
        },
    ) { frost, padding ->
        if (searching) {
            SettingsList(
                entries = visible,
                handlers = handlers,
                state = gridState,
                modifier = frost,
                contentPadding = padding,
                columns = settingsColumns,
                showCategories = true,
            )
        } else {
            // #104: swiping left or right moves between categories, in category order, stopping at the ends.
            // #109: the pages run the same way as the category buttons, from the thumb side (right to left when
            // right-handed), so swiping toward the next button moves to that category in both handedness modes.
            // Reuses the Grid home pager; rows with their own horizontal gesture (the three-way toggle) consume it first.
            val categories = SettingsCategory.entries
            val pager = rememberPagerState(initialPage = categories.indexOf(browse).coerceAtLeast(0), pageCount = { categories.size })
            LaunchedEffect(pager) {
                snapshotFlow { pager.settledPage }.collect { page ->
                    // A tap stays in charge until its page settles, so a pre-jump cannot open another category (#195).
                    browseId = settingsCategoryAfterSettle(page, requestedPage, categories).id
                    if (!settingsTapStillPending(page, requestedPage)) requestedPage = SettingsNoRequestedPage
                }
            }
            LaunchedEffect(pager) {
                pager.interactionSource.interactions.collect { interaction ->
                    // A swipe cancels the tap animation, so the pending tap must not keep forcing its category.
                    if (interaction is DragInteraction.Start && requestedPage >= 0) {
                        requestedPage = settingsRequestedPageAfterSwipe()
                    }
                }
            }
            LaunchedEffect(browse, requestedPage) {
                // Only a pending tap drives the pager. A swipe clears that request, so this must not
                // animate back to the tapped category while the user is dragging.
                if (requestedPage < 0) return@LaunchedEffect
                val target = requestedPage
                // Always animate: skipping while a scroll is in progress left the next tap to jump (#180).
                if (settingsPagerAnimates(target, pager.currentPage, pager.settledPage)) {
                    pager.animateScrollToPage(target)
                    // Distant pages pre-jump; if that lands short of the tap, snap to the tapped category (#195).
                    if (pager.settledPage != target) pager.scrollToPage(target)
                } else {
                    requestedPage = SettingsNoRequestedPage
                }
            }
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxSize(),
                reverseLayout = HandOrder.mirrored(leftHanded),
                beyondViewportPageCount = 1,
                key = { categories[it].id },
            ) { page ->
                // Each category keeps its own list state. Swapping in the shared state at the halfway
                // point of a swipe reset the outgoing page and jumped the incoming one (#180).
                SettingsList(
                    entries = remember(all, categories[page]) { settingsOf(all, categories[page]) },
                    handlers = handlers,
                    state = categoryListStates.getValue(categories[page].id),
                    modifier = frost,
                    contentPadding = padding,
                    columns = settingsColumns,
                )
            }
        }
    }
}

/** What a feedback report carries (#76): version, build flavor, Android version and device model. Nothing else. */
private fun feedbackDetails(app: AppInfo) = Feedback.Details(
    version = app.versionName,
    flavor = Distribution.NAME,
    android = Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")",
    device = (Build.MANUFACTURER + " " + Build.MODEL).trim(),
)

/** The largest file Import / Export tries to read; a settings file is a few KB. */
private const val MAX_BACKUP_BYTES = 1_000_000

/** The bytes of [stream], or null as soon as it turns out to hold more than [max] bytes. */
private fun readAtMost(stream: java.io.InputStream, max: Int): ByteArray? {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (true) {
        val n = stream.read(buffer)
        if (n < 0) return out.toByteArray()
        if (out.size() + n > max) return null
        out.write(buffer, 0, n)
    }
}
