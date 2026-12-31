package com.psyberition.arcessa

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import com.psyberition.arcessa.data.CategoryDock
import com.psyberition.arcessa.data.IconStyle
import com.psyberition.arcessa.data.SettingsCategory
import com.psyberition.arcessa.ui.AppInfo
import com.psyberition.arcessa.ui.CardIconSize
import com.psyberition.arcessa.ui.CategoryDockBar
import com.psyberition.arcessa.ui.CategoryDockDots
import com.psyberition.arcessa.ui.CategoryDockDotsState
import com.psyberition.arcessa.ui.CategoryDockGap
import com.psyberition.arcessa.ui.CategorySwitcherWindow
import com.psyberition.arcessa.ui.Handedness
import com.psyberition.arcessa.ui.ListPageFrame
import com.psyberition.arcessa.ui.LocalHandedness
import com.psyberition.arcessa.ui.SettingEntry
import com.psyberition.arcessa.ui.SettingKind
import com.psyberition.arcessa.ui.SettingsBrowsePager
import com.psyberition.arcessa.ui.SettingsHandlers
import com.psyberition.arcessa.ui.buildSettingEntries
import com.psyberition.arcessa.ui.categoryDockHeight
import com.psyberition.arcessa.ui.jumpSettingsPager
import com.psyberition.arcessa.ui.rememberCategoryDockPager
import com.psyberition.arcessa.ui.settingsCategoryPage
import com.psyberition.arcessa.ui.settingsOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Drives the real Settings pager ([SettingsBrowsePager]), [CategoryDockBar], [CategorySwitcherWindow],
 * and [ListPageFrame] (with [Modifier.edgeFrost]) on Robolectric (#195).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h915dp-xxhdpi")
class SettingsPagerUiTest {
    @get:Rule
    val rule = createComposeRule()

    private val app = AppInfo("Arcessa Launcher", "1.6.0", 70L, "com.psyberition.arcessa")
    private val categories = SettingsCategory.entries

    private class Harness {
        lateinit var settingsPager: PagerState
        lateinit var dockPager: PagerState
        lateinit var scope: CoroutineScope
        lateinit var listStates: Map<String, LazyListState>
        lateinit var entries: List<SettingEntry>
        var dockPages: List<List<SettingsCategory>> = emptyList()
        val clickedIds = mutableListOf<String>()
        var leftHanded by mutableStateOf(false)
    }

    private fun mountHarness(leftHandedInitial: Boolean = false): Harness {
        val h = Harness().apply { leftHanded = leftHandedInitial }
        val all = buildSettingEntries(
            isDefaultLauncher = true,
            iconPackLabel = "System icons",
            style = IconStyle(),
            app = app,
            importExport = true,
        )
        h.entries = all
        val handlers = SettingsHandlers(
            onClick = { id -> h.clickedIds += id },
            onTri = { _, _ -> },
            onGrid = { _, _ -> },
        )
        rule.setContent {
            val handedness = if (h.leftHanded) Handedness.Left else Handedness.Right
            CompositionLocalProvider(LocalHandedness provides handedness) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    h.dockPages = CategoryDock.pages(CategoryDock.perPage(maxWidth.value, CardIconSize.value))
                    val scope = rememberCoroutineScope()
                    val settingsPager = rememberPagerState(initialPage = 0, pageCount = { categories.size })
                    val categoryDots = remember { CategoryDockDotsState() }
                    val categoryPager = rememberCategoryDockPager(categoryDots)
                    val listStates = remember { categories.associate { it.id to LazyListState() } }
                    var jumpJob by remember { mutableStateOf<Job?>(null) }
                    var switcherOpen by remember { mutableStateOf(false) }

                    h.settingsPager = settingsPager
                    h.dockPager = categoryPager
                    h.scope = scope
                    h.listStates = listStates

                    val currentCategory = categories[settingsPager.currentPage.coerceIn(0, categories.lastIndex)]
                    fun jumpTo(category: SettingsCategory, resetScroll: Boolean = false) {
                        val target = settingsCategoryPage(category)
                        if (target !in categories.indices) return
                        jumpJob?.cancel()
                        jumpJob = scope.launch {
                            jumpSettingsPager(settingsPager, target)
                            if (resetScroll) listStates[category.id]?.scrollToItem(0)
                        }
                    }
                    // The category switcher pick, as SettingsScreen does it (#179).
                    fun selectSettingsCategory(category: SettingsCategory) = jumpTo(category, resetScroll = true)

                    Box(Modifier.fillMaxSize()) {
                    ListPageFrame(
                        bottomBar = { Box(Modifier) },
                        dockHeight = categoryDockHeight(IconStyle()),
                        dockGap = CategoryDockGap,
                        pageIndicator = { CategoryDockDots(categoryDots) },
                        dock = {
                            CategoryDockBar(
                                selected = setOf(currentCategory),
                                focus = currentCategory,
                                iconStyle = IconStyle(),
                                pager = categoryPager,
                                dots = categoryDots,
                                onTap = { tapped -> jumpTo(tapped) },
                            )
                        },
                    ) { frost, padding ->
                        SettingsBrowsePager(
                            all = all,
                            handlers = handlers,
                            pager = settingsPager,
                            categoryListStates = listStates,
                            leftHanded = h.leftHanded,
                            columns = 1,
                            contentPadding = padding,
                            onCategoryLabel = { switcherOpen = true },
                            modifier = frost.fillMaxSize().testTag("settings_pager"),
                        )
                    }
                    if (switcherOpen) {
                        CategorySwitcherWindow(
                            current = currentCategory,
                            onSelect = { picked ->
                                switcherOpen = false
                                selectSettingsCategory(picked)
                            },
                            onDismiss = { switcherOpen = false },
                        )
                    }
                    }
                }
            }
        }
        rule.waitForIdle()
        return h
    }

    private fun showDockButtonFor(h: Harness, category: SettingsCategory) {
        val dockPage = CategoryDock.pageOf(h.dockPages, category)
        if (h.dockPager.currentPage != dockPage) {
            rule.runOnUiThread {
                h.scope.launch { h.dockPager.scrollToPage(dockPage) }
            }
            rule.waitForIdle()
        }
    }

    private fun assertSettledOn(h: Harness, expected: SettingsCategory) {
        val expectedPage = settingsCategoryPage(expected)
        assertEquals("settledPage for ${expected.label}", expectedPage, h.settingsPager.settledPage)
        assertEquals("currentPage for ${expected.label}", expectedPage, h.settingsPager.currentPage)
        // Visible page header matches the expected category.
        rule.onNodeWithContentDescription("${expected.label}, category. Switch category").assertIsDisplayed()
        showDockButtonFor(h, expected)
        rule.onNodeWithContentDescription(expected.label).assertIsSelected()
    }

    @Test
    fun everyStartCategoryTappingEveryDockCategoryLandsOnThatCategory() {
        val h = mountHarness(leftHandedInitial = false)
        for (start in categories) {
            for (target in categories) {
                rule.runOnUiThread {
                    h.scope.launch { h.settingsPager.scrollToPage(settingsCategoryPage(start)) }
                }
                rule.waitForIdle()
                assertSettledOn(h, start)

                showDockButtonFor(h, target)
                rule.onNodeWithContentDescription(target.label).performSemanticsAction(SemanticsActions.OnClick)
                rule.waitForIdle()

                assertSettledOn(h, target)
            }
        }
    }

    private fun verifySwipeAllPages(leftHanded: Boolean) {
        val h = mountHarness(leftHandedInitial = leftHanded)
        for (i in categories.indices) {
            rule.runOnUiThread {
                h.scope.launch { h.settingsPager.scrollToPage(i) }
            }
            rule.waitForIdle()
            assertSettledOn(h, categories[i])

            if (i + 1 < categories.size) {
                rule.onNodeWithTag("settings_pager").performTouchInput {
                    if (leftHanded) swipeLeft() else swipeRight()
                }
                rule.waitForIdle()
                assertSettledOn(h, categories[i + 1])

                rule.onNodeWithTag("settings_pager").performTouchInput {
                    if (leftHanded) swipeRight() else swipeLeft()
                }
                rule.waitForIdle()
                assertSettledOn(h, categories[i])
            }
        }
    }

    @Test
    fun swipingLeftAndRightFromEveryPageRightHanded() = verifySwipeAllPages(leftHanded = false)

    @Test
    fun swipingLeftAndRightFromEveryPageLeftHanded() = verifySwipeAllPages(leftHanded = true)

    @Test
    fun switcherPickJumpsDirectlyToTargetAndResetsScroll() {
        val h = mountHarness(leftHandedInitial = false)
        // Scroll Dock's list away from 0 first.
        rule.runOnUiThread {
            h.scope.launch { h.listStates.getValue(SettingsCategory.Dock.id).scrollToItem(2) }
        }
        rule.waitForIdle()

        // Open switcher by tapping General's category label, then pick Dock.
        rule.onNodeWithContentDescription("General, category. Switch category").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        rule.onNodeWithText("Dock").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertSettledOn(h, SettingsCategory.Dock)
        assertEquals(0, h.listStates.getValue(SettingsCategory.Dock.id).firstVisibleItemIndex)

        // Open switcher from Dock and pick System (far end), then General (start).
        rule.onNodeWithContentDescription("Dock, category. Switch category").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        rule.onNodeWithText("System").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertSettledOn(h, SettingsCategory.System)

        rule.onNodeWithContentDescription("System, category. Switch category").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        rule.onNodeWithText("General").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertSettledOn(h, SettingsCategory.General)
    }

    @Test
    fun fastDoubleTapLandsOnSecondTappedCategory() {
        val h = mountHarness(leftHandedInitial = false)
        val farOnFirstPage = h.dockPages.first().last()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription(SettingsCategory.Cards.label).performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.advanceTimeBy(32L)
        rule.onNodeWithContentDescription(farOnFirstPage.label).performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertSettledOn(h, farOnFirstPage)

        val neighbor = categories[(settingsCategoryPage(farOnFirstPage) - 1).coerceAtLeast(1)]
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription(neighbor.label).performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.advanceTimeBy(32L)
        rule.onNodeWithContentDescription(SettingsCategory.General.label).performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertSettledOn(h, SettingsCategory.General)
    }

    @Test
    fun tappingASettingOnEveryPageChangesExactlyTheLabeledSetting() {
        val h = mountHarness(leftHandedInitial = false)
        val titleCounts = h.entries.groupingBy { it.title }.eachCount()
        for (category in categories) {
            showDockButtonFor(h, category)
            rule.onNodeWithContentDescription(category.label).performSemanticsAction(SemanticsActions.OnClick)
            rule.waitForIdle()
            assertSettledOn(h, category)

            val rows = settingsOf(h.entries, category)
            val clickable = rows.filter { it.kind != SettingKind.Header && !it.tri && !it.unavailable }
            val uniqueClickable = clickable.filter { (titleCounts[it.title] ?: 0) == 1 }
            val targetRow = uniqueClickable.firstOrNull { it.kind == SettingKind.Toggle }
                ?: uniqueClickable.firstOrNull()
                ?: clickable.firstOrNull { it.kind == SettingKind.Toggle }
                ?: clickable.first()

            val rowIndex = rows.indexOfFirst { it.id == targetRow.id }
            rule.runOnUiThread {
                h.scope.launch { h.listStates.getValue(category.id).scrollToItem(rowIndex) }
            }
            rule.waitForIdle()

            val before = h.clickedIds.size
            val pagerBounds = rule.onNodeWithTag("settings_pager").fetchSemanticsNode().boundsInRoot
            val matches = rule.onAllNodes(hasClickAction() and hasText(targetRow.title))
            val nodes = matches.fetchSemanticsNodes()
            val visibleIdx = nodes.indexOfFirst { n ->
                val cx = (n.boundsInRoot.left + n.boundsInRoot.right) / 2f
                cx >= pagerBounds.left && cx <= pagerBounds.right
            }
            assertTrue("Expected visible row '${targetRow.title}' on ${category.label} page", visibleIdx >= 0)
            matches[visibleIdx].performSemanticsAction(SemanticsActions.OnClick)
            rule.waitForIdle()

            assertTrue(
                "Expected click on '${targetRow.title}' in ${category.label} to fire onClick",
                h.clickedIds.size == before + 1,
            )
            val firedId = h.clickedIds.last()
            assertEquals(targetRow.id, firedId)
            assertEquals(category, h.entries.first { it.id == firedId }.category)
        }
    }
}
