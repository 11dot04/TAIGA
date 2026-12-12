package app.taiga

import android.annotation.SuppressLint
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONArray

private const val RESIZE_JS = "window.dispatchEvent(new Event('resize'));"

private const val BLOOB_JS = """
(function() {
  if (window.__taigaHooked) return;
  window.__taigaHooked = true;
  var B = window.TaigaBridge;
  function safe(f) { try { f(); } catch (e) {} }

  // An embedded browser can report a zero outer window size, which some games divide by.
  // Make it the same as the visible size, the way Chrome reports it.
  safe(function() {
    if (!window.outerWidth) Object.defineProperty(window, 'outerWidth', { get: function() { return window.innerWidth; }, configurable: true });
    if (!window.outerHeight) Object.defineProperty(window, 'outerHeight', { get: function() { return window.innerHeight; }, configurable: true });
  });
  // In this embedded browser the page's vh unit comes out tiny (100vh measured about 3px), so the pull lever,
  // which the game sizes as 50vh up to 200px, ended up 2px tall and every pull counted as full power.
  // Give it the height it would have in Chrome, from the real window height.
  function fixVh() {
    safe(function() { document.documentElement.style.setProperty('--taiga-vh', (window.innerHeight / 100) + 'px'); });
  }
  safe(function() {
    var st = document.createElement('style');
    st.textContent = '.pool-launcher-wrapper .pool-launcher.vertical { height: min(calc(var(--taiga-vh, 6px) * 50), 200px) !important; }';
    (document.head || document.documentElement).appendChild(st);
  });
  fixVh();
  window.addEventListener('resize', fixVh);
  setInterval(fixVh, 2000);
  function vhProbe() {
    safe(function() {
      var d = document.createElement('div'), out = {};
      d.style.cssText = 'position:absolute;visibility:hidden;width:1px;';
      ['vh', 'svh', 'lvh', 'dvh'].forEach(function(u) {
        d.style.height = '100' + u;
        document.body.appendChild(d);
        out[u] = d.offsetHeight;
      });
      document.body.removeChild(d);
      dbg('VH', JSON.stringify(out) + ' innerHeight=' + innerHeight, true);
    });
  }
  function nudgeLayout() {
    safe(function() { window.dispatchEvent(new Event('resize')); });
    safe(function() { if (window.visualViewport) window.visualViewport.dispatchEvent(new Event('resize')); });
  }

  // ---- debug capture: what the page says, never the login token ----
  var dbgLast = {};
  function hex(b) {
    try {
      var u = new Uint8Array(b.buffer || b);
      var n = Math.min(u.length, 48), s = '';
      for (var i = 0; i < n; i++) s += (u[i] < 16 ? '0' : '') + u[i].toString(16);
      return s;
    } catch (e) { return ''; }
  }
  function dbg(tag, s, force) {
    try {
      var str = String(s);
      if (/"token"|userSecret|sessionSecret|eyJ[A-Za-z0-9_\-]{20,}/.test(str)) str = '[redacted]';
      var key = tag + str.slice(0, 14);
      var t = Date.now();
      var hot = force || /pot|foul|scratch|win|won|score|ball|turn|elimin|game|frame|result/i.test(str);
      if (!hot && dbgLast[key] && t - dbgLast[key] < 700) return;
      dbgLast[key] = t;
      B.onDebug(tag + ' ' + str.slice(0, 500));
    } catch (e) {}
  }

  // ---- layout probe: sizes and the shot-power control, for the debug log ----
  function probe(why) {
    try {
      var v = window.visualViewport;
      dbg('PROBE', JSON.stringify({
        why: why, w: innerWidth, h: innerHeight, vw: v && v.width, vh: v && v.height,
        dpr: devicePixelRatio, sw: screen.width, sh: screen.height, aw: screen.availWidth, ah: screen.availHeight,
        ow: window.outerWidth, oh: window.outerHeight, cw: document.documentElement.clientWidth, ch: document.documentElement.clientHeight,
        dark: matchMedia('(prefers-color-scheme: dark)').matches, ua: navigator.userAgent
      }), true);
      function cls(x) { return String(x.className && x.className.baseVal !== undefined ? x.className.baseVal : x.className).slice(0, 60); }
      function rect(x) { var r = x.getBoundingClientRect(); return Math.round(r.left) + ',' + Math.round(r.top) + ' ' + Math.round(r.width) + 'x' + Math.round(r.height); }
      var cv = document.querySelectorAll('canvas');
      for (var c = 0; c < cv.length && c < 6; c++) {
        dbg('PROBE-CANVAS', cv[c].tagName + '.' + cls(cv[c]) + ' at ' + rect(cv[c]) + ' attr ' + cv[c].width + 'x' + cv[c].height, true);
      }
      // what is on the page at the right edge, top to bottom (the lever should be here)
      var ys = [0.2, 0.35, 0.5, 0.65, 0.8];
      for (var q = 0; q < ys.length; q++) {
        var stack = document.elementsFromPoint(innerWidth * 0.93, innerHeight * ys[q]);
        var parts = [];
        for (var k = 0; k < stack.length && k < 12; k++) parts.push(stack[k].tagName + '.' + cls(stack[k]) + ' [' + rect(stack[k]) + ']');
        dbg('PROBE-AT', Math.round(ys[q] * 100) + '% ' + parts.join(' | '), true);
      }
      var fx = document.querySelectorAll('[class*="lever" i],[class*="power" i],[class*="force" i],[class*="strength" i],[class*="cue" i],[class*="shot" i]');
      for (var f = 0; f < fx.length && f < 12; f++) {
        var cs = getComputedStyle(fx[f]);
        dbg('PROBE-NAME', fx[f].tagName + '.' + cls(fx[f]) + ' [' + rect(fx[f]) + '] display=' + cs.display + ' vis=' + cs.visibility + ' opacity=' + cs.opacity + ' pos=' + cs.position, true);
      }
    } catch (e) {}
  }
  window.addEventListener('error', function(e) { dbg('JS-ERROR', e.message + ' @' + String(e.filename).split('/').pop() + ':' + e.lineno, true); });
  window.addEventListener('unhandledrejection', function(e) { dbg('JS-REJECT', String(e.reason && (e.reason.message || e.reason)), true); });

  function glinfo() {
    try {
      var cvs = document.querySelectorAll('canvas'), big = null;
      for (var i = 0; i < cvs.length; i++) if (cvs[i].width > 800) { big = cvs[i]; break; }
      var gl = big && (big.getContext('webgl2') || big.getContext('webgl'));
      var t = null;
      if (!gl) { t = document.createElement('canvas').getContext('webgl'); }
      var g = gl || t;
      if (!g) { dbg('WEBGL', big ? 'game canvas has no webgl context (2d or other)' : 'no game canvas', true); }
      else {
        var dbgi = g.getExtension('WEBGL_debug_renderer_info');
        var exts = (g.getSupportedExtensions() || []);
        var pf = g.getShaderPrecisionFormat ? g.getShaderPrecisionFormat(g.FRAGMENT_SHADER, g.HIGH_FLOAT) : null;
        dbg('WEBGL', JSON.stringify({
          onGameCanvas: !!gl, version: g.getParameter(g.VERSION), lost: g.isContextLost(), err: g.getError(),
          buffer: g.drawingBufferWidth + 'x' + g.drawingBufferHeight, attrs: g.getContextAttributes(),
          renderer: dbgi ? g.getParameter(dbgi.UNMASKED_RENDERER_WEBGL) : 'n/a', vendor: dbgi ? g.getParameter(dbgi.UNMASKED_VENDOR_WEBGL) : 'n/a',
          maxTex: g.getParameter(g.MAX_TEXTURE_SIZE), fragHighPrecision: pf ? pf.precision : 'n/a',
          extCount: exts.length, ext: exts.filter(function(x) { return /float|half|compress|aniso|instanc|vertex_array|draw_buffers/i.test(x); })
        }), true);
      }
      dbg('ENV', JSON.stringify({
        offscreen: typeof OffscreenCanvas, bitmap: typeof createImageBitmap, ro: typeof ResizeObserver, pe: typeof PointerEvent,
        backdrop: !!(window.CSS && CSS.supports && CSS.supports('backdrop-filter', 'blur(1px)')),
        cores: navigator.hardwareConcurrency, mem: navigator.deviceMemory, touch: navigator.maxTouchPoints,
        coarse: matchMedia('(pointer: coarse)').matches, hover: matchMedia('(hover: hover)').matches
      }), true);
    } catch (e) { dbg('WEBGL', 'probe failed: ' + e, true); }
  }

  // The pull lever is a normal page element (.pool-launcher). Log how it and its parents are sized, and the CSS that sizes them.
  function launcherProbe(why) {
    safe(function() {
      var l = document.querySelector('.pool-launcher');
      if (!l) {
        dbg('LAUNCHER', why + ' no .pool-launcher element yet', true);
      } else {
        var chain = [], e = l, i = 0;
        while (e && i < 8) {
          var cs = getComputedStyle(e);
          chain.push(e.tagName + '.' + String(e.className).slice(0, 60) + ' off=' + e.offsetWidth + 'x' + e.offsetHeight +
            ' disp=' + cs.display + ' pos=' + cs.position + ' w=' + cs.width + ' h=' + cs.height + ' minH=' + cs.minHeight +
            ' maxH=' + cs.maxHeight + ' zoom=' + cs.zoom + ' tf=' + cs.transform + ' flex=' + cs.flex + ' alignSelf=' + cs.alignSelf);
          e = e.parentElement; i++;
        }
        B.onDebug('LAUNCHER ' + why + ' ' + chain.join(' ^ '));
        ['.pool-progress', '.pool-fill-progress'].forEach(function(sel) {
          var x = document.querySelector(sel);
          if (x) { var c2 = getComputedStyle(x); B.onDebug('LAUNCHER-PART ' + sel + ' off=' + x.offsetWidth + 'x' + x.offsetHeight + ' style=' + x.getAttribute('style') + ' h=' + c2.height + ' bg=' + c2.backgroundColor); }
        });
      }
      var t = document.getElementById('testBackgroundScale');
      dbg('ZOOM', JSON.stringify({
        test: !!t, testZoom: t && getComputedStyle(t).zoom, testRectW: t && t.getBoundingClientRect().width, testOffW: t && t.offsetWidth,
        htmlZoom: getComputedStyle(document.documentElement).zoom, bodyZoom: getComputedStyle(document.body).zoom, rect: String(Element.prototype.getBoundingClientRect).slice(0, 60)
      }), true);
    });
  }
  var cssDone = false;
  function cssDump() {
    if (cssDone) return;
    cssDone = true;
    safe(function() {
      var out = 0;
      function walk(rules) {
        for (var r = 0; r < rules.length && out < 45; r++) {
          var rule = rules[r];
          if (rule.cssRules && rule.cssRules.length && !rule.selectorText) { walk(rule.cssRules); continue; }
          var txt = rule.cssText || '';
          if (/launcher|pool-progress|pool-fill|pool-touch|pool-vertical|pool-wrapper-center|pool-rack|pool-player-list/.test(txt)) { out++; B.onDebug('CSS ' + txt.slice(0, 700)); }
        }
      }
      for (var s = 0; s < document.styleSheets.length; s++) {
        var rules; try { rules = document.styleSheets[s].cssRules; } catch (e) { continue; }
        if (rules) walk(rules);
      }
      dbg('CSS', 'rules shown ' + out, true);
    });
  }

  // Read the pool game's own code for how the pull lever is sized: the log gets the lines around a few keywords.
  var diveDone = {}, diveTries = 0;
  function diveInto(u, depth) {
    if (diveDone[u]) return;
    diveDone[u] = true;
    var short = u.split('/').pop().split('?')[0];
    fetch(u).then(function(r) { return r.text(); }).then(function(t) {
      dbg('SRC', short + ' length=' + t.length, true);
      var pats = [[/\bpull/gi, 12, 300], [/lever/gi, 5, 300], [/getBoundingClientRect|resolution|devicePixelRatio|innerWidth|clientWidth|offsetHeight|screen\.(?:width|height)/g, 8, 220]];
      pats.forEach(function(pp) {
        var re = pp[0], m, n = 0;
        while ((m = re.exec(t)) && n < pp[1]) {
          n++;
          B.onDebug('SRC-HIT ' + short + ' ' + re.source.slice(0, 16) + ' @' + m.index + ': ' + t.slice(Math.max(0, m.index - pp[2]), m.index + pp[2] + 150).replace(/\s+/g, ' '));
        }
        dbg('SRC', short + ' ' + re.source.slice(0, 16) + ' hits shown ' + n, true);
      });
      if (depth < 2) {
        var imp = /["'`]\.\/([A-Za-z0-9_.\-]+\.js)["'`]/g, mm, base = u.slice(0, u.lastIndexOf('/') + 1), seen = {};
        while ((mm = imp.exec(t))) {
          if (seen[mm[1]]) continue;
          seen[mm[1]] = true;
          if (/^(fontawesome|reactivity|runtime|pinia|index\.es|dist|app-|rolldown|useApi|environment|time-)/.test(mm[1])) continue;
          diveInto(base + mm[1], depth + 1);
        }
      }
    }).catch(function(e) { dbg('SRC', short + ' fetch failed: ' + e, true); });
  }
  function sourceDive() {
    safe(function() {
      var urls = performance.getEntriesByType('resource').map(function(r) { return r.name; }).filter(function(u) {
        return /PoolGame[^/]*\.js(\?|$)/.test(u);
      });
      if (!urls.length) {
        dbg('SRC', 'no PoolGame chunk in the resource list yet (try ' + diveTries + ')', true);
        if (++diveTries < 6) setTimeout(sourceDive, 4000);
        return;
      }
      urls.forEach(function(u) { diveInto(u, 0); });
    });
  }

  // a small picture of what the game canvas really holds, to see whether the power lever is drawn
  var lastSnap = 0;
  function snap(why) {
    try {
      var cvs = document.querySelectorAll('canvas'), big = null;
      for (var i = 0; i < cvs.length; i++) if (cvs[i].width > 800) { big = cvs[i]; break; }
      if (!big) { dbg('PROBE-IMG', why + ' no game canvas', true); return; }
      var o = document.createElement('canvas');
      o.width = 240;
      o.height = Math.round(240 * big.height / big.width);
      requestAnimationFrame(function() {
        try {
          o.getContext('2d').drawImage(big, 0, 0, o.width, o.height);
          B.onDebug('PROBE-IMG ' + why + ' ' + o.toDataURL('image/jpeg', 0.6));
        } catch (e2) {}
      });
    } catch (e) { dbg('PROBE-IMG', why + ' failed: ' + e, true); }
  }
  setTimeout(function() { probe('load+4s'); }, 4000);
  setTimeout(function() { probe('load+25s'); }, 25000);
  window.addEventListener('resize', function() {
    clearTimeout(window.__taigaProbeT);
    window.__taigaProbeT = setTimeout(function() { probe('resize'); }, 800);
  });

  // ---- bottom banner ads that sit on top of the game's own buttons ----
  function sweepAds() {
    try {
      var els = document.querySelectorAll('iframe, ins, [id^="google_ads"], [id^="aswift"], [id*="div-gpt-ad"]');
      for (var i = 0; i < els.length; i++) {
        var w = els[i], hops = 0;
        while (w && w !== document.body && hops < 6) {
          var cs = getComputedStyle(w);
          if (cs.position === 'fixed' && parseFloat(cs.bottom) < 4) {
            if (w.getBoundingClientRect().height < 160) w.style.setProperty('display', 'none', 'important');
            break;
          }
          w = w.parentElement; hops++;
        }
      }
    } catch (e) {}
  }
  setInterval(sweepAds, 2000);

  // ---- Cutthroat Pool, read from the game server's own messages ----
  var myId = null, names = {}, seats = {}, points = {}, eliminated = {}, stats = {}, disconnected = {}, isBot = {};
  var lastShooter = null, lastFinish = 0, lastBot = null;

  function nameOf(id) {
    if (id === myId) return 'You';
    var n = names[id] || String(id);
    return isBot[id] ? 'bot:' + n : n;
  }
  function noteSeat(id, seat) {
    if (!seat) return;
    if (seat.bot || seat.computer) isBot[id] = true;
    if (seat.profile && seat.profile.name) names[id] = seat.profile.name;
  }
  // bots shoot without saying who they are: the shooter is the bot at the table
  function botShooter() {
    var bots = [];
    for (var id in seats) if (isBot[id]) bots.push(id);
    if (!bots.length) return lastShooter;
    var i = bots.indexOf(lastBot);
    lastBot = bots[(i + 1) % bots.length];
    if (bots.length === 1) lastBot = bots[0];
    return lastBot;
  }
  function sendRoster() {
    var arr = [];
    for (var id in seats) arr.push({ id: id, name: nameOf(id) });
    safe(function() { B.onRoster(JSON.stringify(arr)); });
  }
  function ev(kind, whoId, targetId, note) {
    safe(function() { B.onPoolEvent(kind, nameOf(whoId), targetId ? nameOf(targetId) : '', note || ''); });
  }
  function resetFrame() {
    points = {}; eliminated = {}; stats = {}; disconnected = {}; lastShooter = null;
  }

  function handleUser(u) {
    if (!u || u.id === undefined) return;
    var id = String(u.id);
    if (u.action === 'ADD') { seats[id] = true; noteSeat(id, u.data); sendRoster(); return; }
    if (u.action === 'REMOVE') { delete seats[id]; sendRoster(); return; }
    if (u.action === 'INACTIVE') { disconnected[id] = true; return; }
    if (u.action !== 'UPDATE' || !u.data) return;
    var d = u.data;
    if (d.points !== undefined) {
      var prev = points[id];
      points[id] = d.points;
      // fewer balls left for someone: the player who just shot potted them
      if (prev !== undefined && prev > 0 && d.points < prev && lastShooter && id !== lastShooter) {
        var lastBall = d.points === 0 && !disconnected[id];
        if (!eliminated[id] || lastBall) {
          for (var k = 0; k < prev - d.points; k++) ev('Pot', lastShooter, id, '');
        }
      }
    }
    if (d.eliminated === true && !eliminated[id]) {
      eliminated[id] = true;
      ev('Elimination', id, '', disconnected[id] ? 'disconnected' : '');
    } else if (d.eliminated === false && eliminated[id]) {
      eliminated[id] = false;
      ev('Comeback', id, '', '');
    }
    if (d.place !== undefined || d.shots !== undefined || d.pocketed !== undefined || d.fouls !== undefined) {
      var s = stats[id] || (stats[id] = {});
      if (d.place !== undefined) s.place = d.place;
      if (d.shots !== undefined) s.shots = d.shots;
      if (d.pocketed !== undefined) s.pocketed = d.pocketed;
      if (d.fouls !== undefined) s.fouls = d.fouls;
    }
  }

  function finish(p) {
    var end = (p.timestamps && p.timestamps.end) || 0;
    if (end && end === lastFinish) return;
    lastFinish = end;
    var win = p.current && p.current.win;
    var ids = (win && win.userIds) || [];
    var summary = [];
    for (var id in stats) {
      var s = stats[id];
      summary.push({ name: nameOf(id), place: s.place || 0, shots: s.shots || 0, pocketed: s.pocketed || 0, fouls: s.fouls || 0 });
    }
    safe(function() {
      B.onFrameEnd(JSON.stringify(ids.map(function(i) { return nameOf(String(i)); })), JSON.stringify(summary), String((win && win.type) || ''));
    });
    resetFrame();
  }

  function humanize(r) { return String(r || '').toLowerCase().replace(/_/g, ' '); }

  function onServer(s) {
    var m = /^42\d*(\[[\s\S]*\])$/.exec(s);
    if (!m) return;
    var arr;
    try { arr = JSON.parse(m[1]); } catch (e) { return; }
    var name = arr[0], p = arr[1];
    if (name === 'token') {
      safe(function() {
        var seg = String(p).split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
        myId = String(JSON.parse(atob(seg)).userId);
      });
    } else if (name === 'user_data') {
      (p || []).forEach(function(u) {
        if (u && u.id && u.data && u.data.profile && u.data.profile.name) names[String(u.id)] = u.data.profile.name;
      });
      sendRoster();
    } else if (name === 'game_create' || name === 'game_join') {
      var so = p && p.data && p.data.seats;
      if (so) {
        seats = {};
        for (var id in so) { seats[id] = true; noteSeat(id, so[id]); }
        resetFrame();
        sendRoster();
      }
    } else if (name === 'game_user') {
      (p || []).forEach(handleUser);
    } else if (name === 'game_notification') {
      if (p && p.type === 'foul' && p.id) ev('Foul', String(p.id), '', humanize(p.reason));
    } else if (name === 'game_action') {
      if (p && p.type === 'HIT_BALL') {
        var nowT = Date.now();
        if (nowT - lastSnap > 20000) { lastSnap = nowT; setTimeout(function() { snap('after a shot'); }, 2500); }
        lastShooter = (p.data && p.data.id) ? String(p.data.id) : botShooter();
      }
    } else if (name === 'game_update') {
      if (p && p.state === 'STARTING') resetFrame();
      else if (p && p.state === 'IN_PROGRESS') { setTimeout(function() { launcherProbe('in game +6s'); vhProbe(); }, 6000); setTimeout(function() { launcherProbe('in game +20s'); }, 20000); setTimeout(nudgeLayout, 1200); setTimeout(nudgeLayout, 3000); setTimeout(nudgeLayout, 7000); setTimeout(function() { probe('in game +4s'); glinfo(); snap('in game +4s'); }, 4000); setTimeout(function() { snap('in game +10s'); }, 10000); }
      else if (p && p.state === 'FINISH') finish(p);
    }
  }
  var WANT = ['"token"', '"user_data"', '"game_create"', '"game_join"', '"game_user"', '"game_notification"', 'HIT_BALL', '"STARTING"', '"IN_PROGRESS"', '"FINISH"'];
  function maybeServer(d) {
    for (var i = 0; i < WANT.length; i++) {
      if (d.indexOf(WANT[i]) !== -1) { safe(function() { onServer(d); }); return; }
    }
  }

  // ---- page text, for the debug log only ----
  var obs = new MutationObserver(function(muts) {
    for (var i = 0; i < muts.length; i++) {
      var m = muts[i];
      if (m.type === 'characterData' && m.target && m.target.nodeValue) {
        var t0 = m.target.nodeValue.trim();
        if (t0 && t0.length < 160) dbg('DOM', t0);
      }
      if (m.addedNodes) {
        for (var j = 0; j < m.addedNodes.length; j++) {
          var n = m.addedNodes[j];
          var t1 = ((n && (n.innerText || n.nodeValue)) || '').trim();
          if (t1 && t1.length < 160) dbg('DOM', t1);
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
      dbg('WS-OPEN', url, true);
      ws.addEventListener('message', function(ev2) {
        var d = ev2.data;
        if (typeof d === 'string') {
          dbg('WS<', d);
          maybeServer(d);
        } else if (d && d.byteLength !== undefined) {
          dbg('WS<bin', 'len=' + d.byteLength + ' ' + hex(d));
        } else if (d && d.size !== undefined) {
          dbg('WS<blob', 'size=' + d.size);
        }
      });
      var origSend = ws.send;
      ws.send = function(d) {
        try {
          if (typeof d === 'string') dbg('WS>', d);
          else if (d && d.byteLength !== undefined) dbg('WS>bin', 'len=' + d.byteLength + ' ' + hex(d));
        } catch (e) {}
        return origSend.apply(ws, arguments);
      };
      return ws;
    };
    window.WebSocket.prototype = OrigWS.prototype;
    ['CONNECTING', 'OPEN', 'CLOSING', 'CLOSED'].forEach(function(k) { window.WebSocket[k] = OrigWS[k]; });
  }
})();
"""

