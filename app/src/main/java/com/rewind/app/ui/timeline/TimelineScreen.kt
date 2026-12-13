package com.rewind.app.ui.timeline

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rewind.app.ui.RewindViewModel
import com.rewind.app.ui.components.*
import com.rewind.app.utils.*
import com.rewind.app.domain.models.EventFilter

@Composable
fun TimelineScreen(vm: RewindViewModel) {
    val events by vm.events.collectAsStateWithLifecycle()
    val query by vm.timelineQuery.collectAsStateWithLifecycle()
    val filter by vm.timelineFilter.collectAsStateWithLifecycle()
    val grouped = remember(events) { events.groupBy { dayLabel(it.createdAt) } }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("היסטוריית שינויים")
        OutlinedTextField(
            value = query, onValueChange = { vm.timelineQuery.value = it },
            placeholder = { Text("חיפוש באירועים") }, leadingIcon = { Icon(RewindIcons.Search, null) },
            singleLine = true, shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        )
        LazyRow(contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(EventFilter.entries) { f ->
                FilterChip(selected = f == filter, onClick = { vm.timelineFilter.value = f }, label = { Text(f.label) })
            }
        }
        if (events.isEmpty()) {
            EmptyState(
                RewindIcons.History,
                if (query.isNotBlank() || filter != EventFilter.ALL) "לא נמצאו אירועים תואמים" else "עדיין אין אירועים",
                "שינויים בקבצים, גרסאות וגיבויים יופיעו כאן לפי תאריך, אחרי שמנוע המעקב יופעל."
            )
        } else {
            LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                grouped.forEach { (day, list) ->
                    item(key = "d_$day") {
                        Text(day, Modifier.padding(top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    items(list, key = { it.id }) { EventRow(it) }
                }
            }
        }
    }
}
