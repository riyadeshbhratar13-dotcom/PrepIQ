const loginForm = document.getElementById('loginForm');
const signupForm = document.getElementById('signupForm');
const forgotForm = document.getElementById('forgotForm');

const loginTab = document.getElementById('loginTab');
const signupTab = document.getElementById('signupTab');
const frontTabs = document.getElementById('frontTabs');
const frontSubtitle = document.getElementById('frontSubtitle');

const messageEl = document.getElementById('message');
const signupMessageEl = document.getElementById('signupMessage');

const flipper = document.getElementById('card-flipper');
const tiltWrapper = document.getElementById('card-tilt');
const rightCardArea = document.getElementById('right-card-area');
const pixieImg = document.getElementById('pixie-img');
const pixieBubble = document.getElementById('pixie-bubble');

const API_URL = ((window.EXAMIQ_CONFIG && typeof window.EXAMIQ_CONFIG.API_BASE === 'string')
    ? window.EXAMIQ_CONFIG.API_BASE
    : 'http://localhost:8080') + '/api/users';

// Remove obsolete language preference
localStorage.removeItem('studentLanguage');

// Migrate any legacy mixed admin session out of student keys so Student Portal stays accessible
const savedRole = (localStorage.getItem('userRole') || '').toUpperCase();
if (['ADMIN', 'CONTENT_MANAGER', 'SUPPORT'].includes(savedRole)) {
    if (localStorage.getItem('examiq_token') && !localStorage.getItem('examiq_admin_token')) {
        localStorage.setItem('examiq_admin_token', localStorage.getItem('examiq_token'));
        if (localStorage.getItem('examiq_user')) {
            localStorage.setItem('examiq_admin_user', localStorage.getItem('examiq_user'));
        }
        localStorage.setItem('examiq_admin_role', savedRole);
    }
    ['isLoggedIn', 'userRole', 'examiq_token', 'examiq_user', 'studentId', 'studentName', 'studentEmail']
        .forEach((k) => localStorage.removeItem(k));
}

// Check existing student login session (only auto-redirect when backend session token exists)
if (!window.location.search.includes('reauth=1')
    && localStorage.getItem('isLoggedIn') === 'true'
    && Boolean(localStorage.getItem('examiq_token'))) {
    window.location.replace('dashboard.html');
} else if (localStorage.getItem('isLoggedIn') === 'true' && !localStorage.getItem('examiq_token')) {
    const staleEmail = localStorage.getItem('studentEmail') || '';
    localStorage.removeItem('isLoggedIn');
    window.addEventListener('DOMContentLoaded', () => {
        const loginEmailEl = document.getElementById('loginEmail');
        if (staleEmail && loginEmailEl) {
            loginEmailEl.value = staleEmail;
        }
        showMessage('Please log in once to connect your Notes & AI backend session.', '#315C85');
    });
}

function resolveStatusColor(color) {
    if (!color) return '';
    if (color === 'red') return '#dc2626';
    if (color === 'green') return '#15803d';
    return color;
}

function showMessage(text, color) {
    const resolved = resolveStatusColor(color);
    const isFlipped = flipper && flipper.classList.contains('flipped');
    if (isFlipped && signupMessageEl) {
        signupMessageEl.textContent = text;
        signupMessageEl.style.color = resolved;
        if (messageEl) {
            messageEl.textContent = '';
        }
    } else if (messageEl) {
        messageEl.textContent = text;
        messageEl.style.color = resolved;
        if (signupMessageEl) {
            signupMessageEl.textContent = '';
        }
    }
}

function updateBubble(htmlText) {
    if (pixieBubble) {
        pixieBubble.innerHTML = htmlText;
    }
}

