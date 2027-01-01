const state = {
    username: localStorage.getItem("reelcue_username") || "",
    lang: localStorage.getItem("reelcue_lang") || "en",
    step: 0,
    answers: {
        source: "WATCHLIST",
        mood: "ANY",
        duration: "ANY",
        era: "ANY",
        style: "ANY"
    },
    currentMovie: null,
    syncTimer: null,
    swRegistration: null
};

const I18N = {
    en: {
        loginTitle: "Connect your Letterboxd",
        loginDesc: "Enter your Letterboxd username to load your watchlist or discover new films.",
        continueBtn: "Continue",
        filmsLabel: "films",
        switchUser: "Switch",
        resetBtn: "Reset",
        backBtn: "Back",
        surpriseMe: "Surprise me",
        trailerBtn: "Trailer",
        relaxedMatchNote: "No exact match found, so we picked the closest movie for you.",
        watchedBtn: "Watched",
        snoozeBtn: "Remind later",
        addWatchlistBtn: "Save to Watchlist",
        pickAnother: "Pick another",
        changeFilters: "Change filters",
        settingsTitle: "Settings",
        inactivityLabel: "Remind after inactive days",
        cooldownLabel: "Cooldown days before re-suggesting",
        probLabel: "Random suggestion chance (%)",
        saveBtn: "Save settings",
        syncNowBtn: "Sync Watchlist now",
        enablePushBtn: "Enable Push Notifications",
        disablePushBtn: "Disable Push Notifications",
        iosHint: "On iOS Safari, tap Share → Add to Home Screen first to enable notifications.",
        syncing: "Syncing...",
        enriching: "Fetching details...",
        syncError: "Sync error",
        savedMsg: "Saved!",
        watchedMsg: "Marked as watched.",
        snoozedMsg: "We'll remind you later.",
        addedMsg: "Added to your watchlist.",
        loadingPick: "Picking a movie...",
        qSource: "Where should we pick from?",
        qMood: "What's your mood tonight?",
        qDuration: "How much time do you have?",
        qEra: "Which era do you prefer?",
        qStyle: "How are you watching?"
    },
    tr: {
        loginTitle: "Letterboxd hesabını bağla",
        loginDesc: "İzleme listeni yüklemek veya yeni filmler keşfetmek için Letterboxd kullanıcı adını gir.",
        continueBtn: "Devam et",
        filmsLabel: "film",
        switchUser: "Değiştir",
        resetBtn: "Sıfırla",
        backBtn: "Geri",
        surpriseMe: "Şaşırt beni",
        trailerBtn: "Fragman",
        relaxedMatchNote: "Tam eşleşme bulunamadı, sana en yakın filmi seçtik.",
        watchedBtn: "İzledim",
        snoozeBtn: "Sonra hatırlat",
        addWatchlistBtn: "Listeye ekle",
        pickAnother: "Başkasını seç",
        changeFilters: "Filtreleri değiştir",
        settingsTitle: "Ayarlar",
        inactivityLabel: "İzlenmeyen gün sonrası hatırlat",
        cooldownLabel: "Tekrar önermeden önceki bekleme (gün)",
        probLabel: "Rastgele öneri ihtimali (%)",
        saveBtn: "Ayarları kaydet",
        syncNowBtn: "Listeyi şimdi yenile",
        enablePushBtn: "Bildirimleri aç",
        disablePushBtn: "Bildirimleri kapat",
        iosHint: "iOS Safari'de bildirimler için önce Paylaş → Ana Ekrana Ekle yapmalısın.",
        syncing: "Senkronize ediliyor...",
        enriching: "Detaylar alınıyor...",
        syncError: "Senkron hatası",
        savedMsg: "Kaydedildi!",
        watchedMsg: "İzlendi olarak işaretlendi.",
        snoozedMsg: "Sonra tekrar hatırlatacağız.",
        addedMsg: "İzleme listene eklendi.",
        loadingPick: "Film seçiliyor...",
        qSource: "Nereden film seçelim?",
        qMood: "Bu akşam modun nasıl?",
        qDuration: "Ne kadar vaktin var?",
        qEra: "Hangi dönem olsun?",
        qStyle: "Nasıl izleyeceksin?"
    }
};

