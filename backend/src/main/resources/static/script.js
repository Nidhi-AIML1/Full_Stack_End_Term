const state = {
    racerId: null,
    username: '',
    roomCode: null,
    raceId: null,
    hostRacerId: null,
    stompClient: null,
    passageText: '',
    lastSentValue: '',
    sequenceNumber: 0,
    raceActive: false,
    batchTimer: null
};

const el = (id) => document.getElementById(id);

function showToast(msg) {
    const toast = el('toast');
    toast.textContent = msg;
    toast.classList.remove('hidden');
    setTimeout(() => toast.classList.add('hidden'), 3200);
}

// Navigation tabs
document.querySelectorAll('.nav-btn').forEach(btn => {
    btn.addEventListener('click', () => {
        document.querySelectorAll('.nav-btn').forEach(b => b.classList.remove('active'));
        document.querySelectorAll('.tab-panel').forEach(p => p.classList.add('hidden'));
        btn.classList.add('active');
        const tab = btn.dataset.tab;
        el(`tab-${tab}`).classList.remove('hidden');

        if (tab === 'leaderboard') loadLeaderboard('daily');
        if (tab === 'admin') loadFlaggedResults();
        if (tab === 'profile' && state.username) {
            el('profile-search-input').value = state.username;
            loadProfileByUsername(state.username);
        }
    });
});

// API helper
async function apiFetch(url, options = {}) {
    const res = await fetch(url, {
        headers: { 'Content-Type': 'application/json' },
        ...options
    });
    const data = await res.json();
    if (!res.ok) {
        throw new Error(data.message || 'Request failed');
    }
    return data;
}

function getUsernameOrWarn() {
    const name = el('username-input').value.trim();
    if (name.length < 2) {
        showToast('Please enter a username (at least 2 characters)');
        return null;
    }
    state.username = name;
    return name;
}

// Create Room
el('btn-create-room').addEventListener('click', async () => {
    const username = getUsernameOrWarn();
    if (!username) return;
    try {
        const room = await apiFetch('/api/rooms', {
            method: 'POST',
            body: JSON.stringify({
                username,
                roomType: el('room-type-select').value,
                difficulty: el('difficulty-select').value,
                maxPlayers: parseInt(el('max-players-select').value, 10)
            })
        });
        enterRoom(room);
    } catch (err) {
        showToast(err.message);
    }
});

// Join Room by Code
el('btn-join-room').addEventListener('click', async () => {
    const username = getUsernameOrWarn();
    if (!username) return;
    const code = el('join-code-input').value.trim().toUpperCase();
    if (!code) {
        showToast('Please enter a room code');
        return;
    }
    try {
        const room = await apiFetch(`/api/rooms/${code}/join`, {
            method: 'POST',
            body: JSON.stringify({ username })
        });
        enterRoom(room);
    } catch (err) {
        showToast(err.message);
    }
});

// Public Matchmaking
el('btn-matchmaking').addEventListener('click', async () => {
    const username = getUsernameOrWarn();
    if (!username) return;
    try {
        const room = await apiFetch('/api/matchmaking/join', {
            method: 'POST',
            body: JSON.stringify({ username })
        });
        enterRoom(room);
    } catch (err) {
        showToast(err.message);
    }
});

function enterRoom(room) {
    state.racerId = room.racerId;
    state.roomCode = room.roomCode;
    state.raceId = room.currentRaceId;
    state.hostRacerId = room.hostRacerId;
    state.passageText = '';
    state.lastSentValue = '';
    state.sequenceNumber = 0;
    state.raceActive = false;

    el('view-home').classList.add('hidden');
    el('view-room').classList.remove('hidden');

    el('display-room-code').textContent = room.roomCode;
    el('display-room-type').textContent = room.roomType;
    el('display-room-status').textContent = room.status;
    el('display-difficulty').textContent = room.difficulty || 'MEDIUM';

    el('passage-display').textContent = 'Waiting for host to start the race... The passage will be revealed when GO! appears.';
    el('typing-input').value = '';
    el('typing-input').disabled = true;
    el('race-alert').textContent = '';
    el('countdown-banner').classList.add('hidden');
    el('btn-invalid-burst').classList.add('hidden');

    updateHostButtons(room.status, room.players);
    renderLobbyPlayers(room.players);
    connectWebSocket(room.roomCode, room.currentRaceId);
}

function updateHostButtons(status, players) {
    const isHost = state.racerId === state.hostRacerId;
    const startBtn = el('btn-start-race');
    const resetBtn = el('btn-reset-room');

    if (isHost && status === 'WAITING') {
        startBtn.classList.remove('hidden');
        startBtn.disabled = !players || players.length < 2;
        startBtn.textContent = players && players.length < 2 ? 'Need 2+ Players' : 'Start Race';
    } else {
        startBtn.classList.add('hidden');
    }

    if (isHost && status === 'FINISHED') {
        resetBtn.classList.remove('hidden');
    } else {
        resetBtn.classList.add('hidden');
    }
}