function setSecretState(isSecret) {
    if (!pixieImg) return;
    if (isSecret) {
        pixieImg.classList.add('secret');
        updateBubble('🙈 Don’t worry, I won’t<br>peek at your password!');
    } else {
        pixieImg.classList.remove('secret');
        const isFlipped = flipper && flipper.classList.contains('flipped');
        const signupStep2 = document.getElementById('signupStep2');
        if (isFlipped && signupStep2 && !signupStep2.classList.contains('hidden')) {
            updateBubble('Check your email! Enter<br>the 6-digit OTP code ✉️');
        } else if (isFlipped) {
            updateBubble('Yay! Let’s create<br>your study account 🎉');
        } else if (forgotForm && !forgotForm.classList.contains('hidden')) {
            updateBubble('No worries! Enter the code<br>we send to your email 🔐');
        } else {
            updateBubble('Hiii! Ready to crush<br>your next exam? 💙');
        }
    }
}

function showLogin() {
    if (flipper) {
        flipper.classList.remove('flipped');
    }
    if (loginForm) loginForm.classList.remove('hidden');
    if (forgotForm) forgotForm.classList.add('hidden');
    if (frontTabs) frontTabs.classList.remove('hidden');
    if (frontSubtitle) frontSubtitle.textContent = 'Your personal AI study companion';
    if (loginTab) loginTab.classList.add('active');
    if (signupTab) signupTab.classList.remove('active');
    updateBubble('Hiii! Ready to crush<br>your next exam? 💙');
    if (messageEl) messageEl.textContent = '';
    if (signupMessageEl) signupMessageEl.textContent = '';
}

function showSignup() {
    if (flipper) {
        flipper.classList.add('flipped');
    }
    if (loginTab) loginTab.classList.remove('active');
    if (signupTab) signupTab.classList.add('active');
    const step2 = document.getElementById('signupStep2');
    if (step2 && !step2.classList.contains('hidden')) {
        updateBubble('Check your email! Enter<br>the 6-digit OTP code ✉️');
    } else {
        updateBubble('Yay! Let’s create<br>your study account 🎉');
    }
    if (messageEl) messageEl.textContent = '';
    if (signupMessageEl) signupMessageEl.textContent = '';
}

function switchAuth(mode) {
    if (mode === 'signup') {
        showSignup();
    } else {
        showLogin();
    }
}

function showForgot() {
    if (flipper) {
        flipper.classList.remove('flipped');
    }
    if (loginForm) loginForm.classList.add('hidden');
    if (forgotForm) forgotForm.classList.remove('hidden');
    if (frontTabs) frontTabs.classList.add('hidden');
    if (frontSubtitle) frontSubtitle.textContent = 'Reset your password via Email OTP';

    const step2 = document.getElementById('forgotStep2');
    const devNote = document.getElementById('forgotDevNote');
    const sendBtn = document.getElementById('sendOtpButton');
    if (step2) step2.classList.add('hidden');
    if (devNote) devNote.classList.add('hidden');
    if (sendBtn) sendBtn.textContent = 'Send Verification Code';

    document.getElementById('forgotCode').value = '';
    document.getElementById('forgotNewPassword').value = '';
    document.getElementById('forgotConfirmPassword').value = '';

    const loginEmailVal = document.getElementById('loginEmail').value.trim();
    if (loginEmailVal) {
        document.getElementById('forgotEmail').value = loginEmailVal;
    }
    updateBubble('No worries! Let’s verify<br>your email with a code 🔐');
    showMessage('', '');
}