const WIZARD_STEPS = [
    {
        key: "source",
        titleKey: "qSource",
        options: [
            { value: "WATCHLIST", en: "My Watchlist", tr: "İzleme Listem" },
            { value: "DISCOVER", en: "Discover (All movies)", tr: "Keşfet (Tüm havuz)" }
        ]
    },
    {
        key: "mood",
        titleKey: "qMood",
        options: [
            { value: "ANY", en: "Any mood", tr: "Fark etmez" },
            { value: "TENSE", en: "Tense / Thriller", tr: "Gerilimli" },
            { value: "CHILL", en: "Chill / Cozy", tr: "Sakin" },
            { value: "THOUGHTFUL", en: "Thoughtful", tr: "Düşündürücü" },
            { value: "FUN", en: "Fun / Light", tr: "Eğlenceli" },
            { value: "SCARY", en: "Scary", tr: "Korku" }
        ]
    },
    {
        key: "duration",
        titleKey: "qDuration",
        options: [
            { value: "ANY", en: "Any length", tr: "Fark etmez" },
            { value: "SHORT", en: "Short (<95 min)", tr: "Kısa (<95 dk)" },
            { value: "MEDIUM", en: "Normal (95–130 min)", tr: "Normal (95–130 dk)" },
            { value: "LONG", en: "Long (>130 min)", tr: "Uzun (>130 dk)" }
        ]
    },
    {
        key: "era",
        titleKey: "qEra",
        options: [
            { value: "ANY", en: "Any era", tr: "Fark etmez" },
            { value: "CLASSIC", en: "Classic (<2000)", tr: "Klasik (<2000)" },
            { value: "MODERN", en: "Modern (2000–2015)", tr: "Modern (2000–2015)" },
            { value: "RECENT", en: "Recent (2016+)", tr: "Yeni (2016+)" }
        ]
    },
    {
        key: "style",
        titleKey: "qStyle",
        options: [
            { value: "ANY", en: "Anyone", tr: "Fark etmez" },
            { value: "SOLO", en: "Solo", tr: "Tek başıma" },
            { value: "FRIENDS", en: "With friends", tr: "Arkadaşlarla" }
        ]
    }
];

const $ = (id) => document.getElementById(id);
const t = (key) => (I18N[state.lang] && I18N[state.lang][key]) || I18N.en[key] || key;

function applyTranslations() {
    document.documentElement.lang = state.lang;
    $("langToggle").textContent = state.lang.toUpperCase();
    document.querySelectorAll("[data-i18n]").forEach((el) => {
        const key = el.getAttribute("data-i18n");
        el.textContent = t(key);
    });
    renderWizard();
    if (state.currentMovie) {
        renderMovie(state.currentMovie, true);
    }
}

function showToast(msg) {
    const el = $("appToast");
    el.textContent = msg;
    el.classList.remove("hidden");
    setTimeout(() => el.classList.add("hidden"), 3000);
}

function showError(msg) {
    const el = $("appError");
    if (!msg) {
        el.classList.add("hidden");
        return;
    }
    el.textContent = msg;
    el.classList.remove("hidden");
}

