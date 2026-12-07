// Tezgah moderation page. Plain browser JavaScript, no build step and no third-party code.
// Everything from the server goes into the page through textContent, never as HTML.
"use strict";

const API = "/api/v1";
const STORE = "tezgah.admin.tokens";

const REASONS = { SCAM: "Dolandırıcılık", FAKE_LISTING: "Sahte ilan", PROHIBITED_ITEM: "Yasaklı ürün", HARASSMENT: "Taciz", SPAM: "Spam", OTHER: "Diğer" };
const TARGETS = { LISTING: "İlan", USER: "Kullanıcı", MESSAGE: "Mesaj" };
const STATUSES = { ACTIVE: "Yayında", RESERVED: "Rezerve", UNDER_REVIEW: "Gizlendi, incelemede", SOLD: "Satıldı", REMOVED: "Kaldırıldı" };
const TAKEDOWN_REASONS = {
  PERSONAL_RIGHTS: "Kişilik hakkı ihlali", PRIVACY: "Özel hayatın gizliliği", COPYRIGHT: "Telif / marka",
  ILLEGAL_ITEM: "Yasa dışı ürün", FRAUD: "Dolandırıcılık", OTHER: "Diğer",
};
const ACTIONS = {
  case_dismissed: "Şikâyet kapatıldı, sorun yok", case_removed: "İlan kaldırıldı", case_suspended: "Hesap askıya alındı",
  unsuspend: "Askı kaldırıldı", takedown_remove_listing: "Başvuru: ilan kaldırıldı", takedown_handled: "Başvuru: işlem yapıldı",
  takedown_reject: "Başvuru reddedildi",
};

let tokens = JSON.parse(sessionStorage.getItem(STORE) || "null");
let refreshing = null;
let currentTab = "reports";

// ---------- Small helpers ----------

function el(tag, props, ...children) {
  const node = document.createElement(tag);
  for (const [key, value] of Object.entries(props || {})) {
    if (value === undefined || value === null || value === false) continue;
    if (key === "class") node.className = value;
    else if (key.startsWith("on")) node.addEventListener(key.slice(2), value);
    else node.setAttribute(key, value === true ? "" : value);
  }
  for (const child of children.flat()) {
    if (child === null || child === undefined || child === false) continue;
    node.append(child instanceof Node ? child : document.createTextNode(String(child)));
  }
  return node;
}

const $ = (id) => document.getElementById(id);
const price = (kurus) => (kurus / 100).toLocaleString("tr-TR", { style: "currency", currency: "TRY", maximumFractionDigits: 0 });
const when = (millis) => new Date(millis).toLocaleString("tr-TR", { dateStyle: "medium", timeStyle: "short" });

function ago(millis) {
  const minutes = Math.max(0, Math.round((Date.now() - millis) / 60000));
  if (minutes < 60) return `${minutes} dk önce`;
  const hours = Math.round(minutes / 60);
  if (hours < 48) return `${hours} sa önce`;
  return `${Math.round(hours / 24)} gün önce`;
}

function toast(text, bad = false) {
  const node = $("toast");
  node.textContent = text;
  node.classList.toggle("bad", bad);
  node.hidden = false;
  clearTimeout(toast.timer);
  toast.timer = setTimeout(() => { node.hidden = true; }, 5000);
}

// ---------- API ----------

class ApiError extends Error {
  constructor(status, code, message) { super(message); this.status = status; this.code = code; }
}

function saveTokens(value) {
  tokens = value;
  if (value) sessionStorage.setItem(STORE, JSON.stringify(value));
  else sessionStorage.removeItem(STORE);
}

function send(method, path, body) {
  const headers = { "X-Device-Name": "Moderasyon paneli" };
  if (body !== undefined) headers["Content-Type"] = "application/json";
  if (tokens) headers.Authorization = `Bearer ${tokens.accessToken}`;
  return fetch(API + path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body), cache: "no-store" });
}

async function refreshTokens() {
  if (!tokens) return false;
  refreshing ??= (async () => {
    try {
      const res = await fetch(`${API}/auth/refresh`, {
        method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ refreshToken: tokens.refreshToken }),
      });
      if (!res.ok) return false;
      saveTokens(await res.json());
      return true;
    } finally {
      refreshing = null;
    }
  })();
  return refreshing;
}