async function requestResetOtp() {
    const email = document.getElementById('forgotEmail').value.trim().toLowerCase();
    if (!email) {
        showMessage('Please enter your registered email address.', 'red');
        return;
    }
    const btn = document.getElementById('sendOtpButton');
    const devNote = document.getElementById('forgotDevNote');
    btn.disabled = true;
    showMessage('Sending verification code...', '#263653');
    try {
        const response = await fetch(API_URL + '/forgot-password', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ email }),
        });
        const data = await response.json().catch(() => ({}));
        if (!response.ok) {
            showMessage(data.message || 'Could not send verification code.', 'red');
            return;
        }
        document.getElementById('forgotStep2').classList.remove('hidden');
        if (data.delivery === 'dev_preview' && data.devCode) {
            devNote.textContent =
                'Dev Mode (SMTP not configured): Your verification code is ' +
                data.devCode +
                ' (valid for ' +
                (data.expiresInMinutes || 10) +
                ' mins).';
            devNote.classList.remove('hidden');
        } else {
            devNote.classList.add('hidden');
        }
        btn.textContent = 'Resend Code';
        showMessage(data.message || 'Verification code sent to your email.', 'green');
    } catch (err) {
        showMessage('Cannot reach backend server to send verification code.', 'red');
    } finally {
        btn.disabled = false;
    }
}

if (forgotForm) {
    forgotForm.addEventListener('submit', async function (event) {
        event.preventDefault();
        const email = document.getElementById('forgotEmail').value.trim().toLowerCase();
        const code = document.getElementById('forgotCode').value.trim();
        const newPassword = document.getElementById('forgotNewPassword').value;
        const confirmPassword = document.getElementById('forgotConfirmPassword').value;

        if (!/^\d{6}$/.test(code)) {
            showMessage('Please enter the 6-digit verification code.', 'red');
            return;
        }
        if (newPassword.length < 6) {
            showMessage('New password must be at least 6 characters.', 'red');
            return;
        }
        if (newPassword !== confirmPassword) {
            showMessage('New passwords do not match.', 'red');
            return;
        }

        const btn = document.getElementById('resetPasswordButton');
        btn.disabled = true;
        try {
            const response = await fetch(API_URL + '/reset-password', {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ email, code, newPassword }),
            });
            const data = await response.json().catch(() => ({}));
            if (!response.ok) {
                showMessage(data.message || 'Could not reset password.', 'red');
                return;
            }
            const users = getUsers();
            if (users[email]) {
                users[email].passwordHash = await hashPassword(newPassword);
                saveUsers(users);
            }
            showLogin();
            document.getElementById('loginEmail').value = email;
            document.getElementById('loginPassword').value = '';
            showMessage(data.message || 'Password reset successfully! Please log in.', 'green');
        } catch (err) {
            showMessage('Cannot reach backend server to reset password.', 'red');
        } finally {
            btn.disabled = false;
        }
    });
}

function togglePassword(id, button) {
    const field = document.getElementById(id);
    if (!field) return;
    if (field.type === 'password') {
        field.type = 'text';
        button.textContent = 'Hide';
    } else {
        field.type = 'password';
        button.textContent = 'Show';
    }
}

async function hashPassword(password) {
    if (!window.crypto || !crypto.subtle) {
        throw new Error('Secure password hashing is unavailable. Open PixieIQ using localhost or HTTPS.');
    }
    const data = new TextEncoder().encode(password);
    const hash = await crypto.subtle.digest('SHA-256', data);
    return Array.from(new Uint8Array(hash))
        .map((byte) => byte.toString(16).padStart(2, '0'))
        .join('');
}

function getUsers() {
    try {
        return JSON.parse(localStorage.getItem('prepiqUsers') || '{}');
    } catch (error) {
        return {};
    }
}

function saveUsers(users) {
    localStorage.setItem('prepiqUsers', JSON.stringify(users));
}

function createSession(name, email, userData = {}) {
    localStorage.setItem('isLoggedIn', 'true');
    localStorage.setItem('studentEmail', email);
    localStorage.setItem('studentName', name);
    localStorage.setItem(
        'examiq_user',
        JSON.stringify({
            ...userData,
            fullName: name,
            email: email,
        })
    );
}

