const API_BASE = window.location.port === '8080' ? '' : 'http://localhost:8080';
const el = (id) => document.getElementById(id);

let authMode = 'GUEST';

function showToast(msg) {
    const t = el('toast');
    t.textContent = msg;
    t.classList.remove('hidden');
    setTimeout(() => t.classList.add('hidden'), 3200);
}

function getUser() {
    const raw = localStorage.getItem('typerace_user');
    return raw ? JSON.parse(raw) : { username: 'Guest_' + Math.floor(100 + Math.random() * 900), email: null, role: 'GUEST' };
}

function saveUser(user) {
    localStorage.setItem('typerace_user', JSON.stringify(user));
    renderUserState();
}

function renderUserState() {
    const user = getUser();
    const isEmailUser = Boolean(user.email && user.email.includes('@'));
    el('chip-avatar').textContent = user.username.charAt(0).toUpperCase();
    el('chip-label').textContent = isEmailUser ? `${user.username} (${user.email})` : `${user.username} (Guest)`;

    const createBtn = el('btn-create-room');
    const note = el('create-role-note');
    if (isEmailUser) {
        createBtn.disabled = false;
        note.textContent = 'Signed in with email — you can host private or public rooms.';
    } else {
        createBtn.disabled = true;
        note.textContent = 'Guests can only join rooms. Login with Email to create rooms.';
    }
}

// Auth toggle
el('btn-open-auth').addEventListener('click', () => el('auth-card').classList.toggle('hidden'));
el('btn-close-auth').addEventListener('click', () => el('auth-card').classList.add('hidden'));

el('tab-guest').addEventListener('click', () => {
    authMode = 'GUEST';
    el('tab-guest').classList.add('active');
    el('tab-email').classList.remove('active');
    el('email-field').classList.add('hidden');
    el('auth-email').required = false;
});

el('tab-email').addEventListener('click', () => {
    authMode = 'EMAIL';
    el('tab-email').classList.add('active');
    el('tab-guest').classList.remove('active');
    el('email-field').classList.remove('hidden');
    el('auth-email').required = true;
});

el('auth-form').addEventListener('submit', (e) => {
    e.preventDefault();
    const username = el('auth-username').value.trim();
    const email = authMode === 'EMAIL' ? el('auth-email').value.trim() : null;
    if (username.length < 2) {
        showToast('Username must be at least 2 characters');
        return;
    }
    if (authMode === 'EMAIL' && (!email || !email.includes('@'))) {
        showToast('Please enter a valid email address');
        return;
    }
    saveUser({ username, email, role: authMode });
    el('auth-card').classList.add('hidden');
    showToast(authMode === 'EMAIL' ? `Signed in as ${username}` : `Continuing as Guest ${username}`);
});

async function apiFetch(path, options = {}) {
    const res = await fetch(`${API_BASE}${path}`, {
        headers: { 'Content-Type': 'application/json' },
        ...options
    });
    const data = await res.json();
    if (!res.ok) throw new Error(data.message || 'Request failed');
    return data;
}

function renderLobby(room) {
    localStorage.setItem('typerace_session', JSON.stringify(room));
    el('lobby-card').classList.remove('hidden');
    el('lobby-code').textContent = room.roomCode;
    el('lobby-status').textContent = room.status;
    el('lobby-players').innerHTML = (room.players || []).map((p, i) => `
        <div class="player-item">
            <strong>#${i + 1} ${p.username} ${p.host ? '👑' : ''}</strong>
            <span>${p.connected ? '🟢 Ready' : '🔴 Offline'}</span>
        </div>
    `).join('');
}

// Create Room (Email only)
el('btn-create-room').addEventListener('click', async () => {
    const user = getUser();
    if (!user.email) {
        el('auth-card').classList.remove('hidden');
        el('tab-email').click();
        showToast('Please login with Email to create a room');
        return;
    }
    try {
        const room = await apiFetch('/api/rooms', {
            method: 'POST',
            body: JSON.stringify({
                username: user.username,
                email: user.email,
                roomType: el('room-type').value,
                difficulty: el('room-difficulty').value,
                maxPlayers: parseInt(el('room-max').value, 10)
            })
        });
        renderLobby(room);
        showToast(`Room ${room.roomCode} created`);
    } catch (err) {
        showToast(err.message);
    }
});

// Join by Code
el('btn-join-code').addEventListener('click', async () => {
    const user = getUser();
    const code = el('join-code').value.trim().toUpperCase();
    if (!code) return showToast('Enter a room code');
    try {
        const room = await apiFetch(`/api/rooms/${code}/join`, {
            method: 'POST',
            body: JSON.stringify({ username: user.username, email: user.email })
        });
        renderLobby(room);
        showToast(`Joined room ${room.roomCode}`);
    } catch (err) {
        showToast(err.message);
    }
});

// Quick Match
el('btn-quick-match').addEventListener('click', async () => {
    const user = getUser();
    try {
        const room = await apiFetch('/api/matchmaking/join', {
            method: 'POST',
            body: JSON.stringify({ username: user.username, email: user.email })
        });
        renderLobby(room);
        showToast(`Joined public room ${room.roomCode}`);
    } catch (err) {
        showToast(err.message);
    }
});

el('btn-copy-code').addEventListener('click', () => {
    navigator.clipboard.writeText(el('lobby-code').textContent);
    showToast('Room code copied');
});

el('btn-refresh-lobby').addEventListener('click', async () => {
    const session = JSON.parse(localStorage.getItem('typerace_session') || 'null');
    if (!session) return;
    try {
        const updated = await apiFetch(`/api/rooms/${session.roomCode}`);
        updated.racerId = session.racerId;
        renderLobby(updated);
    } catch (err) {
        showToast(err.message);
    }
});

// Init
if (!localStorage.getItem('typerace_user')) {
    saveUser(getUser());
} else {
    renderUserState();
}
const existingSession = JSON.parse(localStorage.getItem('typerace_session') || 'null');
if (existingSession && existingSession.status !== 'OFFLINE') {
    renderLobby(existingSession);
}
