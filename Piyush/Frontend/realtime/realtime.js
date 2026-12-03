const API_BASE = window.location.port === '8080' ? '' : 'http://localhost:8080';
const el = (id) => document.getElementById(id);

const session = JSON.parse(localStorage.getItem('typerace_session') || 'null');
let stompClient = null;
let passageText = '';
let lastSentValue = '';
let sequenceNumber = 0;
let raceActive = false;
let batchTimer = null;
let sfxEnabled = true;
let audioCtx = null;

function playTone(freq, duration = 0.08, type = 'sine', gainVal = 0.05) {
    if (!sfxEnabled) return;
    try {
        if (!audioCtx) audioCtx = new (window.AudioContext || window.webkitAudioContext)();
        const osc = audioCtx.createOscillator();
        const gain = audioCtx.createGain();
        osc.type = type;
        osc.frequency.setValueAtTime(freq, audioCtx.currentTime);
        gain.gain.setValueAtTime(gainVal, audioCtx.currentTime);
        gain.gain.exponentialRampToValueAtTime(0.001, audioCtx.currentTime + duration);
        osc.connect(gain);
        gain.connect(audioCtx.destination);
        osc.start();
        osc.stop(audioCtx.currentTime + duration);
    } catch (_) {}
}

el('btn-sound-toggle')?.addEventListener('click', () => {
    sfxEnabled = !sfxEnabled;
    el('btn-sound-toggle').textContent = sfxEnabled ? '🔊 SFX ON' : '🔇 SFX OFF';
});

if (!session || session.status === 'OFFLINE') {
    el('no-session-card').classList.remove('hidden');
} else {
    el('arena-container').classList.remove('hidden');
    el('rt-room-code').textContent = session.roomCode;
    el('rt-username').textContent = session.players?.find(p => p.racerId === session.racerId)?.username || 'Racer';
    el('rt-room-status').textContent = session.status;
    updateButtons(session.status, session.players);
    renderLobbyPlayers(session.players);
    connectWs();
}

function updateButtons(status, players) {
    const isHost = session.racerId === session.hostRacerId;
    const startBtn = el('btn-start-race');
    const resetBtn = el('btn-reset-room');

    if (isHost && status === 'WAITING') {
        startBtn.classList.remove('hidden');
        startBtn.disabled = !players || players.length < 2;
        startBtn.textContent = players && players.length < 2 ? 'Need 2+ Racers' : 'Start Race';
    } else {
        startBtn.classList.add('hidden');
    }

    if (isHost && status === 'FINISHED') {
        resetBtn.classList.remove('hidden');
    } else {
        resetBtn.classList.add('hidden');
    }
}

function connectWs() {
    const socket = new SockJS(`${API_BASE}/ws`);
    stompClient = Stomp.over(socket);
    stompClient.debug = null;

    stompClient.connect({}, () => {
        el('rt-ws-status').textContent = 'Arena connected';
        stompClient.send(`/app/rooms/${session.roomCode}/register`, {}, JSON.stringify({
            racerId: session.racerId,
            raceId: session.currentRaceId
        }));

        stompClient.subscribe(`/topic/rooms/${session.roomCode}`, (msg) => {
            handleRoomEvent(JSON.parse(msg.body));
        });
        subscribeRace(session.currentRaceId);
    }, () => {
        el('rt-ws-status').textContent = 'Disconnected';
    });
}

function subscribeRace(raceId) {
    if (!stompClient || !raceId) return;
    stompClient.subscribe(`/topic/races/${raceId}`, (msg) => {
        handleRaceEvent(JSON.parse(msg.body));
    });
}