/** Last few thousand lines the page said, kept so they can be saved and read. */
private class DebugRing(private val cap: Int = 6000) {
    private val q = java.util.ArrayDeque<String>()
    private val t0 = System.currentTimeMillis()

    @Synchronized
    fun add(line: String) {
        if (q.size >= cap) q.removeFirst()
        q.addLast("%7d  %s".format(System.currentTimeMillis() - t0, line.replace('\n', ' ')))
    }

    @Synchronized
    fun dump(): String = q.joinToString("\n")

    @Synchronized
    fun size(): Int = q.size
}

private data class PoolRaw(val kind: String, val who: String, val target: String, val note: String)

private class TaigaBloobBridge(
    private val onRoster: (json: String) -> Unit,
    private val onPool: (kind: String, who: String, target: String, note: String) -> Unit,
    private val onEnd: (winnersJson: String, summaryJson: String, type: String) -> Unit,
    private val onDbg: (String) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun onRoster(json: String) {
        main.post { onRoster(json) }
    }

    @JavascriptInterface
    fun onPoolEvent(kind: String, who: String, target: String, note: String) {
        main.post { onPool(kind, who, target, note) }
    }

    @JavascriptInterface
    fun onFrameEnd(winnersJson: String, summaryJson: String, type: String) {
        main.post { onEnd(winnersJson, summaryJson, type) }
    }

    @JavascriptInterface
    fun onDebug(line: String) {
        onDbg(line)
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
    // handles on the table that no TAIGA player is mapped to yet, and what is waiting on them
    val roster = remember { mutableStateListOf<String>() }
    val skipped = remember { mutableStateListOf<String>() }
    val rawEvents = remember { mutableStateListOf<PoolRaw>() }
    val rawWins = remember { mutableStateListOf<String>() }
    val frameNotes = remember { mutableStateListOf<String>() }
    val lastRoster = remember { mutableListOf<String>() }
    val webHolder = remember { arrayOfNulls<WebView>(1) }
    val whoNow by rememberUpdatedState(who)
    val debugRing = remember { DebugRing() }
    val saveLog = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            status = try {
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(debugRing.dump().toByteArray()) }
                "LOG SAVED (${debugRing.size()} LINES)"
            } catch (e: Exception) {
                "LOG SAVE FAILED"
            }
        }
    }
    DisposableEffect(Unit) { onDispose { webHolder[0]?.destroy(); webHolder[0] = null } }
    var editingAliases by remember { mutableStateOf(false) }
    val aliases = remember {
        mutableStateMapOf<String, String>().apply {
            putAll(AliasStore.getAliases(ctx, "bloob.io"))
        }
    }

    // "" means "not a TAIGA player" (a stranger, or a handle you skipped), null means "not known yet"
    val resolve: (String) -> String? = { raw ->
        val r = raw.trim()
        when {
            r.isEmpty() -> ""
            r.startsWith("bot:") -> ""
            r.equals("you", ignoreCase = true) -> whoNow
            r in skipped -> ""
            else -> AliasStore.resolvePlayer(ctx, "bloob.io", r)
        }
    }
    fun handlePool(raw: PoolRaw): Boolean {
        val w = resolve(raw.who)
        val t = if (raw.target.isBlank()) "" else resolve(raw.target)
        if (w == null || t == null) return false
        if (w.isNotEmpty()) {
            events.add(MatchEvent("${System.currentTimeMillis()}_${events.size}", raw.kind, w, t, raw.note.take(80)))
        }
        return true
    }
    fun handleWin(name: String): Boolean {
        val w = resolve(name) ?: return false
        if (w.isNotEmpty()) frames[w] = (frames[w] ?: 0) + 1
        return true
    }
    fun refreshRoster(all: List<String>) {
        lastRoster.clear()
        lastRoster.addAll(all)
        roster.clear()
        all.filter { it.isNotBlank() && !it.equals("you", ignoreCase = true) && resolve(it) == null }
            .distinct()
            .forEach { roster.add(it) }
    }
    fun flush() {
        rawEvents.toList().forEach { if (handlePool(it)) rawEvents.remove(it) }
        rawWins.toList().forEach { if (handleWin(it)) rawWins.remove(it) }
        refreshRoster(lastRoster.toList())
    }
    LaunchedEffect(whoNow) { flush() }

    val bridge = remember {
        TaigaBloobBridge(
            onRoster = { json ->
                val names = try {
                    val a = JSONArray(json)
                    (0 until a.length()).map { a.getJSONObject(it).optString("name") }
                } catch (e: Exception) {
                    emptyList()
                }
                refreshRoster(names)
            },
            onPool = { kind, who, target, note ->
                val raw = PoolRaw(kind, who, target, note)
                if (handlePool(raw)) {
                    status = "${kind.uppercase()} LOGGED"
                } else {
                    rawEvents.add(raw)
                    status = "${kind.uppercase()}: MAP THE HANDLE ABOVE"
                }
            },
            onEnd = { winnersJson, summaryJson, type ->
                try {
                    val w = JSONArray(winnersJson)
                    (0 until w.length()).map { w.getString(it) }.forEach { n ->
                        if (!handleWin(n)) rawWins.add(n)
                    }
                    val a = JSONArray(summaryJson)
                    val rows = (0 until a.length()).map { a.getJSONObject(it) }.sortedBy { it.optInt("place", 99) }
                    if (rows.isNotEmpty()) {
                        val line = rows.joinToString(" · ") { o ->
                            val n = o.optString("name")
                            val p = if (n.startsWith("bot:")) n.removePrefix("bot:") + " (bot)" else resolve(n)?.takeIf { it.isNotEmpty() } ?: n
                            "#${o.optInt("place")} $p: ${o.optInt("shots")} shots, ${o.optInt("pocketed")} pots, ${o.optInt("fouls")} fouls"
                        }
                        frameNotes.add("Frame ${frameNotes.size + 1}: $line")
                    }
                    status = "FRAME OVER" + if (type.isNotBlank()) " (${type.lowercase()})" else ""
                } catch (e: Exception) {
                    status = "FRAME OVER"
                }
            },
            onDbg = { debugRing.add(it) },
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
            Row(
                Modifier.pointerInput(Unit) { detectTapGestures { onBack() } }.padding(end = 10.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Arrow(Dir.W, 16.dp, Paper)
                Spacer(Modifier.width(4.dp))
                BasicText("EXIT", style = sans(800, 11.sp, Paper, tracking = 1.sp))
            }
            BasicText(status, Modifier.weight(1f), style = sans(700, 10.sp, Orange, tracking = 0.8.sp), maxLines = 1)
            BasicText(
                "DEBUG",
                Modifier.pointerInput(Unit) { detectTapGestures { saveLog.launch("bloob-debug.txt") } }.padding(horizontal = 8.dp, vertical = 4.dp),
                style = sans(700, 10.sp, Paper.copy(alpha = 0.5f), tracking = 0.8.sp),
            )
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
                            if (frames.values.all { it == 0 } && events.isEmpty() && frameNotes.isEmpty()) {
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
                                    notes = frameNotes.joinToString("\n"),
                                    source = "bloob.io",
                                    by = who ?: "",
                                ),
                            )
                            ORDER.forEach { frames[it] = 0 }
                            events.clear()
                            frameNotes.clear()
                            rawEvents.clear()
                            rawWins.clear()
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

        // A handle on the table that is not mapped to a TAIGA player yet
        roster.firstOrNull { it !in skipped }?.let { handle ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Orange)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                BasicText("WHO IS \"$handle\"?", Modifier.weight(1f), style = sans(800, 10.sp, Black), maxLines = 1)
                ORDER.forEach { p ->
                    Box(
                        Modifier
                            .background(Black)
                            .pointerInput(p, handle) {
                                detectTapGestures {
                                    // one handle belongs to one player
                                    aliases.keys.toList().filter { k -> k != p && aliases[k].equals(handle, ignoreCase = true) }
                                        .forEach { k -> aliases[k] = k }
                                    aliases[p] = handle
                                    AliasStore.saveAliases(ctx, "bloob.io", aliases.toMap())
                                    status = "MAPPED $handle TO $p"
                                    flush()
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        BasicText(p, style = sans(800, 10.sp, Paper))
                    }
                }
                BasicText(
                    "SKIP",
                    Modifier.pointerInput(handle) { detectTapGestures { skipped.add(handle); flush() } }.padding(horizontal = 6.dp, vertical = 4.dp),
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
            modifier = Modifier
                .fillMaxSize()
                .weight(1f)
                .onSizeChanged {
                    // tell the page its window changed so it lays itself out again
                    val web = webHolder[0]
                    web?.evaluateJavascript(RESIZE_JS, null)
                    web?.postDelayed({ web?.evaluateJavascript(RESIZE_JS, null) }, 600L)
                },
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = false
                    // look like Chrome, not an embedded browser, to the site and its ads
                    settings.userAgentString = settings.userAgentString.replace("; wv", "").replace(Regex("Version/\\d+\\.\\d+ "), "")
                    // follow the phone's dark mode the way Chrome does
                    if (Build.VERSION.SDK_INT >= 33) {
                        settings.isAlgorithmicDarkeningAllowed = true
                    } else {
                        @Suppress("DEPRECATION")
                        settings.forceDark = WebSettings.FORCE_DARK_AUTO
                    }
                    addJavascriptInterface(bridge, "TaigaBridge")
                    webChromeClient = object : WebChromeClient() {
                        override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                            val text = m.message().take(300)
                            if (m.messageLevel() != ConsoleMessage.MessageLevel.LOG ||
                                Regex("webgl|shader|gl |texture|context|error|fail", RegexOption.IGNORE_CASE).containsMatchIn(text)
                            ) {
                                debugRing.add("CONSOLE ${m.messageLevel()} $text (${m.sourceId().substringAfterLast('/')}:${m.lineNumber()})")
                            }
                            return true
                        }
                    }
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