function connectWebSocket(roomCode, raceId) {
    if (state.stompClient) {
        try { state.stompClient.disconnect(); } catch (_) {}
    }

    const socket = new SockJS('/ws');
    const client = Stomp.over(socket);
    client.debug = null;

    client.connect({}, () => {
        state.stompClient = client;

        client.send(`/app/rooms/${roomCode}/register`, {}, JSON.stringify({
            racerId: state.racerId,
            raceId: raceId
        }));

        client.subscribe(`/topic/rooms/${roomCode}`, (msg) => {
            handleRoomEvent(JSON.parse(msg.body));
        });

        subscribeToRaceTopic(raceId);
    }, () => {
        showToast('WebSocket connection lost');
    });
}

function subscribeToRaceTopic(raceId) {
    if (!state.stompClient || !raceId) return;
    state.stompClient.subscribe(`/topic/races/${raceId}`, (msg) => {
        handleRaceEvent(JSON.parse(msg.body));
    });
}

function handleRoomEvent(event) {
    if (event.eventType === 'PLAYER_JOINED' || event.eventType === 'PLAYER_DISCONNECTED') {
        if (!state.raceActive) {
            renderLobbyPlayers(event.players);
        }
        updateHostButtons(el('display-room-status').textContent, event.players);
    } else if (event.eventType === 'ROOM_RESET') {
        state.raceId = event.raceId;
        state.passageText = '';
        state.lastSentValue = '';
        state.sequenceNumber = 0;
        state.raceActive = false;
        el('display-room-status').textContent = 'WAITING';
        el('passage-display').textContent = 'New race ready! Waiting for host to start...';
        el('typing-input').value = '';
        el('typing-input').disabled = true;
        el('race-alert').textContent = '';
        el('btn-invalid-burst').classList.add('hidden');
        updateHostButtons('WAITING', event.players);
        renderLobbyPlayers(event.players);
        subscribeToRaceTopic(event.raceId);
    } else if (event.eventType === 'COUNTDOWN') {
        el('display-room-status').textContent = 'COUNTDOWN';
        el('btn-start-race').classList.add('hidden');
        el('countdown-banner').classList.remove('hidden');
        el('countdown-text').textContent = event.countdown;
    } else if (event.eventType === 'RACE_STARTED') {
        onRaceStarted(event);
    } else if (event.eventType === 'RACE_FINISHED') {
        onRaceFinished(event);
    }
}

function handleRaceEvent(event) {
    if (event.eventType === 'PROGRESS_UPDATED' || event.eventType === 'PLAYER_DISCONNECTED') {
        renderStandings(event.standings);
    } else if (event.eventType === 'SUSPICIOUS_INPUT') {
        el('race-alert').textContent = `⚠️ Suspicious input flagged for ${event.username}: ${event.reason}`;
    } else if (event.eventType === 'RACE_FINISHED') {
        onRaceFinished(event);
    }
}

function onRaceStarted(event) {
    state.passageText = event.passageText;
    state.raceActive = true;
    state.lastSentValue = '';
    state.sequenceNumber = 0;

    el('display-room-status').textContent = 'IN_PROGRESS';
    el('countdown-text').textContent = 'GO!';
    setTimeout(() => el('countdown-banner').classList.add('hidden'), 900);

    const input = el('typing-input');
    input.value = '';
    input.disabled = false;
    input.placeholder = 'Type the passage above as fast and accurately as you can!';
    input.focus();

    el('btn-invalid-burst').classList.remove('hidden');
    renderPassageHighlight('');
    renderStandings(event.standings || []);
}

function onRaceFinished(event) {
    state.raceActive = false;
    el('display-room-status').textContent = 'FINISHED';
    el('typing-input').disabled = true;
    el('btn-invalid-burst').classList.add('hidden');
    if (event.standings) {
        renderStandings(event.standings);
    }
    updateHostButtons('FINISHED', null);
    showToast('Race finished! Results saved to leaderboard.');
}

// Start Race
el('btn-start-race').addEventListener('click', () => {
    if (!state.stompClient) return;
    state.stompClient.send(`/app/rooms/${state.roomCode}/start`, {}, JSON.stringify({
        racerId: state.racerId
    }));
});

// Reset Room
el('btn-reset-room').addEventListener('click', async () => {
    try {
        await apiFetch(`/api/rooms/${state.roomCode}/reset?racerId=${state.racerId}&difficulty=${el('difficulty-select').value}`, {
            method: 'POST'
        });
    } catch (err) {
        showToast(err.message);
    }
});