function handleRoomEvent(ev) {
    if (ev.eventType === 'PLAYER_JOINED' || ev.eventType === 'PLAYER_DISCONNECTED') {
        session.players = ev.players;
        localStorage.setItem('typerace_session', JSON.stringify(session));
        if (!raceActive) renderLobbyPlayers(ev.players);
        updateButtons(el('rt-room-status').textContent, ev.players);
    } else if (ev.eventType === 'ROOM_OFFLINE') {
        raceActive = false;
        el('rt-room-status').textContent = 'OFFLINE';
        el('typing-input').disabled = true;
        el('race-alert').textContent = 'Room went offline after 5 minutes of inactivity.';
        el('btn-start-race').classList.add('hidden');
        session.status = 'OFFLINE';
        localStorage.setItem('typerace_session', JSON.stringify(session));
    } else if (ev.eventType === 'ROOM_RESET') {
        session.currentRaceId = ev.raceId;
        session.status = 'WAITING';
        localStorage.setItem('typerace_session', JSON.stringify(session));
        raceActive = false;
        passageText = '';
        lastSentValue = '';
        sequenceNumber = 0;
        el('victory-banner').classList.add('hidden');
        el('rt-room-status').textContent = 'WAITING';
        el('passage-display').textContent = 'New race ready! Waiting for host to start...';
        el('typing-input').value = '';
        el('typing-input').disabled = true;
        updateButtons('WAITING', ev.players);
        renderLobbyPlayers(ev.players);
        subscribeRace(ev.raceId);
    } else if (ev.eventType === 'COUNTDOWN') {
        el('rt-room-status').textContent = 'COUNTDOWN';
        el('btn-start-race').classList.add('hidden');
        el('countdown-overlay').classList.remove('hidden');
        el('countdown-number').textContent = ev.countdown;
        playTone(520, 0.12, 'triangle', 0.07);
    } else if (ev.eventType === 'RACE_STARTED') {
        passageText = ev.passageText;
        raceActive = true;
        lastSentValue = '';
        sequenceNumber = 0;
        el('rt-room-status').textContent = 'IN_PROGRESS';
        el('countdown-number').textContent = 'GO!';
        playTone(880, 0.25, 'sawtooth', 0.06);
        setTimeout(() => el('countdown-overlay').classList.add('hidden'), 600);
        const input = el('typing-input');
        input.value = '';
        input.disabled = false;
        input.focus();
        renderPassage('');
        renderStandings(ev.standings || []);
    } else if (ev.eventType === 'RACE_FINISHED') {
        finishUi(ev.standings);
    }
}

function handleRaceEvent(ev) {
    if (ev.eventType === 'PROGRESS_UPDATED' || ev.eventType === 'PLAYER_DISCONNECTED') {
        renderStandings(ev.standings);
    } else if (ev.eventType === 'SUSPICIOUS_INPUT') {
        el('race-alert').textContent = `⚠️ ${ev.username}: ${ev.reason}`;
    } else if (ev.eventType === 'RACE_FINISHED') {
        finishUi(ev.standings);
    }
}

function finishUi(standings) {
    raceActive = false;
    el('rt-room-status').textContent = 'FINISHED';
    el('typing-input').disabled = true;
    el('victory-banner').classList.remove('hidden');
    playTone(720, 0.18, 'triangle', 0.07);
    if (standings) renderStandings(standings);
    updateButtons('FINISHED', session.players);
}

el('btn-start-race').addEventListener('click', () => {
    stompClient.send(`/app/rooms/${session.roomCode}/start`, {}, JSON.stringify({
        racerId: session.racerId
    }));
});

el('btn-reset-room').addEventListener('click', async () => {
    await fetch(`${API_BASE}/api/rooms/${session.roomCode}/reset?racerId=${session.racerId}`, {
        method: 'POST'
    });
});

el('typing-input').addEventListener('input', () => {
    if (!raceActive) return;
    playTone(320, 0.025, 'sine', 0.02);
    const current = el('typing-input').value;
    renderPassage(current);
    if (!batchTimer) batchTimer = setTimeout(flushBatch, 140);
    if (current === passageText) {
        clearTimeout(batchTimer);
        batchTimer = null;
        flushBatch();
    }
});

