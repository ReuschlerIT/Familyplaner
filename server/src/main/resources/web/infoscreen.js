/*
 * Familyplaner – Infoscreen im Browser (Windows, Linux, Mac).
 * Meldet sich mit einem Infoscreen-Code wie ein Tablet an und zeigt die Ansicht, die der Server berechnet
 * (GET /api/v1/infoscreen/view). Alle Texte werden als Text eingesetzt (kein HTML aus Einträgen).
 */
(() => {
  "use strict";
  const API = "/api/v1";
  const KEY = "fp-infoscreen";
  const $ = (id) => document.getElementById(id);

  // ---------------- Hilfen ----------------
  function el(tag, cls, text) {
    const e = document.createElement(tag);
    if (cls) e.className = cls;
    if (text !== undefined && text !== null) e.textContent = String(text);
    return e;
  }
  function argb(v, alpha) {
    if (v === null || v === undefined) return null;
    const n = Number(v);
    const a = alpha !== undefined ? alpha : ((n / 0x1000000) & 0xff) / 255;
    return `rgba(${(n >> 16) & 0xff}, ${(n >> 8) & 0xff}, ${n & 0xff}, ${a.toFixed(3)})`;
  }
  function luminance(v) {
    const n = Number(v);
    const c = [(n >> 16) & 0xff, (n >> 8) & 0xff, n & 0xff].map((x) => { x /= 255; return x <= 0.03928 ? x / 12.92 : Math.pow((x + 0.055) / 1.055, 2.4); });
    return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2];
  }
  const ACCENT = {
    GREEN: ["#14866D", "#6FD3B8"], BLUE: ["#2563EB", "#8AB4FF"], INDIGO: ["#5B5BD6", "#A9A9FF"], VIOLET: ["#8B5CF6", "#C4A8FF"],
    PINK: ["#DB2777", "#FF8CC0"], CORAL: ["#E4572E", "#FF9E80"], AMBER: ["#D97706", "#FFC266"], GRAPHITE: ["#374151", "#C9D1DC"],
  };
  const RADIUS = { ROUND: 28, SOFT: 20, SHARP: 12 };
  function weatherEmoji(code, night) {
    if (code === 0) return night ? "🌙" : "☀️";
    if (code === 1 || code === 2) return night ? "☁️" : "🌤️";
    if (code === 3) return "☁️";
    if (code === 45 || code === 48) return "🌫️";
    if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) return "🌧️";
    if ((code >= 71 && code <= 77) || code === 85 || code === 86) return "❄️";
    if (code >= 95 && code <= 99) return "⛈️";
    return "🌡️";
  }

  // ---------------- Anmeldung ----------------
  let auth = null;
  try { auth = JSON.parse(localStorage.getItem(KEY) || "null"); } catch (_) { auth = null; }
  const saveAuth = (a) => { auth = a; if (a) localStorage.setItem(KEY, JSON.stringify(a)); else localStorage.removeItem(KEY); };

  async function refresh() {
    const r = await fetch(API + "/auth/refresh", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ refreshToken: auth.refreshToken }) });
    if (r.status === 401 || r.status === 403) { saveAuth(null); throw new Error("logged_out"); }
    if (!r.ok) throw new Error("refresh_failed");
    const t = await r.json();
    saveAuth({ ...auth, ...t });
  }
  let refreshing = null;
  async function token() {
    if (!auth) throw new Error("logged_out");
    if (auth.accessExpiresAt - Date.now() < 60_000) {
      refreshing = refreshing || refresh().finally(() => { refreshing = null; });
      await refreshing;
    }
    return auth.accessToken;
  }
  async function api(path, asBlob, method, body) {
    for (let attempt = 0; attempt < 2; attempt++) {
      const headers = { Authorization: "Bearer " + await token() };
      if (body !== undefined) headers["Content-Type"] = "application/json";
      const r = await fetch(API + path, { method: method || "GET", headers, body: body !== undefined ? JSON.stringify(body) : undefined });
      if (r.status === 401 && attempt === 0) { auth.accessExpiresAt = 0; continue; }
      if (r.status === 401) { saveAuth(null); throw new Error("logged_out"); }
      if (!r.ok) {
        let msg = "Fehler " + r.status;
        try { msg = (await r.json()).message || msg; } catch (_) { /* leer */ }
        throw new Error(msg);
      }
      if (r.status === 204) return null;
      return asBlob ? r.blob() : r.json();
    }
  }

  $("setup-form").addEventListener("submit", async (ev) => {
    ev.preventDefault();
    const err = $("setup-error");
    err.textContent = "";
    const code = $("code").value.trim().toUpperCase().replace(/[^A-Z0-9]/g, "");
    const deviceName = ($("device").value.trim() || "Browser").slice(0, 60);
    try {
      const r = await fetch(API + "/auth/join", { method: "POST", headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ code, name: "", color: "#607D8B", deviceName }) });
      const body = await r.json().catch(() => ({}));
      if (!r.ok) { err.textContent = body.message || "Verbinden fehlgeschlagen."; return; }
      if (body.status !== "APPROVED" || !body.tokens) { err.textContent = "Der Code gehört nicht zu einem Infoscreen."; return; }
      saveAuth(body.tokens);
      start();
    } catch (e) {
      err.textContent = "Server nicht erreichbar.";
    }
  });
  $("btn-logout").addEventListener("click", () => {
    if (!confirm("Diesen Browser vom Infoscreen abmelden?")) return;
    saveAuth(null);
    location.reload();
  });
  $("btn-full").addEventListener("click", () => {
    if (document.fullscreenElement) document.exitFullscreen(); else document.documentElement.requestFullscreen().catch(() => {});
  });
  let mouseTimer = null;
  document.addEventListener("mousemove", () => {
    document.body.classList.add("mouse");
    clearTimeout(mouseTimer);
    mouseTimer = setTimeout(() => document.body.classList.remove("mouse"), 3000);
  });

  // ---------------- Bilder (mit Anmeldung geladen) ----------------
  const images = new Map();
  function mediaUrl(id, thumb) {
    const key = id + (thumb ? ":t" : "");
    if (!images.has(key)) {
      images.set(key, api("/media/" + encodeURIComponent(id) + (thumb ? "?size=thumb" : ""), true).then((b) => URL.createObjectURL(b)).catch(() => null));
    }
    return images.get(key);
  }
  function setImg(img, id, thumb) {
    mediaUrl(id, thumb).then((u) => { if (u) img.src = u; else img.remove(); });
    return img;
  }

  // ---------------- Anzeige ----------------
  let view = null;
  let members = new Map();

  function avatar(m, images, big) {
    const a = el("span", "avatar" + (big ? " big" : ""));
    if (!m) { a.textContent = "?"; a.style.backgroundColor = "#9CA3AF"; return a; }
    a.style.setProperty("--ring", m.color);
    // Nur die Farbe setzen: „background“ (Kurzform) würde background-size: cover aus dem CSS aufheben,
    // dann zeigt der Kreis nur eine vergrößerte Ecke des Fotos (verschwommen).
    a.style.backgroundColor = m.color;
    a.textContent = (m.name || "?").charAt(0).toUpperCase();
    a.title = m.name;
    if (images && m.avatarMediaId) {
      mediaUrl(m.avatarMediaId, true).then((u) => { if (u) { a.textContent = ""; a.style.backgroundImage = `url("${u}")`; a.style.backgroundSize = "cover"; a.style.backgroundPosition = "center"; } });
    }
    return a;
  }

  function fmt(ms, opts) {
    return new Intl.DateTimeFormat("de-DE", { timeZone: view.timezone, ...opts }).format(new Date(ms));
  }

  function applyTheme() {
    const c = view.config;
    const hour = Number(fmt(Date.now(), { hour: "2-digit", hourCycle: "h23" }));
    const night = c.nightFrom >= 0 && c.nightTo >= 0 && (c.nightFrom <= c.nightTo ? hour >= c.nightFrom && hour < c.nightTo : hour >= c.nightFrom || hour < c.nightTo);
    // Wetter-Hintergrund und „Wetter-Blau“: immer helle Schrift und dunkle Karten
    const dark = c.theme === "DARK" || c.theme === "SKY" || c.background === "WEATHER" || (c.theme === "NIGHT" && night) ||
      (c.background === "COLOR" && luminance(c.bgColor) < 0.4) || (c.background === "GRADIENT" && (luminance(c.bgColor) + luminance(c.bgColor2)) / 2 < 0.4);
    const root = document.documentElement.style;
    const acc = ACCENT[c.accent] || ACCENT.GREEN;
    root.setProperty("--accent", dark ? acc[1] : acc[0]);
    root.setProperty("--fg", dark ? "#ffffff" : "#111827");
    root.setProperty("--muted", dark ? "rgba(255,255,255,.72)" : "rgba(17,24,39,.68)");
    root.setProperty("--radius", (RADIUS[c.corners] || 28) + "px");
    root.setProperty("--scale", String(c.textScale || 1.2));
    root.setProperty("--cols", String(Math.min(6, Math.max(1, c.columns || 3))));
    root.setProperty("--row", (c.rowHeight || 200) + "px");
    const baseCard = c.theme === "SKY" ? 0xFF12224A : dark ? 0xFF181C21 : 0xFFFFFFFF;
    const card = c.cardColor !== null && c.cardColor !== undefined ? c.cardColor : baseCard;
    root.setProperty("--card", argb(card, c.cardAlpha ?? 0.92));
    const cardDark = luminance(card) < 0.45;
    root.setProperty("--card-fg", cardDark ? "#ffffff" : "#1b1b1b");
    root.setProperty("--card-muted", cardDark ? "rgba(255,255,255,.72)" : "rgba(27,27,27,.68)");
    const header = c.headerColor !== null && c.headerColor !== undefined ? argb(c.headerColor, 1) : (dark ? "#ffffff" : "#111827");
    root.setProperty("--header-fg", header);
    root.setProperty("--header-shadow", (c.headerColor !== null && c.headerColor !== undefined ? luminance(c.headerColor) > 0.5 : dark) ? "rgba(0,0,0,.45)" : "rgba(255,255,255,.45)");

    const bg = $("bg");
    bg.style.backgroundImage = "";
    let base = dark ? "#111418" : "#ffffff";
    let dim = 0;
    if (c.theme === "SKY" && c.background === "NONE") bg.style.background = "linear-gradient(180deg, #0B1630, #1B2F6B, #0E1C3F)";
    else if (c.background === "COLOR") bg.style.background = argb(c.bgColor, 1);
    else if (c.background === "GRADIENT") bg.style.background = `linear-gradient(180deg, ${argb(c.bgColor, 1)}, ${argb(c.bgColor2, 1)})`;
    else if (c.background === "WEATHER") { bg.style.background = skyGradient(); dim = Math.max(c.bgDim || 0, 0.25); }
    else if (c.background === "IMAGE" && c.bgImageMediaId) {
      bg.style.background = base;
      mediaUrl(c.bgImageMediaId, false).then((u) => { if (u) bg.style.backgroundImage = `url("${u}")`; });
      dim = c.bgDim || 0;
    } else bg.style.background = c.theme === "SKY" ? "linear-gradient(180deg, #0B1630, #1B2F6B, #0E1C3F)" : base;
    if (c.background === "COLOR" && dark && luminance(c.bgColor) >= 0.4) dim = 0.7;
    const d = $("dim");
    d.style.background = dim > 0 ? (dark ? `rgba(17,20,24,${dim})` : `rgba(255,255,255,${dim})`) : "transparent";
    if (!c.motionEntity && night && c.nightDim > 0) d.style.background = `rgba(0,0,0,${Math.max(dim, c.nightDim)})`;
    applyMotion(night);
  }

  // ---------------- Bewegungsmelder (Home Assistant) ----------------
  // Ohne Bewegung seit motionMinutes: fast schwarz. Bewegung, ein Tipp oder die Maus wecken den Bildschirm.
  let lastMotion = Date.now(), motionTimer = null;
  function isDark(night) {
    const c = view.config;
    if (!c.motionEntity) return false;
    if (c.motionMode !== "ALWAYS" && !night) return false;
    return Date.now() - lastMotion > (c.motionMinutes || 5) * 60_000;
  }
  function currentNight() {
    const c = view.config;
    const hour = Number(fmt(Date.now(), { hour: "2-digit", hourCycle: "h23" }));
    return c.nightFrom >= 0 && c.nightTo >= 0 && (c.nightFrom <= c.nightTo ? hour >= c.nightFrom && hour < c.nightTo : hour >= c.nightFrom || hour < c.nightTo);
  }
  // 0.19.7: Display aus – Befehl der Eltern oder feste Zeiten. Die Webseite kann den Bildschirm nicht ausschalten, sie wird ganz schwarz.
  let peekUntil = 0;
  function screenOff() {
    const c = view.config, now = Date.now();
    if (now < peekUntil) return false;
    const from = c.screenOffFrom ?? -1, to = c.screenOffTo ?? -1, times = from >= 0 && to >= 0 && from !== to;
    const [h, m] = fmt(now, { hour: "2-digit", minute: "2-digit", hourCycle: "h23" }).split(":").map(Number);
    const t = h * 60 + m;
    const manual = view.screenOff;
    if (manual !== null && manual !== undefined) {
      // Ein Befehl gilt bis zum nächsten Wechsel der festen Zeiten
      const since = times ? Math.min((t - from + 1440) % 1440, (t - to + 1440) % 1440) : Infinity;
      if (now - (view.screenOffAt || 0) <= since * 60_000 + now % 60_000) return manual;
    }
    if (!times) return false;
    return from < to ? t >= from && t < to : t >= from || t < to;
  }
  function applyMotion(night) {
    const s = $("sleep");
    if (!s || !view) return;
    const off = screenOff();
    s.style.background = off ? "#000" : "";
    s.hidden = !off && !isDark(night === undefined ? currentNight() : night);
  }
  function wake() {
    lastMotion = Date.now();
    if (view && screenOff()) { peekUntil = Date.now() + 120_000; setTimeout(() => applyMotion(), 120_500); }
    applyMotion();
  }
  async function pollMotion() {
    if (!view || !view.config.motionEntity) return;
    try {
      const m = await api("/infoscreen/motion");
      if (m.configured) {
        const t = m.motion ? Date.now() : m.lastChangedAt;
        if (t && t > lastMotion) lastMotion = t;
      }
    } catch (_) { /* nächster Versuch */ }
    applyMotion();
  }
  function startMotion() {
    if (motionTimer) return;
    motionTimer = setInterval(pollMotion, 3000);
    ["pointerdown", "keydown"].forEach((e) => document.addEventListener(e, wake, { passive: true }));
  }

  function skyGradient() {
    const w = view.weather;
    const hour = Number(fmt(Date.now(), { hour: "2-digit", hourCycle: "h23" }));
    const night = hour < 7 || hour >= 18;
    const code = w ? w.currentCode : 1;
    if (night) return "linear-gradient(180deg, #050a1f, #142046 60%, #22305c)";
    if (code >= 95) return "linear-gradient(180deg, #2b2f3a, #4a4f5c)";
    if (code >= 51) return "linear-gradient(180deg, #4b5563, #7b8794)";
    if (code === 3 || code === 45 || code === 48) return "linear-gradient(180deg, #8d99a6, #c3ccd6)";
    return "linear-gradient(180deg, #3b82f6, #93c5fd 70%, #dbeafe)";
  }

  function renderHeader() {
    const h = $("header");
    h.hidden = !view.showClock;
    if (!view.showClock) return;
    const c = view.config;
    h.className = c.dateCentered ? "centered" : "";
    h.replaceChildren();
    const now = Date.now();
    h.append(el("div", "clock", fmt(now, c.showSeconds ? { hour: "2-digit", minute: "2-digit", second: "2-digit" } : { hour: "2-digit", minute: "2-digit" })));
    const date = el("div", "date");
    date.append(el("div", "day", fmt(now, { weekday: "long" })), el("div", "full", fmt(now, { day: "numeric", month: "long", year: "numeric" })));
    h.append(date);
    if (view.title) h.append(el("div", "title", view.title));
  }

  function card(key, title) {
    const o = (view.config.cards || {})[key] || {};
    const c = el("article", "card");
    c.dataset.key = key;
    const cols = Math.min(6, Math.max(1, view.config.columns || 3));
    c.style.gridColumn = "span " + Math.min(cols, Math.max(1, o.width || 1));
    c.dataset.height = String(o.height || (key === "map" ? 2 : 0));
    if (o.height > 0 || key === "map") c.style.gridRow = "span " + (o.height || 2);
    c.append(el("h2", null, title));
    const body = el("div", "body");
    c.append(body);
    return { c, body, images: o.images !== false };
  }
  const muted = (t) => el("div", "muted", t);
  function toast(t) {
    const x = $("toast");
    x.textContent = t;
    x.classList.add("show");
    clearTimeout(toast.timer);
    toast.timer = setTimeout(() => x.classList.remove("show"), 3500);
  }
  async function act(path, body, ok) {
    try {
      await api(path, false, "POST", body);
      toast(ok);
      clearTimeout(reloadTimer);
      reloadTimer = setTimeout(load, 300);
    } catch (e) {
      if (e.message === "logged_out") { showSetup(); return; }
      toast("⚠ " + e.message);
    }
  }
  function checkbox(onCheck) {
    const b = el("button", "check");
    b.type = "button";
    b.title = "Abhaken";
    b.addEventListener("click", () => { b.classList.add("done"); b.disabled = true; onCheck(); });
    return b;
  }

  function eventRow(e, showDay, images) {
    const r = el("div", "row");
    const when = e.allDay ? (showDay ? fmt(e.start, { weekday: "short", day: "numeric", month: "numeric" }) + " ganztags" : "ganztags")
      : (showDay ? fmt(e.start, { weekday: "short", day: "numeric", month: "numeric" }) + " " : "") + fmt(e.start, { hour: "2-digit", minute: "2-digit" });
    r.append(el("span", "when" + (showDay ? " wide" : ""), when));
    const t = el("span", "grow ellipsis", e.title);
    if (e.location) t.title = e.location;
    r.append(t);
    if (e.memberIds.length) {
      const av = el("span", "avatars");
      e.memberIds.slice(0, 4).forEach((id) => av.append(avatar(members.get(id), images)));
      r.append(av);
    }
    return r;
  }

  const builders = {
    weather(k) {
      const w = view.weather;
      const { c, body } = card(k, "Wetter" + (w ? " · " + w.placeName : ""));
      if (!w) { body.append(muted("Noch keine Wetterdaten.")); return c; }
      const hour = Number(fmt(Date.now(), { hour: "2-digit", hourCycle: "h23" }));
      const now = el("div", "weather-now");
      now.append(el("span", "icon", weatherEmoji(w.currentCode, hour < 7 || hour >= 18)), el("span", "temp", Math.round(w.currentTemp) + "°"), el("span", null, w.description));
      body.append(now, el("div", "muted", w.tip));
      const days = Math.max(0, view.config.forecastDays ?? 4);
      if (days > 0 && w.days.length > 1) {
        const f = el("div", "forecast");
        w.days.slice(1, days + 1).forEach((d) => {
          const x = el("div");
          x.append(el("div", "small", fmt(new Date(d.date + "T12:00:00").getTime(), { weekday: "short" })), el("div", "icon", weatherEmoji(d.code, false)),
            el("div", "small", Math.round(d.maxTemp) + "° / " + Math.round(d.minTemp) + "°"));
          f.append(x);
        });
        body.append(f);
      }
      return c;
    },
    today(k) {
      const { c, body, images } = card(k, "Termine heute");
      if (!view.today.length) body.append(muted("Heute stehen keine Termine an."));
      view.today.forEach((e) => body.append(eventRow(e, false, images)));
      return c;
    },
    week(k) {
      const { c, body, images } = card(k, "Nächste 7 Tage");
      if (!view.week.length) body.append(muted("Keine Termine in den nächsten Tagen."));
      view.week.forEach((e) => body.append(eventRow(e, true, images)));
      return c;
    },
    tasks(k) {
      const { c, body, images } = card(k, "Offene Aufgaben");
      if (!view.tasks.length) body.append(muted("Alles erledigt 🎉"));
      view.tasks.forEach((t) => {
        const r = el("div", "row");
        if (view.canCheckTasks) r.append(checkbox(() => act("/infoscreen/tasks/" + encodeURIComponent(t.id) + "/check", undefined, "Erledigt ✓ „" + t.title + "“")));
        r.append(avatar(members.get(t.assigneeId), images), el("span", "grow ellipsis", t.title));
        if (t.dueAt) r.append(el("span", t.dueAt < Date.now() ? "overdue" : "muted", fmt(t.dueAt, { day: "numeric", month: "numeric" }) + "."));
        body.append(r);
      });
      return c;
    },
    meals(k) {
      const { c, body, images } = card(k, "Essensplan");
      view.meals.forEach((d) => {
        body.append(el("div", "label", d.label));
        if (!d.meals.length) body.append(muted("Noch nichts geplant."));
        d.meals.forEach((m) => {
          const r = el("div", "row meal");
          if (images && m.imageMediaId) r.append(setImg(el("img"), m.imageMediaId, true));
          else r.append(el("span", "emoji", m.emoji || "🍽"));
          const t = el("div", "grow");
          t.append(el("div", "small", m.slot), el("div", "ellipsis", m.title));
          r.append(t);
          body.append(r);
        });
      });
      return c;
    },
    shopping(k) {
      const { c, body } = card(k, "Einkaufsliste");
      const max = view.config.maxItems || 10;
      if (!view.shopping.length) body.append(muted("Nichts zu besorgen."));
      const edit = view.canEditShopping;
      view.shopping.slice(0, max).forEach((s) => {
        const r = el("div", "row");
        if (edit) r.append(checkbox(() => act("/infoscreen/shopping/" + encodeURIComponent(s.id) + "/check", undefined, "Abgehakt ✓ „" + s.name + "“")));
        r.append(el("span", "grow", (edit ? "" : "• ") + s.name + (s.quantity ? " (" + s.quantity + ")" : "") + (s.list ? " · " + s.list : "")));
        body.append(r);
      });
      if (view.shopping.length > max) body.append(muted("… und " + (view.shopping.length - max) + " weitere"));
      if (edit) {
        const b = el("button", "tonal", "＋ Etwas fehlt");
        b.type = "button";
        b.addEventListener("click", () => { $("add-name").value = ""; $("add-dialog").showModal(); $("add-name").focus(); });
        body.append(b);
      }
      return c;
    },
    members(k) {
      const { c, body, images } = card(k, view.config.forMemberId ? "Wo bin ich?" : "Wer ist wo");
      if (!view.whereIs.length) body.append(muted("Keine Familienmitglieder."));
      view.whereIs.forEach((w) => {
        const m = members.get(w.memberId);
        const r = el("div", "row");
        r.append(avatar(m, images, true), el("strong", "grow ellipsis", m ? m.name : "?"), el("span", null, w.text ? (w.emoji + " " + w.text) : "–"));
        body.append(r);
      });
      return c;
    },
    pins(k) {
      const { c, body, images } = card(k, "Pinnwand");
      if (!view.pins.length) body.append(muted("Keine Notizen."));
      view.pins.forEach((p) => {
        const x = el("div", "pin");
        if (p.text) x.append(el("div", null, (p.pinned ? "📌 " : "• ") + p.text));
        if (images && p.mediaId) x.append(setImg(el("img"), p.mediaId, false));
        body.append(x);
      });
      return c;
    },
    timetable(k) {
      const { c, body, images } = card(k, "Stundenplan heute");
      if (!view.timetable.length) body.append(muted("Heute keine Schule."));
      view.timetable.forEach((t) => {
        if (!view.config.forMemberId) {
          const m = members.get(t.memberId);
          const r = el("div", "row label");
          r.append(avatar(m, images), el("span", null, m ? m.name : ""));
          body.append(r);
        }
        t.lessons.forEach((l) => {
          const x = el("div", "lesson" + (l.cancelled ? " cancelled" : ""));
          const n = el("div", "num");
          n.append(el("div", null, l.period + "."), el("div", "small", l.from || ""));
          const s = el("div", "grow");
          s.append(el("div", "subj", l.subject));
          if (l.meta) s.append(el("div", "small", l.meta));
          x.append(n, s);
          body.append(x);
        });
      });
      return c;
    },
    map(k) {
      const { c, body, images } = card(k, "Wo ist wer?");
      body.style.display = "flex";
      body.style.overflow = "hidden";
      const box = el("div", "map");
      body.append(box);
      if (!view.locations.length) box.append(el("div", "map-note", "Noch keine Standorte geteilt."));
      requestAnimationFrame(() => {
        if (view.mapStyle && window.WebGLRenderingContext) modernMap(box, images).catch(() => { box.replaceChildren(); drawMap(box, images); });
        else drawMap(box, images);
      });
      return c;
    },
    dayplan(k) {
      const { c, body, images } = card(k, "Tagesablauf");
      const plans = view.dayPlans || [];
      const o = (view.config.cards || {})[k] || {};
      if (!plans.length) { body.append(muted("Heute kein Tagesablauf.")); return c; }
      plans.slice(0, 3).forEach((p) => {
        const h = el("div", "row label");
        if (!view.config.forMemberId) h.append(avatar(members.get(p.memberId), images));
        h.append(el("span", "grow strong", p.emoji + " " + p.title));
        if (p.complete) h.append(el("span", "icon", "🎉"));
        body.append(h);
        const wrap = el("div", "steps");
        p.steps.forEach((s) => {
          const b = el("button", "step" + (s.done ? " done" : ""));
          b.type = "button";
          b.append(el("span", "big", s.done ? "✅" : s.emoji), el("span", "small", s.text));
          if (view.canCheckDayPlans && o.interact) {
            b.addEventListener("click", () => {
              b.disabled = true;
              b.classList.toggle("done");
              act("/infoscreen/dayplan/" + encodeURIComponent(p.id) + "/" + encodeURIComponent(s.id), undefined, s.done ? "Wieder offen" : "Geschafft! ✓");
            });
          } else b.disabled = true;
          wrap.append(b);
        });
        body.append(wrap);
      });
      return c;
    },
    calls(k) {
      const { c, body, images } = card(k, "Anrufen");
      if (!view.callTargets.length) { body.append(muted("Niemand zum Anrufen.")); return c; }
      const wrap = el("div", "chips");
      view.callTargets.forEach((id) => {
        const m = members.get(id);
        if (!m) return;
        const b = el("button", "chip");
        b.type = "button";
        b.append(avatar(m, images, true), el("span", null, m.name), el("span", "icon", "📞"));
        b.addEventListener("click", () => startCall(m));
        wrap.append(b);
      });
      body.append(wrap);
      return c;
    },
  };
  // Bereichs-Kacheln („app:WASTE“ …): Inhalt kommt fertig vom Server (gleich wie am Tablet)
  function appCard(k) {
    const a = (view.appCards || []).find((x) => "app:" + x.module === k);
    if (!a) return null;
    const { c, body, images } = card(k, a.icon + " " + a.title);
    const o = (view.config.cards || {})[k] || {};
    if (!a.lines.length) { body.append(muted(a.empty || "Nichts anzuzeigen.")); return c; }
    if (a.module === "GALLERY") {
      const wrap = el("div", "thumbs");
      a.lines.forEach((l) => { if (!l.mediaId) return; const img = el("img", "thumb"); img.alt = ""; setImg(img, l.mediaId, true); wrap.append(img); });
      body.append(wrap);
      return c;
    }
    a.lines.forEach((l) => {
      const r = el("div", "row");
      if (l.color != null) {
        const NS = "http://www.w3.org/2000/svg";
        const svg = document.createElementNS(NS, "svg");
        svg.setAttribute("viewBox", "0 0 24 24");
        svg.setAttribute("class", "bin");
        const p = document.createElementNS(NS, "path");
        p.setAttribute("d", "M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14V4z");
        p.setAttribute("fill", "#" + (Number(l.color) % 0x1000000).toString(16).padStart(6, "0"));
        svg.append(p);
        r.append(svg);
      } else if (l.mediaId && images) {
        const img = el("img", "thumb small"); img.alt = ""; setImg(img, l.mediaId, true); r.append(img);
      } else r.append(el("span", "icon", l.icon));
      const t = el("div", "grow");
      if (l.text) t.append(el("div", (l.highlight ? "strong " : "") + "ellipsis", l.text));
      if (l.detail) t.append(el("div", "muted small", l.detail));
      r.append(t);
      if (l.id && l.id.startsWith("scene:")) {
        if (o.interact) {
          const b = el("button", "tonal", "Start");
          b.type = "button";
          b.addEventListener("click", () => { b.disabled = true; act("/smarthome/scenes/" + encodeURIComponent(l.id.slice(6)) + "/run", undefined, (l.text || "Szene") + " gestartet ✓"); });
          r.append(b);
        }
      } else if (l.id && l.on != null) {
        if (l.canSwitch && o.interact) {
          const b = el("button", "tonal", l.on ? "Ausschalten" : "Einschalten");
          b.type = "button";
          b.addEventListener("click", () => { b.disabled = true; act("/smarthome/" + encodeURIComponent(l.id) + "/" + (l.on ? "off" : "on"), undefined, (l.text || "Gerät") + (l.on ? " aus" : " an") + " ✓"); });
          r.append(b);
        } else r.append(el("span", "muted", l.on ? "an" : "aus"));
      }
      body.append(r);
    });
    return c;
  }

  // ---------------- Karte wie in der App (MapLibre) ----------------
  let maplibreLoading = null;
  let activeMap = null;
  function loadMaplibre() {
    if (window.maplibregl) return Promise.resolve(window.maplibregl);
    if (!maplibreLoading) {
      maplibreLoading = new Promise((resolve, reject) => {
        const css = document.createElement("link");
        css.rel = "stylesheet";
        css.href = "/infoscreen/maplibre.css";
        document.head.append(css);
        const s = document.createElement("script");
        s.src = "/infoscreen/maplibre.js";
        s.onload = () => { window.maplibregl.setWorkerUrl("/infoscreen/maplibre-worker.js"); resolve(window.maplibregl); };
        s.onerror = () => { maplibreLoading = null; reject(new Error("map")); };
        document.head.append(s);
      });
    }
    return maplibreLoading;
  }
  async function modernMap(box, images) {
    const gl = await loadMaplibre();
    const map = new gl.Map({ container: box, style: view.mapStyle, attributionControl: { compact: true }, interactive: true,
      center: view.home ? [view.home.lon, view.home.lat] : [10.4, 51.1], zoom: view.home ? 13 : 5.5 });
    map.on("error", () => {});
    activeMap = map;
    const L = view.locations;
    L.forEach((l) => {
      const m = members.get(l.memberId);
      const pin = el("div", "pin-marker");
      const a = avatar(m, images, true);
      pin.append(a, el("span", "pin-name", m ? m.name : "?"));
      pin.title = (m ? m.name : "?") + " · " + fmt(l.at, { hour: "2-digit", minute: "2-digit" });
      new gl.Marker({ element: pin, anchor: "bottom" }).setLngLat([l.lon, l.lat]).addTo(map);
    });
    if (L.length >= 2) {
      const b = new gl.LngLatBounds();
      L.forEach((l) => b.extend([l.lon, l.lat]));
      map.fitBounds(b, { padding: 80, maxZoom: 16, animate: false });
    } else if (L.length === 1) map.jumpTo({ center: [L[0].lon, L[0].lat], zoom: 14 });
  }

  // Einfache Karte aus Kartenbildern (wie auf alten Tablets): Ausschnitt passt sich allen Standorten an
  function drawMap(box, images) {
    const W = box.clientWidth, H = box.clientHeight;
    if (!W || !H || !view.mapTiles) return;
    const wx = (lon, z) => (lon + 180) / 360 * 256 * Math.pow(2, z);
    const wy = (lat, z) => { const s = Math.sin(lat * Math.PI / 180); return (0.5 - Math.log((1 + s) / (1 - s)) / (4 * Math.PI)) * 256 * Math.pow(2, z); };
    const L = view.locations.length ? view.locations : (view.home ? [view.home] : []);
    if (!L.length) return;
    let z = 16;
    for (; z > 3; z--) {
      const xs = L.map((l) => wx(l.lon, z)), ys = L.map((l) => wy(l.lat, z));
      if (Math.max(...xs) - Math.min(...xs) < W - 90 && Math.max(...ys) - Math.min(...ys) < H - 90) break;
    }
    const xs = L.map((l) => wx(l.lon, z)), ys = L.map((l) => wy(l.lat, z));
    const cx = (Math.max(...xs) + Math.min(...xs)) / 2, cy = (Math.max(...ys) + Math.min(...ys)) / 2;
    const left = cx - W / 2, top = cy - H / 2;
    const n = Math.pow(2, z);
    for (let tx = Math.floor(left / 256); tx <= Math.floor((left + W) / 256); tx++) {
      for (let ty = Math.floor(top / 256); ty <= Math.floor((top + H) / 256); ty++) {
        if (ty < 0 || ty >= n) continue;
        const img = el("img", "tile");
        img.alt = "";
        img.referrerPolicy = "no-referrer";
        img.src = view.mapTiles.replace("{z}", z).replace("{x}", ((tx % n) + n) % n).replace("{y}", ty);
        img.style.left = (tx * 256 - left) + "px";
        img.style.top = (ty * 256 - top) + "px";
        box.append(img);
      }
    }
    L.forEach((l) => {
      const m = el("div", "marker");
      m.style.left = (wx(l.lon, z) - left) + "px";
      m.style.top = (wy(l.lat, z) - top) + "px";
      const a = avatar(members.get(l.memberId), images);
      a.title = (members.get(l.memberId) || {}).name + " · " + fmt(l.at, { hour: "2-digit", minute: "2-digit" });
      m.append(a);
      box.append(m);
    });
    if (view.mapAttribution) box.append(el("div", "attr", view.mapAttribution));
  }

  function renderGrid() {
    const g = $("grid");
    if (activeMap) { try { activeMap.remove(); } catch (_) { /* leer */ } activeMap = null; }
    const nodes = view.cards.map((k) => (builders[k] ? builders[k](k) : k.startsWith("app:") ? appCard(k) : null)).filter(Boolean);
    g.replaceChildren(...nodes);
    if (!nodes.length) g.append(muted("Für diesen Infoscreen ist noch nichts ausgewählt. Ein Elternteil richtet ihn in der App unter Mehr → Infoscreens ein."));
    fitHeights();
  }

  // Karten mit automatischer Höhe bekommen so viele Zeilen, wie ihr Inhalt braucht (wie am Tablet)
  function fitHeights() {
    const row = view.config.rowHeight || 200, gap = 16;
    document.querySelectorAll("#grid .card").forEach((c) => {
      if (c.dataset.height !== "0" || c.dataset.key === "map") return;
      c.style.gridRow = "span 1";
      const body = c.querySelector(".body");
      const need = c.offsetHeight - body.clientHeight + body.scrollHeight;
      c.style.gridRow = "span " + Math.min(8, Math.max(1, Math.ceil((need + gap) / (row + gap))));
    });
  }
  let lastW = window.innerWidth;
  window.addEventListener("resize", () => { if (view && Math.abs(window.innerWidth - lastW) > 40) { lastW = window.innerWidth; renderGrid(); } else if (view) fitHeights(); });

  // ---------------- „Etwas fehlt“ ----------------
  $("add-cancel").addEventListener("click", () => $("add-dialog").close());
  $("add-form").addEventListener("submit", (ev) => {
    const name = $("add-name").value.trim();
    if (!name) { ev.preventDefault(); return; }
    act("/infoscreen/shopping", { name }, "„" + name + "“ steht auf der Einkaufsliste ✓");
  });

  // ---------------- Anrufe (WebRTC, nur Ton – wie die App) ----------------
  let callState = null;
  const REASONS = { declined: "Anruf abgelehnt.", missed: "Keine Antwort.", busy: "Gerade in einem anderen Gespräch.", cancelled: "Anruf beendet.", hangup: "Gespräch beendet." };
  async function startCall(m) {
    if (callState) return;
    const dlg = $("call-dialog");
    $("call-name").textContent = m.name;
    $("call-avatar").replaceChildren(avatar(m, true, true));
    $("call-state").textContent = "Mikrofon wird freigegeben …";
    $("call-mute").textContent = "🎙️";
    dlg.showModal();
    const st = callState = { id: null, pc: null, stream: null, ended: false, after: 0 };
    try {
      if (!window.isSecureContext || !navigator.mediaDevices || !navigator.mediaDevices.getUserMedia)
        throw new Error("Anrufe gehen im Browser nur über HTTPS (eure Domain).");
      try {
        st.stream = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true }, video: false });
      } catch (_) {
        throw new Error("Kein Mikrofon freigegeben. Bitte im Browser oben links beim Schloss das Mikrofon erlauben.");
      }
      if (st.ended) return;
      $("call-state").textContent = "Verbinde …";
      const start = await api("/calls", false, "POST", { to: m.id });
      st.id = start.callId;
      const pc = st.pc = new RTCPeerConnection({ iceServers: start.iceServers.map((s) => ({ urls: s.urls, username: s.username || undefined, credential: s.credential || undefined })) });
      st.stream.getTracks().forEach((t) => pc.addTrack(t, st.stream));
      pc.ontrack = (e) => { $("call-audio").srcObject = e.streams[0]; };
      pc.onconnectionstatechange = () => {
        if (pc.connectionState === "connected") $("call-state").textContent = "Verbunden";
        if (pc.connectionState === "failed") endCall("Verbindung abgebrochen.", true);
      };
      await pc.setLocalDescription(await pc.createOffer({ offerToReceiveAudio: true }));
      // Wie die App: alle Verbindungswege sammeln, dann das Angebot in einem Stück schicken
      await new Promise((res) => {
        if (pc.iceGatheringState === "complete") return res();
        const t = setTimeout(res, 4000);
        pc.addEventListener("icegatheringstatechange", () => { if (pc.iceGatheringState === "complete") { clearTimeout(t); res(); } });
      });
      if (st.ended) return;
      await api("/calls/" + st.id + "/signal", false, "POST", { type: "offer", sdp: pc.localDescription.sdp });
      $("call-state").textContent = "Klingelt bei " + m.name + " …";
      while (!st.ended) {
        const ev = await api("/calls/" + st.id + "/events?after=" + st.after);
        for (const e of ev.events) {
          st.after = Math.max(st.after, e.seq);
          if (e.type === "answer" && e.sdp && pc.signalingState === "have-local-offer") {
            await pc.setRemoteDescription({ type: "answer", sdp: e.sdp });
            $("call-state").textContent = "Verbunden";
          }
        }
        if (ev.state === "ENDED") { endCall(REASONS[ev.reason] || "Anruf beendet.", false); return; }
      }
    } catch (e) {
      endCall(e.message === "logged_out" ? "Abgemeldet." : e.message, true);
    }
  }
  function endCall(text, signal) {
    const st = callState;
    if (!st || st.ended) return;
    st.ended = true;
    if (signal && st.id) api("/calls/" + st.id + "/signal", false, "POST", { type: "hangup" }).catch(() => {});
    if (st.pc) st.pc.close();
    if (st.stream) st.stream.getTracks().forEach((t) => t.stop());
    $("call-audio").srcObject = null;
    $("call-state").textContent = text || "Anruf beendet.";
    setTimeout(() => { $("call-dialog").close(); if (callState === st) callState = null; }, 2500);
  }
  $("call-hangup").addEventListener("click", () => endCall("Anruf beendet.", true));
  $("call-dialog").addEventListener("cancel", (e) => { e.preventDefault(); endCall("Anruf beendet.", true); });
  $("call-mute").addEventListener("click", () => {
    const st = callState;
    if (!st || !st.stream) return;
    const on = st.stream.getAudioTracks().every((t) => t.enabled);
    st.stream.getAudioTracks().forEach((t) => { t.enabled = !on; });
    $("call-mute").textContent = on ? "🔇" : "🎙️";
  });
  window.addEventListener("beforeunload", () => { if (callState && !callState.ended) endCall("", true); });

  // ---------------- Ablauf ----------------
  function status(t) { $("status").textContent = t || ""; }

  async function load() {
    try {
      const v = await api("/infoscreen/view");
      view = v;
      members = new Map(v.members.map((m) => [m.id, m]));
      document.title = "Infoscreen – " + (v.title || v.familyName);
      applyTheme();
      renderHeader();
      if (!$("add-dialog").open) renderGrid();
      status("");
    } catch (e) {
      if (e.message === "logged_out") { showSetup(); return; }
      status("⚠ " + e.message + " – neuer Versuch gleich");
    }
  }

  // Echtzeit: bei Änderungen in der Familie sofort neu laden
  let ws = null, wsTimer = null, reloadTimer = null;
  async function connect() {
    if (!auth) return;
    try {
      const t = await token();
      ws = new WebSocket((location.protocol === "https:" ? "wss://" : "ws://") + location.host + API + "/ws?token=" + encodeURIComponent(t));
      ws.onmessage = (m) => {
        try {
          const type = JSON.parse(m.data).type;
          if (type === "changed" || type === "notify") { clearTimeout(reloadTimer); reloadTimer = setTimeout(load, 1500); }
        } catch (_) { /* ignorieren */ }
      };
      ws.onclose = () => { clearTimeout(wsTimer); wsTimer = setTimeout(connect, 15_000); };
    } catch (_) {
      clearTimeout(wsTimer);
      wsTimer = setTimeout(connect, 30_000);
    }
  }

  let started = false;
  function start() {
    $("setup").hidden = true;
    $("screen").hidden = false;
    load();
    if (started) return;
    started = true;
    setInterval(() => { if (view) renderHeader(); }, 1000);
    setInterval(() => { if (view) applyTheme(); }, 20_000);
    setInterval(load, 120_000);
    startMotion();
    connect();
  }
  function showSetup() {
    $("screen").hidden = true;
    $("setup").hidden = false;
    $("code").focus();
  }

  if (auth) start(); else showSetup();
})();
