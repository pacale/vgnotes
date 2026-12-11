const IT = {
  skip: "Vai al contenuto",
  nav_editor: "Editor",
  nav_features: "Funzioni",
  nav_install: "Installa",
  nav_questions: "Domande",
  menu_writing: "Scrittura",
  menu_storage: "Archiviazione",
  menu_ink: "Inchiostro nativo<span>Pressione e inclinazione Jetpack Ink</span>",
  menu_audio: "Audio sincronizzato<span>Trascrizioni offline sherpa-onnx</span>",
  menu_search: "Ricerca globale<span>Note, PDF e testo manoscritto</span>",
  menu_backups: "Backup AES-256<span>Archivi .vgbackup cifrati e WebDAV</span>",
  menu_privacy: "Privacy locale<span>Nessun account, Android Keystore</span>",
  cta_primary: "Scarica APK",
  hero_h1: "App di appunti per tablet Android",
  hero_lead: "Very Good Notes per tablet Android 13+: inchiostro a bassa latenza, annotazione PDF, audio sincronizzato e backup AES-256 offline. Libera sotto GNU GPLv3, 58,8 MB.",
  hero_secondary: "Vedi codice sorgente",
  hero_proof: "v1.0.0-beta.2 · tablet arm64-v8a · Zero telemetria, nessun account.",
  editor_h2: "Note, PDF e ricerca in un'unica vista",
  editor_lead: "Apri PDF impaginati o tele infinite con la Pen Box flottante, i segnalibri cliccabili e lo Study Tape. Ogni tratto resta indicizzato in locale sul tuo tablet.",
  editor_link: "Vedi i passaggi di installazione",
  screens_h2: "VGnotes su un tablet Android reale",
  screens_lead: "Catture reali da Redmi Pad 2 Pro con la build firmata v1.0.0-beta.1: foglio a quadretti beige con Pen Box flottante a sinistra, libreria tablet a destra.",
  features_h2: 'Pensata per lunghe sessioni di studio. <span class="muted">Quattro strumenti dentro ogni quaderno.</span>',
  feat1_t: "Cerca nel manoscritto e nelle trascrizioni",
  feat1_p: "Filtra la ricerca globale tra note, PDF, trascrizioni audio offline e scrittura a mano ML Kit.",
  feat2_t: "Registra audio sincronizzato ai tratti",
  feat2_p: "Cattura lezioni in .m4a con filtro anti-ticchettio e trascrivi offline sul dispositivo con sherpa-onnx.",
  feat3_t: "Apri l'AI in schermo diviso",
  feat3_p: "Collega la tua chiave Gemini, OpenRouter o OpenAI-compatibile accanto alla nota, oppure tienila spenta.",
  feat4_t: "Controlla ogni opzione di privacy",
  feat4_p: "Proteggi i quaderni con biometria e FLAG_SECURE, cifra i backup in AES-256 e gestisci gli aggiornamenti.",
  arch_h2: "File locali, formati aperti",
  arch_lead: "Importa PDF, quaderni StarNote, slide PowerPoint e sticker .excalidrawlib offline. Esporta su cartella locale, WebDAV Nextcloud o drive come archivi .vgbackup cifrati.",
  arch_r1: "Formati export",
  arch_r2: "Import offline",
  arch_r3: "Opzioni backup",
  arch_link: "Leggi l'informativa privacy",
  priv_h2: "I tuoi appunti restano sul tablet",
  priv_lead: "Nessun account, nessun SDK di analisi e nessun vincolo cloud. Le credenziali WebDAV e le chiavi AI opzionali sono cifrate in Android Keystore e mai incluse nei backup.",
  priv_c1_t: "Database sul dispositivo",
  priv_c1_p: "Quaderni, tratti, tracce audio e indici di ricerca restano in archiviazione locale SQLite e Protobuf.",
  priv_c2_t: "Zero tracciamento",
  priv_c2_p: "Il controllo aggiornamenti giornaliero legge solo i metadati pubblici di GitHub ed è disattivabile.",
  priv_c3_t: "Verificabile sotto GPLv3",
  priv_c3_p: "Controlla permessi, regole ProGuard e dipendenze direttamente nel repository pacale/vgnotes su GitHub.",
  inst_h2: "Installa sul tablet in 3 passaggi",
  inst_lead: "Richiede un tablet Android 13+ arm64-v8a (schermo 600dp+). I layout per telefono non sono supportati.",
  inst_s1_t: "Scarica l'APK firmato",
  inst_s1_p: "Scarica il pacchetto arm64 ufficiale firmato da pacale direttamente sul tablet.",
  inst_s1_btn: "Scarica APK arm64",
  inst_s2_t: "Installa sul tablet",
  inst_s2_p: "Apri il file APK scaricato dal browser o dal Gestore File e tocca Installa.",
  inst_s2_link: "Controlla i requisiti",
  inst_s3_t: "Aggiorna direttamente in-app",
  inst_s3_p: "VGnotes controlla ogni giorno e installa gli aggiornamenti dentro l'app senza aprire il browser.",
  inst_s3_link: "Vedi tutte le release",
  copy_repo: "Copia URL Obtainium",
  checksum_prefix: "Per chi vuole verificare il file: confronta",
  checksum_mid: "o il certificato",
  copy_hash: "Copia",
  copied_btn: "Copiato",
  faq_badge: "GNU GPLv3 · Issue e release pubbliche",
  faq_h2: "Domande",
  faq_lead: "Compatibilità dispositivi, aggiornamenti, privacy e segnalazione bug tablet o pennino.",
  faq_link: "Segnala un problema su GitHub",
  q1_t: "Quali tablet Android sono supportati?",
  q1_p: "Qualsiasi tablet ARM 64-bit con Android 13 (API 33) o successivo e schermo da almeno 600dp, inclusi Galaxy Tab, Redmi Pad, Xiaomi Pad, OnePlus Pad e Lenovo Tab. I telefoni non sono supportati.",
  q2_t: "Come funzionano gli aggiornamenti senza Play Store?",
  q2_p: "VGnotes verifica una volta al giorno (disattivabile in Impostazioni) e scarica e installa gli aggiornamenti direttamente dentro l'app senza passare dal browser. Supporta anche Obtainium.",
  q3_t: "Le chiavi AI o le password WebDAV lasciano il tablet?",
  q3_p: "No. Sono cifrate localmente con Android Keystore ed escluse dai backup .vgbackup. AI Studio resta spento finché non lo attivi esplicitamente.",
  q4_t: "Posso importare slide PowerPoint o file StarNote?",
  q4_p: "Sì. VGnotes converte le presentazioni .pptx in pagine PDF vettoriali totalmente offline e importa note StarNote (.note) e librerie sticker .excalidrawlib.",
  q5_t: "VGnotes supporta pressione e tasti del pennino?",
  q5_p: "Sì. VGnotes usa Jetpack Ink con pressione hardware, inclinazione, stabilizzatore, palm rejection e rimappatura tasti. Supporta il progetto mettendo una stella o contribuendo su GitHub.",
  close_h2: "Scrivi offline sui tablet Android",
  close_p: "Libera sotto GNU GPLv3. APK arm64 firmato, 58,8 MB, nessun account.",
  footer_lede: "Very Good Notes — app open-source locale per appunti su tablet Android.",
  col_app: "App",
  col_formats: "Formati",
  col_steps: "Guida in 3 passi",
  col_project: "Progetto",
  col_contrib: "Contribuisci",
  col_legal: "Legale",
  col_privacy: "Privacy",
};