function completeAuthenticatedRedirect(data, fallbackEmail) {
    const user = (data && data.user) || {};
    const userName = user.fullName || user.name || 'Student';
    const role = (user.role || 'STUDENT').toUpperCase();

    if (['ADMIN', 'CONTENT_MANAGER', 'SUPPORT'].includes(role)) {
        localStorage.setItem('examiq_admin_token', data.token || '');
        localStorage.setItem('examiq_admin_user', JSON.stringify({ ...user, role: role }));
        localStorage.setItem('examiq_admin_role', role);
        window.location.href = 'admin-portal.html';
        return;
    }

    createSession(userName, user.email || fallbackEmail, { ...user, role: role });
    localStorage.setItem('userRole', role);
    localStorage.setItem('examiq_token', data.token || '');
    if (user.id) {
        localStorage.setItem('studentId', String(user.id));
    }
    window.location.replace('dashboard.html');
}

function editSignupDetails() {
    const step1 = document.getElementById('signupStep1');
    const step2 = document.getElementById('signupStep2');
    const devNote = document.getElementById('signupDevNote');
    const codeInput = document.getElementById('signupCode');
    if (step2) step2.classList.add('hidden');
    if (step1) step1.classList.remove('hidden');
    if (devNote) devNote.classList.add('hidden');
    if (codeInput) {
        codeInput.value = '';
        codeInput.required = false;
    }
    updateBubble('Yay! Let’s create<br>your study account 🎉');
    showMessage('', '');
}

async function requestSignupOtpFlow(name, email, isResend) {
    const sendBtn = document.getElementById('signupButton');
    const resendBtn = document.getElementById('resendSignupOtpButton');
    const step1 = document.getElementById('signupStep1');
    const step2 = document.getElementById('signupStep2');
    const infoEl = document.getElementById('signupOtpInfo');
    const devNote = document.getElementById('signupDevNote');
    const codeInput = document.getElementById('signupCode');

    if (sendBtn) sendBtn.disabled = true;
    if (resendBtn) resendBtn.disabled = true;
    showMessage('Sending 6-digit verification OTP to your email...', '#263653');

    try {
        const response = await fetch(API_URL + '/signup-otp', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ fullName: name, email: email }),
        });

        const data = await response.json().catch(() => ({}));
        if (!response.ok) {
            showMessage(data.message || 'Could not send verification OTP.', 'red');
            return { ok: false, offline: false };
        }

        if (step1) step1.classList.add('hidden');
        if (step2) step2.classList.remove('hidden');
        if (infoEl) {
            infoEl.textContent = 'Enter the 6-digit OTP sent to ' + email + '.';
        }
        if (data.delivery === 'dev_preview' && data.devCode && devNote) {
            devNote.textContent =
                'Dev Mode (SMTP not configured): Your signup OTP is ' +
                data.devCode +
                ' (valid for ' +
                (data.expiresInMinutes || 10) +
                ' mins).';
            devNote.classList.remove('hidden');
        } else if (devNote) {
            devNote.classList.add('hidden');
        }
        if (codeInput) {
            codeInput.required = true;
            codeInput.focus();
        }
        updateBubble('Check your email! Enter<br>the 6-digit OTP code ✉️');
        showMessage(
            data.message || (isResend ? 'New OTP sent to your email.' : 'OTP sent! Enter the 6-digit code below.'),
            'green'
        );
        return { ok: true, offline: false };
    } catch (networkError) {
        return { ok: false, offline: true };
    } finally {
        if (sendBtn) sendBtn.disabled = false;
        if (resendBtn) resendBtn.disabled = false;
    }
}

async function resendSignupOtp() {
    const name = document.getElementById('signupName').value.trim();
    const email = document.getElementById('signupEmail').value.trim().toLowerCase();
    await requestSignupOtpFlow(name, email, true);
}

