const API_BASE = window.location.port === '8080' ? '' : 'http://localhost:8080';
const PASSAGES = {
    EASY: [
        "The quick brown fox jumps over the lazy dog while the morning sun rises over the quiet hills.",
        "Practice makes progress when you focus on steady rhythm and clean accuracy before chasing raw speed."
    ],
    MEDIUM: [
        "Java applications built with Spring Boot connect web endpoints, databases, and real-time messaging cleanly.",
        "Clean code reads like well-written prose where every function has a single clear responsibility and minimal nesting.",
        "Every keystroke in a typing arena rewards calm focus, steady cadence, and smooth muscle memory."
    ],
    HARD: [
        "Quantum computers manipulate qubits through entanglement and superposition, solving specific optimization problems exponentially faster.",
        "Asynchronous WebSocket frames over STOMP allow low-latency bidirectional broadcasts without repeated HTTP polling overhead."
    ]
};

const el = (id) => document.getElementById(id);

let currentPassage = '';
let startTime = null;
let timerId = null;
let finished = false;

function loadBest() {
    const best = parseFloat(localStorage.getItem('typerace_solo_best') || '0');
    el('solo-best').textContent = best.toFixed(1);
}

function pickPassage() {
    const diff = el('solo-difficulty').value;
    const pool = PASSAGES[diff] || PASSAGES.MEDIUM;
    currentPassage = pool[Math.floor(Math.random() * pool.length)];
    startTime = null;
    finished = false;
    clearInterval(timerId);
    timerId = null;

    el('solo-input').value = '';
    el('solo-input').disabled = false;
    el('solo-wpm').textContent = '0.0';
    el('solo-acc').textContent = '100.0%';
    el('solo-time').textContent = '0.0s';
    el('solo-pct').textContent = '0%';
    el('solo-done').classList.add('hidden');
    renderPassage('');
    el('solo-input').focus();
}

function escapeHtml(ch) {
    return ch.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
}

function renderPassage(typed) {
    const targetWords = currentPassage.split(' ');
    const typedWords = typed.length > 0 ? typed.split(' ') : [];
    const activeWordIdx = Math.max(0, typedWords.length - 1);

    let html = '';
    for (let w = 0; w < targetWords.length; w++) {
        const tWord = targetWords[w];
        const uWord = w < typedWords.length ? typedWords[w] : null;

        for (let i = 0; i < tWord.length; i++) {
            const ch = escapeHtml(tWord[i]);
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
        if (w < targetWords.length - 1) {
            html += ' ';
        }
    }
    el('solo-passage').innerHTML = html;
}

function evaluateWords(typed) {
    const targetWords = currentPassage.split(' ');
    const typedWords = typed.length > 0 ? typed.split(' ') : [];

    let correctChars = 0;
    let totalNonSpaceTyped = 0;
    const totalNonSpaceTarget = targetWords.reduce((sum, w) => sum + w.length, 0);

    for (let w = 0; w < typedWords.length; w++) {
        const uWord = typedWords[w];
        totalNonSpaceTyped += uWord.length;
        if (w < targetWords.length) {
            const tWord = targetWords[w];
            const len = Math.min(uWord.length, tWord.length);
            for (let i = 0; i < len; i++) {
                if (uWord[i] === tWord[i]) correctChars++;
            }
        }
    }

    const reachedEndWithFullStop =
        typedWords.length >= targetWords.length && typed.trimEnd().endsWith('.');

    return { correctChars, totalNonSpaceTyped, totalNonSpaceTarget, reachedEndWithFullStop };
}

function updateStats() {
    if (!startTime) return;
    const typed = el('solo-input').value;
    const elapsedSec = Math.max(0.5, (Date.now() - startTime) / 1000);
    el('solo-time').textContent = `${elapsedSec.toFixed(1)}s`;

    const { correctChars, totalNonSpaceTyped, totalNonSpaceTarget, reachedEndWithFullStop } = evaluateWords(typed);

    const wpm = (correctChars / 5) / (elapsedSec / 60);
    const acc = totalNonSpaceTyped > 0 ? Math.min(100, (correctChars / totalNonSpaceTyped) * 100) : 100;
    const pct = totalNonSpaceTarget > 0 ? Math.min(100, (correctChars / totalNonSpaceTarget) * 100) : 0;

    el('solo-wpm').textContent = wpm.toFixed(1);
    el('solo-acc').textContent = `${acc.toFixed(1)}%`;
    el('solo-pct').textContent = `${pct.toFixed(0)}%`;

    if (reachedEndWithFullStop && !finished) {
        finished = true;
        clearInterval(timerId);
        el('solo-input').disabled = true;
        el('solo-pct').textContent = '100%';
        el('done-summary').textContent = `${wpm.toFixed(1)} WPM • ${acc.toFixed(1)}% accuracy in ${elapsedSec.toFixed(1)}s`;
        el('solo-done').classList.remove('hidden');

        const best = parseFloat(localStorage.getItem('typerace_solo_best') || '0');
        if (wpm > best) {
            localStorage.setItem('typerace_solo_best', wpm.toFixed(1));
            loadBest();
        }

        saveSoloToBackend(wpm, acc, correctChars, totalNonSpaceTyped);
    }
}

async function saveSoloToBackend(wpm, accuracy, correctCharacters, totalCharacters) {
    const user = JSON.parse(localStorage.getItem('typerace_user') || 'null');
    const isEmailUser = Boolean(user?.email && user.email.includes('@'));
    const entry = {
        username: user?.username || 'Guest',
        accountType: isEmailUser ? 'Email' : 'Guest',
        roomCode: 'SOLO',
        wpm: Number(wpm.toFixed(1)),
        accuracy: Number(accuracy.toFixed(1)),
        correctCharacters,
        totalCharacters,
        createdAt: new Date().toISOString()
    };

    if (!isEmailUser) {
        // Guest: temporary sessionStorage only (cleared when tab/browser closes)
        const tempList = JSON.parse(sessionStorage.getItem('typerace_guest_solo_history') || '[]');
        tempList.unshift(entry);
        sessionStorage.setItem('typerace_guest_solo_history', JSON.stringify(tempList.slice(0, 30)));
        el('done-summary').textContent += ' • Saved temporarily (Guest session)';
        return;
    }

    // Logged in with Email: save permanently to DB (+ localStorage backup)
    const permList = JSON.parse(localStorage.getItem('typerace_email_solo_history') || '[]');
    permList.unshift(entry);
    localStorage.setItem('typerace_email_solo_history', JSON.stringify(permList.slice(0, 50)));

    try {
        const res = await fetch(`${API_BASE}/api/solo/results`, {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({
                username: user.username,
                email: user.email,
                wpm,
                accuracy,
                correctCharacters,
                totalCharacters
            })
        });
        if (res.ok) {
            el('done-summary').textContent += ' • Saved permanently to Leaderboard';
        }
    } catch (_) {
        el('done-summary').textContent += ' • Saved locally (offline)';
    }
}

el('solo-input').addEventListener('input', () => {
    if (finished) return;
    const val = el('solo-input').value;
    if (!startTime && val.length > 0) {
        startTime = Date.now();
        timerId = setInterval(updateStats, 100);
    }
    renderPassage(val);
    updateStats();
});

el('btn-new-passage').addEventListener('click', pickPassage);
el('btn-try-again').addEventListener('click', pickPassage);
el('solo-difficulty').addEventListener('change', pickPassage);

loadBest();
pickPassage();
