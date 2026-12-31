package com.psyberition.arcessa

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.psyberition.arcessa.data.SettingsCategory
import com.psyberition.arcessa.ui.rememberSettingsCategoryListStates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h915dp-xxhdpi")
class SettingsScrollRestorationTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun eachCategoryKeepsItsOwnScrollPositionAfterRestoration() {
        val restoration = StateRestorationTester(rule)
        lateinit var states: Map<String, LazyListState>
        lateinit var search: LazyListState
        lateinit var scope: CoroutineScope
        var setQuery: (String) -> Unit = {}

        restoration.setContent {
            var query by rememberSaveable { mutableStateOf("") }
            val searchState = rememberLazyListState()
            states = rememberSettingsCategoryListStates(query, searchState)
            search = searchState
            scope = rememberCoroutineScope()
            setQuery = { query = it }
            Column {
                for (category in listOf(SettingsCategory.General, SettingsCategory.Dock, SettingsCategory.Home)) {
                    LazyColumn(
                        state = states.getValue(category.id),
                        modifier = Modifier.fillMaxWidth().height(200.dp),
                    ) {
                        items(30) { Box(Modifier.size(60.dp)) }
                    }
                }
                LazyColumn(state = searchState, modifier = Modifier.fillMaxWidth().height(100.dp)) {
                    items(30) { Box(Modifier.size(60.dp)) }
                }
            }
        }
        rule.waitForIdle()

        val general = SettingsCategory.General.id
        val dock = SettingsCategory.Dock.id
        val home = SettingsCategory.Home.id
        rule.runOnUiThread {
            scope.launch { states.getValue(general).scrollToItem(2, 5) }
            scope.launch { states.getValue(dock).scrollToItem(4, 9) }
            scope.launch { states.getValue(home).scrollToItem(6, 3) }
        }
        rule.waitForIdle()
        val before = states

        fun assertPositions() {
            assertEquals(2, states.getValue(general).firstVisibleItemIndex)
            assertEquals(5, states.getValue(general).firstVisibleItemScrollOffset)
            assertEquals(4, states.getValue(dock).firstVisibleItemIndex)
            assertEquals(9, states.getValue(dock).firstVisibleItemScrollOffset)
            assertEquals(6, states.getValue(home).firstVisibleItemIndex)
            assertEquals(3, states.getValue(home).firstVisibleItemScrollOffset)
            assertEquals(0, states.getValue(SettingsCategory.System.id).firstVisibleItemIndex)
        }
        assertPositions()

        restoration.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        assertNotSame(before.getValue(general), states.getValue(general))
        assertPositions()

        // Changing the search still resets every list, including after restoration.
        rule.runOnUiThread { setQuery("dock") }
        rule.waitForIdle()
        for (category in SettingsCategory.entries) {
            assertEquals(category.id, 0, states.getValue(category.id).firstVisibleItemIndex)
            assertEquals(category.id, 0, states.getValue(category.id).firstVisibleItemScrollOffset)
        }
        assertEquals(0, search.firstVisibleItemIndex)
    }
}