// SIGNUP (Step 1: Send Email OTP -> Step 2: Verify OTP, Create Account & Open Portal)
if (signupForm) {
    signupForm.addEventListener('submit', async function (event) {
        event.preventDefault();
        const step2 = document.getElementById('signupStep2');
        const isOtpStep = step2 && !step2.classList.contains('hidden');
        const button = document.getElementById(isOtpStep ? 'signupVerifyButton' : 'signupButton');
        if (button) button.disabled = true;

        try {
            const name = document.getElementById('signupName').value.trim();
            const email = document.getElementById('signupEmail').value.trim().toLowerCase();
            const password = document.getElementById('signupPassword').value;
            const confirmPassword = document.getElementById('confirmPassword').value;

            if (!name || name.length < 2) {
                showMessage('Please enter your full name (at least 2 characters).', 'red');
                return;
            }
            if (password.length < 6) {
                showMessage('Password must be at least 6 characters long!', 'red');
                return;
            }
            if (password !== confirmPassword) {
                showMessage('Passwords do not match!', 'red');
                return;
            }

            if (!isOtpStep) {
                const otpResult = await requestSignupOtpFlow(name, email, false);
                if (otpResult.ok || !otpResult.offline) {
                    return;
                }

                // Offline-only fallback when Java backend is unreachable
                const users = getUsers();
                if (users[email]) {
                    showMessage('This email is already registered! Please login.', 'red');
                    return;
                }
                const passwordHash = await hashPassword(password);
                users[email] = { name: name, passwordHash: passwordHash };
                saveUsers(users);
                createSession(name, email, { role: 'STUDENT' });
                localStorage.setItem('userRole', 'STUDENT');
                window.location.replace('dashboard.html');
                return;
            }

            const code = document.getElementById('signupCode').value.trim();
            if (!/^\d{6}$/.test(code)) {
                showMessage('Please enter the 6-digit OTP sent to your email.', 'red');
                return;
            }

            showMessage('Verifying OTP and creating your account...', '#263653');
            const passwordHash = await hashPassword(password);
            const response = await fetch(API_URL + '/register-verified', {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({
                    fullName: name,
                    email: email,
                    password: password,
                    code: code,
                }),
            });

            const data = await response.json().catch(() => ({}));
            if (!response.ok || !data.user) {
                showMessage(data.message || 'Invalid or expired OTP. Please try again.', 'red');
                return;
            }

            const users = getUsers();
            users[email] = { name: name, passwordHash: passwordHash };
            saveUsers(users);

            completeAuthenticatedRedirect(data, email);
        } catch (error) {
            console.error('Signup error:', error);
            showMessage(error.message || 'Something went wrong. Please try again.', 'red');
        } finally {
            if (button) button.disabled = false;
        }
    });
}

// LOGIN
if (loginForm) {
    loginForm.addEventListener('submit', async function (event) {
        event.preventDefault();
        const button = document.getElementById('loginButton');
        button.disabled = true;

        try {
            const email = document.getElementById('loginEmail').value.trim().toLowerCase();
            const password = document.getElementById('loginPassword').value;

            try {
                const response = await fetch(API_URL + '/login', {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify({ email: email, password: password }),
                });

                const data = await response.json().catch(() => ({}));

                if (response.ok && data.user) {
                    completeAuthenticatedRedirect(data, email);
                    return;
                }

                showMessage(data.message || 'Invalid email or password.', 'red');
                return;
            } catch (networkError) {
                console.log('Backend unavailable. Checking local account.');
            }

            const users = getUsers();
            const user = users[email];

            if (!user) {
                showMessage('Account not found! Please sign up first.', 'red');
                return;
            }

            const enteredHash = await hashPassword(password);
            if (enteredHash !== user.passwordHash) {
                showMessage('Incorrect password! Please try again.', 'red');
                return;
            }

            createSession(user.name || 'Student', email, { role: 'STUDENT' });
            localStorage.setItem('userRole', 'STUDENT');
            localStorage.removeItem('examiq_token');
            localStorage.removeItem('studentId');

            window.location.replace('dashboard.html');
        } catch (error) {
            console.error('Login error:', error);
            showMessage(error.message || 'Login failed. Please try again.', 'red');
        } finally {
            button.disabled = false;
        }
    });
}