// Leave Room
el('btn-leave-room').addEventListener('click', () => {
    if (state.stompClient) {
        try { state.stompClient.disconnect(); } catch (_) {}
        state.stompClient = null;
    }
    el('view-room').classList.add('hidden');
    el('view-home').classList.remove('hidden');
});

el('btn-copy-code').addEventListener('click', () => {
    navigator.clipboard.writeText(state.roomCode);
    showToast(`Copied room code ${state.roomCode}`);
});

// Typing input batching
el('typing-input').addEventListener('input', () => {
    if (!state.raceActive) return;
    const current = el('typing-input').value;
    renderPassageHighlight(current);

    if (!state.batchTimer) {
        state.batchTimer = setTimeout(flushTypingBatch, 140);
    }
    if (current === state.passageText) {
        clearTimeout(state.batchTimer);
        state.batchTimer = null;
        flushTypingBatch();
    }
});

function flushTypingBatch() {
    state.batchTimer = null;
    if (!state.raceActive || !state.stompClient) return;

    const current = el('typing-input').value;
    const prev = state.lastSentValue;
    if (current === prev) return;

    let commonPrefix = 0;
    const minLen = Math.min(prev.length, current.length);
    while (commonPrefix < minLen && prev[commonPrefix] === current[commonPrefix]) {
        commonPrefix++;
    }

    const backspaceCount = prev.length - commonPrefix;
    const appended = current.slice(commonPrefix);

    // Respect server max-batch-chars=20 by chunking normal typing if needed
    let offset = 0;
    let remainingBackspaces = backspaceCount;
    while (offset < appended.length || remainingBackspaces > 0) {
        const maxChunk = Math.max(1, 16 - Math.min(15, remainingBackspaces));
        const chunkText = appended.slice(offset, offset + maxChunk);
        const bsChunk = Math.min(15, remainingBackspaces);

        state.sequenceNumber += 1;
        state.stompClient.send(`/app/races/${state.raceId}/input`, {}, JSON.stringify({
            racerId: state.racerId,
            sequenceNumber: state.sequenceNumber,
            text: chunkText,
            backspaceCount: bsChunk
        }));

        offset += chunkText.length;
        remainingBackspaces -= bsChunk;
        if (offset >= appended.length && remainingBackspaces <= 0) break;
    }

    state.lastSentValue = current;
}

// Demo button: simulate oversized invalid burst
el('btn-invalid-burst').addEventListener('click', () => {
    if (!state.stompClient || !state.raceId) return;
    state.sequenceNumber += 1;
    state.stompClient.send(`/app/races/${state.raceId}/input`, {}, JSON.stringify({
        racerId: state.racerId,
        sequenceNumber: state.sequenceNumber,
        text: 'THIS_IS_AN_OVERSIZED_INVALID_BURST_OVER_TWENTY_CHARACTERS',
        backspaceCount: 0
    }));
});

function renderPassageHighlight(typed) {
    const target = state.passageText;
    let html = '';
    for (let i = 0; i < target.length; i++) {
        const ch = escapeHtml(target[i]);
        if (i < typed.length) {
            if (typed[i] === target[i]) {
                html += `<span class="char-correct">${ch}</span>`;
            } else {
                html += `<span class="char-wrong">${ch}</span>`;
            }
        } else if (i === typed.length) {
            html += `<span class="char-current">${ch}</span>`;
        } else {
            html += `<span class="char-pending">${ch}</span>`;
        }
    }
    el('passage-display').innerHTML = html;
}

function renderLobbyPlayers(players) {
    const container = el('standings-list');
    if (!players || players.length === 0) {
        container.innerHTML = '<p style="color:var(--muted)">No players in room.</p>';
        return;
    }
    container.innerHTML = players.map((p, idx) => `
        <div class="standing-row">
            <div class="standing-top">
                <strong>#${idx + 1} ${escapeHtml(p.username)} ${p.host ? '👑' : ''}</strong>
                <div class="standing-stats">
                    <span>${p.connected ? '🟢 Connected' : '🔴 Disconnected'}</span>
                    <span>Waiting in lobby</span>
                </div>
            </div>
            <div class="progress-track"><div class="progress-fill" style="width: 0%"></div></div>
        </div>
    `).join('');
}