async function api(method, path, body) {
  let res = await send(method, path, body);
  if (res.status === 401 && await refreshTokens()) res = await send(method, path, body);
  if (res.status === 401) {
    showLogin("Oturum sona erdi, yeniden giriş yapın.");
    throw new ApiError(401, "unauthorized", "Oturum sona erdi");
  }
  if (!res.ok) {
    const error = await res.json().catch(() => ({}));
    throw new ApiError(res.status, error.code || "error", error.message || `HTTP ${res.status}`);
  }
  return res.status === 204 ? null : res.json();
}

// ---------- Sign-in ----------

function showLogin(message = "") {
  saveTokens(null);
  $("app").hidden = true;
  $("who").hidden = true;
  $("login").hidden = false;
  $("login-error").textContent = message;
  $("login-email").focus();
}

async function start() {
  try {
    const me = await api("GET", "/admin/me");
    $("who-name").textContent = me.displayName;
    $("who").hidden = false;
    $("login").hidden = true;
    $("app").hidden = false;
    await show(currentTab);
  } catch (e) {
    if (e.status === 403) {
      await send("POST", "/auth/logout").catch(() => {});
      showLogin("Bu hesabın moderatör yetkisi yok.");
    } else if (e.status !== 401) {
      showLogin("Sunucuya ulaşılamadı.");
    }
  }
}

$("login-form").addEventListener("submit", async (event) => {
  event.preventDefault();
  const button = event.submitter;
  button.disabled = true;
  $("login-error").textContent = "";
  try {
    const res = await fetch(`${API}/auth/login`, {
      method: "POST",
      headers: { "Content-Type": "application/json", "X-Device-Name": "Moderasyon paneli" },
      body: JSON.stringify({ email: $("login-email").value, password: $("login-password").value }),
    });
    const body = await res.json().catch(() => ({}));
    if (!res.ok) {
      $("login-error").textContent = res.status === 429 ? "Çok fazla deneme. Bir dakika sonra tekrar deneyin."
        : body.code === "account_suspended" ? "Bu hesap askıya alınmış." : "E-posta veya şifre hatalı.";
      return;
    }
    saveTokens(body.tokens);
    $("login-password").value = "";
    await start();
  } finally {
    button.disabled = false;
  }
});

$("logout").addEventListener("click", async () => {
  await send("POST", "/auth/logout").catch(() => {});
  showLogin();
});

// ---------- Tabs ----------

for (const tab of document.querySelectorAll(".tab")) {
  tab.addEventListener("click", () => show(tab.dataset.tab));
}
$("refresh").addEventListener("click", () => show(currentTab));

async function show(tab) {
  currentTab = tab;
  for (const button of document.querySelectorAll(".tab")) button.setAttribute("aria-selected", String(button.dataset.tab === tab));
  const list = $("list");
  list.replaceChildren(el("p", { class: "empty" }, "Yükleniyor…"));
  try {
    const views = { reports: reportsView, takedowns: takedownsView, suspended: suspendedView, log: logView };
    list.replaceChildren(...await views[tab]());
  } catch (e) {
    if (e.status !== 401) list.replaceChildren(el("p", { class: "empty" }, `Yüklenemedi: ${e.message}`));
  }
}

function setCount(id, n) { $(id).textContent = n > 0 ? String(n) : ""; }

function empty(text) { return [el("p", { class: "empty" }, text)]; }

// ---------- Report queue ----------

async function reportsView() {
  const cases = await api("GET", "/admin/reports");
  setCount("count-reports", cases.length);
  api("GET", "/admin/takedowns").then((t) => setCount("count-takedowns", t.length)).catch(() => {});
  return cases.length ? cases.map(caseCard) : empty("Açık şikâyet yok.");
}

