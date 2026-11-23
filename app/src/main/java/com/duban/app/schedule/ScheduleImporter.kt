package com.duban.app.schedule

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.duban.app.ai.AiChat
import com.duban.app.ai.AiResult
import com.duban.app.core.ImportDraft
import com.duban.app.core.ScheduleImportParser
import com.duban.app.core.ScheduleImportPrompt
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.ZoneId

sealed class ImportOutcome {
    data class Ready(val draft: ImportDraft) : ImportOutcome()
    data class Failed(val reason: String) : ImportOutcome()
}

/** Sends a timetable page, text or images to the model and reads back a draft for the user to check. */
class ScheduleImporter(private val ai: AiChat, private val zone: ZoneId = ZoneId.systemDefault()) {
    suspend fun import(origin: String, text: String, images: List<ByteArray> = emptyList()): ImportOutcome {
        if (text.isBlank() && images.isEmpty()) return ImportOutcome.Failed("没有可识别的内容")
        val result = ai.chat(
            ScheduleImportPrompt.system(LocalDate.now(zone)),
            ScheduleImportPrompt.user(origin, text.take(MAX_TEXT)),
            images,
        )
        return when (result) {
            is AiResult.Failed -> ImportOutcome.Failed(result.reason)
            is AiResult.Ok -> ScheduleImportParser.parse(result.content, zone)?.let { ImportOutcome.Ready(it) }
                ?: ImportOutcome.Failed("模型返回的内容看不懂，换一页或换张图再试")
        }
    }

    companion object {
        const val MAX_TEXT = 60_000
    }
}

/**
 * JavaScript that turns the visible page into compact text for the model: tables keep their rows, columns
 * and rowspan/colspan (a timetable grid means nothing without them), and same-origin frames are included,
 * since many academic systems draw the timetable inside one.
 */
const val PAGE_DIGEST_JS = """
(function () {
  function cell(c) {
    var a = '';
    if (c.rowSpan > 1) a += ' rowspan=' + c.rowSpan;
    if (c.colSpan > 1) a += ' colspan=' + c.colSpan;
    return '<td' + a + '>' + (c.innerText || '').replace(/\s+/g, ' ').trim() + '</td>';
  }
  function table(t) {
    var out = '<table>';
    for (var i = 0; i < t.rows.length; i++) {
      out += '<tr>';
      for (var j = 0; j < t.rows[i].cells.length; j++) out += cell(t.rows[i].cells[j]);
      out += '</tr>\n';
    }
    return out + '</table>';
  }
  function digest(doc, depth) {
    if (!doc || !doc.body || depth > 4) return '';
    var parts = [];
    var tables = doc.querySelectorAll('table');
    var clone = doc.body.cloneNode(true);
    var cloneTables = clone.querySelectorAll('table');
    for (var i = 0; i < cloneTables.length; i++) cloneTables[i].parentNode.removeChild(cloneTables[i]);
    var text = (clone.innerText || clone.textContent || '').replace(/\n{3,}/g, '\n\n').trim();
    if (text) parts.push(text);
    for (var k = 0; k < tables.length; k++) {
      if (!tables[k].querySelector('table')) parts.push(table(tables[k]));
    }
    var frames = doc.querySelectorAll('iframe,frame');
    for (var f = 0; f < frames.length; f++) {
      try { parts.push(digest(frames[f].contentDocument, depth + 1)); } catch (e) {}
    }
    return parts.join('\n');
  }
  return digest(document, 0).slice(0, 60000);
})();
"""

/** Decodes at a reduced size first, so a huge photo never has to fit in memory whole. */
fun Context.readJpeg(uri: Uri, maxSide: Int = 1600): ByteArray? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide * 2) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val decoded = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
    val longSide = maxOf(decoded.width, decoded.height)
    val bitmap = if (longSide <= maxSide) decoded else {
        val scale = maxSide.toFloat() / longSide
        Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt(), (decoded.height * scale).toInt(), true)
    }
    ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
}.getOrNull()
