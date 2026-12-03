const API_BASE = window.location.port === '8080' ? '' : 'http://localhost:8080';
const el = (id) => document.getElementById(id);

const savedUser = JSON.parse(localStorage.getItem('typerace_user') || 'null');
const savedSession = JSON.parse(localStorage.getItem('typerace_session') || 'null');
const isEmailUser = Boolean(savedUser?.email && savedUser.email.includes('@'));

el('user-badge').textContent = savedUser
    ? (isEmailUser ? `${savedUser.username} (Email)` : `${savedUser.username} (Guest)`)
    : 'Guest';

let activeLocalSub = 'room';

// Sidebar navigation: Global vs Local (Room / Offline)
el('nav-global').addEventListener('click', () => {
    el('nav-global').classList.add('active');
    el('nav-local').classList.remove('active');
    el('view-global').classList.remove('hidden');
    el('view-local').classList.add('hidden');
    loadGlobalLeaderboard('daily');
});

el('nav-local').addEventListener('click', () => {
    el('nav-local').classList.add('active');
    el('nav-global').classList.remove('active');
    el('view-local').classList.remove('hidden');
    el('view-global').classList.add('hidden');
    showLocalSub(activeLocalSub);
});

el('sub-room').addEventListener('click', () => {
    el('nav-local').click();
    showLocalSub('room');
});

el('sub-offline').addEventListener('click', () => {
    el('nav-local').click();
    showLocalSub('offline');
});

function showLocalSub(sub) {
    activeLocalSub = sub;
    el('sub-room').classList.toggle('active', sub === 'room');
    el('sub-offline').classList.toggle('active', sub === 'offline');

    if (sub === 'room') {
        el('local-title').textContent = 'Local — Room Leaderboard';
        el('local-subtitle').textContent = 'Scores from a specific multiplayer room.';
        el('room-filter-bar').classList.remove('hidden');
        const code = el('local-room-code').value.trim() || savedSession?.roomCode || '';
        if (code) {
            el('local-room-code').value = code;
            loadRoomLeaderboard(code);
        } else {
            el('local-body').innerHTML = '<tr><td colspan="7" class="muted">Enter a Room Code above to view its leaderboard.</td></tr>';
        }
    } else {
        el('local-title').textContent = 'Local — Offline Solo Leaderboard';
        el('room-filter-bar').classList.add('hidden');
        loadOfflineLeaderboard();
    }
}

document.querySelectorAll('.period-btn').forEach(btn => {
    btn.addEventListener('click', () => {
        document.querySelectorAll('.period-btn').forEach(b => b.classList.remove('active'));
        btn.classList.add('active');
        loadGlobalLeaderboard(btn.dataset.period);
    });
});

function formatAccountBadge(type) {
    return type === 'Email'
        ? '<span class="tag-email">Email</span>'
        : '<span class="tag-guest">Guest</span>';
}

function renderRows(tbodyId, rows) {
    const tbody = el(tbodyId);
    if (!rows || !rows.length) {
        tbody.innerHTML = '<tr><td colspan="7" class="muted">No records found yet.</td></tr>';
        return;
    }
    tbody.innerHTML = rows.map((r, i) => `
        <tr>
            <td>#${r.rank || (i + 1)}</td>
            <td>${r.racerId ?? '-'}</td>
            <td><strong>${r.username}</strong> ${formatAccountBadge(r.accountType)}</td>
            <td><code>${r.roomCode || 'SOLO'}</code></td>
            <td><strong>${Number(r.wpm).toFixed(1)}</strong></td>
            <td>${Number(r.accuracy).toFixed(1)}%</td>
            <td>${new Date(r.createdAt).toLocaleString()}</td>
        </tr>
    `).join('');
}

function renderPodium(rows) {
    const podium = el('podium-grid');
    if (!rows || rows.length === 0) {
        podium.classList.add('hidden');
        return;
    }
    const medals = ['🥇', '🥈', '🥉'];
    podium.classList.remove('hidden');
    podium.innerHTML = rows.slice(0, 3).map((r, i) => `
        <div class="podium-card podium-${i + 1}">
            <div class="podium-medal">${medals[i]}</div>
            <div class="podium-name">${r.username} ${formatAccountBadge(r.accountType)}</div>
            <div class="podium-wpm">${Number(r.wpm).toFixed(1)} WPM</div>
            <div class="podium-acc">${Number(r.accuracy).toFixed(1)}% • ${r.roomCode || 'SOLO'}</div>
        </div>
    `).join('');
}