function subjectView(subject) {
  const chips = [el("span", { class: "chip" }, TARGETS[subject.kind])];
  if (subject.status) chips.push(el("span", { class: subject.status === "UNDER_REVIEW" ? "chip bad" : "chip" }, STATUSES[subject.status] || subject.status));
  if (subject.gone) chips.push(el("span", { class: "chip bad" }, "Silinmiş"));
  if (subject.ownerSuspended) chips.push(el("span", { class: "chip bad" }, "Hesap askıda"));
  return [
    el("div", { class: "head" },
      el("h2", {}, subject.title),
      subject.priceKurus != null ? el("span", { class: "muted" }, price(subject.priceKurus)) : null),
    el("div", { class: "chips" }, chips),
    subject.text ? el("p", { class: "body" }, subject.text) : null,
    subject.ownerName && subject.kind !== "USER" ? el("p", { class: "meta" }, `${subject.kind === "MESSAGE" ? "Gönderen" : "Sahibi"}: ${subject.ownerName}`) : null,
  ];
}

function withImage(subject, content) {
  const card = el("article", { class: subject && subject.imageUrl ? "card case" : "card case no-image" });
  if (subject && subject.imageUrl) card.append(el("img", { class: "thumb", src: subject.imageUrl, alt: "" }));
  card.append(el("div", {}, content));
  return card;
}

function caseCard(c) {
  const note = el("textarea", { rows: 1, maxlength: 500, placeholder: "Not (askıya almada zorunlu)" });
  const reasons = Object.entries(c.reasons).sort((a, b) => b[1] - a[1])
    .map(([reason, n]) => el("span", { class: "chip" }, `${REASONS[reason] || reason} × ${n}`));
  const card = withImage(c.subject, [
    ...subjectView(c.subject),
    el("div", { class: "chips" },
      el("span", { class: c.reporters >= 3 ? "chip hot" : "chip" }, `${c.reporters} kişi şikâyet etti`), reasons),
    ...c.notes.map((n) => el("p", { class: "quote" }, n)),
    el("p", { class: "meta", title: when(c.firstReportedAt) }, `İlk şikâyet ${ago(c.firstReportedAt)}, son ${ago(c.lastReportedAt)}`),
  ]);
  const act = (action, confirmText) => async (event) => {
    if (confirmText && !confirm(confirmText)) return;
    await decide(card, `/admin/reports/${c.target.toLowerCase()}/${c.targetId}/resolve`, { action, note: note.value });
  };
  const canSuspend = c.subject.ownerId && !c.subject.ownerSuspended;
  card.lastChild.append(el("div", { class: "actions" },
    note,
    el("button", { type: "button", onclick: act("DISMISS") }, c.subject.status === "UNDER_REVIEW" ? "Sorun yok, yayına al" : "Sorun yok"),
    c.target === "LISTING" && !c.subject.gone
      ? el("button", { type: "button", class: "danger", onclick: act("REMOVE_LISTING", `"${c.subject.title}" ilanı kalıcı olarak kaldırılsın mı?`) }, "İlanı kaldır")
      : null,
    canSuspend
      ? el("button", { type: "button", class: "danger", onclick: act("SUSPEND_USER", `${c.subject.ownerName} hesabı askıya alınsın mı? Oturumları kapanır, ilanları gizlenir.`) }, "Hesabı askıya al")
      : null,
  ));
  return card;
}

/** Sends a decision; on success the card leaves the list. */
async function decide(card, path, body) {
  const buttons = card.querySelectorAll("button");
  buttons.forEach((b) => { b.disabled = true; });
  try {
    await api("POST", path, body);
    card.remove();
    toast("Karar kaydedildi.");
    if (!$("list").children.length) await show(currentTab);
    else if (currentTab === "reports") setCount("count-reports", $("list").children.length);
    else if (currentTab === "takedowns") setCount("count-takedowns", $("list").children.length);
  } catch (e) {
    buttons.forEach((b) => { b.disabled = false; });
    if (e.code === "validation_failed") toast("Bu karar için kısa bir not yazın.", true);
    else if (e.code === "already_resolved") { toast("Bu kaydı başka bir moderatör kapatmış.", true); await show(currentTab); }
    else if (e.status !== 401) toast(`İşlem yapılamadı: ${e.message}`, true);
  }
}

// ---------- Takedown notices ----------