function flushBatch() {
    batchTimer = null;
    if (!raceActive || !stompClient) return;
    const current = el('typing-input').value;
    if (current === lastSentValue) return;

    let prefix = 0;
    const minLen = Math.min(lastSentValue.length, current.length);
    while (prefix < minLen && lastSentValue[prefix] === current[prefix]) prefix++;

    let bs = lastSentValue.length - prefix;
    const added = current.slice(prefix);
    let offset = 0;

    while (offset < added.length || bs > 0) {
        const bsChunk = Math.min(15, bs);
        const textChunk = added.slice(offset, offset + Math.max(1, 16 - bsChunk));
        sequenceNumber += 1;
        stompClient.send(`/app/races/${session.currentRaceId}/input`, {}, JSON.stringify({
            racerId: session.racerId,
            sequenceNumber,
            text: textChunk,
            backspaceCount: bsChunk
        }));
        offset += textChunk.length;
        bs -= bsChunk;
    }
    lastSentValue = current;
}

function renderPassage(typed) {
    const targetWords = passageText.split(' ');
    const typedWords = typed.length > 0 ? typed.split(' ') : [];
    const activeWordIdx = Math.max(0, typedWords.length - 1);

    let html = '';
    for (let w = 0; w < targetWords.length; w++) {
        const tWord = targetWords[w];
        const uWord = w < typedWords.length ? typedWords[w] : null;
        for (let i = 0; i < tWord.length; i++) {
            const ch = tWord[i].replace(/&/g, '&amp;').replace(/</g, '&lt;');
            if (uWord === null) {
                html += `<span class="char-pending">${ch}</span>`;
            } else if (i < uWord.length) {
                html += `<span class="${uWord[i] === tWord[i] ? 'char-correct' : 'char-wrong'}">${ch}</span>`;
            } else if (w === activeWordIdx && i === uWord.length) {
                html += `<span class="char-current">${ch}</span>`;
            } else {
                html += `<span class="char-pending">${ch}</span>`;
            }
        }
        if (w < targetWords.length - 1) html += ' ';
    }
    el('passage-display').innerHTML = html;
}

function renderLobbyPlayers(players) {
    el('standings-list').innerHTML = (players || []).map((p, i) => `
        <div class="lane ${p.racerId === session.racerId ? 'lane-me' : ''}">
            <div class="lane-top">
                <strong>#${i + 1} ${p.username} ${p.host ? '👑' : ''}</strong>
                <span>${p.connected ? '🟢 Ready' : '🔴 Offline'}</span>
            </div>
            <div class="track-road">
                <div class="track-fill" style="width:0%"></div>
                <span class="car-marker" style="left:2%">🏎️</span>
            </div>
        </div>
    `).join('');
}

function renderStandings(standings) {
    const me = standings.find(s => s.racerId === session.racerId);
    if (me) {
        el('my-wpm').textContent = me.wpm.toFixed(1);
        el('my-acc').textContent = `${me.accuracy.toFixed(1)}%`;
        el('my-pct').textContent = `${me.progressPercent.toFixed(0)}%`;
    }
    el('standings-list').innerHTML = standings.map(s => {
        const clamped = Math.max(2, Math.min(98, s.progressPercent));
        return `
        <div class="lane ${s.racerId === session.racerId ? 'lane-me' : ''}">
            <div class="lane-top">
                <strong>#${s.rank} ${s.username}</strong>
                <div class="lane-stats">
                    <span>${s.connected ? '🟢' : '🔴'}</span>
                    <span><strong>${s.wpm.toFixed(1)}</strong> WPM</span>
                    <span><strong>${s.accuracy.toFixed(1)}%</strong> Acc</span>
                    <span>${s.progressPercent.toFixed(0)}%</span>
                    <span>[${s.completionStatus}]</span>
                </div>
            </div>
            <div class="track-road">
                <div class="track-fill" style="width:${s.progressPercent}%"></div>
                <span class="car-marker" style="left:${clamped}%">🏎️</span>
            </div>
        </div>`;
    }).join('');
}