async function api(url, options = {}) {
    const res = await fetch(url, {
        headers: { "Content-Type": "application/json", ...(options.headers || {}) },
        ...options
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok) {
        throw new Error(data.error || `HTTP ${res.status}`);
    }
    return data;
}

async function enterUser(username) {
    const data = await api("/api/users/enter", {
        method: "POST",
        body: JSON.stringify({ username, preferredLanguage: state.lang })
    });
    state.username = data.username;
    localStorage.setItem("reelcue_username", data.username);
    if (data.preferredLanguage === "tr" || data.preferredLanguage === "en") {
        state.lang = data.preferredLanguage;
        localStorage.setItem("reelcue_lang", state.lang);
    }

    $("loginView").classList.add("hidden");
    $("mainView").classList.remove("hidden");
    $("settingsBtn").classList.remove("hidden");
    updateStatusUI(data);
    applyTranslations();
    updatePushButtonState();

    const movieIdParam = new URLSearchParams(window.location.search).get("movieId");
    if (movieIdParam) {
        try {
            const m = await api(`/api/movies/${movieIdParam}?username=${encodeURIComponent(state.username)}`);
            renderMovie(m, true);
        } catch (_) {}
    }

    if (data.syncStatus === "SYNCING" || data.syncStatus === "ENRICHING") {
        startSyncPolling();
    }
}

function updateStatusUI(data) {
    $("activeUsername").textContent = `@${data.username}`;
    $("watchlistCount").textContent = data.watchlistCount ?? 0;

    const badge = $("syncBadge");
    if (data.syncStatus === "SYNCING") {
        badge.textContent = t("syncing");
        badge.classList.remove("hidden");
    } else if (data.syncStatus === "ENRICHING") {
        badge.textContent = t("enriching");
        badge.classList.remove("hidden");
    } else if (data.syncStatus === "ERROR") {
        badge.textContent = t("syncError");
        badge.title = data.lastSyncError || "";
        badge.classList.remove("hidden");
    } else {
        badge.classList.add("hidden");
    }

    $("inactivityInput").value = data.inactivityDays ?? 5;
    $("cooldownInput").value = data.cooldownDays ?? 14;
    $("probInput").value = data.randomProbability ?? 35;
}

function startSyncPolling() {
    if (state.syncTimer) clearInterval(state.syncTimer);
    state.syncTimer = setInterval(async () => {
        try {
            const data = await api(`/api/status?username=${encodeURIComponent(state.username)}`);
            updateStatusUI(data);
            if (data.syncStatus !== "SYNCING" && data.syncStatus !== "ENRICHING") {
                clearInterval(state.syncTimer);
                state.syncTimer = null;
            }
        } catch (_) {
            clearInterval(state.syncTimer);
            state.syncTimer = null;
        }
    }, 3000);
}

function renderWizard() {
    const stepDef = WIZARD_STEPS[state.step];
    $("wizardStepLabel").textContent = `${state.step + 1} / ${WIZARD_STEPS.length}`;
    $("wizardQuestion").textContent = t(stepDef.titleKey);
    $("wizardBackBtn").classList.toggle("hidden", state.step === 0);

    const container = $("wizardOptions");
    container.innerHTML = "";

    stepDef.options.forEach((opt) => {
        const btn = document.createElement("button");
        btn.type = "button";
        btn.className = "option-btn" + (state.answers[stepDef.key] === opt.value ? " selected" : "");
        btn.textContent = state.lang === "tr" ? opt.tr : opt.en;
        btn.addEventListener("click", () => {
            state.answers[stepDef.key] = opt.value;
            if (state.step < WIZARD_STEPS.length - 1) {
                state.step++;
                renderWizard();
            } else {
                pickMovie();
            }
        });
        container.appendChild(btn);
    });
}

async function pickMovie() {
    showError("");
    showToast(t("loadingPick"));
    const params = new URLSearchParams({
        username: state.username,
        source: state.answers.source,
        mood: state.answers.mood,
        duration: state.answers.duration,
        era: state.answers.era,
        style: state.answers.style
    });

    try {
        const data = await api(`/api/movies/random?${params.toString()}`);
        renderMovie(data.movie, data.exactMatch);
    } catch (err) {
        showError(err.message);
    }
}

function renderMovie(movie, exactMatch) {
    state.currentMovie = movie;
    $("wizardView").classList.add("hidden");
    $("resultView").classList.remove("hidden");

    $("moviePoster").src = movie.posterUrl || "/icons/icon-192.png";
    $("movieTitle").textContent = movie.title || "";
    $("movieYear").textContent = movie.year ? `(${movie.year})` : "";

    const metaParts = [];
    if (movie.runtimeMinutes) metaParts.push(`${movie.runtimeMinutes} ${state.lang === "tr" ? "dk" : "min"}`);
    if (movie.rating) metaParts.push(`★ ${movie.rating}`);
    if (movie.director) metaParts.push(movie.director);
    $("movieMeta").textContent = metaParts.join(" • ");

    const genresEl = $("movieGenres");
    genresEl.innerHTML = "";
    if (movie.genres) {
        movie.genres.split(",").map((g) => g.trim()).filter(Boolean).forEach((g) => {
            const span = document.createElement("span");
            span.className = "chip";
            span.textContent = g;
            genresEl.appendChild(span);
        });
    }

    const overview =
        state.lang === "tr" && movie.overviewTr ? movie.overviewTr : (movie.overviewEn || movie.overview || "");
    $("movieOverview").textContent = overview;

    $("letterboxdLink").href = movie.letterboxdUrl || "#";
    if (movie.trailerUrl) {
        $("trailerLink").href = movie.trailerUrl;
        $("trailerLink").classList.remove("hidden");
    } else {
        $("trailerLink").classList.add("hidden");
    }

    $("exactMatchNote").classList.toggle("hidden", exactMatch !== false);

    const isSaved = Boolean(movie.id);
    $("snoozeBtn").classList.toggle("hidden", !isSaved);
    $("saveWatchlistBtn").classList.toggle("hidden", isSaved);
}

async function handleAction(status) {
    if (!state.currentMovie) return;
    showError("");

    try {
        if (state.currentMovie.id) {
            await api(`/api/movies/${state.currentMovie.id}/action?username=${encodeURIComponent(state.username)}`, {
                method: "POST",
                body: JSON.stringify({ status })
            });
        } else if (status === "WATCHED" && state.currentMovie.tmdbId) {
            await api(`/api/movies/save?username=${encodeURIComponent(state.username)}`, {
                method: "POST",
                body: JSON.stringify({ tmdbId: state.currentMovie.tmdbId, markWatched: true })
            });
        }

        showToast(status === "WATCHED" ? t("watchedMsg") : t("snoozedMsg"));
        const st = await api(`/api/status?username=${encodeURIComponent(state.username)}`);
        updateStatusUI(st);
        pickMovie();
    } catch (err) {
        showError(err.message);
    }
}

async function saveToWatchlist() {
    if (!state.currentMovie || !state.currentMovie.tmdbId) return;
    try {
        const saved = await api(`/api/movies/save?username=${encodeURIComponent(state.username)}`, {
            method: "POST",
            body: JSON.stringify({ tmdbId: state.currentMovie.tmdbId, markWatched: false })
        });
        state.currentMovie = saved;
        renderMovie(saved, true);
        showToast(t("addedMsg"));
        const st = await api(`/api/status?username=${encodeURIComponent(state.username)}`);
        updateStatusUI(st);
    } catch (err) {
        showError(err.message);
    }
}

function urlBase64ToUint8Array(base64String) {
    const padding = "=".repeat((4 - (base64String.length % 4)) % 4);
    const base64 = (base64String + padding).replace(/-/g, "+").replace(/_/g, "/");
    const raw = atob(base64);
    const output = new Uint8Array(raw.length);
    for (let i = 0; i < raw.length; i++) output[i] = raw.charCodeAt(i);
    return output;
}

async function updatePushButtonState() {
    const btn = $("pushToggleBtn");
    if (!("serviceWorker" in navigator) || !("PushManager" in window)) {
        btn.classList.add("hidden");
        return;
    }
    const reg = await navigator.serviceWorker.ready;
    const sub = await reg.pushManager.getSubscription();
    btn.textContent = sub ? t("disablePushBtn") : t("enablePushBtn");
}

async function togglePush() {
    try {
        const reg = await navigator.serviceWorker.ready;
        const existing = await reg.pushManager.getSubscription();
        if (existing) {
            await api("/api/push/unsubscribe", {
                method: "POST",
                body: JSON.stringify({ endpoint: existing.endpoint })
            });
            await existing.unsubscribe();
            updatePushButtonState();
            return;
        }

        const permission = await Notification.requestPermission();
        if (permission !== "granted") return;

        const { publicKey } = await api("/api/push/public-key");
        const sub = await reg.pushManager.subscribe({
            userVisibleOnly: true,
            applicationServerKey: urlBase64ToUint8Array(publicKey)
        });
        const json = sub.toJSON();
        await api("/api/push/subscribe", {
            method: "POST",
            body: JSON.stringify({
                username: state.username,
                endpoint: json.endpoint,
                p256dh: json.keys.p256dh,
                auth: json.keys.auth
            })
        });
        updatePushButtonState();
        showToast(t("savedMsg"));
    } catch (err) {
        showError(err.message);
    }
}

document.addEventListener("DOMContentLoaded", async () => {
    if ("serviceWorker" in navigator) {
        navigator.serviceWorker.register("/sw.js").catch(() => {});
    }

    $("langToggle").addEventListener("click", async () => {
        state.lang = state.lang === "en" ? "tr" : "en";
        localStorage.setItem("reelcue_lang", state.lang);
        applyTranslations();
        if (state.username) {
            api(`/api/settings?username=${encodeURIComponent(state.username)}`, {
                method: "PUT",
                body: JSON.stringify({ preferredLanguage: state.lang })
            }).catch(() => {});
        }
    });

    $("loginForm").addEventListener("submit", async (e) => {
        e.preventDefault();
        $("loginError").classList.add("hidden");
        try {
            await enterUser($("usernameInput").value.trim());
        } catch (err) {
            $("loginError").textContent = err.message;
            $("loginError").classList.remove("hidden");
        }
    });

    $("switchUserBtn").addEventListener("click", () => {
        localStorage.removeItem("reelcue_username");
        state.username = "";
        state.currentMovie = null;
        if (state.syncTimer) clearInterval(state.syncTimer);
        $("mainView").classList.add("hidden");
        $("settingsBtn").classList.add("hidden");
        $("loginView").classList.remove("hidden");
    });

    $("wizardBackBtn").addEventListener("click", () => {
        if (state.step > 0) {
            state.step--;
            renderWizard();
        }
    });

    $("wizardResetBtn").addEventListener("click", () => {
        state.step = 0;
        state.answers = { source: "WATCHLIST", mood: "ANY", duration: "ANY", era: "ANY", style: "ANY" };
        renderWizard();
    });

    $("quickPickBtn").addEventListener("click", () => pickMovie());
    $("pickAnotherBtn").addEventListener("click", () => pickMovie());
    $("backToWizardBtn").addEventListener("click", () => {
        $("resultView").classList.add("hidden");
        $("wizardView").classList.remove("hidden");
        renderWizard();
    });

    $("watchedBtn").addEventListener("click", () => handleAction("WATCHED"));
    $("snoozeBtn").addEventListener("click", () => handleAction("SNOOZED"));
    $("saveWatchlistBtn").addEventListener("click", saveToWatchlist);

    $("settingsBtn").addEventListener("click", () => $("settingsModal").classList.remove("hidden"));
    $("closeSettingsBtn").addEventListener("click", () => $("settingsModal").classList.add("hidden"));

    $("saveSettingsBtn").addEventListener("click", async () => {
        try {
            const updated = await api(`/api/settings?username=${encodeURIComponent(state.username)}`, {
                method: "PUT",
                body: JSON.stringify({
                    inactivityDays: Number($("inactivityInput").value),
                    cooldownDays: Number($("cooldownInput").value),
                    randomProbability: Number($("probInput").value),
                    preferredLanguage: state.lang
                })
            });
            updateStatusUI(updated);
            $("settingsModal").classList.add("hidden");
            showToast(t("savedMsg"));
        } catch (err) {
            showError(err.message);
        }
    });

    $("syncNowBtn").addEventListener("click", async () => {
        try {
            await api(`/api/users/${encodeURIComponent(state.username)}/sync`, { method: "POST" });
            $("settingsModal").classList.add("hidden");
            startSyncPolling();
            showToast(t("syncing"));
        } catch (err) {
            showError(err.message);
        }
    });

    $("pushToggleBtn").addEventListener("click", togglePush);

    applyTranslations();
    if (state.username) {
        try {
            await enterUser(state.username);
        } catch (_) {
            localStorage.removeItem("reelcue_username");
            state.username = "";
        }
    }
});