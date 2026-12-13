package com.rewind.app.ui.backups

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.rewind.app.AppContainer
import com.rewind.app.ui.Nav
import com.rewind.app.ui.appViewModel
import com.rewind.app.ui.components.*
import com.rewind.app.utils.formatDateTime
import com.rewind.app.utils.formatSize
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn

class BackupsViewModel(c: AppContainer) : ViewModel() {
    val backups = c.backups.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
}

/**
 * מרכז הגיבויים (ייצוא/ייבוא ZIP) מתוכנן לשלב ה'. עד אז המסך אומר זאת בגלוי ואין בו כפתורים שלא עושים דבר.
 * בינתיים: נקודות שחזור (במרכז השחזור) ו"שמור בשם" לכל גרסה כבר עובדים.
 */
@Composable
fun BackupsScreen(nav: Nav) {
    val vm = appViewModel { BackupsViewModel(it) }
    val backups by vm.backups.collectAsStateWithLifecycle()
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { BackHeader("מרכז גיבויים", null, nav.back) }
        item {
            RewindCard(Modifier.fillMaxWidth()) {
                Text("ייצוא וייבוא גיבוי ZIP – בשלב הבא", fontWeight = FontWeight.SemiBold)
                Text(
                    "גיבוי תיקייה או כל התיקיות לקובץ ZIP במיקום שתבחר, וייבוא גיבוי קודם עם בדיקת תקינות, " +
                        "עדיין לא מומשו בגרסה הזו. כרגע זמינים:\n" +
                        "• נקודות שחזור (מסך הבית או מרכז השחזור)\n" +
                        "• \"שמור בשם\" לכל גרסה, לכל מיקום במכשיר",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = { nav.tab("restore") }) { Text("למרכז השחזור") }
            }
        }
        if (backups.isNotEmpty()) {
            items(backups, key = { it.id }) { b ->
                RewindCard(Modifier.fillMaxWidth()) {
                    Text(b.name, fontWeight = FontWeight.SemiBold)
                    Text("${formatDateTime(b.createdAt)} • ${formatSize(b.size)}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
