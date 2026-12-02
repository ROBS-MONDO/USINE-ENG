(function () {
  var $ = function (id) { return document.getElementById(id); };
  var login = $("login"), scanner = $("scanner"), search = $("search"), issue = $("issue");
  var video = $("video"), canvas = $("canvas"), ctx = canvas.getContext("2d", { willReadFrequently: true });
  var stream = null, scanning = false, busy = false, detector = null, lastCode = "", lastAt = 0;

  // ---- lingue: italiano, inglese, russo ----
  var STR = {
    it: { hookAlert: "Problema nel sistema biglietti", unsentAlert: "{0} biglietti non ancora inviati per email: vai in Cerca e premi Reinvia", newSales: "Nuovi biglietti venduti: {0}", newSale1: "Nuovo biglietto venduto: {0}", del: "Elimina selezionati", confirmDel: "Eliminare definitivamente {0} biglietto/i?\n\n{1}\n\nOperazione non annullabile.", delEntered: "Attenzione: almeno un biglietto risulta gia entrato.", deleted: "Eliminati: {0}", select: "Seleziona", cCode: "Codice", cName: "Nome", cEmail: "Email", cStatus: "Stato", cCreated: "Creato", cSent: "Email inviata", cEntry: "Ingresso", cRef: "Referral", cAmount: "Importo €", cActions: "Azioni", iRef: "Promotore / referral (facoltativo, es. svetlana)", iAmount: "Importo totale pagato in euro (facoltativo)", refcsv: "Riepilogo referral", issue: "Emetti", issueTitle: "Emetti biglietti", iName: "Nome dell'acquirente", iEmail: "Email", iNames: "Nomi sui biglietti (uno per riga, facoltativo)", iSend: "Invia subito l'email", iGo: "Crea biglietti", iCreated: "Creati {0} biglietti.", iSentOk: "Email inviata", iSentNo: "Email NON inviata: usa «Scarica» o «Reinvia» da Cerca", iDl: "Scarica", e_bad_input: "Dati non validi", title: "Controllo ingressi", password: "Password staff", enter: "Entra", search: "Cerca", logout: "Esci", hint: "Inquadra il QR del biglietto", next: "Prossimo", back: "← Scanner", export: "Scarica elenco CSV", searchph: "Cerca nome, email, codice o referral",
      entered: "Entrati", valid: "✔ VALIDO", used: "GIÀ USATO", cancelled: "ANNULLATO", invalid: "NON VALIDO", error: "ERRORE", nonet: "NESSUNA RETE", ticketOf: "biglietto {0} di {1}",
      usedAt: "Ingresso già registrato: {0}", cancelledD: "Biglietto rimborsato/annullato", invalidD: "Codice non riconosciuto", retry: "Riprova", checkNet: "Controlla la connessione e riprova",
      nocam: "Fotocamera non disponibile: consenti l'accesso alla fotocamera oppure usa «Cerca».", offline: "Connessione assente",
      tagValid: "valido", tagCancelled: "annullato", tagIn: "entrato", entry: "Ingresso", resend: "Reinvia", confirmResend: "Reinviare i biglietti a {0}?", sent: "Email inviata",
      e_bad_password: "Password errata", e_too_many: "Troppi tentativi, riprova tra qualche minuto", e_login_required: "Accesso richiesto", e_not_found: "Biglietto non trovato", e_server_error: "Errore del server", e_bad_action: "Azione sconosciuta", e_forbidden: "Non consentito" },
    en: { hookAlert: "Ticket system problem", unsentAlert: "{0} tickets not emailed yet: open Search and press Resend", newSales: "New tickets sold: {0}", newSale1: "New ticket sold: {0}", del: "Delete selected", confirmDel: "Permanently delete {0} ticket(s)?\n\n{1}\n\nThis cannot be undone.", delEntered: "Warning: at least one ticket has already checked in.", deleted: "Deleted: {0}", select: "Select", cCode: "Code", cName: "Name", cEmail: "Email", cStatus: "Status", cCreated: "Created", cSent: "Email sent", cEntry: "Check-in", cRef: "Referral", cAmount: "Amount €", cActions: "Actions", iRef: "Promoter / referral (optional, e.g. svetlana)", iAmount: "Total amount paid in euro (optional)", refcsv: "Referral summary", issue: "Issue", issueTitle: "Issue tickets", iName: "Buyer's name", iEmail: "Email", iNames: "Names on tickets (one per line, optional)", iSend: "Send the email now", iGo: "Create tickets", iCreated: "{0} tickets created.", iSentOk: "Email sent", iSentNo: "Email NOT sent: use “Download” or “Resend” from Search", iDl: "Download", e_bad_input: "Invalid data", title: "Entrance check", password: "Staff password", enter: "Sign in", search: "Search", logout: "Sign out", hint: "Point the camera at the ticket QR code", next: "Next", back: "← Scanner", export: "Download CSV list", searchph: "Search name, email, code or referral",
      entered: "Checked in", valid: "✔ VALID", used: "ALREADY USED", cancelled: "CANCELLED", invalid: "NOT VALID", error: "ERROR", nonet: "NO NETWORK", ticketOf: "ticket {0} of {1}",
      usedAt: "Already checked in: {0}", cancelledD: "Ticket refunded/cancelled", invalidD: "Code not recognised", retry: "Try again", checkNet: "Check your connection and try again",
      nocam: "Camera not available: allow camera access or use “Search”.", offline: "No connection",
      tagValid: "valid", tagCancelled: "cancelled", tagIn: "in", entry: "Check in", resend: "Resend", confirmResend: "Resend the tickets to {0}?", sent: "Email sent",
      e_bad_password: "Wrong password", e_too_many: "Too many attempts, try again in a few minutes", e_login_required: "Sign-in required", e_not_found: "Ticket not found", e_server_error: "Server error", e_bad_action: "Unknown action", e_forbidden: "Not allowed" },
    ru: { hookAlert: "Проблема в системе билетов", unsentAlert: "Билетов, не отправленных по email: {0}. Откройте «Поиск» и нажмите «Отправить снова»", newSales: "Новые проданные билеты: {0}", newSale1: "Продан новый билет: {0}", del: "Удалить выбранные", confirmDel: "Удалить навсегда билетов: {0}?\n\n{1}\n\nЭто действие нельзя отменить.", delEntered: "Внимание: хотя бы один билет уже отмечен на входе.", deleted: "Удалено: {0}", select: "Выбрать", cCode: "Код", cName: "Имя", cEmail: "Email", cStatus: "Статус", cCreated: "Создан", cSent: "Письмо отправлено", cEntry: "Вход", cRef: "Реферал", cAmount: "Сумма €", cActions: "Действия", iRef: "Партнёр / реферал (необязательно, напр. svetlana)", iAmount: "Общая сумма оплаты в евро (необязательно)", refcsv: "Сводка по рефералам", issue: "Выдать", issueTitle: "Выдать билеты", iName: "Имя покупателя", iEmail: "Email", iNames: "Имена на билетах (по одному в строке, необязательно)", iSend: "Отправить письмо сразу", iGo: "Создать билеты", iCreated: "Создано билетов: {0}.", iSentOk: "Письмо отправлено", iSentNo: "Письмо НЕ отправлено: «Скачать» или «Отправить снова» в поиске", iDl: "Скачать", e_bad_input: "Неверные данные", title: "Контроль входа", password: "Пароль сотрудника", enter: "Войти", search: "Поиск", logout: "Выйти", hint: "Наведите камеру на QR-код билета", next: "Далее", back: "← Сканер", export: "Скачать список CSV", searchph: "Поиск: имя, email, код или реферал",
      entered: "Вошли", valid: "✔ ДЕЙСТВИТЕЛЕН", used: "УЖЕ ИСПОЛЬЗОВАН", cancelled: "АННУЛИРОВАН", invalid: "НЕДЕЙСТВИТЕЛЕН", error: "ОШИБКА", nonet: "НЕТ СЕТИ", ticketOf: "билет {0} из {1}",
      usedAt: "Вход уже отмечен: {0}", cancelledD: "Билет возвращён/аннулирован", invalidD: "Код не распознан", retry: "Повторите", checkNet: "Проверьте соединение и повторите",
      nocam: "Камера недоступна: разрешите доступ к камере или используйте «Поиск».", offline: "Нет соединения",
      tagValid: "действителен", tagCancelled: "аннулирован", tagIn: "вошёл", entry: "Вход", resend: "Отправить снова", confirmResend: "Отправить билеты снова на {0}?", sent: "Письмо отправлено",
      e_bad_password: "Неверный пароль", e_too_many: "Слишком много попыток, повторите через несколько минут", e_login_required: "Требуется вход", e_not_found: "Билет не найден", e_server_error: "Ошибка сервера", e_bad_action: "Неизвестное действие", e_forbidden: "Запрещено" }
  };
  var lang = "it";
  try { lang = localStorage.getItem("lf-scan-lang") || ""; } catch (e) {}
  if (!STR[lang]) { var nl = (navigator.language || "it").slice(0, 2).toLowerCase(); lang = STR[nl] ? nl : "it"; }
  function t(k) {
    var s = (STR[lang] && STR[lang][k]) || STR.it[k] || k, a = arguments;
    return s.replace(/\{(\d)\}/g, function (m, i) { return a[+i + 1]; });
  }
  function err(j) { return j && j.error ? t("e_" + j.error) : t("error"); }
  function applyLang() {
    document.documentElement.lang = lang;
    Array.prototype.forEach.call(document.querySelectorAll("[data-i18n]"), function (el) { el.textContent = t(el.getAttribute("data-i18n")); });
    Array.prototype.forEach.call(document.querySelectorAll("[data-i18n-ph]"), function (el) { el.placeholder = t(el.getAttribute("data-i18n-ph")); });
    $("lang").value = lang; $("lang2").value = lang; $("lang3").value = lang; $("lang4").value = lang;
    document.title = t("title");
    refreshStats();
  }
  function setLang(l) { lang = l; try { localStorage.setItem("lf-scan-lang", l); } catch (e) {} applyLang(); if (!search.hidden) { renderTable(); } }
  $("lang").addEventListener("change", function () { setLang(this.value); });
  $("lang2").addEventListener("change", function () { setLang(this.value); });
  $("lang3").addEventListener("change", function () { setLang(this.value); });
  $("lang4").addEventListener("change", function () { setLang(this.value); });

  function api(action, data, method) {
    var opt = { method: method || (data ? "POST" : "GET"), credentials: "same-origin", headers: { "X-Requested-With": "lf-scan" } };
    var url = "api.php?action=" + encodeURIComponent(action);
    if (data && opt.method === "POST") {
      var f = new FormData(); Object.keys(data).forEach(function (k) { f.append(k, data[k]); }); opt.body = f;
    } else if (data) {
      url += "&" + Object.keys(data).map(function (k) { return k + "=" + encodeURIComponent(data[k]); }).join("&");
    }
    return fetch(url, opt).then(function (r) {
      return r.json().then(function (j) { if (r.status === 401 && action !== "login") { show("login"); } j._status = r.status; return j; });
    });
  }

  function show(which) {
    login.hidden = which !== "login"; scanner.hidden = which !== "scanner"; search.hidden = which !== "search"; issue.hidden = which !== "issue";
    if (which !== "login") { setTimeout(pollNew, 800); setTimeout(pollHook, 1200); }
    if (which === "scanner") { startCamera(); refreshStats(); } else { stopCamera(); }
  }

  // ---- login ----
  $("login-form").addEventListener("submit", function (e) {
    e.preventDefault();
    $("login-msg").textContent = "";
    api("login", { password: $("pw").value }).then(function (j) {
      if (j.ok) { $("pw").value = ""; show("scanner"); } else { $("login-msg").textContent = err(j); }
    }).catch(function () { $("login-msg").textContent = t("offline"); });
  });
  $("btn-logout").addEventListener("click", function () { api("logout", {}).then(function () { show("login"); }); });

  // ---- camera e lettura QR ----
  function startCamera() {
    if (stream) { scanning = true; return; }
    navigator.mediaDevices.getUserMedia({ video: { facingMode: { ideal: "environment" }, width: { ideal: 1280 } }, audio: false }).then(function (s) {
      stream = s; video.srcObject = s; return video.play();
    }).then(function () {
      scanning = true;
      if ("BarcodeDetector" in window) { try { detector = new BarcodeDetector({ formats: ["qr_code"] }); } catch (e) { detector = null; } }
      requestAnimationFrame(tick);
    }).catch(function () {
      $("hint").textContent = t("nocam");
    });
  }
  function stopCamera() {
    scanning = false;
    if (stream) { stream.getTracks().forEach(function (t) { t.stop(); }); stream = null; video.srcObject = null; }
  }
  var lastTick = 0;
  function tick(ts) {
    if (!stream) { return; }
    requestAnimationFrame(tick);
    if (!scanning || busy || video.readyState < 2 || ts - lastTick < 120) { return; }
    lastTick = ts;
    if (detector) {
      detector.detect(video).then(function (r) { if (r && r.length) { onCode(r[0].rawValue); } }).catch(function () { detector = null; });
      return;
    }
    var w = video.videoWidth, h = video.videoHeight; if (!w) { return; }
    var scale = Math.min(1, 640 / w);
    canvas.width = Math.round(w * scale); canvas.height = Math.round(h * scale);
    ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
    var img = ctx.getImageData(0, 0, canvas.width, canvas.height);
    var res = window.jsQR && jsQR(img.data, img.width, img.height, { inversionAttempts: "dontInvert" });
    if (res && res.data) { onCode(res.data); }
  }

  function beep(ok) {
    try {
      var A = window.AudioContext || window.webkitAudioContext; if (!A) { return; }
      var a = new A(), o = a.createOscillator(), g = a.createGain();
      o.frequency.value = ok ? 880 : 220; o.connect(g); g.connect(a.destination); g.gain.value = .15;
      o.start(); o.stop(a.currentTime + (ok ? .15 : .45));
    } catch (e) {}
    if (navigator.vibrate) { navigator.vibrate(ok ? 80 : [200, 80, 200]); }
  }

  function onCode(code) {
    code = String(code || "").trim();
    var now = Date.now();
    if (!code || (code === lastCode && now - lastAt < 4000)) { return; }
    lastCode = code; lastAt = now; busy = true;
    checkin(code);
  }

  function showResult(cls, title, name, detail) {
    var r = $("result"); r.className = cls; r.hidden = false;
    $("result-title").textContent = title; $("result-name").textContent = name || ""; $("result-detail").textContent = detail || "";
    beep(cls === "ok");
  }

  function checkin(code) {
    api("checkin", { code: code }).then(function (j) {
      var multi = j.of > 1 ? " · " + t("ticketOf", j.seq, j.of) : "";
      if (j.result === "ok") { showResult("ok", t("valid"), j.name, j.code + multi); }
      else if (j.result === "used") { showResult("used", t("used"), j.name, t("usedAt", j.at) + " · " + j.code); }
      else if (j.result === "cancelled") { showResult("bad", t("cancelled"), j.name, t("cancelledD") + " · " + j.code); }
      else if (j.result === "invalid") { showResult("bad", t("invalid"), "", t("invalidD")); }
      else if (j._status === 401) { busy = false; }
      else { showResult("bad", t("error"), "", err(j)); }
      refreshStats();
    }).catch(function () { showResult("bad", t("nonet"), "", t("checkNet")); });
  }
  $("btn-next").addEventListener("click", function () { $("result").hidden = true; busy = false; lastCode = ""; if (!search.hidden) { return; } });

  function refreshStats() {
    api("stats").then(function (j) { if (j.total !== undefined) { $("stats").textContent = t("entered") + " " + j.inside + " / " + j.total; } }).catch(function () {});
  }

  // ---- elenco biglietti (tabella) con filtro ----
  var allItems = [], hasRef = false, sel = {}, shownNow = [];
  $("btn-list").addEventListener("click", function () { show("search"); loadList(); $("q").focus(); });
  $("btn-back").addEventListener("click", function () { show("scanner"); });
  function loadList() {
    api("list", null, "GET").then(function (j) { allItems = j.items || []; hasRef = !!j.ref; renderTable(); }).catch(function () { $("tbl-count").textContent = t("offline"); });
  }
  $("q").addEventListener("input", renderTable);
  function fmt(d) { return d ? d.slice(8, 10) + "/" + d.slice(5, 7) + "/" + d.slice(0, 4) + " " + d.slice(11, 16) : ""; }
  function renderTable() {
    var q = $("q").value.trim().toLowerCase();
    var cols = ["sel", "cCode", "cName", "cEmail", "cStatus", "cCreated", "cSent", "cEntry"].concat(hasRef ? ["cRef", "cAmount"] : []).concat(["cActions"]);
    var head = $("thead"); head.textContent = "";
    cols.forEach(function (c) {
      var th = document.createElement("th");
      if (c === "sel") {
        var all = document.createElement("input"); all.type = "checkbox"; all.title = t("select");
        all.addEventListener("change", function () { shownNow.forEach(function (it) { if (all.checked) { sel[it.code] = true; } else { delete sel[it.code]; } }); renderTable(); });
        th.appendChild(all);
      } else { th.textContent = t(c); }
      head.appendChild(th);
    });
    var body = $("tbody"); body.textContent = "";
    var shown = allItems.filter(function (it) {
      return !q || [it.code, it.holder_name, it.email, it.referrer].join(" ").toLowerCase().indexOf(q) !== -1;
    });
    shownNow = shown;
    shown.forEach(function (it) {
      var tr = document.createElement("tr");
      if (it.status !== "valid") { tr.className = "x"; }
      function td(txt) { var c = document.createElement("td"); c.textContent = txt == null ? "" : txt; tr.appendChild(c); return c; }
      var cb = document.createElement("input"); cb.type = "checkbox"; cb.checked = !!sel[it.code];
      cb.addEventListener("change", function () { if (cb.checked) { sel[it.code] = true; } else { delete sel[it.code]; } updateDel(); });
      td("").appendChild(cb);
      td(it.code); td(it.holder_name); td(it.email);
      td(it.status === "valid" ? t("tagValid") : t("tagCancelled"));
      td(fmt(it.created_at)); td(fmt(it.emailed_at)); td(fmt(it.checked_in_at));
      if (hasRef) { td(it.referrer || ""); td(it.amount_cents != null ? (it.amount_cents / 100).toFixed(2) : ""); }
      var act = td("");
      if (it.status === "valid" && !it.checked_in_at) {
        var bi = document.createElement("button"); bi.type = "button"; bi.textContent = t("entry");
        bi.addEventListener("click", function () { show("scanner"); busy = true; lastCode = it.code; lastAt = Date.now(); checkin(it.code); });
        act.appendChild(bi);
      }
      var br = document.createElement("button"); br.type = "button"; br.className = "ghost"; br.textContent = t("resend");
      br.addEventListener("click", function () {
        if (!confirm(t("confirmResend", it.email))) { return; }
        api("resend", { code: it.code }).then(function (j) { alert(j.ok ? t("sent") : err(j)); loadList(); });
      });
      act.appendChild(br);
      body.appendChild(tr);
    });
    $("tbl-count").textContent = shown.length + " / " + allItems.length;
    updateDel();
  }
  function updateDel() {
    var n = Object.keys(sel).length, b = $("btn-del");
    b.disabled = n === 0; b.textContent = t("del") + (n ? " (" + n + ")" : "");
  }
  $("btn-del").addEventListener("click", function () {
    var codes = Object.keys(sel); if (!codes.length) { return; }
    var rows = allItems.filter(function (it) { return sel[it.code]; });
    var list = rows.slice(0, 15).map(function (it) { return "\u2022 " + it.holder_name + " \u2014 " + it.code; }).join("\n") + (rows.length > 15 ? "\n\u2026 +" + (rows.length - 15) : "");
    var warn = rows.some(function (it) { return it.checked_in_at; }) ? "\n\n" + t("delEntered") : "";
    if (!confirm(t("confirmDel", codes.length, list) + warn)) { return; }
    api("delete", { codes: codes.join(",") }).then(function (j) {
      if (j.ok) { sel = {}; alert(t("deleted", j.deleted)); loadList(); refreshStats(); } else { alert(err(j)); }
    }).catch(function () { alert(t("offline")); });
  });

  // ---- emissione manuale ----
  $("btn-issue").addEventListener("click", function () { show("issue"); });
  $("btn-back2").addEventListener("click", function () { show("scanner"); });
  $("issue-form").addEventListener("submit", function (e) {
    e.preventDefault();
    var m = $("issue-msg"), out = $("issue-out"); m.textContent = ""; out.textContent = "";
    var btn = this.querySelector("button[type=submit]"); btn.disabled = true;
    api("issue", { name: $("i-name").value, email: $("i-email").value, qty: $("i-qty").value, names: $("i-names").value, send: $("i-send").checked ? "1" : "0", referrer: $("i-ref").value, amount: $("i-amount").value }).then(function (j) {
      btn.disabled = false;
      if (!j.ok) { m.textContent = err(j); return; }
      m.textContent = t("iCreated", j.tickets.length) + " " + (($("i-send").checked) ? (j.sent ? t("iSentOk") : t("iSentNo")) : "");
      j.tickets.forEach(function (tk) {
        var li = document.createElement("li");
        var who = document.createElement("div"); who.className = "who";
        var b = document.createElement("b"); b.textContent = tk.holder_name; var sm = document.createElement("small"); sm.textContent = tk.code;
        who.appendChild(b); who.appendChild(sm);
        var a = document.createElement("a"); a.className = "ghost"; a.href = "api.php?action=ticket&code=" + encodeURIComponent(tk.code); a.textContent = t("iDl");
        li.appendChild(who); li.appendChild(a); out.appendChild(li);
      });
    }).catch(function () { btn.disabled = false; m.textContent = t("offline"); });
  });

  // ---- avviso nuove vendite (automatiche): controlla ogni 45 secondi mentre la pagina e aperta ----
  var seenKey = "lf-scan-seen", lastMax = 0, alertedMax = 0;
  function getSeen() { try { var v = localStorage.getItem(seenKey); return v === null ? null : parseInt(v, 10); } catch (e) { return null; } }
  function setSeen(n) { try { localStorage.setItem(seenKey, String(n)); } catch (e) {} }
  function pollNew() {
    if (!login.hidden) { return; }
    var s = getSeen();
    api("recent", { since: s === null ? 0 : s }, "GET").then(function (j) {
      if (j.max === undefined) { return; }
      lastMax = j.max;
      if (s === null) { setSeen(j.max); return; }       // primo accesso su questo dispositivo: nessun avviso per il passato
      var n = (j.items || []).length;
      if (!n || j.max === alertedMax) { return; }
      alertedMax = j.max;
      var names = j.items.slice(0, 5).map(function (it) { return it.holder_name; }).join(", ") + (n > 5 ? " +" + (n - 5) : "");
      $("newsale-txt").textContent = (n === 1 ? t("newSale1", names) : t("newSales", n + " (" + names + ")"));
      $("newsale").hidden = false;
      beep(true);
    }).catch(function () {});
  }
  $("newsale-ok").addEventListener("click", function () { $("newsale").hidden = true; if (lastMax) { setSeen(lastMax); } });
  // ---- avviso problemi del webhook / biglietti non inviati ----
  var hookSeenKey = "lf-scan-hook-seen", hookLastTs = "", hookUnsent = 0, hookDismissedUnsent = 0, hookShownKey = "";
  function pollHook() {
    if (!login.hidden) { return; }
    var seen = ""; try { seen = localStorage.getItem(hookSeenKey) || ""; } catch (e) {}
    api("alerts", seen ? { since: seen } : {}, "GET").then(function (j) {
      if (!j.items) { return; }
      var msgs = [];
      if (j.items.length) { hookLastTs = j.items[j.items.length - 1].ts; msgs = j.items.slice(-2).map(function (it) { return it.msg; }); }
      hookUnsent = j.unsent || 0;
      var parts = msgs.map(function (m) { return t("hookAlert") + ": " + m; });
      if (hookUnsent > hookDismissedUnsent) { parts.push(t("unsentAlert", hookUnsent)); }
      if (!parts.length) { $("hookalert").hidden = true; return; }
      var text = parts.join("  |  ");
      $("hookalert-txt").textContent = "\u26A0 " + text;
      $("hookalert").hidden = false;
      if (hookShownKey !== text) { hookShownKey = text; beep(false); }
    }).catch(function () {});
  }
  $("hookalert-ok").addEventListener("click", function () {
    $("hookalert").hidden = true; hookDismissedUnsent = hookUnsent; hookShownKey = "";
    if (hookLastTs) { try { localStorage.setItem(hookSeenKey, hookLastTs); } catch (e) {} }
  });
  setInterval(pollHook, 45000);
  setInterval(pollNew, 45000);

  // ---- avvio ----
  applyLang();
  api("me").then(function (j) { show(j.staff ? "scanner" : "login"); }).catch(function () { show("login"); });
})();