function renderStandings(standings) {
    const container = el('standings-list');
    if (!standings) return;

    const me = standings.find(s => s.racerId === state.racerId);
    if (me) {
        el('my-wpm').textContent = me.wpm.toFixed(1);
        el('my-accuracy').textContent = `${me.accuracy.toFixed(1)}%`;
        el('my-progress').textContent = `${me.progressPercent.toFixed(0)}%`;
    }

    container.innerHTML = standings.map(s => `
        <div class="standing-row">
            <div class="standing-top">
                <strong>#${s.rank} ${escapeHtml(s.username)} ${s.suspicious ? '⚠️' : ''}</strong>
                <div class="standing-stats">
                    <span>${s.connected ? '🟢 Online' : '🔴 Offline'}</span>
                    <span><strong>${s.wpm.toFixed(1)}</strong> WPM</span>
                    <span><strong>${s.accuracy.toFixed(1)}%</strong> Acc</span>
                    <span>${s.progressPercent.toFixed(0)}%</span>
                    <span>[${s.completionStatus}]</span>
                </div>
            </div>
            <div class="progress-track">
                <div class="progress-fill" style="width: ${s.progressPercent}%"></div>
            </div>
        </div>
    `).join('');
}

// Leaderboard
document.querySelectorAll('.period-btn').forEach(btn => {
    btn.addEventListener('click', () => {
        document.querySelectorAll('.period-btn').forEach(b => b.classList.remove('active'));
        btn.classList.add('active');
        loadLeaderboard(btn.dataset.period);
    });
});

async function loadLeaderboard(period) {
    try {
        const rows = await apiFetch(`/api/leaderboards?period=${period}`);
        const tbody = el('leaderboard-body');
        if (rows.length === 0) {
            tbody.innerHTML = '<tr><td colspan="6" style="color:var(--muted)">No completed races in this period yet.</td></tr>';
            return;
        }
        tbody.innerHTML = rows.map(r => `
            <tr>
                <td>#${r.rank}</td>
                <td><strong>${escapeHtml(r.username)}</strong></td>
                <td>${r.wpm.toFixed(1)}</td>
                <td>${r.accuracy.toFixed(1)}%</td>
                <td>${r.correctCharacters} / ${r.totalCharacters}</td>
                <td>${new Date(r.createdAt).toLocaleString()}</td>
            </tr>
        `).join('');
    } catch (err) {
        showToast(err.message);
    }
}

// Profile
el('btn-load-profile').addEventListener('click', () => {
    const username = el('profile-search-input').value.trim();
    if (username) loadProfileByUsername(username);
});

async function loadProfileByUsername(username) {
    try {
        const p = await apiFetch(`/api/profiles/by-username/${encodeURIComponent(username)}`);
        el('profile-stats').classList.remove('hidden');
        el('prof-username').textContent = p.username;
        el('prof-races').textContent = p.totalRaces;
        el('prof-avg-wpm').textContent = p.averageWpm.toFixed(1);
        el('prof-best-wpm').textContent = p.bestWpm.toFixed(1);
        el('prof-avg-acc').textContent = `${p.averageAccuracy.toFixed(1)}%`;

        const tbody = el('profile-history-body');
        if (!p.recentResults || p.recentResults.length === 0) {
            tbody.innerHTML = '<tr><td colspan="6" style="color:var(--muted)">No races yet.</td></tr>';
            return;
        }
        tbody.innerHTML = p.recentResults.map(r => `
            <tr>
                <td>#${r.raceId}</td>
                <td>${r.wpm.toFixed(1)}</td>
                <td>${r.accuracy.toFixed(1)}%</td>
                <td>${r.completionStatus}</td>
                <td>${r.suspicious ? '⚠️ Yes' : 'No'}</td>
                <td>${new Date(r.createdAt).toLocaleString()}</td>
            </tr>
        `).join('');
    } catch (err) {
        showToast(err.message);
    }
}

// Admin Flagged Results
el('btn-refresh-admin').addEventListener('click', loadFlaggedResults);

async function loadFlaggedResults() {
    try {
        const rows = await apiFetch('/api/admin/flagged-results');
        const tbody = el('admin-flagged-body');
        if (rows.length === 0) {
            tbody.innerHTML = '<tr><td colspan="8" style="color:var(--muted)">No suspicious results flagged.</td></tr>';
            return;
        }
        tbody.innerHTML = rows.map(r => `
            <tr>
                <td>#${r.id}</td>
                <td><strong>${escapeHtml(r.username)}</strong></td>
                <td>${r.raceId}</td>
                <td>${r.wpm.toFixed(1)}</td>
                <td>${r.accuracy.toFixed(1)}%</td>
                <td>${r.completionStatus}</td>
                <td style="color:var(--warning)">${escapeHtml(r.suspiciousReason || '')}</td>
                <td>${new Date(r.createdAt).toLocaleString()}</td>
            </tr>
        `).join('');
    } catch (err) {
        showToast(err.message);
    }
}

function escapeHtml(str) {
    return String(str)
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;');
}
