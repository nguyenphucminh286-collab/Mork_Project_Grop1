/**
 * SAVORA — Forgot Password 3-Step Email OTP Flow (90s TTL • 1 Resend • Mode B Daily Lockout)
 */
document.addEventListener('DOMContentLoaded', () => {
    const $ = (id) => document.getElementById(id);

    const themeBtn = $('theme-toggle');
    if (themeBtn && window.SavoraTheme) {
        SavoraTheme.bind(themeBtn);
    }

    let currentStep = 1; // 1 | 2 | 3 | 4 | 'LOCKED'
    let verifiedEmail = '';
    let verifiedOtp = '';
    let expirySeconds = 90;
    let resendCooldown = 0;
    let resendsRemaining = 1;
    let failedToday = 0;
    let otpInvalidated = false;
    let timerHandle = null;

    const otpBoxes = [...document.querySelectorAll('#fp-otp-boxes .fp-otp-box')];

    const callForgotApi = async (endpoint, options = {}, retriedCsrf = false) => {
        const base = window.SavoraApp?.getBaseUrl?.() || '';
        const method = (options.method || 'GET').toUpperCase();
        const isSafeMethod = ['GET', 'HEAD', 'OPTIONS', 'TRACE'].includes(method);
        if (!isSafeMethod && window.SavoraApp?.ensureCsrfToken) {
            await window.SavoraApp.ensureCsrfToken(false);
        }
        const csrfHeaders = window.SavoraApp?.getCsrfHeaders?.(method) || {};
        const res = await fetch(base + endpoint, {
            credentials: 'include',
            ...options,
            headers: { 'Content-Type': 'application/json', ...csrfHeaders, ...(options.headers || {}) }
        });
        const rawText = await res.text();
        let result = {};
        try {
            result = rawText ? JSON.parse(rawText) : {};
        } catch {
            result = {};
        }
        if (!isSafeMethod && !retriedCsrf && res.status === 403 && String(result.message || rawText || '').toLowerCase().includes('csrf')) {
            if (window.SavoraApp?.ensureCsrfToken) {
                await window.SavoraApp.ensureCsrfToken(true);
            }
            return callForgotApi(endpoint, options, true);
        }
        if (!res.ok || result.success === false) {
            const err = new Error(result.message || result.error || `Server error (HTTP ${res.status}).`);
            err.errorCode = result.errorCode || 'COMMON_400';
            err.data = result.data || {};
            throw err;
        }
        return result;
    };

    const showAlert = (msg, variant = 'error') => {
        const box = $('fp-alert');
        if (!box) return;
        if (!msg) {
            box.style.display = 'none';
            box.textContent = '';
            return;
        }
        box.className = 'auth-alert';
        if (variant === 'success') box.classList.add('auth-alert--success');
        else if (variant === 'warning') box.classList.add('auth-alert--warning');
        else if (variant === 'critical') box.classList.add('auth-alert--critical');
        box.textContent = msg;
        box.style.display = 'block';
    };

    const setStep = (step) => {
        currentStep = step;
        const numericStep = step === 'LOCKED' ? 2 : step;
        [1, 2, 3].forEach((n) => {
            const pill = $(`fp-step-pill-${n}`);
            if (!pill) return;
            const numEl = pill.querySelector('.fp-step-pill__num');
            pill.classList.remove('is-active', 'is-done');
            if (numericStep > n || step === 4) {
                pill.classList.add('is-done');
                if (numEl) numEl.textContent = '✓';
            } else if (step !== 'LOCKED' && numericStep === n) {
                pill.classList.add('is-active');
                if (numEl) numEl.textContent = String(n);
            } else if (numEl) {
                numEl.textContent = String(n);
            }
        });

        if ($('fp-form-step-1')) $('fp-form-step-1').hidden = step !== 1;
        if ($('fp-form-step-2')) $('fp-form-step-2').hidden = step !== 2;
        if ($('fp-form-step-3')) $('fp-form-step-3').hidden = step !== 3;
        if ($('fp-step-done')) $('fp-step-done').hidden = step !== 4;
        if ($('fp-daily-lock-card')) $('fp-daily-lock-card').hidden = step !== 'LOCKED';
    };

    const showDailyLockout = (email, unlockAt, reason) => {
        clearInterval(timerHandle);
        if ($('fp-lock-unlock-at')) {
            $('fp-lock-unlock-at').textContent = unlockAt || '00:00 tomorrow';
        }
        if ($('fp-lock-desc') && reason) {
            $('fp-lock-desc').textContent = reason;
        } else if ($('fp-lock-desc')) {
            $('fp-lock-desc').textContent = `Too many incorrect OTP attempts (>3) were recorded for ${email}. For your protection, password recovery is temporarily locked.`;
        }
        showAlert(null);
        setStep('LOCKED');
    };

    const syncSecurityBadges = () => {
        const attemptsPill = $('fp-attempts-pill');
        const attemptsText = $('fp-attempts-text');
        if (attemptsPill && attemptsText) {
            attemptsText.textContent = `${failedToday} / 3 (lock >3)`;
            attemptsPill.classList.remove('is-warning', 'is-critical');
            if (failedToday >= 3) attemptsPill.classList.add('is-critical');
            else if (failedToday === 2) attemptsPill.classList.add('is-warning');
        }

        const resendPill = $('fp-resend-pill');
        const resendText = $('fp-resend-quota-text');
        if (resendPill && resendText) {
            resendText.textContent = resendsRemaining > 0 ? `${resendsRemaining} left` : '0 left (1/1 used)';
            resendPill.classList.remove('is-warning', 'is-critical');
            if (resendsRemaining <= 0) resendPill.classList.add('is-critical');
        }
    };

    const getOtpValue = () => otpBoxes.map((b) => (b.value || '').trim()).join('');
    const clearOtpBoxes = () => otpBoxes.forEach((b) => { b.value = ''; });
    const fillOtpBoxes = (code) => {
        String(code || '').replace(/\D/g, '').slice(0, 6).split('').forEach((digit, idx) => {
            if (otpBoxes[idx]) otpBoxes[idx].value = digit;
        });
    };

    const updateTimerDisplays = () => {
        const expEl = $('fp-expiry-countdown');
        if (expEl) {
            if (otpInvalidated) {
                expEl.textContent = 'CANCELLED';
                expEl.classList.add('is-expired');
            } else if (expirySeconds > 0) {
                const mm = String(Math.floor(expirySeconds / 60)).padStart(2, '0');
                const ss = String(expirySeconds % 60).padStart(2, '0');
                expEl.textContent = `${mm}:${ss}`;
                expEl.classList.toggle('is-expired', expirySeconds <= 25);
            } else {
                expEl.textContent = 'EXPIRED';
                expEl.classList.add('is-expired');
            }
        }

        const resendBtn = $('btn-fp-resend-otp');
        const helperEl = $('fp-resend-helper');
        if (resendBtn) {
            if (resendsRemaining <= 0) {
                resendBtn.disabled = true;
                resendBtn.textContent = 'Resend Limit Reached (1/1)';
                if (helperEl) helperEl.textContent = 'Resend allowance (1/1) used for this cycle.';
            } else if (resendCooldown > 0) {
                resendBtn.disabled = true;
                resendBtn.textContent = `Resend Code (${resendCooldown}s)`;
                if (helperEl) helperEl.textContent = 'Didn’t receive the email? 1 resend available shortly.';
            } else {
                resendBtn.disabled = false;
                resendBtn.textContent = 'Resend Code (1 left)';
                if (helperEl) helperEl.textContent = 'Didn’t receive the email? You may resend 1 replacement code.';
            }
        }
        syncSecurityBadges();
    };

    const startOtpTimers = (expireSecs = 90, cooldownSecs = 20) => {
        clearInterval(timerHandle);
        otpInvalidated = false;
        expirySeconds = Math.max(1, expireSecs);
        resendCooldown = Math.max(0, cooldownSecs);
        updateTimerDisplays();

        timerHandle = setInterval(() => {
            if (expirySeconds > 0 && !otpInvalidated) expirySeconds -= 1;
            if (resendCooldown > 0) resendCooldown -= 1;
            updateTimerDisplays();
            if ((expirySeconds <= 0 || otpInvalidated) && resendCooldown <= 0) {
                clearInterval(timerHandle);
            }
        }, 1000);
    };

    const applyErrorState = (err, fallbackEmail) => {
        const data = err.data || {};
        if (typeof data.failedToday === 'number') failedToday = data.failedToday;
        if (typeof data.resendsRemaining === 'number') resendsRemaining = data.resendsRemaining;
        if (data.otpInvalidated) otpInvalidated = true;

        if (err.errorCode === 'OTP_DAILY_LOCKED' || data.dailyLocked) {
            showDailyLockout(data.email || fallbackEmail, data.unlockAt, err.message);
            return;
        }

        updateTimerDisplays();
        if (err.errorCode === 'OTP_CRITICAL_WARNING') {
            clearOtpBoxes();
            showAlert(err.message, 'critical');
        } else if (err.errorCode === 'OTP_WARNING' || data.warningTone === 'warning') {
            showAlert(err.message, 'warning');
        } else {
            showAlert(err.message, 'error');
        }
    };

    const requestOtpForEmail = async (email, triggerBtn) => {
        const trimmed = (email || '').trim().toLowerCase();
        if (!trimmed) {
            showAlert('Please enter your registered email address.');
            return;
        }
        const origHtml = triggerBtn ? triggerBtn.innerHTML : null;
        if (triggerBtn && triggerBtn.id === 'btn-fp-send-otp') {
            const labelSpan = triggerBtn.querySelector('span');
            if (labelSpan) labelSpan.textContent = 'Sending OTP...';
        }
        if (triggerBtn) triggerBtn.disabled = true;
        showAlert(null);

        try {
            const res = await callForgotApi('/api/auth/forgot-password/send-otp', {
                method: 'POST',
                body: JSON.stringify({ email: trimmed })
            });
            const payload = res.data || {};
            verifiedEmail = payload.email || trimmed;
            verifiedOtp = '';
            resendsRemaining = typeof payload.resendsRemaining === 'number' ? payload.resendsRemaining : 0;
            failedToday = typeof payload.failedToday === 'number' ? payload.failedToday : 0;
            if ($('fp-target-email-display')) $('fp-target-email-display').textContent = verifiedEmail;
            clearOtpBoxes();
            setStep(2);
            startOtpTimers(payload.expireSeconds || 90, payload.cooldownSeconds ?? 20);
            showAlert(res.message || `A 6-digit verification code has been sent to ${verifiedEmail}.`, 'success');
            otpBoxes[0]?.focus();
        } catch (err) {
            applyErrorState(err, trimmed);
        } finally {
            if (triggerBtn) {
                if (triggerBtn.id !== 'btn-fp-resend-otp' || (resendCooldown <= 0 && resendsRemaining > 0)) {
                    triggerBtn.disabled = false;
                }
                if (origHtml && triggerBtn.id !== 'btn-fp-resend-otp') {
                    triggerBtn.innerHTML = origHtml;
                }
            }
        }
    };

    // OTP input interactions: auto-advance, backspace back, smart 6-digit paste
    otpBoxes.forEach((box, idx) => {
        box.addEventListener('input', (e) => {
            const cleaned = (e.target.value || '').replace(/\D/g, '').slice(0, 1);
            e.target.value = cleaned;
            if (cleaned && idx < otpBoxes.length - 1) {
                otpBoxes[idx + 1].focus();
            }
        });
        box.addEventListener('keydown', (e) => {
            if (e.key === 'Backspace' && !box.value && idx > 0) {
                otpBoxes[idx - 1].focus();
            }
        });
        box.addEventListener('paste', (e) => {
            e.preventDefault();
            const pasted = ((e.clipboardData || window.clipboardData).getData('text') || '')
                .replace(/\D/g, '')
                .slice(0, 6);
            if (pasted.length) {
                fillOtpBoxes(pasted);
                otpBoxes[Math.min(5, pasted.length - 1)]?.focus();
            }
        });
    });

    // Step 1 Submit
    $('fp-form-step-1')?.addEventListener('submit', async (e) => {
        e.preventDefault();
        const btn = $('btn-fp-send-otp');
        try {
            await requestOtpForEmail($('fp-email')?.value, btn);
        } finally {
            const labelSpan = btn?.querySelector('span');
            if (labelSpan) labelSpan.textContent = 'Send 6-Digit OTP Code';
            if (btn) btn.disabled = false;
        }
    });

    // Change Email & Lockout Alternative Email & Resend Handlers
    $('btn-fp-change-email')?.addEventListener('click', () => {
        clearInterval(timerHandle);
        setStep(1);
        showAlert(null);
        $('fp-email')?.focus();
    });

    $('btn-fp-lock-other-email')?.addEventListener('click', () => {
        clearInterval(timerHandle);
        setStep(1);
        showAlert(null);
        $('fp-email')?.focus();
    });

    $('btn-fp-resend-otp')?.addEventListener('click', async () => {
        await requestOtpForEmail(verifiedEmail || $('fp-email')?.value, $('btn-fp-resend-otp'));
    });

    // Step 2 Verify OTP
    $('fp-form-step-2')?.addEventListener('submit', async (e) => {
        e.preventDefault();
        const code = getOtpValue();
        if (!/^\d{6}$/.test(code)) {
            showAlert('Please enter all 6 digits of your verification code.');
            return;
        }
        const btn = $('btn-fp-verify-otp');
        if (btn) {
            btn.disabled = true;
            btn.querySelector('span').textContent = 'Verifying...';
        }
        showAlert(null);

        try {
            const res = await callForgotApi('/api/auth/forgot-password/verify-otp', {
                method: 'POST',
                body: JSON.stringify({ email: verifiedEmail, otpCode: code })
            });
            const data = res.data || {};
            if (typeof data.failedToday === 'number') failedToday = data.failedToday;
            if (typeof data.resendsRemaining === 'number') resendsRemaining = data.resendsRemaining;
            verifiedOtp = code;
            clearInterval(timerHandle);
            setStep(3);
            showAlert('Verification code confirmed! Please choose a strong new password.', 'success');
            $('fp-new-password')?.focus();
        } catch (err) {
            applyErrorState(err, verifiedEmail);
        } finally {
            if (btn) {
                btn.disabled = false;
                btn.querySelector('span').textContent = 'Verify Code & Continue';
            }
        }
    });

    // Password Visibility Toggle
    document.querySelectorAll('.password-toggle').forEach((button) => {
        button.addEventListener('click', () => {
            const target = $(button.getAttribute('aria-controls'));
            if (!target) return;
            const reveal = target.type === 'password';
            target.type = reveal ? 'text' : 'password';
            button.setAttribute('aria-pressed', String(reveal));
        });
    });

    // Password Strength & Confirm Check
    const updatePasswordStrength = () => {
        const pw = $('fp-new-password')?.value || '';
        const cf = $('fp-confirm-password')?.value || '';

        let score = 0;
        if (pw.length >= 6) score += 1;
        if (pw.length >= 8) score += 1;
        if (/[A-Z]/.test(pw) && /[a-z]/.test(pw)) score += 1;
        if (/\d/.test(pw) && /[^A-Za-z0-9]/.test(pw)) score += 1;

        const bar = $('fp-strength-bar');
        const label = $('fp-strength-label');
        const lenCheck = $('fp-len-check');
        const widths = ['0%', '28%', '55%', '80%', '100%'];
        const colors = ['transparent', '#dc2626', '#d97706', '#0284c7', '#16a34a'];
        const texts = ['Enter at least 6 characters', 'Weak password', 'Fair password', 'Good password', 'Strong password'];

        const level = pw ? Math.max(1, score) : 0;
        if (bar) {
            bar.style.width = widths[level];
            bar.style.backgroundColor = colors[level];
        }
        if (label) label.textContent = texts[level];
        if (lenCheck) {
            lenCheck.textContent = pw.length >= 6 ? '✓ Min 6 chars met' : 'Min 6 chars';
            lenCheck.style.color = pw.length >= 6 ? '#16a34a' : '';
        }

        const matchEl = $('fp-match-hint');
        if (matchEl) {
            if (!cf) {
                matchEl.textContent = '';
            } else if (pw === cf) {
                matchEl.textContent = '✓ Passwords match';
                matchEl.style.color = '#16a34a';
            } else {
                matchEl.textContent = 'Confirmation password does not match';
                matchEl.style.color = '#dc2626';
            }
        }
    };

    $('fp-new-password')?.addEventListener('input', updatePasswordStrength);
    $('fp-confirm-password')?.addEventListener('input', updatePasswordStrength);

    // Step 3 Save New Password
    $('fp-form-step-3')?.addEventListener('submit', async (e) => {
        e.preventDefault();
        const newPassword = $('fp-new-password')?.value || '';
        const confirmPassword = $('fp-confirm-password')?.value || '';

        if (newPassword.length < 6) {
            showAlert('New password must be at least 6 characters long.');
            return;
        }
        if (newPassword !== confirmPassword) {
            showAlert('Password confirmation does not match.');
            return;
        }

        const btn = $('btn-fp-reset-password');
        if (btn) {
            btn.disabled = true;
            btn.querySelector('span').textContent = 'Updating Password...';
        }
        showAlert(null);

        try {
            await callForgotApi('/api/auth/forgot-password/reset', {
                method: 'POST',
                body: JSON.stringify({
                    email: verifiedEmail,
                    otpCode: verifiedOtp,
                    newPassword,
                    confirmPassword
                })
            });
            setStep(4);
        } catch (err) {
            applyErrorState(err, verifiedEmail);
        } finally {
            if (btn) {
                btn.disabled = false;
                btn.querySelector('span').textContent = 'Save New Password';
            }
        }
    });

    // Pre-fill email from /login?email=... and check whether already locked today
    const params = new URLSearchParams(window.location.search);
    const initialEmail = params.get('email');
    if (initialEmail && $('fp-email')) {
        $('fp-email').value = initialEmail;
        callForgotApi(`/api/auth/forgot-password/status?email=${encodeURIComponent(initialEmail)}`, {
            method: 'GET'
        }).then((res) => {
            if (res.data?.dailyLocked) {
                showDailyLockout(res.data.email || initialEmail, res.data.unlockAt);
            }
        }).catch(() => {});
    }

    setStep(1);
});
