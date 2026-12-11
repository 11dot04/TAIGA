package app.taiga

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

private const val BLOOB_JS = """
(function() {
  if (window.__taigaHooked) return;
  window.__taigaHooked = true;
  var lastWinAt = 0;

  function notifyWin(winner, detail) {
    var now = Date.now();
    if (now - lastWinAt < 8000) return;
    lastWinAt = now;
    try { window.TaigaBridge.onFrameWin(String(winner || ''), String(detail || '')); } catch (e) {}
  }

  var lastEv = {};
  function notifyEvent(kind, who, note) {
    var key = kind + '|' + who;
    var t = Date.now();
    if (lastEv[key] && t - lastEv[key] < 6000) return;
    lastEv[key] = t;
    try { window.TaigaBridge.onGameEvent(String(kind || ''), String(who || ''), String(note || '')); } catch (e) {}
  }

  function scanText(txt) {
    if (!txt || txt.length > 260) return;
    var t = txt.trim();
    var winRe = /([A-Za-z0-9_.\- ]{2,24})\s+(?:wins|won)(?:\s+the\s+(?:game|frame|match|round))?/i;
    var m = t.match(winRe);
    if (m && m[1]) {
      notifyWin(m[1].trim(), t);
      return;
    }
    if (/winner\s*[:\-]\s*([A-Za-z0-9_.\- ]{2,24})/i.test(t)) {
      var m2 = t.match(/winner\s*[:\-]\s*([A-Za-z0-9_.\- ]{2,24})/i);
      if (m2 && m2[1]) notifyWin(m2[1].trim(), t);
      return;
    }
    if (/scratch|foul/i.test(t)) {
      notifyEvent('Scratch', '', t);
    } else if (/8[\s\-]?ball/i.test(t) && /pot|pocket|sunk/i.test(t)) {
      notifyEvent('8-Ball Pot', '', t);
    }
  }

  var obs = new MutationObserver(function(muts) {
    for (var i = 0; i < muts.length; i++) {
      var m = muts[i];
      if (m.type === 'characterData' && m.target && m.target.nodeValue) {
        scanText(m.target.nodeValue);
      }
      if (m.addedNodes) {
        for (var j = 0; j < m.addedNodes.length; j++) {
          var n = m.addedNodes[j];
          if (n && n.innerText) scanText(n.innerText);
          else if (n && n.nodeValue) scanText(n.nodeValue);
        }
      }
    }
  });
  function attach() {
    if (document.body) obs.observe(document.body, { childList: true, subtree: true, characterData: true });
  }
  if (document.body) attach(); else document.addEventListener('DOMContentLoaded', attach);

  var OrigWS = window.WebSocket;
  if (OrigWS) {
    window.WebSocket = function(url, protocols) {
      var ws = protocols ? new OrigWS(url, protocols) : new OrigWS(url);
      ws.addEventListener('message', function(ev) {
        if (typeof ev.data === 'string' && ev.data.length < 2000) {
          if (/winner|gameOver|game_over|frameWin|matchEnd/i.test(ev.data)) {
            scanText(ev.data);
          }
        }
      });
      return ws;
    };
    window.WebSocket.prototype = OrigWS.prototype;
    ['CONNECTING', 'OPEN', 'CLOSING', 'CLOSED'].forEach(function(k) { window.WebSocket[k] = OrigWS[k]; });
  }
})();
"""

