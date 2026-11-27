package com.duban.app.schedule

import android.webkit.WebView
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import org.json.JSONTokener
import kotlin.coroutines.resume

/** What the probe saw on the academic site's current page. */
data class JwglProbe(
    val host: String,
    val hasTimetable: Boolean,
    val hasExams: Boolean,
    /** The menu entry the probe clicked to get closer, if any. */
    val clicked: String?,
    val textLength: Int,
    /** The server answered with its "500 system error" page instead of content. */
    val errorPage: Boolean = false,
) {
    val onLoginPage: Boolean get() = host.contains("sso.") || host.isEmpty()
}

/**
 * Looks at the page (and its same-origin frames) for a timetable or an exam table.
 * When the wanted one is not there yet, it clicks the most likely menu entry, once per entry.
 */
fun probeJs(mode: String): String = """
(function (mode) {
  var docs = [];
  function collect(d, depth) {
    if (!d || depth > 4) return;
    docs.push(d);
    var f = d.querySelectorAll('iframe,frame');
    for (var i = 0; i < f.length; i++) { try { collect(f[i].contentDocument, depth + 1); } catch (e) {} }
  }
  collect(document, 0);
  var text = docs.map(function (d) { return d.body ? (d.body.innerText || '') : ''; }).join('\n');
  var hasTable = docs.some(function (d) { return d.querySelector && d.querySelector('table'); });
  var days = ['星期一','星期二','星期三','星期四','星期五','周一','周二','周三','周四','周五'];
  var dayHits = days.filter(function (x) { return text.indexOf(x) >= 0; }).length;
  var timetable = hasTable && dayHits >= 3 && /节/.test(text);
  var exam = hasTable && /考试/.test(text) && /(考场|考试地点|考试时间|座位|考试日期)/.test(text);
  var clicked = null;
  var errEarly = text.length < 600 && /(500\s*error|System Error|服务器内部错误)/i.test(text);
  if (!errEarly && mode !== 'none' && !(mode === 'exam' ? exam : timetable)) {
    var pats = mode === 'exam'
      ? [/^我的考试$/, /^考试安排/, /考试安排查询/, /^考试查询$/, /学生考试/, /考试/]
      : [/^我的课表$/, /^学生课表/, /个人课表/, /^课表查询$/, /本学期课表/, /学期课表/, /课表/];
    window.__dubanClicked = window.__dubanClicked || {};
    outer:
    for (var p = 0; p < pats.length; p++) {
      for (var k = 0; k < docs.length; k++) {
        var els = docs[k].querySelectorAll('a,li,span,div,button,td');
        for (var j = 0; j < els.length; j++) {
          var el = els[j];
          var t = (el.innerText || '').trim();
          if (!t || t.length > 12 || el.children.length > 2) continue;
          if (pats[p].test(t) && !window.__dubanClicked[t]) {
            window.__dubanClicked[t] = 1;
            el.click();
            clicked = t;
            break outer;
          }
        }
      }
    }
  }
  var err = text.length < 600 && /(500\s*error|System Error|服务器内部错误|Internal Server Error)/i.test(text);
  return JSON.stringify({ host: location.host, timetable: timetable, exam: exam, clicked: clicked, len: text.length, err: err });
})('$mode');
"""

/** Runs [script] in the page and returns its string result, or null when the page gave nothing back. */
suspend fun WebView.runJs(script: String): String? = suspendCancellableCoroutine { cont ->
    evaluateJavascript(script) { raw ->
        val value = runCatching { JSONTokener(raw).nextValue() as? String }.getOrNull()
        if (cont.isActive) cont.resume(value)
    }
}

fun parseProbe(raw: String?): JwglProbe? = raw?.let {
    runCatching {
        val o = JSONObject(it)
        JwglProbe(
            host = o.optString("host"),
            hasTimetable = o.optBoolean("timetable"),
            hasExams = o.optBoolean("exam"),
            clicked = o.optString("clicked").takeIf { c -> !o.isNull("clicked") && c.isNotEmpty() },
            textLength = o.optInt("len"),
            errorPage = o.optBoolean("err"),
        )
    }.getOrNull()
}