const EN = {};
document.querySelectorAll("[data-i18n]").forEach((el) => {
  EN[el.dataset.i18n] = el.textContent;
});
document.querySelectorAll("[data-i18n-html]").forEach((el) => {
  EN[el.dataset.i18nHtml] = el.innerHTML;
});

let currentLang = "en";
function applyLang(lang) {
  const dict = lang === "it" ? IT : EN;
  currentLang = lang;
  document.documentElement.lang = lang;
  document.querySelectorAll("[data-i18n]").forEach((el) => {
    const val = dict[el.dataset.i18n];
    if (val != null) el.textContent = val;
  });
  document.querySelectorAll("[data-i18n-html]").forEach((el) => {
    const val = dict[el.dataset.i18nHtml];
    if (val != null) el.innerHTML = val;
  });
  const btn = document.getElementById("vg-lang-toggle");
  if (btn) {
    btn.textContent = lang === "it" ? "EN" : "IT";
    btn.setAttribute("aria-label", lang === "it" ? "Switch language to English" : "Passa all'italiano");
  }
}

function applyTheme(theme) {
  const isDark = theme === "dark";
  if (isDark) {
    document.documentElement.setAttribute("data-vg-theme", "dark");
  } else {
    document.documentElement.removeAttribute("data-vg-theme");
  }
  const meta = document.querySelector('meta[name="theme-color"]');
  if (meta) meta.setAttribute("content", isDark ? "#0e1014" : "#eef0f3");
}

