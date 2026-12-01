(() => {
  "use strict";

  const RESOURCES = [
    { id: "LES", label: "Les", color: "#2D6A4F", icon: "🪵" },
    { id: "GLINA", label: "Glina", color: "#9C422B", icon: "🧱" },
    { id: "VOLNA", label: "Volna", color: "#4F8A3B", icon: "🐑" },
    { id: "ZITO", label: "Žito", color: "#B58316", icon: "🌾" },
    { id: "RUDA", label: "Ruda", color: "#4B5563", icon: "⛰️" }
  ];

  const COLORS = [
    { id: "RDECA", label: "Rdeča", hex: "#E53935" },
    { id: "MODRA", label: "Modra", hex: "#1E88E5" },
    { id: "ORANZNA", label: "Oranžna", hex: "#FB8C00" },
    { id: "ZELENA", label: "Bela", hex: "#ECEFF1" }
  ];

  const PHASE_LABELS = {
    LOBBY: "Čakalnica",
    ZACETNA_POSTAVITEV_NASELJA: "Začetna postavitev: postavi naselje",
    ZACETNA_POSTAVITEV_CESTE: "Začetna postavitev: postavi cesto",
    MET_KOCK: "Met kock",
    CAKANJE_NA_ODLAGANJE: "Odlaganje kart (vržena 7)",
    PREMIK_ROPARJA: "Premakni roparja",
    GLAVNA_FAZA: "Glavna faza poteze",
    GRADNJA_CEST_KARTA: "Gradnja cest (razvojna karta)",
    KONEC_IGRE: "Konec igre"
  };

  const SEAT_LABELS = {
    SPODAJ: "Spodaj",
    LEVO: "Levo",
    ZGORAJ: "Zgoraj",
    DESNO: "Desno"
  };

  const DEV_INFO = {
    VITEZ: {
      title: "Vitez",
      desc: "Prestavi roparja na drugo polje in ukradi 1 naključno surovino sosednjemu igralcu."
    },
    GRADNJA_CEST: {
      title: "Gradnja cest",
      desc: "Brezplačno postavi do 2 cesti na igralno ploščo."
    },
    LETO_OBILJA: {
      title: "Leto obilja",
      desc: "Takoj prejmi 2 poljubni surovini iz zaloge."
    },
    MONOPOL: {
      title: "Monopol",
      desc: "Izberi vrsto surovine; vsi ostali igralci ti morajo izročiti vse svoje karte te surovine."
    },
    TOCKA_ZMAGE: {
      title: "Točka zmage",
      desc: "Prinaša +1 skrito točko zmage (samodejno se prišteje k skupnim točkam)."
    }
  };

  const COSTS = {
    ROAD: { LES: 1, GLINA: 1 },
    SETTLEMENT: { LES: 1, GLINA: 1, VOLNA: 1, ZITO: 1 },
    CITY: { ZITO: 2, RUDA: 3 },
    DEV_CARD: { VOLNA: 1, ZITO: 1, RUDA: 1 }
  };

  const state = {
    ws: null,
    connected: false,
    reconnecting: false,
    reconnectTimer: null,
    attempt: 0,
    manualDisconnect: false,
    playerId: localStorage.getItem("on_playerId") || null,
    playerName: localStorage.getItem("on_playerName") || "Igralec",
    preferredColor: localStorage.getItem("on_color") || "RDECA",
    muted: localStorage.getItem("on_muted") === "1",
    wasMyTurn: false,
    lastIncomingTradeId: null,
    wasMustDiscard: false,
    wasGameOver: false,
    hasHandBaseline: false,
    prevResources: {},
    prevDevCount: 0,
    prevVp: null,
    prevKnights: null,
    prevBonuses: { road: false, army: false },
    wasActionCardVisible: false,
    resCardNodes: {},
    board: null,
    hand: null,
    discardSel: {},
    tradeTab: "bank",
    bankGive: "LES",
    bankGet: "GLINA",
    offerSel: {},
    requestSel: {},
    devPickerType: null,
    devPickerR1: "LES",
    devPickerR2: "GLINA"
  };

  const $ = (id) => document.getElementById(id);

  const el = {
    connectView: $("connect-view"),
    controllerView: $("controller-view"),
    joinCard: $("join-card"),
    lobbyCard: $("lobby-card"),
    nameInput: $("player-name-input"),
    colorChips: $("color-chips"),
    joinBtn: $("join-btn"),
    connectStatus: $("connect-status"),
    lobbyPlayers: $("lobby-players"),
    leaveLobbyBtn: $("leave-lobby-btn"),
    playerHeader: $("player-header"),
    hdrColorDot: $("hdr-color-dot"),
    hdrName: $("hdr-name"),
    hdrConn: $("hdr-conn"),
    soundToggleBtn: $("sound-toggle-btn"),
    hdrTurnPill: $("hdr-turn-pill"),
    statVp: $("stat-vp"),
    statKnights: $("stat-knights"),
    statBonuses: $("stat-bonuses"),
    phaseTitle: $("phase-title"),
    phaseHint: $("phase-hint"),
    cancelIntentBtn: $("cancel-intent-btn"),
    resTotal: $("res-total"),
    resourceGrid: $("resource-grid"),
    actionCard: $("action-card"),
    rollDiceBtn: $("roll-dice-btn"),
    mainPhaseActions: $("main-phase-actions"),
    btnBuildRoad: $("btn-build-road"),
    btnBuildSettlement: $("btn-build-settlement"),
    btnBuildCity: $("btn-build-city"),
    btnBuyDev: $("btn-buy-dev"),
    devCostLabel: $("dev-cost-label"),
    openTradeBtn: $("open-trade-btn"),
    cancelTradeBtn: $("cancel-trade-btn"),
    endTurnBtn: $("end-turn-btn"),
    devCount: $("dev-count"),
    devCardsList: $("dev-cards-list"),
    discardModal: $("discard-modal"),
    discardSubtitle: $("discard-subtitle"),
    discardRows: $("discard-rows"),
    confirmDiscardBtn: $("confirm-discard-btn"),
    incomingTradeModal: $("incoming-trade-modal"),
    incomingTradeTitle: $("incoming-trade-title"),
    incomingOfferText: $("incoming-offer-text"),
    incomingRequestText: $("incoming-request-text"),
    incomingTradeWarn: $("incoming-trade-warn"),
    declineTradeBtn: $("decline-trade-btn"),
    acceptTradeBtn: $("accept-trade-btn"),
    tradeModal: $("trade-modal"),
    tabBankBtn: $("tab-bank-btn"),
    tabPlayersBtn: $("tab-players-btn"),
    tabBankPane: $("tab-bank-pane"),
    tabPlayersPane: $("tab-players-pane"),
    bankGiveLabel: $("bank-give-label"),
    bankGiveChips: $("bank-give-chips"),
    bankGetChips: $("bank-get-chips"),
    confirmBankTradeBtn: $("confirm-bank-trade-btn"),
    tradeOfferRows: $("trade-offer-rows"),
    tradeRequestRows: $("trade-request-rows"),
    sendTradeBtn: $("send-trade-btn"),
    closeTradeBtn: $("close-trade-btn"),
    devPickerModal: $("dev-picker-modal"),
    devPickerTitle: $("dev-picker-title"),
    devPickerLabel1: $("dev-picker-label1"),
    devPickerChips1: $("dev-picker-chips1"),
    devPickerGroup2: $("dev-picker-group2"),
    devPickerChips2: $("dev-picker-chips2"),
    devPickerCancel: $("dev-picker-cancel"),
    devPickerConfirm: $("dev-picker-confirm"),
    victoryModal: $("victory-modal"),
    victoryHeadline: $("victory-headline"),
    victoryVp: $("victory-vp"),
    victoryBackBtn: $("victory-back-btn"),
    openRulesConnectBtn: $("open-rules-connect-btn"),
    openRulesGameBtn: $("open-rules-game-btn"),
    rulesModal: $("rules-modal"),
    closeRulesBtn: $("close-rules-btn"),
    fxLayer: $("fx-layer"),
    toast: $("toast")
  };

  const PhoneSfx = (() => {
    let ctx = null;
    function getCtx() {
      if (state.muted) return null;
      const AC = window.AudioContext || window.webkitAudioContext;
      if (!AC) return null;
      if (!ctx) ctx = new AC();
      if (ctx.state === "suspended") ctx.resume().catch(() => {});
      return ctx;
    }
    function tone(freq, startOffset, dur, vol, type) {
      const c = getCtx();
      if (!c) return;
      const t0 = c.currentTime + startOffset;
      const osc = c.createOscillator();
      const gain = c.createGain();
      osc.type = type || "triangle";
      osc.frequency.setValueAtTime(freq, t0);
      gain.gain.setValueAtTime(0.0001, t0);
      gain.gain.exponentialRampToValueAtTime(vol, t0 + 0.012);
      gain.gain.exponentialRampToValueAtTime(0.0001, t0 + dur);
      osc.connect(gain);
      gain.connect(c.destination);
      osc.start(t0);
      osc.stop(t0 + dur + 0.02);
    }
    return {
      unlock() { getCtx(); },
      yourTurn() { tone(659.25, 0, 0.14, 0.12); tone(880.0, 0.11, 0.22, 0.14); },
      cardGain() { tone(587.33, 0, 0.11, 0.10); tone(880.0, 0.08, 0.16, 0.11); },
      cardLoss() { tone(329.63, 0, 0.12, 0.09, "sine"); tone(220.0, 0.08, 0.18, 0.09, "sine"); },
      devCard() {
        tone(523.25, 0, 0.12, 0.10);
        tone(659.25, 0.08, 0.14, 0.10);
        tone(987.77, 0.16, 0.22, 0.11);
      },
      tradeOffer() { tone(587.33, 0, 0.12, 0.11); tone(783.99, 0.1, 0.18, 0.12); },
      discardAlert() { tone(220, 0, 0.16, 0.14, "sawtooth"); tone(196, 0.16, 0.2, 0.14, "sawtooth"); },
      error() { tone(165, 0, 0.15, 0.13, "sine"); },
      victory() {
        [523.25, 659.25, 783.99, 1046.5].forEach((f, i) => tone(f, i * 0.11, 0.25, 0.13));
      }
    };
  })();

  function vibrate(pattern) {
    if (navigator.vibrate) {
      try { navigator.vibrate(pattern); } catch (_) {}
    }
  }

  function restartAnim(node, className, durationMs) {
    if (!node) return;
    if (!node._animTimers) node._animTimers = {};
    if (node._animTimers[className]) {
      clearTimeout(node._animTimers[className]);
    }
    node.classList.remove(className);
    void node.offsetWidth;
    node.classList.add(className);
    node._animTimers[className] = setTimeout(() => {
      node.classList.remove(className);
      delete node._animTimers[className];
    }, durationMs);
  }

  function spawnDeltaBadge(anchorEl, text, isGain) {
    if (!anchorEl || !el.fxLayer) return;
    const rect = anchorEl.getBoundingClientRect();
    if (rect.width <= 0 || rect.height <= 0) return;
    const badge = document.createElement("div");
    badge.className = "delta-badge " + (isGain ? "gain" : "loss");
    badge.textContent = text;
    badge.style.left = `${rect.left + rect.width * 0.5}px`;
    badge.style.top = `${rect.top + rect.height * 0.25}px`;
    el.fxLayer.appendChild(badge);
    setTimeout(() => badge.remove(), 980);
  }

  function spawnEdgeFlash(isGain) {
    if (!el.fxLayer) return;
    const flash = document.createElement("div");
    flash.className = "edge-flash " + (isGain ? "gain" : "loss");
    el.fxLayer.appendChild(flash);
    setTimeout(() => flash.remove(), 980);
  }

  function spawnFlyingCardBatch(items, direction) {
    if (!el.fxLayer || !items.length) return;
    const isIn = direction === "in";
    const sign = isIn ? "+" : "-";
    const totalAmount = items.reduce((sum, it) => sum + it.amount, 0);

    const cardsToAnimate = [];
    if (totalAmount <= 5) {
      items.forEach((it) => {
        for (let k = 0; k < it.amount; k++) {
          cardsToAnimate.push({
            res: it.res,
            cardEl: it.cardEl,
            badgeText: `${sign}1`
          });
        }
      });
    } else {
      items.forEach((it) => {
        cardsToAnimate.push({
          res: it.res,
          cardEl: it.cardEl,
          badgeText: `${sign}${it.amount}`
        });
      });
    }

    const n = cardsToAnimate.length;
    const vw = window.innerWidth || 360;
    const vh = window.innerHeight || 720;
    const cardW = 104;
    const cardH = 146;
    const halfW = cardW * 0.5;
    const halfH = cardH * 0.5;
    const fanStep = n > 1 ? Math.min(68, (vw - 140) / (n - 1)) : 0;
    const midY = Math.max(110, vh * 0.34) - halfH;

    cardsToAnimate.forEach((entry, idx) => {
      const rect = entry.cardEl.getBoundingClientRect();
      if (rect.width <= 0 || rect.height <= 0) return;

      const offsetIdx = idx - (n - 1) * 0.5;
      const midX = Math.max(10, Math.min(vw - cardW - 10, vw * 0.5 + offsetIdx * fanStep - halfW));
      const slotX = rect.left + rect.width * 0.5 - halfW;
      const slotY = rect.top + rect.height * 0.5 - halfH;

      const rot0 = (isIn ? -16 : 0) + offsetIdx * 4;
      const rotm = offsetIdx * 7;
      const rot1 = isIn ? 0 : (offsetIdx * 10 + 12);

      const x0 = isIn ? (midX + offsetIdx * 20) : slotX;
      const y0 = isIn ? -170 : slotY;
      const x1 = isIn ? slotX : (midX + offsetIdx * 35);
      const y1 = isIn ? slotY : -180;
      const delayMs = idx * (isIn ? 100 : 90);
      const durationMs = isIn ? 1260 : 1120;

      setTimeout(() => {
        if (!el.fxLayer) return;
        const card = document.createElement("div");
        card.className = "fly-card " + (isIn ? "fly-in" : "fly-out");
        card.style.background = entry.res.color;
        card.style.setProperty("--x0", `${x0.toFixed(1)}px`);
        card.style.setProperty("--y0", `${y0.toFixed(1)}px`);
        card.style.setProperty("--mx", `${midX.toFixed(1)}px`);
        card.style.setProperty("--my", `${midY.toFixed(1)}px`);
        card.style.setProperty("--x1", `${x1.toFixed(1)}px`);
        card.style.setProperty("--y1", `${y1.toFixed(1)}px`);
        card.style.setProperty("--rot0", `${rot0.toFixed(1)}deg`);
        card.style.setProperty("--rotm", `${rotm.toFixed(1)}deg`);
        card.style.setProperty("--rot1", `${rot1.toFixed(1)}deg`);
        card.innerHTML =
          `<div class="fly-card-badge">${entry.badgeText}</div>` +
          `<div class="fly-card-icon">${entry.res.icon || ""}</div>` +
          `<div class="fly-card-label">${escapeHtml(entry.res.label)}</div>`;
        el.fxLayer.appendChild(card);
        setTimeout(() => card.remove(), durationMs);
      }, delayMs);
    });

    items.forEach((it, gIdx) => {
      const slotFeedbackDelay = isIn ? (920 + Math.min(gIdx, 3) * 80) : 0;
      setTimeout(() => {
        if (isIn) {
          restartAnim(it.cardEl, "anim-gain", 680);
          restartAnim(it.countEl, "anim-count-pop", 420);
          spawnDeltaBadge(it.cardEl, `+${it.amount}`, true);
        } else {
          restartAnim(it.cardEl, "anim-loss", 560);
          restartAnim(it.countEl, "anim-count-pop", 420);
          spawnDeltaBadge(it.cardEl, `-${it.amount}`, false);
        }
      }, slotFeedbackDelay);
    });
  }

  function spawnConfetti() {
    if (!el.fxLayer) return;
    const colors = ["#E6B84C", "#81C784", "#64B5F6", "#EF5350", "#FFB74D", "#FFFFFF"];
    const w = window.innerWidth || 360;
    for (let i = 0; i < 28; i++) {
      const piece = document.createElement("div");
      piece.className = "confetti-piece";
      piece.style.left = `${(Math.random() * (w - 16) + 8).toFixed(1)}px`;
      piece.style.background = colors[i % colors.length];
      piece.style.animationDelay = `${(Math.random() * 0.45).toFixed(2)}s`;
      piece.style.setProperty("--dur", `${(1.8 + Math.random() * 0.8).toFixed(2)}s`);
      piece.style.setProperty("--spin", `${Math.round((Math.random() > 0.5 ? 1 : -1) * (360 + Math.random() * 360))}deg`);
      el.fxLayer.appendChild(piece);
      setTimeout(() => piece.remove(), 2900);
    }
  }

  function ensureResourceGrid() {
    if (Object.keys(state.resCardNodes).length === RESOURCES.length) return;
    el.resourceGrid.innerHTML = "";
    RESOURCES.forEach((r) => {
      const card = document.createElement("div");
      card.className = "res-card is-empty";
      card.style.background = r.color;
      card.innerHTML =
        `<div class="res-icon">${r.icon}</div>` +
        `<div class="res-count">0</div>` +
        `<div class="res-name">${r.label}</div>`;
      el.resourceGrid.appendChild(card);
      state.resCardNodes[r.id] = {
        card,
        countEl: card.querySelector(".res-count")
      };
    });
  }

  function resetAnimationState() {
    state.wasMyTurn = false;
    state.lastIncomingTradeId = null;
    state.wasMustDiscard = false;
    state.wasGameOver = false;
    state.hasHandBaseline = false;
    state.prevResources = {};
    state.prevDevCount = 0;
    state.prevVp = null;
    state.prevKnights = null;
    state.prevBonuses = { road: false, army: false };
    state.wasActionCardVisible = false;
    if (el.fxLayer) el.fxLayer.innerHTML = "";
  }

  let toastTimer = null;
  function showToast(msg) {
    PhoneSfx.error();
    el.toast.textContent = msg;
    el.toast.classList.remove("hidden");
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => el.toast.classList.add("hidden"), 3500);
  }

  function hasResources(handMap, costMap) {
    for (const [k, needed] of Object.entries(costMap)) {
      if ((handMap[k] || 0) < needed) return false;
    }
    return true;
  }

  function formatResMap(map) {
    const parts = RESOURCES
      .filter((r) => (map[r.id] || 0) > 0)
      .map((r) => `${map[r.id]}x ${r.label}`);
    return parts.length ? parts.join(", ") : "Brez";
  }

  function sendCommand(cmd) {
    if (!state.ws || state.ws.readyState !== WebSocket.OPEN) {
      showToast("Ni aktivne povezave s tablico.");
      return;
    }
    state.ws.send(JSON.stringify(cmd));
  }

  function wsUrl() {
    const proto = location.protocol === "https:" ? "wss:" : "ws:";
    return `${proto}//${location.host}/ws`;
  }

  function connectSocket(resetIdentity) {
    if (resetIdentity) {
      state.playerId = null;
      localStorage.removeItem("on_playerId");
    }
    state.manualDisconnect = false;
    clearTimeout(state.reconnectTimer);
    if (state.ws) {
      try { state.ws.close(); } catch (_) {}
      state.ws = null;
    }

    el.connectStatus.textContent = state.attempt === 0 ? "Povezovanje…" : "Ponovno povezovanje…";

    const ws = new WebSocket(wsUrl());
    state.ws = ws;

    ws.onopen = () => {
      state.connected = true;
      state.reconnecting = false;
      state.attempt = 0;
      el.connectStatus.textContent = "";
      sendCommand({
        type: "JoinGame",
        playerName: state.playerName,
        preferredColor: state.preferredColor,
        playerId: state.playerId
      });
      render();
    };

    ws.onmessage = (evt) => {
      let msg;
      try { msg = JSON.parse(evt.data); } catch (_) { return; }
      if (msg.type === "JoinAccepted") {
        state.playerId = msg.playerId;
        state.playerName = msg.playerName;
        state.preferredColor = msg.color;
        localStorage.setItem("on_playerId", msg.playerId);
        localStorage.setItem("on_playerName", msg.playerName);
        localStorage.setItem("on_color", msg.color);
      } else if (msg.type === "PublicBoardUpdate") {
        state.board = msg;
      } else if (msg.type === "PrivateHandUpdate") {
        state.hand = msg;
      } else if (msg.type === "ActionError") {
        showToast(msg.message);
      }
      render();
    };

    ws.onclose = () => {
      state.connected = false;
      state.ws = null;
      if (state.manualDisconnect) {
        render();
        return;
      }
      state.reconnecting = true;
      state.attempt += 1;
      const delayMs = Math.min(state.attempt * 1000, 5000);
      el.connectStatus.textContent = "Ponovno povezovanje…";
      render();
      state.reconnectTimer = setTimeout(() => connectSocket(false), delayMs);
    };

    ws.onerror = () => {
      if (state.attempt === 0) {
        el.connectStatus.textContent = "Strežnik na tablici trenutno ni dosegljiv.";
      }
    };
  }

  function disconnectManual() {
    state.manualDisconnect = true;
    clearTimeout(state.reconnectTimer);
    if (state.ws) {
      try { state.ws.close(); } catch (_) {}
      state.ws = null;
    }
    state.connected = false;
    state.reconnecting = false;
    state.board = null;
    state.hand = null;
    state.playerId = null;
    localStorage.removeItem("on_playerId");
    resetAnimationState();
    el.connectStatus.textContent = "";
    render();
  }

  document.addEventListener("visibilitychange", () => {
    if (document.visibilityState === "visible" && !state.manualDisconnect && !state.connected && state.playerId) {
      connectSocket(false);
    }
  });
  window.addEventListener("online", () => {
    if (!state.manualDisconnect && !state.connected && state.playerId) {
      connectSocket(false);
    }
  });

  function renderColorChips() {
    el.colorChips.innerHTML = "";
    COLORS.forEach((c) => {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = "chip" + (state.preferredColor === c.id ? " selected" : "");
      btn.innerHTML = `<span class="color-dot" style="background:${c.hex}"></span>${c.label}`;
      btn.onclick = () => {
        state.preferredColor = c.id;
        renderColorChips();
      };
      el.colorChips.appendChild(btn);
    });
  }

  function render() {
    const board = state.board;
    const pid = state.playerId;
    const inActiveGame = Boolean(board && pid && board.phase !== "LOBBY" && !state.manualDisconnect);

    el.connectView.classList.toggle("hidden", inActiveGame);
    el.controllerView.classList.toggle("hidden", !inActiveGame);

    if (!inActiveGame) {
      resetAnimationState();
      const inLobby = Boolean(state.connected && board && board.phase === "LOBBY");
      el.joinCard.classList.toggle("hidden", inLobby);
      el.lobbyCard.classList.toggle("hidden", !inLobby);
      if (inLobby) {
        el.lobbyPlayers.innerHTML = "";
        board.players.forEach((p) => {
          const cObj = COLORS.find((c) => c.id === p.barva) || COLORS[0];
          const row = document.createElement("div");
          row.className = "lobby-player";
          const botTag = p.botDifficulty ? ` [Bot]` : "";
          row.innerHTML = `<span class="color-dot" style="background:${cObj.hex}"></span><span>${escapeHtml(p.ime)}${botTag} (${SEAT_LABELS[p.smerSedenja] || p.smerSedenja})</span>`;
          el.lobbyPlayers.appendChild(row);
        });
      }
      return;
    }

    const me = board.players.find((p) => p.id === pid);
    const activePlayer = board.players.find((p) => p.id === board.activePlayerId);
    const isMyTurn = board.activePlayerId === pid;
    const hand = state.hand;
    const resources = (hand && hand.surovine) ? hand.surovine : {};

    const myColorHex = (COLORS.find((c) => c.id === (me && me.barva)) || COLORS[0]).hex;
    el.playerHeader.classList.toggle("is-my-turn", isMyTurn);
    el.hdrColorDot.style.background = myColorHex;
    el.hdrName.textContent = me ? me.ime : state.playerName;
    el.hdrConn.classList.toggle("hidden", state.connected);
    el.hdrConn.textContent = state.connected ? "" : "Ponovno povezovanje…";

    el.hdrTurnPill.classList.toggle("active", isMyTurn);
    el.hdrTurnPill.textContent = isMyTurn ? "NA VRSTI SI" : `Na vrsti: ${activePlayer ? activePlayer.ime : "-"}`;
    el.soundToggleBtn.textContent = state.muted ? "🔇" : "🔊";

    if (isMyTurn && !state.wasMyTurn && board.phase !== "KONEC_IGRE") {
      PhoneSfx.yourTurn();
      restartAnim(el.playerHeader, "anim-turn-start", 950);
      vibrate([35, 45, 35]);
    }
    state.wasMyTurn = isMyTurn;

    const totalVp = hand ? hand.skupneTockeZmage : (me ? me.javneTockeZmage : 0);
    const knightsCount = me ? me.odigraniVitezi : 0;
    el.statVp.textContent = `${totalVp} / 10`;
    el.statKnights.textContent = String(knightsCount);

    if (state.hasHandBaseline) {
      if (state.prevVp !== null && totalVp > state.prevVp) {
        restartAnim(el.statVp, "anim-vp-up", 650);
        spawnDeltaBadge(el.statVp, `+${totalVp - state.prevVp} TZ`, true);
      }
      if (state.prevKnights !== null && knightsCount > state.prevKnights) {
        restartAnim(el.statKnights, "anim-vp-up", 550);
      }
    }

    const hasRoadBonus = Boolean(me && me.imaNajdaljsoCesto);
    const hasArmyBonus = Boolean(me && me.imaNajvecjoVojsko);
    const earnedRoad = state.hasHandBaseline && hasRoadBonus && !state.prevBonuses.road;
    const earnedArmy = state.hasHandBaseline && hasArmyBonus && !state.prevBonuses.army;

    el.statBonuses.innerHTML = "";
    if (hasRoadBonus) {
      el.statBonuses.innerHTML += `<span class="bonus-tag${earnedRoad ? " anim-pop" : ""}">Najdaljša cesta (+2)</span>`;
    }
    if (hasArmyBonus) {
      el.statBonuses.innerHTML += `<span class="bonus-tag${earnedArmy ? " anim-pop" : ""}">Največja vojska (+2)</span>`;
    }

    el.phaseTitle.textContent = PHASE_LABELS[board.phase] || board.phase;
    let hint = "";
    if (isMyTurn && board.phase === "ZACETNA_POSTAVITEV_NASELJA") {
      hint = "Na tablici tapni označeno križišče za postavitev naselja.";
    } else if (isMyTurn && board.phase === "ZACETNA_POSTAVITEV_CESTE") {
      hint = "Na tablici tapni označeni rob za postavitev ceste.";
    } else if (isMyTurn && board.phase === "PREMIK_ROPARJA") {
      hint = "Na tablici tapni polje, kamor želiš prestaviti roparja.";
    } else if (isMyTurn && board.phase === "GRADNJA_CEST_KARTA") {
      hint = "Na tablici izberi rob za brezplačno cesto.";
    } else if (isMyTurn && board.activeBuildIntent !== "NONE") {
      hint = "Na tablici tapni označeno mesto za gradnjo.";
    } else if (board.actionLog && board.actionLog.length) {
      hint = board.actionLog[board.actionLog.length - 1];
    }
    el.phaseHint.textContent = hint;
    el.cancelIntentBtn.classList.toggle("hidden", !(isMyTurn && board.phase === "GLAVNA_FAZA" && board.activeBuildIntent !== "NONE"));

    // Resources (persistent DOM nodes + prominent flying card animations)
    ensureResourceGrid();
    let totalRes = 0;
    const gainItems = [];
    const lossItems = [];

    RESOURCES.forEach((r) => {
      const cnt = resources[r.id] || 0;
      totalRes += cnt;
      const node = state.resCardNodes[r.id];
      if (!node) return;
      node.countEl.textContent = String(cnt);
      node.card.classList.toggle("is-empty", cnt === 0);

      if (state.hasHandBaseline && hand) {
        const prevCnt = state.prevResources[r.id] || 0;
        const delta = cnt - prevCnt;
        if (delta > 0) {
          gainItems.push({ res: r, cardEl: node.card, countEl: node.countEl, amount: delta });
        } else if (delta < 0) {
          lossItems.push({ res: r, cardEl: node.card, countEl: node.countEl, amount: -delta });
        }
      }
    });
    el.resTotal.textContent = String(totalRes);

    if (gainItems.length > 0) {
      spawnEdgeFlash(true);
      spawnFlyingCardBatch(gainItems, "in");
      PhoneSfx.cardGain();
      vibrate(25);
    }
    if (lossItems.length > 0) {
      if (gainItems.length === 0) spawnEdgeFlash(false);
      spawnFlyingCardBatch(lossItems, "out");
      PhoneSfx.cardLoss();
      vibrate([18, 28, 18]);
    }

    // Actions
    const showActionCard = isMyTurn && (board.phase === "MET_KOCK" || board.phase === "GLAVNA_FAZA");
    el.actionCard.classList.toggle("hidden", !showActionCard);
    if (showActionCard && !state.wasActionCardVisible) {
      restartAnim(el.actionCard, "card-enter", 300);
    }
    state.wasActionCardVisible = showActionCard;
    el.rollDiceBtn.classList.toggle("hidden", !(isMyTurn && board.phase === "MET_KOCK"));
    el.mainPhaseActions.classList.toggle("hidden", !(isMyTurn && board.phase === "GLAVNA_FAZA"));

    if (isMyTurn && board.phase === "GLAVNA_FAZA") {
      const myRoads = (board.roads || []).filter((r) => r.playerId === pid).length;
      const mySettlements = (board.buildings || []).filter((b) => b.playerId === pid && b.type === "NASELJE").length;
      const myCities = (board.buildings || []).filter((b) => b.playerId === pid && b.type === "MESTO").length;

      el.btnBuildRoad.querySelector(".build-name").textContent = `Cesta (${myRoads}/15)`;
      el.btnBuildRoad.disabled = !hasResources(resources, COSTS.ROAD);
      el.btnBuildRoad.classList.toggle("active", board.activeBuildIntent === "ROAD");

      el.btnBuildSettlement.querySelector(".build-name").textContent = `Naselje (${mySettlements}/5)`;
      el.btnBuildSettlement.disabled = !hasResources(resources, COSTS.SETTLEMENT);
      el.btnBuildSettlement.classList.toggle("active", board.activeBuildIntent === "SETTLEMENT");

      el.btnBuildCity.querySelector(".build-name").textContent = `Mesto (${myCities}/4)`;
      el.btnBuildCity.disabled = !hasResources(resources, COSTS.CITY);
      el.btnBuildCity.classList.toggle("active", board.activeBuildIntent === "CITY");

      el.btnBuyDev.disabled = !(hasResources(resources, COSTS.DEV_CARD) && board.devCardsRemaining > 0);
      el.devCostLabel.textContent = `1 Volna, 1 Žito, 1 Ruda (${board.devCardsRemaining})`;

      const hasActiveOffer = Boolean(board.activeTradeOffer);
      el.openTradeBtn.classList.toggle("hidden", hasActiveOffer);
      el.cancelTradeBtn.classList.toggle("hidden", !hasActiveOffer);
    }

    // Dev Cards
    const cards = (hand && hand.razvojneKarte) ? hand.razvojneKarte : [];
    const gainedDevCount = state.hasHandBaseline ? Math.max(0, cards.length - state.prevDevCount) : 0;
    el.devCount.textContent = String(cards.length);
    el.devCardsList.innerHTML = "";
    if (cards.length === 0) {
      el.devCardsList.innerHTML = `<div class="card muted-text">Nimaš razvojnih kart.</div>`;
    } else {
      const canPlayTurn = isMyTurn &&
        (board.phase === "MET_KOCK" || board.phase === "GLAVNA_FAZA") &&
        !board.playedDevCardThisTurn;

      cards.forEach((c, idx) => {
        const info = DEV_INFO[c.type] || { title: c.type, desc: "" };
        const isVp = c.type === "TOCKA_ZMAGE";
        const boughtThisTurn = c.boughtOnTurn >= board.turnNumber;
        const playable = canPlayTurn && !isVp && !boughtThisTurn;
        const isNewlyDealt = gainedDevCount > 0 && idx >= cards.length - gainedDevCount;

        const item = document.createElement("div");
        item.className = "dev-item" + (isNewlyDealt ? " anim-deal" : "");
        const left = document.createElement("div");
        left.innerHTML = `<div class="dev-title">${info.title}</div><div class="dev-desc">${info.desc}</div>` +
          ((boughtThisTurn && !isVp) ? `<div class="dev-wait">Kupljena v tem krogu (na voljo v naslednjem)</div>` : "");
        item.appendChild(left);

        if (!isVp) {
          const btn = document.createElement("button");
          btn.className = "btn btn-primary";
          btn.textContent = "Odigraj";
          btn.disabled = !playable;
          btn.onclick = () => onPlayDevCardClick(c.type);
          item.appendChild(btn);
        }
        el.devCardsList.appendChild(item);
      });
      if (gainedDevCount > 0) {
        PhoneSfx.devCard();
        vibrate(30);
      }
    }

    // Mandatory discard modal
    const mustDiscard = hand ? hand.mustDiscardCount : 0;
    const showDiscard = board.phase === "CAKANJE_NA_ODLAGANJE" && mustDiscard > 0;
    if (showDiscard && !state.wasMustDiscard) {
      PhoneSfx.discardAlert();
    }
    state.wasMustDiscard = showDiscard;
    el.discardModal.classList.toggle("hidden", !showDiscard);
    if (showDiscard) {
      renderDiscardModal(mustDiscard, resources);
    } else {
      state.discardSel = {};
    }

    // Incoming trade modal
    const tr = board.activeTradeOffer;
    const showIncoming = Boolean(
      tr && tr.fromPlayerId !== pid && !(tr.declinedByPlayerIds || []).includes(pid)
    );
    if (showIncoming && tr.id !== state.lastIncomingTradeId) {
      state.lastIncomingTradeId = tr.id;
      PhoneSfx.tradeOffer();
    } else if (!tr) {
      state.lastIncomingTradeId = null;
    }
    el.incomingTradeModal.classList.toggle("hidden", !showIncoming);
    if (showIncoming) {
      const proposer = board.players.find((p) => p.id === tr.fromPlayerId);
      el.incomingTradeTitle.textContent = `Trgovinska ponudba: ${proposer ? proposer.ime : "Soigralec"}`;
      el.incomingOfferText.textContent = formatResMap(tr.offer || {});
      el.incomingRequestText.textContent = formatResMap(tr.request || {});
      const canAccept = hasResources(resources, tr.request || {});
      el.incomingTradeWarn.classList.toggle("hidden", canAccept);
      el.acceptTradeBtn.disabled = !canAccept;
      el.acceptTradeBtn.onclick = () => sendCommand({ type: "RespondTrade", tradeId: tr.id, playerId: pid, accepted: true });
      el.declineTradeBtn.onclick = () => sendCommand({ type: "RespondTrade", tradeId: tr.id, playerId: pid, accepted: false });
    }

    // Victory modal
    const isGameOver = board.phase === "KONEC_IGRE";
    if (isGameOver && !state.wasGameOver) {
      PhoneSfx.victory();
      if (board.winnerId === pid) {
        spawnConfetti();
        vibrate([60, 50, 90]);
      }
    }
    state.wasGameOver = isGameOver;
    el.victoryModal.classList.toggle("hidden", !isGameOver);
    if (isGameOver) {
      const winner = board.players.find((p) => p.id === board.winnerId);
      el.victoryHeadline.textContent = board.winnerId === pid
        ? "Čestitke! Zmagal si!"
        : `Zmagal je ${winner ? winner.ime : "soigralec"}.`;
      el.victoryVp.textContent = `Tvoje skupne točke zmage: ${totalVp}`;
    }

    if (hand) {
      const snap = {};
      RESOURCES.forEach((r) => { snap[r.id] = resources[r.id] || 0; });
      state.prevResources = snap;
      state.prevDevCount = cards.length;
      state.prevVp = totalVp;
      state.prevKnights = knightsCount;
      state.prevBonuses = { road: hasRoadBonus, army: hasArmyBonus };
      state.hasHandBaseline = true;
    }

    if (!el.tradeModal.classList.contains("hidden")) {
      renderTradeModal();
    }
  }

  function renderDiscardModal(required, resources) {
    let sum = 0;
    RESOURCES.forEach((r) => {
      const have = resources[r.id] || 0;
      const cur = Math.min(state.discardSel[r.id] || 0, have);
      state.discardSel[r.id] = cur;
      sum += cur;
    });
    el.discardSubtitle.textContent = `Imaš več kot 7 kart. Izberi natanko ${required} kart (${sum} / ${required}):`;
    el.discardRows.innerHTML = "";
    RESOURCES.forEach((r) => {
      const have = resources[r.id] || 0;
      if (have <= 0) return;
      const cur = state.discardSel[r.id] || 0;
      const row = document.createElement("div");
      row.className = "stepper-row";
      row.innerHTML = `<span>${r.label} (imaš ${have})</span>`;
      const ctrl = document.createElement("div");
      ctrl.className = "stepper-controls";
      const minus = document.createElement("button");
      minus.className = "stepper-btn";
      minus.textContent = "-";
      minus.disabled = cur <= 0;
      minus.onclick = () => { state.discardSel[r.id] = cur - 1; renderDiscardModal(required, resources); };
      const val = document.createElement("span");
      val.className = "stepper-val";
      val.textContent = String(cur);
      const plus = document.createElement("button");
      plus.className = "stepper-btn";
      plus.textContent = "+";
      plus.disabled = cur >= have || sum >= required;
      plus.onclick = () => { state.discardSel[r.id] = cur + 1; renderDiscardModal(required, resources); };
      ctrl.append(minus, val, plus);
      row.appendChild(ctrl);
      el.discardRows.appendChild(row);
    });
    el.confirmDiscardBtn.disabled = sum !== required;
  }

  function renderTradeModal() {
    const hand = state.hand || {};
    const resources = hand.surovine || {};
    const ratios = hand.tradeRatios || {};

    el.tabBankBtn.classList.toggle("active", state.tradeTab === "bank");
    el.tabPlayersBtn.classList.toggle("active", state.tradeTab === "players");
    el.tabBankPane.classList.toggle("hidden", state.tradeTab !== "bank");
    el.tabPlayersPane.classList.toggle("hidden", state.tradeTab !== "players");

    if (state.tradeTab === "bank") {
      const ratio = ratios[state.bankGive] || 4;
      el.bankGiveLabel.textContent = `Daj (${ratio}:1):`;
      el.bankGiveChips.innerHTML = "";
      el.bankGetChips.innerHTML = "";
      RESOURCES.forEach((r) => {
        const rr = ratios[r.id] || 4;
        const b1 = document.createElement("button");
        b1.className = "chip" + (state.bankGive === r.id ? " selected" : "");
        b1.textContent = `${r.label} (${rr}:1)`;
        b1.onclick = () => { state.bankGive = r.id; renderTradeModal(); };
        el.bankGiveChips.appendChild(b1);

        const b2 = document.createElement("button");
        b2.className = "chip" + (state.bankGet === r.id ? " selected" : "");
        b2.textContent = r.label;
        b2.onclick = () => { state.bankGet = r.id; renderTradeModal(); };
        el.bankGetChips.appendChild(b2);
      });
      const giveLabel = (RESOURCES.find((r) => r.id === state.bankGive) || {}).label;
      const getLabel = (RESOURCES.find((r) => r.id === state.bankGet) || {}).label;
      el.confirmBankTradeBtn.textContent = `Zamenjaj ${ratio}x ${giveLabel} za 1x ${getLabel}`;
      el.confirmBankTradeBtn.disabled = state.bankGive === state.bankGet || (resources[state.bankGive] || 0) < ratio;
    } else {
      el.tradeOfferRows.innerHTML = "";
      el.tradeRequestRows.innerHTML = "";
      RESOURCES.forEach((r) => {
        const have = resources[r.id] || 0;
        const offerVal = Math.min(state.offerSel[r.id] || 0, have);
        state.offerSel[r.id] = offerVal;
        if (have > 0) {
          el.tradeOfferRows.appendChild(buildStepperRow(`${r.label} (${have})`, offerVal, have, (next) => {
            state.offerSel[r.id] = next;
            renderTradeModal();
          }));
        }
        const reqVal = state.requestSel[r.id] || 0;
        el.tradeRequestRows.appendChild(buildStepperRow(r.label, reqVal, 99, (next) => {
          state.requestSel[r.id] = next;
          renderTradeModal();
        }));
      });
      const hasOffer = Object.values(state.offerSel).some((v) => v > 0);
      const hasReq = Object.values(state.requestSel).some((v) => v > 0);
      el.sendTradeBtn.disabled = !(hasOffer && hasReq);
    }
  }

  function buildStepperRow(label, value, maxVal, onChange) {
    const row = document.createElement("div");
    row.className = "stepper-row";
    row.innerHTML = `<span>${label}</span>`;
    const ctrl = document.createElement("div");
    ctrl.className = "stepper-controls";
    const minus = document.createElement("button");
    minus.className = "stepper-btn";
    minus.textContent = "-";
    minus.disabled = value <= 0;
    minus.onclick = () => onChange(value - 1);
    const val = document.createElement("span");
    val.className = "stepper-val";
    val.textContent = String(value);
    const plus = document.createElement("button");
    plus.className = "stepper-btn";
    plus.textContent = "+";
    plus.disabled = value >= maxVal;
    plus.onclick = () => onChange(value + 1);
    ctrl.append(minus, val, plus);
    row.appendChild(ctrl);
    return row;
  }

  function onPlayDevCardClick(cardType) {
    if (cardType === "LETO_OBILJA" || cardType === "MONOPOL") {
      state.devPickerType = cardType;
      state.devPickerR1 = "LES";
      state.devPickerR2 = "GLINA";
      renderDevPickerModal();
      el.devPickerModal.classList.remove("hidden");
    } else {
      sendCommand({ type: "PlayDevCard", playerId: state.playerId, cardType, params: {} });
    }
  }

  function renderDevPickerModal() {
    const isPlenty = state.devPickerType === "LETO_OBILJA";
    el.devPickerTitle.textContent = (DEV_INFO[state.devPickerType] || {}).title || "";
    el.devPickerLabel1.textContent = isPlenty ? "Izberi 1. surovino:" : "Izberi surovino za monopol:";
    el.devPickerGroup2.classList.toggle("hidden", !isPlenty);

    el.devPickerChips1.innerHTML = "";
    el.devPickerChips2.innerHTML = "";
    RESOURCES.forEach((r) => {
      const c1 = document.createElement("button");
      c1.className = "chip" + (state.devPickerR1 === r.id ? " selected" : "");
      c1.textContent = r.label;
      c1.onclick = () => { state.devPickerR1 = r.id; renderDevPickerModal(); };
      el.devPickerChips1.appendChild(c1);

      if (isPlenty) {
        const c2 = document.createElement("button");
        c2.className = "chip" + (state.devPickerR2 === r.id ? " selected" : "");
        c2.textContent = r.label;
        c2.onclick = () => { state.devPickerR2 = r.id; renderDevPickerModal(); };
        el.devPickerChips2.appendChild(c2);
      }
    });
  }

  function escapeHtml(str) {
    return String(str)
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
  }

  // Event bindings
  document.addEventListener("pointerdown", () => PhoneSfx.unlock(), { once: true });
  el.soundToggleBtn.onclick = () => {
    state.muted = !state.muted;
    localStorage.setItem("on_muted", state.muted ? "1" : "0");
    if (!state.muted) PhoneSfx.unlock();
    render();
  };

  el.nameInput.value = state.playerName;
  renderColorChips();

  el.joinBtn.onclick = () => {
    const name = el.nameInput.value.trim() || "Igralec";
    const sameName = name.toLowerCase() === (localStorage.getItem("on_playerName") || "").toLowerCase();
    state.playerName = name;
    state.attempt = 0;
    connectSocket(!sameName);
  };

  el.leaveLobbyBtn.onclick = disconnectManual;
  el.victoryBackBtn.onclick = disconnectManual;

  el.rollDiceBtn.onclick = () => sendCommand({ type: "RollDice", playerId: state.playerId });
  el.cancelIntentBtn.onclick = () => sendCommand({ type: "SelectBuildIntent", playerId: state.playerId, intent: "NONE" });

  [el.btnBuildRoad, el.btnBuildSettlement, el.btnBuildCity].forEach((btn) => {
    btn.onclick = () => {
      const intent = btn.dataset.intent;
      const cur = state.board && state.board.activeBuildIntent;
      sendCommand({ type: "SelectBuildIntent", playerId: state.playerId, intent: cur === intent ? "NONE" : intent });
    };
  });

  el.btnBuyDev.onclick = () => sendCommand({ type: "BuyDevCard", playerId: state.playerId });
  el.endTurnBtn.onclick = () => sendCommand({ type: "EndTurn", playerId: state.playerId });
  el.cancelTradeBtn.onclick = () => sendCommand({ type: "CancelTrade", playerId: state.playerId });

  el.confirmDiscardBtn.onclick = () => {
    sendCommand({ type: "DiscardCards", playerId: state.playerId, cards: { ...state.discardSel } });
  };

  el.openTradeBtn.onclick = () => {
    state.offerSel = {};
    state.requestSel = {};
    state.tradeTab = "bank";
    el.tradeModal.classList.remove("hidden");
    renderTradeModal();
  };
  el.closeTradeBtn.onclick = () => el.tradeModal.classList.add("hidden");
  el.tabBankBtn.onclick = () => { state.tradeTab = "bank"; renderTradeModal(); };
  el.tabPlayersBtn.onclick = () => { state.tradeTab = "players"; renderTradeModal(); };
  el.confirmBankTradeBtn.onclick = () => {
    const ratio = ((state.hand && state.hand.tradeRatios) || {})[state.bankGive] || 4;
    sendCommand({
      type: "BankTrade",
      playerId: state.playerId,
      giveResource: state.bankGive,
      giveCount: ratio,
      receiveResource: state.bankGet
    });
    el.tradeModal.classList.add("hidden");
  };
  el.sendTradeBtn.onclick = () => {
    const offer = {};
    const request = {};
    for (const [k, v] of Object.entries(state.offerSel)) if (v > 0) offer[k] = v;
    for (const [k, v] of Object.entries(state.requestSel)) if (v > 0) request[k] = v;
    sendCommand({ type: "ProposeTrade", fromPlayerId: state.playerId, offer, request });
    el.tradeModal.classList.add("hidden");
  };

  el.devPickerCancel.onclick = () => el.devPickerModal.classList.add("hidden");
  el.openRulesConnectBtn.onclick = () => el.rulesModal.classList.remove("hidden");
  el.openRulesGameBtn.onclick = () => el.rulesModal.classList.remove("hidden");
  el.closeRulesBtn.onclick = () => el.rulesModal.classList.add("hidden");
  el.rulesModal.onclick = (evt) => {
    if (evt.target === el.rulesModal) el.rulesModal.classList.add("hidden");
  };
  el.devPickerConfirm.onclick = () => {
    const isPlenty = state.devPickerType === "LETO_OBILJA";
    sendCommand({
      type: "PlayDevCard",
      playerId: state.playerId,
      cardType: state.devPickerType,
      params: isPlenty
        ? { resource1: state.devPickerR1, resource2: state.devPickerR2 }
        : { resource1: state.devPickerR1 }
    });
    el.devPickerModal.classList.add("hidden");
  };

  // Auto-reconnect if player already had a session
  if (state.playerId) {
    connectSocket(false);
  } else {
    render();
  }
})();