// 3D Mouse Tracking Tilt on Glass Card
if (rightCardArea && tiltWrapper) {
    const clampTilt = (val, min, max) => Math.min(max, Math.max(min, val));
    rightCardArea.addEventListener('mousemove', (e) => {
        if (window.innerWidth <= 900) return;
        const rect = tiltWrapper.getBoundingClientRect();
        const x = e.clientX - rect.left - rect.width / 2;
        const y = e.clientY - rect.top - rect.height / 2;
        const rotateX = clampTilt(-y / 42, -6, 6).toFixed(2);
        const rotateY = clampTilt(x / 42, -6, 6).toFixed(2);
        tiltWrapper.style.transform = `rotateX(${rotateX}deg) rotateY(${rotateY}deg)`;
    });

    rightCardArea.addEventListener('mouseleave', () => {
        tiltWrapper.style.transform = 'rotateX(0deg) rotateY(0deg)';
    });
}

// Antigravity Interactive Confetti Particles Background
(function initAuthParticles() {
    const canvas = document.getElementById('antigravity-bg');
    if (!canvas) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    let dots = [];
    let logicalWidth = 0;
    let logicalHeight = 0;
    const mouse = { x: -1000, y: -1000 };
    const palette = ['#4285F4', '#9B72CB', '#D96570', '#F4B400', '#34A853', '#6366F1'];

    function initCanvas() {
        const dpr = Math.min(window.devicePixelRatio || 1, 2);
        logicalWidth = window.innerWidth;
        logicalHeight = window.innerHeight;
        canvas.width = Math.round(logicalWidth * dpr);
        canvas.height = Math.round(logicalHeight * dpr);
        ctx.setTransform(dpr, 0, 0, dpr, 0, 0);

        dots = [];
        const gap = 36;
        for (let x = 0; x < logicalWidth; x += gap) {
            for (let y = 0; y < logicalHeight; y += gap) {
                dots.push({
                    baseX: x,
                    baseY: y,
                    color: palette[Math.floor(Math.random() * palette.length)],
                    angle: (x + y) * 0.015,
                });
            }
        }
    }

    window.addEventListener('mousemove', (e) => {
        mouse.x = e.clientX;
        mouse.y = e.clientY;
    });

    window.addEventListener('mouseleave', () => {
        mouse.x = -1000;
        mouse.y = -1000;
    });

    function renderParticles() {
        ctx.clearRect(0, 0, logicalWidth, logicalHeight);
        const radius = 150;

        dots.forEach((d) => {
            d.angle += 0.022;
            let offsetX = Math.cos(d.angle) * 6;
            let offsetY = Math.sin(d.angle) * 6;

            const dx = mouse.x - (d.baseX + offsetX);
            const dy = mouse.y - (d.baseY + offsetY);
            const dist = Math.sqrt(dx * dx + dy * dy);

            if (dist > 0.001 && dist < radius) {
                const force = (radius - dist) / radius;
                offsetX -= (dx / dist) * force * 28;
                offsetY -= (dy / dist) * force * 28;
            }

            ctx.save();
            ctx.translate(d.baseX + offsetX, d.baseY + offsetY);
            ctx.rotate(d.angle);
            ctx.fillStyle = d.color;
            ctx.globalAlpha = 0.6;
            ctx.beginPath();
            if (typeof ctx.roundRect === 'function') {
                ctx.roundRect(-3.2, -1.6, 6.4, 3.2, 2);
            } else {
                ctx.rect(-3.2, -1.6, 6.4, 3.2);
            }
            ctx.fill();
            ctx.restore();
        });

        requestAnimationFrame(renderParticles);
    }

    window.addEventListener('resize', initCanvas);
    window.addEventListener('load', initCanvas);
    initCanvas();
    renderParticles();
})();