const savedLang = (() => { try { return localStorage.getItem("vg_lang"); } catch { return null; } })();
const isLocalPreview = location.hostname === "127.0.0.1" || location.hostname === "localhost";
const autoIt = !savedLang && !isLocalPreview && (navigator.language || "").toLowerCase().startsWith("it");
if (savedLang === "it" || autoIt) applyLang("it");

const savedTheme = (() => { try { return localStorage.getItem("vg_theme"); } catch { return null; } })();
if (savedTheme === "dark") applyTheme("dark");

document.getElementById("vg-lang-toggle")?.addEventListener("click", () => {
  const next = currentLang === "it" ? "en" : "it";
  try { localStorage.setItem("vg_lang", next); } catch {}
  applyLang(next);
});

document.getElementById("vg-theme-toggle")?.addEventListener("click", () => {
  const isDark = document.documentElement.getAttribute("data-vg-theme") === "dark";
  const next = isDark ? "light" : "dark";
  try { localStorage.setItem("vg_theme", next); } catch {}
  applyTheme(next);
});

document.querySelectorAll("[data-copy]").forEach((btn) => {
  btn.addEventListener("click", async () => {
    const text = btn.getAttribute("data-copy") || "";
    try {
      await navigator.clipboard.writeText(text);
      const prev = btn.textContent;
      btn.textContent = currentLang === "it" ? IT.copied_btn : "Copied";
      setTimeout(() => { btn.textContent = prev; }, 1600);
    } catch {}
  });
});

// Live GitHub Releases sync (falls back cleanly to pre-rendered v1.0.0-beta.1 links)
fetch("https://api.github.com/repos/pacale/vgnotes/releases?per_page=5", {
  headers: { Accept: "application/vnd.github+json" },
})
  .then((r) => (r.ok ? r.json() : null))
  .then((list) => {
    if (!Array.isArray(list)) return;
    const rel = list.find((r) => r && !r.draft && Array.isArray(r.assets));
    if (!rel) return;
    const apk = rel.assets.find((a) => /\.apk$/i.test(a.name) && /arm64/i.test(a.name))
      || rel.assets.find((a) => /\.apk$/i.test(a.name));
    const sha = rel.assets.find((a) => /SHA256SUMS/i.test(a.name));
    if (rel.tag_name) {
      document.querySelectorAll("[data-release-version]").forEach((el) => {
        el.textContent = rel.tag_name;
      });
    }
    if (apk && typeof apk.browser_download_url === "string" &&
        apk.browser_download_url.startsWith("https://github.com/pacale/vgnotes/releases/download/")) {
      document.querySelectorAll("[data-apk-link]").forEach((el) => {
        el.setAttribute("href", apk.browser_download_url);
      });
      if (apk.name) {
        document.querySelectorAll("[data-release-filename]").forEach((el) => {
          el.textContent = apk.name;
        });
      }
      if (typeof apk.size === "number" && apk.size > 0) {
        const mb = (apk.size / (1024 * 1024)).toFixed(1) + " MB";
        document.querySelectorAll("[data-release-size]").forEach((el) => {
          el.textContent = mb;
        });
      }
    }
    if (sha && typeof sha.browser_download_url === "string" &&
        sha.browser_download_url.startsWith("https://github.com/pacale/vgnotes/releases/download/")) {
      document.querySelectorAll("[data-sha-link]").forEach((el) => {
        el.setAttribute("href", sha.browser_download_url);
      });
    }
  })
  .catch(() => {});