private class TaigaBloobBridge(
    private val onWin: (winner: String, detail: String) -> Unit,
    private val onEv: (kind: String, who: String, note: String) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onFrameWin(winner: String, detail: String) {
        main.post { onWin(winner, detail) }
    }

    @JavascriptInterface
    fun onGameEvent(kind: String, who: String, note: String) {
        main.post { onEv(kind, who, note) }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BloobPoolScreen(
    who: String?,
    repo: MatchRepo?,
    onNeedWho: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val frames = remember { mutableStateMapOf<String, Int>().apply { ORDER.forEach { put(it, 0) } } }
    val events = remember { mutableStateListOf<MatchEvent>() }
    var status by remember { mutableStateOf("WATCHING BLOOB.IO") }
    var pendingUnknownWinner by remember { mutableStateOf<String?>(null) }
    var pendingEvent by remember { mutableStateOf<Pair<String, String>?>(null) }
    val webHolder = remember { arrayOfNulls<WebView>(1) }
    DisposableEffect(Unit) { onDispose { webHolder[0]?.destroy(); webHolder[0] = null } }
    var editingAliases by remember { mutableStateOf(false) }
    val aliases = remember {
        mutableStateMapOf<String, String>().apply {
            putAll(AliasStore.getAliases(ctx, "bloob.io"))
        }
    }

    val bridge = remember {
        TaigaBloobBridge(
            onWin = { rawWinner, detail ->
                val resolved = AliasStore.resolvePlayer(ctx, "bloob.io", rawWinner)
                if (resolved != null) {
                    frames[resolved] = (frames[resolved] ?: 0) + 1
                    events.add(
                        MatchEvent(
                            id = "${System.currentTimeMillis()}_${events.size}",
                            kind = "Frame Win",
                            who = resolved,
                            note = detail.take(80),
                        ),
                    )
                    status = "AUTO-LOGGED: $resolved +1"
                    pendingUnknownWinner = null
                } else {
                    status = "FRAME END: \"$rawWinner\""
                    pendingUnknownWinner = rawWinner
                }
            },
            onEv = { kind, rawWho, note ->
                val resolved = AliasStore.resolvePlayer(ctx, "bloob.io", rawWho) ?: ""
                if (resolved.isBlank()) {
                    pendingEvent = kind to note.take(80)
                    status = "${kind.uppercase()}: WHO?"
                } else {
                    events.add(
                        MatchEvent(
                            id = "${System.currentTimeMillis()}_${events.size}",
                            kind = kind,
                            who = resolved,
                            note = note.take(80),
                        ),
                    )
                    status = "${kind.uppercase()}: $resolved"
                }
            },
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Black)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // Top TAIGA header bar
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BasicText(
                "← EXIT",
                Modifier.pointerInput(Unit) { detectTapGestures { onBack() } }.padding(end = 10.dp, top = 4.dp, bottom = 4.dp),
                style = sans(800, 11.sp, Paper, tracking = 1.sp),
            )
            BasicText(status, Modifier.weight(1f), style = sans(700, 10.sp, Orange, tracking = 0.8.sp), maxLines = 1)
            BasicText(
                "ALIASES",
                Modifier.pointerInput(Unit) { detectTapGestures { editingAliases = !editingAliases } }.padding(horizontal = 10.dp, vertical = 4.dp),
                style = sans(700, 10.sp, Paper.copy(alpha = 0.75f), tracking = 0.8.sp),
            )
            Box(
                Modifier
                    .background(Orange)
                    .pointerInput(repo, who) {
                        detectTapGestures {
                            if (repo == null) {
                                onNeedWho()
                                return@detectTapGestures
                            }
                            if (frames.values.all { it == 0 } && events.isEmpty()) {
                                status = "NO FRAMES TO SAVE YET"
                                return@detectTapGestures
                            }
                            val sc = frames.filter { (p, n) -> n > 0 || events.any { it.who == p } }
                                .ifEmpty { mapOf((who ?: "ARYR") to 0) }
                            val top = sc.filterValues { it > 0 }.maxByOrNull { it.value }?.key ?: ""
                            val now = System.currentTimeMillis()
                            repo.add(
                                LoggedMatch(
                                    id = now,
                                    game = "pool",
                                    title = "bloob.io session",
                                    scores = sc,
                                    winner = top,
                                    events = events.toList(),
                                    source = "bloob.io",
                                    by = who ?: "",
                                ),
                            )
                            ORDER.forEach { frames[it] = 0 }
                            events.clear()
                            status = "SESSION SAVED TO TAIGA"
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                BasicText("SAVE", style = sans(800, 10.sp, Black, tracking = 1.sp))
            }
        }

        // Live frame counter strip (tap +1, long-press -1)
        Row(
            Modifier
                .fillMaxWidth()
                .background(Color(0xFF171715))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ORDER.forEach { p ->
                val count = frames[p] ?: 0
                Row(
                    Modifier
                        .weight(1f)
                        .border(1.dp, if (count > 0) Orange else Paper.copy(alpha = 0.2f))
                        .pointerInput(p) {
                            detectTapGestures(
                                onTap = { frames[p] = (frames[p] ?: 0) + 1; status = "$p +1 FRAME" },
                                onLongPress = { val c = frames[p] ?: 0; if (c > 0) frames[p] = c - 1 },
                            )
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicText(p, style = sans(700, 10.sp, Paper))
                    BasicText("$count", style = sans(800, 14.sp, if (count > 0) Orange else Paper.copy(alpha = 0.5f)))
                }
            }
        }

        // Unknown winner quick-assign bar
        pendingUnknownWinner?.let { raw ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Orange)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BasicText("WHO IS \"$raw\"?", Modifier.weight(1f), style = sans(800, 10.sp, Black), maxLines = 1)
                ORDER.forEach { p ->
                    Box(
                        Modifier
                            .background(Black)
                            .pointerInput(p, raw) {
                                detectTapGestures {
                                    aliases[p] = raw
                                    AliasStore.saveAliases(ctx, "bloob.io", aliases)
                                    frames[p] = (frames[p] ?: 0) + 1
                                    events.add(MatchEvent("${System.currentTimeMillis()}", "Frame Win", p, note = "Mapped $raw"))
                                    pendingUnknownWinner = null
                                    status = "MAPPED & LOGGED: $p"
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        BasicText(p, style = sans(800, 10.sp, Paper))
                    }
                }
            }
        }

        // Unassigned event quick-assign bar
        pendingEvent?.let { (kind, note) ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Orange)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BasicText("${kind.uppercase()} · WHO?", Modifier.weight(1f), style = sans(800, 10.sp, Black), maxLines = 1)
                ORDER.forEach { p ->
                    Box(
                        Modifier
                            .background(Black)
                            .pointerInput(p, kind) {
                                detectTapGestures {
                                    events.add(MatchEvent("${System.currentTimeMillis()}_${events.size}", kind, p, note = note))
                                    pendingEvent = null
                                    status = "${kind.uppercase()}: $p"
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        BasicText(p, style = sans(800, 10.sp, Paper))
                    }
                }
                BasicText(
                    "SKIP",
                    Modifier.pointerInput(Unit) { detectTapGestures { pendingEvent = null } }.padding(horizontal = 6.dp, vertical = 4.dp),
                    style = sans(800, 10.sp, Black),
                )
            }
        }

        // Alias editor drawer
        if (editingAliases) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF171715))
                    .padding(14.dp),
            ) {
                BasicText("BLOOB.IO DISPLAY NAMES", style = sans(700, 10.sp, Orange, tracking = 1.sp))
                Spacer(Modifier.height(8.dp))
                ORDER.forEach { p ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicText(p, Modifier.width(56.dp), style = sans(800, 12.sp, Paper))
                        BasicTextField(
                            value = aliases[p] ?: p,
                            onValueChange = {
                                aliases[p] = it
                                AliasStore.saveAliases(ctx, "bloob.io", aliases)
                            },
                            singleLine = true,
                            textStyle = sans(500, 13.sp, Paper),
                            cursorBrush = SolidColor(Orange),
                            modifier = Modifier
                                .weight(1f)
                                .border(1.dp, Paper.copy(alpha = 0.25f))
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }

        // bloob.io WebView
        AndroidView(
            modifier = Modifier.fillMaxSize().weight(1f),
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    addJavascriptInterface(bridge, "TaigaBridge")
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            val host = request?.url?.host ?: return true
                            return !(host == "bloob.io" || host.endsWith(".bloob.io"))
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                            super.onPageStarted(view, url, favicon)
                            view?.evaluateJavascript(BLOOB_JS, null)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            view?.evaluateJavascript(BLOOB_JS, null)
                        }
                    }
                    webHolder[0] = this
                    loadUrl("https://bloob.io")
                }
            },
        )
    }
}
