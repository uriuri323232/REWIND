package com.rewind.app.ui.timeline

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.rewind.app.AppContainer
import com.rewind.app.data.entities.TimelineEvent
import com.rewind.app.domain.models.TimeRange
import com.rewind.app.domain.models.TypeFilter
import com.rewind.app.ui.Nav
import com.rewind.app.ui.appViewModel
import com.rewind.app.ui.components.*
import com.rewind.app.utils.dayLabel
import com.rewind.app.utils.startOfTodayMillis
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.*
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class TimelineViewModel(private val c: AppContainer, val folderId: Long?) : ViewModel() {
    val query = MutableStateFlow("")
    val range = MutableStateFlow(TimeRange.ALL)
    val type = MutableStateFlow(TypeFilter.ALL)

    val folderName = flow { emit(folderId?.let { c.folders.getById(it)?.name }) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val events: StateFlow<List<TimelineEvent>> = combine(query.debounce(250), range, type) { q, r, t -> Triple(q, r, t) }
        .flatMapLatest { (q, r, t) ->
            val since = when (r) {
                TimeRange.TODAY -> startOfTodayMillis()
                TimeRange.WEEK -> System.currentTimeMillis() - TimeUnit.DAYS.toMillis(7)
                TimeRange.MONTH -> System.currentTimeMillis() - TimeUnit.DAYS.toMillis(30)
                TimeRange.ALL -> 0L
            }
            c.timeline.observe(since, t.types, folderId, q.trim())
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
}

@Composable
fun TimelineScreen(folderId: Long?, nav: Nav) {
    val vm = appViewModel(key = "timeline_${folderId ?: "all"}") { TimelineViewModel(it, folderId) }
    val events by vm.events.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val range by vm.range.collectAsStateWithLifecycle()
    val type by vm.type.collectAsStateWithLifecycle()
    val folderName by vm.folderName.collectAsStateWithLifecycle()
    var details by remember { mutableStateOf<TimelineEvent?>(null) }
    val grouped = remember(events) { events.groupBy { dayLabel(it.createdAt) } }

    Column(Modifier.fillMaxSize()) {
        if (folderId != null) BackHeader("היסטוריית תיקייה", folderName, nav.back)
        else ScreenHeader("ציר זמן", "כל האירועים לפי סדר כרונולוגי")
        OutlinedTextField(
            value = query, onValueChange = { vm.query.value = it },
            placeholder = { Text("חיפוש לפי שם קובץ") }, leadingIcon = { Icon(RewindIcons.Search, null) },
            singleLine = true, shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        )
        LazyRow(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(TimeRange.entries) { r ->
                FilterChip(selected = r == range, onClick = { vm.range.value = r }, label = { Text(r.label) })
            }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(TypeFilter.entries) { t ->
                FilterChip(selected = t == type, onClick = { vm.type.value = t }, label = { Text(t.label) })
            }
        }
        if (events.isEmpty()) {
            EmptyState(
                RewindIcons.History,
                if (query.isNotBlank() || range != TimeRange.ALL || type != TypeFilter.ALL) "לא נמצאו אירועים תואמים" else "עדיין אין אירועים",
                "שינויים בקבצים, נקודות שחזור ושחזורים יופיעו כאן אחרי הסריקות."
            )
        } else {
            LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                grouped.forEach { (day, list) ->
                    item(key = "d_$day") {
                        Text(day, Modifier.padding(top = 12.dp, bottom = 2.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    items(list, key = { it.id }) { e -> EventRow(e, onClick = { details = e }) }
                }
            }
        }
    }
    details?.let { e -> EventDetailsDialog(e, { details = null }, onOpenFile = { nav.file(it) }) }
}
