package com.rewind.app.ui.guide

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.rewind.app.ui.Nav
import com.rewind.app.ui.components.BackHeader
import com.rewind.app.ui.components.RewindCard

/** קרדיט בולט ליוצר האפליקציה. */
@Composable
fun CreditBanner(modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("פותח על ידי", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.height(4.dp))
            Text(
                "יהודי לא פשוט",
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer, textAlign = TextAlign.Center
            )
            Text(
                "@ מתמחים טופ",
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer, textAlign = TextAlign.Center
            )
        }
    }
}

private val steps = listOf(
    "1. מוסיפים תיקייה" to "במסך \"תיקיות\" לוחצים על הוספה ובוחרים תיקייה שרוצים להגן עליה (מסמכים, תמונות, פרויקטים). האפליקציה רואה רק תיקיות שבחרת.",
    "2. סריקה ראשונה" to "מיד אחרי ההוספה מתבצעת סריקה שבה נשמר עותק בסיס של כל קובץ. זה לוקח הכי הרבה זמן, וכל סריקה אחריה מהירה בהרבה כי היא בודקת רק קבצים ששונו.",
    "3. שגרה" to "האפליקציה סורקת לפי התדירות שבהגדרות (ברירת מחדל: פעם ביום). אפשר גם ללחוץ \"סרוק עכשיו\" במסך הבית בכל רגע.",
    "4. ציר זמן" to "במסך \"ציר זמן\" רואים כל מה שקרה: קבצים חדשים, שינויים, מחיקות, שינויי שם והעברות. אפשר לסנן לפי סוג ולפי תקופה.",
    "5. גרסאות והשוואה" to "במסך \"גרסאות\" בוחרים קובץ, רואים את כל הגרסאות השמורות שלו, ואפשר להשוות בין שתי גרסאות ולראות מה השתנה.",
    "6. שחזור" to "במסך \"שחזור\" בוחרים קובץ או נקודת שחזור ומשחזרים. אפשר לשחזר למקום המקורי או \"שמור בשם\" כדי לא לדרוס כלום.",
    "7. נקודות שחזור" to "לפני שינוי גדול יוצרים נקודת שחזור: תמונת מצב של כל התיקיות, שאפשר לחזור אליה ושמוגנת מניקוי אוטומטי."
)

private val tips = listOf(
    "דלג על קבצים זמניים: מדלג על קבצי tmp, part, crdownload ודומיהם. מומלץ להשאיר דלוק, זה מאיץ סריקה וחוסך מקום.",
    "דלג על קבצים נסתרים: מדלג על קבצים ששמם מתחיל בנקודה.",
    "בדיקה מעמיקה: מחשבת Hash מחדש לכל הקבצים ומוצאת שינוי גם כשהתאריך לא השתנה. איטית יותר, מתאימה פעם בחודש.",
    "מגבלת נפח וגרסאות לכל קובץ: קובעות כמה מקום תופס הארכיון. אפשר לנקות מניהול האחסון, רק אחרי אישור שלך.",
    "דלג על קבצים גדולים: מדלג לגמרי על קבצים גדולים מהגודל שתבחר (בלי לקרוא אותם). הדרך הכי יעילה להאיץ סריקה בתיקיות עם סרטונים.",
    "סריקה רק בטעינה: הסריקה האוטומטית תרוץ רק כשהמכשיר מחובר לטעינה, וחוסכת סוללה.",
    "גודל קובץ מרבי: קבצים גדולים ממנו עדיין נבדקים, אבל לא נשמר להם עותק."
)

@Composable
fun GuideScreen(nav: Nav) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { BackHeader("מדריך שימוש", "REWIND בקצרה", nav.back) }
        item { CreditBanner() }
        item {
            RewindCard(Modifier.fillMaxWidth()) {
                Text("מה זה REWIND?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "מכונת זמן לקבצים. האפליקציה שומרת גרסאות של הקבצים בתיקיות שבחרת, כך שאפשר לחזור לקובץ כפי שהיה, גם אחרי מחיקה או דריסה. " +
                        "הכול נשאר במכשיר: בלי אינטרנט, בלי חשבון ובלי שרתים.",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        steps.forEach { (title, body) ->
            item {
                RewindCard(Modifier.fillMaxWidth()) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(body, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        item {
            RewindCard(Modifier.fillMaxWidth()) {
                Text("הגדרות שכדאי להכיר", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                tips.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
            }
        }
        item {
            RewindCard(Modifier.fillMaxWidth()) {
                Text("טיפים", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("• אם יש הודעה על הרשאה שאבדה, בוחרים את התיקייה מחדש במסך התיקיות.", style = MaterialTheme.typography.bodyMedium)
                Text("• Android עשוי לדחות סריקה אוטומטית כדי לחסוך סוללה. סריקה ידנית תמיד עובדת.", style = MaterialTheme.typography.bodyMedium)
                Text("• מומלץ לגבות מדי פעם את הנתונים ממסך הגיבוי והייצוא.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        item { CreditBanner() }
    }
}