async function loadGlobalLeaderboard(period) {
    try {
        const res = await fetch(`${API_BASE}/api/leaderboards?period=${period}`);
        const rows = await res.json();
        renderPodium(rows);
        renderRows('global-body', rows);
    } catch (err) {
        el('global-body').innerHTML = `<tr><td colspan="7">Failed to load: ${err.message}</td></tr>`;
    }
}

async function loadRoomLeaderboard(code) {
    try {
        const res = await fetch(`${API_BASE}/api/leaderboards/room/${encodeURIComponent(code.toUpperCase())}`);
        const rows = await res.json();
        if (!res.ok) throw new Error(rows.message || 'Room not found');
        renderRows('local-body', rows);
    } catch (err) {
        el('local-body').innerHTML = `<tr><td colspan="7" class="muted">${err.message}</td></tr>`;
    }
}

async function loadOfflineLeaderboard() {
    if (!isEmailUser) {
        el('local-subtitle').textContent = 'Guest mode: offline solo scores are stored temporarily for this session only.';
        const temp = JSON.parse(sessionStorage.getItem('typerace_guest_solo_history') || '[]');
        renderRows('local-body', temp.map((r, idx) => ({ ...r, rank: idx + 1, racerId: 'TEMP' })));
        return;
    }

    el('local-subtitle').textContent = `Email account (${savedUser.username}): offline solo scores are stored permanently.`;
    try {
        const res = await fetch(`${API_BASE}/api/leaderboards/solo?username=${encodeURIComponent(savedUser.username)}`);
        if (!res.ok) throw new Error('offline');
        const rows = await res.json();
        renderRows('local-body', rows);
    } catch (_) {
        const localBackup = JSON.parse(localStorage.getItem('typerace_email_solo_history') || '[]');
        renderRows('local-body', localBackup.map((r, idx) => ({ ...r, rank: idx + 1 })));
    }
}

el('btn-load-room-lb').addEventListener('click', () => {
    const code = el('local-room-code').value.trim();
    if (code) loadRoomLeaderboard(code);
});

async function loadProfile(username) {
    try {
        const res = await fetch(`${API_BASE}/api/profiles/by-username/${encodeURIComponent(username)}`);
        const p = await res.json();
        if (!res.ok) throw new Error(p.message || 'Profile not found');

        el('profile-stats').classList.remove('hidden');
        el('prof-name').textContent = p.username;
        el('prof-races').textContent = p.totalRaces;
        el('prof-avg-wpm').textContent = p.averageWpm.toFixed(1);
        el('prof-best-wpm').textContent = p.bestWpm.toFixed(1);
        el('prof-avg-acc').textContent = `${p.averageAccuracy.toFixed(1)}%`;

        const tbody = el('profile-history-body');
        if (!p.recentResults?.length) {
            tbody.innerHTML = '<tr><td colspan="5" class="muted">No races recorded yet.</td></tr>';
            return;
        }
        tbody.innerHTML = p.recentResults.map(r => `
            <tr>
                <td>#${r.raceId}</td>
                <td>${r.wpm.toFixed(1)}</td>
                <td>${r.accuracy.toFixed(1)}%</td>
                <td>${r.completionStatus}</td>
                <td>${new Date(r.createdAt).toLocaleString()}</td>
            </tr>
        `).join('');
    } catch (err) {
        el('profile-stats').classList.add('hidden');
        el('profile-history-body').innerHTML = `<tr><td colspan="5" class="muted">${err.message}</td></tr>`;
    }
}

el('btn-load-profile').addEventListener('click', () => {
    const name = el('profile-username').value.trim();
    if (name) loadProfile(name);
});

// Init
loadGlobalLeaderboard('daily');
if (savedUser?.username) {
    el('profile-username').value = savedUser.username;
    loadProfile(savedUser.username);
}
