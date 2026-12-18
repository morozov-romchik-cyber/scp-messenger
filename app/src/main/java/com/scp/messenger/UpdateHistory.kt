package com.scp.messenger

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray

private data class UpdateNote(val code: Int, val version: String, val title: String, val changes: List<String>)

@Composable
internal fun UpdateHistoryDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val current = BuildConfig.VERSION_CODE
    val notes = remember(context, current) {
        val history = runCatching {
            val array = JSONArray(context.assets.open("update_history.json").bufferedReader(Charsets.UTF_8).use { it.readText() })
            (0 until array.length()).map { i ->
                val item = array.getJSONObject(i)
                val changes = item.getJSONArray("changes")
                UpdateNote(item.getInt("code"), item.getString("version"), item.getString("title"),
                    (0 until changes.length()).map { changes.getString(it) })
            }.filter { it.code <= current }
        }.getOrDefault(emptyList())
        val installed = if (history.none { it.code == current }) listOf(
            UpdateNote(current, BuildConfig.VERSION_NAME, "Установленная версия", listOf("Описание изменений этой сборки пока не добавлено."))
        ) else emptyList()
        (history + installed).distinctBy { it.code }.sortedByDescending { it.code }.take(3)
    }
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = Color(0xFF111111),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tr("ИСТОРИЯ ОБНОВЛЕНИЙ"), fontFamily = FontFamily.Monospace, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("FOUNDATION // UPDATE LOG", color = Color(0xFFB0B0B0), fontFamily = FontFamily.Monospace, fontSize = 10.sp)
            }
        },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                notes.forEach { note ->
                    Column(Modifier.fillMaxWidth().background(Color.Black, RoundedCornerShape(8.dp))
                        .border(1.dp, Color(0xFF444444), RoundedCornerShape(8.dp)).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(note.version, color = Color.White, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, fontSize = 19.sp)
                        if (note.code == current) Text(tr("УСТАНОВЛЕНО"), color = Color(0xFFB0B0B0), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                        Text(note.title, fontWeight = FontWeight.SemiBold, color = Color.White, fontSize = 14.sp)
                        HorizontalDivider(color = Color(0xFF444444))
                        note.changes.forEach { change ->
                            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text("•", color = Color.White, fontSize = 13.sp)
                                Text(change, modifier = Modifier.weight(1f), color = Color(0xFFD8D8D8), fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(tr("ЗАКРЫТЬ"), color = Color.White) } }
    )
}