async function takedownsView() {
  const notices = await api("GET", "/admin/takedowns");
  setCount("count-takedowns", notices.length);
  return notices.length ? notices.map(takedownCard) : empty("Açık kaldırma başvurusu yok.");
}

function takedownCard(t) {
  const hours = (Date.now() - t.createdAt) / 3600000;
  const note = el("textarea", { rows: 1, maxlength: 500, placeholder: "Not (reddederken zorunlu)" });
  const card = withImage(t.listing, [
    el("div", { class: "head" }, el("h2", {}, TAKEDOWN_REASONS[t.reason] || t.reason), el("span", { class: "muted" }, ago(t.createdAt))),
    el("div", { class: "chips" },
      hours >= 24 ? el("span", { class: "chip late" }, "24 saati geçti") : hours >= 18 ? el("span", { class: "chip hot" }, "Süre doluyor") : null),
    el("p", { class: "body" }, t.details),
    el("p", { class: "meta" }, `Başvuran: ${t.name} · ${t.contact}`),
    el("p", { class: "meta" }, `İçerik: ${t.contentRef}`),
    t.listing ? el("div", { class: "quote" }, subjectView(t.listing)) : el("p", { class: "meta" }, "Bağlantıda tanınan bir ilan yok; içeriği elle bulun."),
  ]);
  const act = (action, confirmText) => async (event) => {
    if (confirmText && !confirm(confirmText)) return;
    await decide(card, `/admin/takedowns/${t.id}/resolve`, { action, note: note.value });
  };
  card.lastChild.append(el("div", { class: "actions" },
    note,
    t.listing && !t.listing.gone
      ? el("button", { type: "button", class: "danger", onclick: act("REMOVE_LISTING", `"${t.listing.title}" ilanı kaldırılsın mı?`) }, "İlanı kaldır")
      : null,
    el("button", { type: "button", onclick: act("HANDLED") }, "İşlem yapıldı"),
    el("button", { type: "button", onclick: act("REJECT") }, "Reddet"),
  ));
  return card;
}

// ---------- Suspended accounts ----------

async function suspendedView() {
  const users = await api("GET", "/admin/suspended");
  if (!users.length) return empty("Askıya alınmış hesap yok.");
  const rows = users.map((u) => {
    const row = el("tr", {},
      el("td", {}, u.displayName),
      el("td", { title: when(u.suspendedAt) }, ago(u.suspendedAt)),
      el("td", {}, u.reason),
      el("td", {}, el("button", {
        type: "button",
        onclick: async (event) => {
          const button = event.currentTarget;
          if (!confirm(`${u.displayName} hesabının askısı kaldırılsın mı? Şikâyeti olmayan ilanları yeniden yayına girer.`)) return;
          button.disabled = true;
          try {
            await api("POST", `/admin/users/${u.id}/unsuspend`, { note: "" });
            row.remove();
            toast("Askı kaldırıldı.");
          } catch (e) {
            button.disabled = false;
            if (e.status !== 401) toast(`İşlem yapılamadı: ${e.message}`, true);
          }
        },
      }, "Askıyı kaldır")),
    );
    return row;
  });
  return [el("table", {}, el("thead", {}, el("tr", {}, el("th", {}, "Hesap"), el("th", {}, "Ne zaman"), el("th", {}, "Gerekçe"), el("th", {}))),
    el("tbody", {}, rows))];
}

// ---------- Audit trail ----------

async function logView() {
  const entries = await api("GET", "/admin/log");
  if (!entries.length) return empty("Henüz karar yok.");
  return [el("table", {},
    el("thead", {}, el("tr", {}, el("th", {}, "Zaman"), el("th", {}, "Moderatör"), el("th", {}, "Karar"), el("th", {}, "Hedef"), el("th", {}, "Not"))),
    el("tbody", {}, entries.map((e) => el("tr", {},
      el("td", {}, when(e.createdAt)),
      el("td", {}, e.moderator || "—"),
      el("td", {}, ACTIONS[e.action] || e.action),
      el("td", {}, `${TARGETS[e.targetType] || "Başvuru"} ${e.targetId.slice(-8)}`),
      el("td", {}, e.note),
    ))))];
}

// ---------- Go ----------

if (tokens) start(); else showLogin();
