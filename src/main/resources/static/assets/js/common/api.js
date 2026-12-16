const SavoraRealtimeChannel = (() => {
    try {
        return typeof BroadcastChannel !== 'undefined' ? new BroadcastChannel('savora-realtime-sync') : null;
    } catch {
        return null;
    }
})();

const SavoraApp = {
    getBaseUrl: () => ['5500', '5501'].includes(window.location.port) ? 'http://localhost:8080' : '',

    _csrfFallbackToken: '',

    /**
     * Đọc CSRF token từ cookie XSRF-TOKEN (hoặc token dự phòng / thẻ meta) để gắn vào request ghi dữ liệu.
     */
    getCsrfToken() {
        const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]+)/);
        if (match && match[1]) {
            try {
                return decodeURIComponent(match[1]);
            } catch {
                return match[1];
            }
        }
        if (this._csrfFallbackToken) {
            return this._csrfFallbackToken;
        }
        const meta = document.querySelector('meta[name="_csrf"]');
        return meta ? (meta.getAttribute('content') || '') : '';
    },

    async ensureCsrfToken(forceRefresh = false) {
        if (!forceRefresh) {
            const existing = this.getCsrfToken();
            if (existing) return existing;
        }
        try {
            const res = await fetch(this.getBaseUrl() + '/api/auth/csrf', {
                method: 'GET',
                cache: 'no-store',
                credentials: 'include'
            });
            const json = await res.json().catch(() => ({}));
            const token = json?.data?.token || '';
            if (token) {
                this._csrfFallbackToken = token;
            }
        } catch (_) {}
        return this.getCsrfToken();
    },

    getCsrfHeaders(method = 'GET') {
        const upper = String(method || 'GET').toUpperCase();
        if (['GET', 'HEAD', 'OPTIONS', 'TRACE'].includes(upper)) {
            return {};
        }
        const token = this.getCsrfToken();
        return token ? { 'X-XSRF-TOKEN': token } : {};
    },

    async fetchApi(endpoint, options = {}, retriedCsrf = false) {
        const method = (options.method || 'GET').toUpperCase();
        const isSafeMethod = ['GET', 'HEAD', 'OPTIONS', 'TRACE'].includes(method);
        const hasCookieToken = /(?:^|;\s*)XSRF-TOKEN=([^;]+)/.test(document.cookie);
        if (!isSafeMethod && (!this.getCsrfToken() || (!this.getBaseUrl() && !hasCookieToken))) {
            await this.ensureCsrfToken(true);
        }
        const isFormData = typeof FormData !== 'undefined' && options.body instanceof FormData;
        const headers = {
            ...this.getCsrfHeaders(method),
            ...(options.headers || {})
        };
        if (!isFormData && !headers['Content-Type'] && !headers['content-type']) {
            headers['Content-Type'] = 'application/json';
        }
        const res = await fetch(this.getBaseUrl() + endpoint, {
            cache: 'no-store',
            credentials: 'include',
            ...options,
            headers
        });
        const rawText = await res.text();
        let result = {};
        try {
            result = rawText ? JSON.parse(rawText) : {};
        } catch {
            result = {};
        }
        if (!isSafeMethod && !retriedCsrf && res.status === 403 && String(result.message || rawText || '').toLowerCase().includes('csrf')) {
            await this.ensureCsrfToken(true);
            return this.fetchApi(endpoint, options, true);
        }
        if (!res.ok || result.success === false) {
            throw new Error(result.message || result.error || `Server error (HTTP ${res.status}).`);
        }
        if (method !== 'GET') {
            this.notifyRealtimeSync(endpoint);
        }
        return result;
    },

    notifyRealtimeSync(source = '') {
        const payload = { source, ts: Date.now() };
        try {
            if (SavoraRealtimeChannel) {
                SavoraRealtimeChannel.postMessage(payload);
            }
        } catch (_) {}
        try {
            localStorage.setItem('savora-realtime-pulse', JSON.stringify(payload));
        } catch (_) {}
    },

    onRealtimeSync(callback) {
        if (typeof callback !== 'function') return;
        try {
            if (SavoraRealtimeChannel) {
                SavoraRealtimeChannel.addEventListener('message', () => callback());
            }
        } catch (_) {}
        window.addEventListener('storage', (e) => {
            if (e.key === 'savora-realtime-pulse') {
                callback();
            }
        });
        window.addEventListener('focus', () => callback());
        document.addEventListener('visibilitychange', () => {
            if (document.visibilityState === 'visible') {
                callback();
            }
        });
    },

    formatCurrency: (amount) => amount == null ? '0 VND' : `${Number(amount).toLocaleString('en-US')} VND`,

    /**
     * Mã hóa ký tự đặc biệt HTML dùng chung cho toàn bộ giao diện để chống Stored XSS.
     */
    escapeHtml(value) {
        return String(value ?? '')
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;')
            .replace(/'/g, '&#39;');
    },

    /**
     * Chỉ chấp nhận URL ảnh/liên kết an toàn (http/https hoặc đường dẫn nội bộ '/'), chặn javascript:/data:.
     */
    safeMediaUrl(url, fallback = 'https://images.unsplash.com/photo-1546069901-ba9599a7e63c?auto=format&fit=crop&w=900&q=80') {
        const raw = String(url ?? '').trim();
        if (!raw) return fallback;
        if (/^(https?:\/\/|\/)/i.test(raw) && !/^\/\//.test(raw)) {
            return raw;
        }
        return fallback;
    },

    /**
     * Render dòng tóm tắt đánh giá sao của món ăn dùng chung cho Menu (/home & /qr/table).
     */
    renderDishRatingBadge(dish, isSynced = false) {
        const dishId = Number(dish?.dishId || 0);
        const avg = Number(dish?.averageRating || 0);
        const count = Number(dish?.reviewCount || 0);
        const filled = count > 0 ? Math.round(avg) : 0;
        const starsHtml = [1, 2, 3, 4, 5].map((n) =>
            `<span class="dish-rating-star ${n <= filled ? 'is-filled' : ''}">${n <= filled ? '★' : '☆'}</span>`
        ).join('');
        const textHtml = count > 0
            ? `<strong>${avg.toFixed(1)}/5</strong> <span>(${count} ${count === 1 ? 'review' : 'reviews'})</span>`
            : `<span>0.0/5 (0 reviews)</span>`;
        return `
            <button type="button"
                    class="dish-rating-pill${isSynced ? ' is-synced' : ''}"
                    data-dish-reviews="${dishId}"
                    title="Click to view rating breakdown">
                <span class="dish-rating-pill__stars" aria-hidden="true">${starsHtml}</span>
                <span class="dish-rating-pill__text">${textHtml}</span>
            </button>
        `;
    },

    /**
     * Mở modal chi tiết phân bố đánh giá 5★ -> 1★ cho một món ăn (tự khởi tạo DOM nếu chưa có).
     */
    async openDishReviewModal(dishId) {
        if (!dishId) return;
        let modal = document.getElementById('savora-dish-reviews-modal');
        if (!modal) {
            modal = document.createElement('div');
            modal.id = 'savora-dish-reviews-modal';
            modal.className = 'pasgo-modal-backdrop';
            modal.innerHTML = `
                <div class="pasgo-modal" style="max-width:460px;">
                    <div class="pasgo-modal__header" style="background:linear-gradient(135deg,#181512 0%,#302820 100%);text-align:left;display:flex;justify-content:space-between;align-items:flex-start;gap:12px;">
                        <div>
                            <h3 id="savora-rev-modal-title" style="font-size:1.15rem;color:#f3c68f !important;margin-bottom:3px;">Dish Ratings</h3>
                            <p id="savora-rev-modal-sub" style="font-size:0.8rem;opacity:0.9;">Loading ratings...</p>
                        </div>
                        <button type="button" id="btn-close-savora-rev-modal" aria-label="Close"
                                style="border:1px solid rgba(255,255,255,0.28);background:transparent;color:#fff;border-radius:999px;width:30px;height:30px;cursor:pointer;font-weight:700;flex-shrink:0;">✕</button>
                    </div>
                    <div class="pasgo-modal__body" id="savora-rev-modal-body" style="max-height:60vh;overflow-y:auto;"></div>
                </div>
            `;
            document.body.appendChild(modal);
            modal.querySelector('#btn-close-savora-rev-modal')?.addEventListener('click', () => {
                modal.style.display = 'none';
            });
            modal.addEventListener('click', (e) => {
                if (e.target === modal) modal.style.display = 'none';
            });
        }

        const titleEl = document.getElementById('savora-rev-modal-title');
        const subEl = document.getElementById('savora-rev-modal-sub');
        const bodyEl = document.getElementById('savora-rev-modal-body');
        if (titleEl) titleEl.textContent = 'Dish Ratings';
        if (subEl) subEl.textContent = 'Loading ratings...';
        if (bodyEl) bodyEl.innerHTML = '<p style="text-align:center;color:var(--text-muted);padding:18px 0;">Loading...</p>';
        modal.style.display = 'flex';

        try {
            const res = await this.fetchApi(`/api/public/pasgo/dishes/${encodeURIComponent(dishId)}/reviews`);
            const d = res.data || {};
            const count = Number(d.reviewCount || 0);
            const avg = Number(d.averageRating || 0);
            if (titleEl) titleEl.textContent = d.dishName || 'Dish Ratings';
            if (subEl) {
                subEl.textContent = count > 0
                    ? `★ ${avg.toFixed(1)} / 5 (${count} ${count === 1 ? 'review' : 'reviews'})`
                    : 'No diner ratings yet';
            }
            if (!bodyEl) return;

            if (count === 0) {
                bodyEl.innerHTML = `<p style="text-align:center;color:var(--text-muted);padding:18px 0;">No ratings recorded yet. Order and enjoy this dish at your table to leave the first rating!</p>`;
                return;
            }

            const dist = d.distribution || {};
            const distHtml = [5, 4, 3, 2, 1].map((star) => {
                const cnt = Number(dist[star] ?? dist[String(star)] ?? 0);
                const pct = count > 0 ? Math.round((cnt / count) * 100) : 0;
                return `
                    <div class="dish-dist-row">
                        <span class="dish-dist-label">${star} ★</span>
                        <div class="dish-dist-track"><div class="dish-dist-fill" style="width:${pct}%"></div></div>
                        <span class="dish-dist-count">${cnt}</span>
                    </div>
                `;
            }).join('');

            const reviewsHtml = (d.reviews || []).slice(0, 10).map((r) => {
                const stars = [1, 2, 3, 4, 5].map((n) =>
                    `<span class="dish-rating-star ${n <= Number(r.rating || 0) ? 'is-filled' : ''}">★</span>`
                ).join('');
                return `
                    <div class="dish-review-item">
                        <div class="dish-review-item__top">
                            <strong>${this.escapeHtml(r.authorName || 'Savora Diner')}${r.tableCode ? ` <small style="color:var(--text-muted);font-weight:600;">• Table ${this.escapeHtml(r.tableCode)}</small>` : ''}</strong>
                            <span>${this.escapeHtml(r.createdAt || '')}</span>
                        </div>
                        <div class="dish-review-item__stars">${stars} <strong>${Number(r.rating || 0)}/5</strong></div>
                        ${r.comment ? `<div class="dish-review-item__comment">${this.escapeHtml(r.comment)}</div>` : ''}
                    </div>
                `;
            }).join('');

            bodyEl.innerHTML = `
                <div class="dish-dist-box">${distHtml}</div>
                <div class="dish-reviews-list">${reviewsHtml}</div>
            `;
        } catch (err) {
            if (bodyEl) {
                bodyEl.innerHTML = `<p style="text-align:center;color:#c62828;padding:18px 0;">${this.escapeHtml(err.message || 'Unable to load dish reviews.')}</p>`;
            }
        }
    },

    scrollToHomeHash(hash, smooth = true) {
        if (!hash) return false;
        const target = document.querySelector(hash);
        if (!target) return false;
        const header = document.querySelector('.header');
        const headerHeight = header ? header.getBoundingClientRect().height : 80;
        const top = Math.max(0, target.getBoundingClientRect().top + window.scrollY - headerHeight - 14);
        window.scrollTo({ top, behavior: smooth ? 'smooth' : 'auto' });
        return true;
    },

    initHeaderNavigation() {
        const header = document.querySelector('.header');
        if (header) {
            const syncHeaderShadow = () => {
                header.classList.toggle('is-scrolled', (window.scrollY || document.documentElement.scrollTop) > 12);
            };
            window.addEventListener('scroll', syncHeaderShadow, { passive: true });
            syncHeaderShadow();
        }

        const mobileToggle = document.getElementById('mobile-nav-toggle');
        const mobileNav = document.getElementById('site-mobile-nav');
        const closeMobileNav = () => {
            if (!mobileNav || !mobileToggle) return;
            mobileNav.classList.remove('is-mobile-open');
            mobileToggle.setAttribute('aria-expanded', 'false');
        };
        if (mobileToggle && mobileNav) {
            mobileToggle.addEventListener('click', () => {
                const open = mobileNav.classList.toggle('is-mobile-open');
                mobileToggle.setAttribute('aria-expanded', String(open));
            });
            mobileNav.querySelectorAll('a').forEach((a) => a.addEventListener('click', closeMobileNav));
            document.addEventListener('keydown', (e) => { if (e.key === 'Escape') closeMobileNav(); });
            window.addEventListener('resize', () => { if (window.innerWidth > 900) closeMobileNav(); });
        }

        const navLinks = [...document.querySelectorAll('.header__nav a')];
        if (!navLinks.length) return;

        const path = window.location.pathname;
        const isHomePage = path === '/' || path === '/home';

        const setActiveLink = (matchFn) => {
            navLinks.forEach((a) => a.classList.toggle('active', matchFn(a)));
        };

        if (!isHomePage) {
            setActiveLink((a) => {
                const url = new URL(a.href, window.location.origin);
                return url.pathname === path && !url.hash;
            });
            return;
        }

        const sectionHashes = ['#deals', '#tables-section', '#menu'];
        let lockScrollSpyUntil = 0;

        const syncHomeNavActive = () => {
            if (Date.now() < lockScrollSpyUntil) return;
            const headerHeight = header ? header.getBoundingClientRect().height : 80;
            const scrollY = window.scrollY || document.documentElement.scrollTop;
            const probeY = scrollY + headerHeight + 48;
            let activeHash = '';

            for (const hash of sectionHashes) {
                const el = document.querySelector(hash);
                if (el) {
                    const elTop = el.getBoundingClientRect().top + scrollY;
                    if (elTop <= probeY) {
                        activeHash = hash;
                    }
                }
            }

            setActiveLink((a) => {
                const url = new URL(a.href, window.location.origin);
                if (activeHash) {
                    return url.pathname === '/home' && url.hash === activeHash;
                }
                return url.pathname === '/home' && !url.hash;
            });
        };

        navLinks.forEach((link) => {
            link.addEventListener('click', (e) => {
                const url = new URL(link.href, window.location.origin);
                if (url.pathname !== '/home') return;

                e.preventDefault();
                lockScrollSpyUntil = Date.now() + 750;
                if (url.hash) {
                    history.replaceState(null, '', `/home${url.hash}`);
                    this.scrollToHomeHash(url.hash, true);
                    setActiveLink((a) => a === link);
                } else {
                    history.replaceState(null, '', '/home');
                    window.scrollTo({ top: 0, behavior: 'smooth' });
                    setActiveLink((a) => a === link);
                }
            });
        });

        window.addEventListener('scroll', syncHomeNavActive, { passive: true });
        syncHomeNavActive();
    },

    _paymentSuccessOnClose: null,

    ensurePaymentSuccessAssets() {
        if (!document.getElementById('savora-pay-success-styles')) {
            const style = document.createElement('style');
            style.id = 'savora-pay-success-styles';
            style.textContent = `
                .savora-pay-overlay {
                    position: fixed;
                    inset: 0;
                    z-index: 10050;
                    display: none;
                    align-items: center;
                    justify-content: center;
                    padding: 20px;
                    background: rgba(17, 13, 10, 0.72);
                    backdrop-filter: blur(8px);
                    animation: savoraPayFadeIn 0.24s ease-out;
                }
                .savora-pay-overlay.is-open { display: flex; }
                .savora-confetti-stage {
                    position: absolute;
                    inset: 0;
                    overflow: hidden;
                    pointer-events: none;
                }
                .savora-confetti-piece {
                    position: absolute;
                    top: -16px;
                    width: 9px;
                    height: 14px;
                    border-radius: 3px;
                    opacity: 0;
                    animation: savoraConfettiFall 2.2s cubic-bezier(0.2, 0.7, 0.4, 1) forwards;
                }
                @keyframes savoraConfettiFall {
                    0% { transform: translateY(0) rotate(0deg) scale(0.8); opacity: 1; }
                    85% { opacity: 1; }
                    100% { transform: translateY(78vh) rotate(540deg) scale(1); opacity: 0; }
                }
                @keyframes savoraPayFadeIn {
                    from { opacity: 0; }
                    to { opacity: 1; }
                }
                .savora-pay-card {
                    position: relative;
                    z-index: 2;
                    width: 100%;
                    max-width: 440px;
                    background: var(--bg-card, #ffffff);
                    color: var(--text-main, #2c2420);
                    border: 1px solid rgba(46, 125, 50, 0.28);
                    border-radius: 22px;
                    padding: 30px 26px 24px;
                    text-align: center;
                    box-shadow: 0 28px 64px rgba(0, 0, 0, 0.35);
                    animation: savoraPayCardSpring 0.48s cubic-bezier(0.34, 1.56, 0.64, 1);
                }
                @keyframes savoraPayCardSpring {
                    0% { opacity: 0; transform: scale(0.82) translateY(24px); }
                    100% { opacity: 1; transform: scale(1) translateY(0); }
                }
                .savora-pay-halo {
                    position: relative;
                    width: 84px;
                    height: 84px;
                    margin: 0 auto 16px;
                    display: grid;
                    place-items: center;
                    border-radius: 50%;
                    background: linear-gradient(135deg, #2e7d32 0%, #10b981 100%);
                    box-shadow: 0 12px 30px rgba(16, 185, 129, 0.38);
                }
                .savora-pay-halo::before,
                .savora-pay-halo::after {
                    content: '';
                    position: absolute;
                    inset: -8px;
                    border-radius: 50%;
                    border: 2px solid rgba(16, 185, 129, 0.45);
                    animation: savoraPayRipple 1.6s ease-out infinite;
                }
                .savora-pay-halo::after { animation-delay: 0.55s; }
                @keyframes savoraPayRipple {
                    0% { transform: scale(0.92); opacity: 0.9; }
                    100% { transform: scale(1.42); opacity: 0; }
                }
                .savora-pay-svg { width: 44px; height: 44px; }
                .savora-pay-check {
                    stroke: #ffffff;
                    stroke-width: 3.6;
                    stroke-linecap: round;
                    stroke-linejoin: round;
                    fill: none;
                    stroke-dasharray: 48;
                    stroke-dashoffset: 48;
                    animation: savoraPayDrawCheck 0.55s 0.15s ease-out forwards;
                }
                @keyframes savoraPayDrawCheck {
                    to { stroke-dashoffset: 0; }
                }
                .savora-pay-badge {
                    display: inline-flex;
                    align-items: center;
                    gap: 6px;
                    padding: 4px 12px;
                    border-radius: 999px;
                    background: rgba(16, 185, 129, 0.14);
                    color: #059669;
                    font-size: 0.72rem;
                    font-weight: 800;
                    letter-spacing: 0.05em;
                    text-transform: uppercase;
                    margin-bottom: 10px;
                }
                .savora-pay-amt {
                    font-size: 2rem;
                    font-weight: 900;
                    color: #10b981;
                    margin: 8px 0 4px;
                    font-variant-numeric: tabular-nums;
                }
                .savora-pay-receipt {
                    margin: 14px 0 18px;
                    padding: 12px 14px;
                    border-radius: 12px;
                    background: var(--subtle-surface, rgba(16, 185, 129, 0.06));
                    border: 1px dashed rgba(46, 125, 50, 0.35);
                    display: grid;
                    gap: 6px;
                    font-size: 0.83rem;
                    text-align: left;
                }
                .savora-pay-row {
                    display: flex;
                    justify-content: space-between;
                    gap: 12px;
                }
                .savora-pay-actions {
                    display: flex;
                    gap: 10px;
                    flex-wrap: wrap;
                }
                .savora-pay-btn-primary {
                    flex: 1;
                    min-width: 140px;
                    padding: 11px 16px;
                    border-radius: 10px;
                    border: none;
                    cursor: pointer;
                    font-weight: 800;
                    font-size: 0.92rem;
                    color: #ffffff;
                    background: linear-gradient(135deg, #2e7d32 0%, #10b981 100%);
                    box-shadow: 0 8px 20px rgba(16, 185, 129, 0.28);
                }
                .savora-pay-btn-secondary {
                    flex: 1;
                    min-width: 120px;
                    padding: 11px 16px;
                    border-radius: 10px;
                    border: 1.5px solid var(--border-color, #d6cec7);
                    background: transparent;
                    color: var(--text-main, #2c2420);
                    font-weight: 700;
                    font-size: 0.88rem;
                    text-decoration: none;
                    display: inline-flex;
                    align-items: center;
                    justify-content: center;
                    cursor: pointer;
                }
            `;
            document.head.appendChild(style);
        }

        let overlay = document.getElementById('savora-pay-success-overlay');
        if (!overlay) {
            overlay = document.createElement('div');
            overlay.id = 'savora-pay-success-overlay';
            overlay.className = 'savora-pay-overlay';
            overlay.setAttribute('role', 'dialog');
            overlay.setAttribute('aria-modal', 'true');
            overlay.innerHTML = `
                <div id="savora-pay-confetti" class="savora-confetti-stage" aria-hidden="true"></div>
                <div class="savora-pay-card" id="savora-pay-card"></div>
            `;
            document.body.appendChild(overlay);
            overlay.addEventListener('click', (e) => {
                if (e.target === overlay) this.closePaymentSuccess();
            });
            document.addEventListener('keydown', (e) => {
                if (e.key === 'Escape' && overlay.classList.contains('is-open')) {
                    this.closePaymentSuccess();
                }
            });
        }
        return overlay;
    },

    showPaymentSuccess(options = {}) {
        const overlay = this.ensurePaymentSuccessAssets();
        const stage = document.getElementById('savora-pay-confetti');
        const card = document.getElementById('savora-pay-card');
        if (!overlay || !card) return;

        const badge = options.badge || 'Auto-Verified • VietQR Instant Confirmation';
        const title = options.title || 'Payment Successful!';
        const amountText = options.amountText || '';
        const subtitle = options.subtitle || 'Transaction has been confirmed automatically.';
        const rows = Array.isArray(options.rows) ? options.rows : [];
        const primaryLabel = options.primaryLabel || 'Great • Close';
        const secondaryHref = options.secondaryHref || '';
        const secondaryLabel = options.secondaryLabel || '';

        this._paymentSuccessOnClose = typeof options.onClose === 'function' ? options.onClose : null;

        const rowsHtml = rows.map((row) => `
            <div class="savora-pay-row">
                <span style="color:var(--text-muted, #6e655f);">${this.escapeHtml(row.label || '')}</span>
                <strong style="${row.color ? `color:${this.escapeHtml(row.color)};` : ''}">${this.escapeHtml(row.value || '')}</strong>
            </div>
        `).join('');

        // Rebuilding card innerHTML restarts the spring + SVG stroke-dashoffset check animation on every show.
        card.innerHTML = `
            <div class="savora-pay-halo" aria-hidden="true">
                <svg class="savora-pay-svg" viewBox="0 0 40 40">
                    <path class="savora-pay-check" d="M10 21 L17.5 28.5 L30.5 13"/>
                </svg>
            </div>
            <span class="savora-pay-badge">${this.escapeHtml(badge)}</span>
            <h2 style="font-family:var(--font-heading, Georgia, serif);font-size:1.45rem;margin:0;color:var(--text-main, #2c2420);">${this.escapeHtml(title)}</h2>
            ${amountText ? `<div class="savora-pay-amt">${this.escapeHtml(amountText)}</div>` : ''}
            <p style="font-size:0.85rem;color:var(--text-muted, #6e655f);margin:6px 0 0;">${this.escapeHtml(subtitle)}</p>
            ${rowsHtml ? `<div class="savora-pay-receipt">${rowsHtml}</div>` : '<div style="height:16px;"></div>'}
            <div class="savora-pay-actions">
                ${secondaryHref && secondaryLabel ? `<a href="${this.escapeHtml(secondaryHref)}" class="savora-pay-btn-secondary">${this.escapeHtml(secondaryLabel)}</a>` : ''}
                <button type="button" id="savora-pay-btn-close" class="savora-pay-btn-primary">${this.escapeHtml(primaryLabel)}</button>
            </div>
        `;

        card.style.animation = 'none';
        void card.offsetWidth;
        card.style.animation = '';

        document.getElementById('savora-pay-btn-close')?.addEventListener('click', () => this.closePaymentSuccess());

        if (stage) {
            stage.innerHTML = '';
            const colors = ['#10b981', '#f59e0b', '#b85c38', '#34d399', '#fbbf24', '#38bdf8'];
            for (let i = 0; i < 38; i++) {
                const piece = document.createElement('span');
                piece.className = 'savora-confetti-piece';
                piece.style.left = `${Math.round(Math.random() * 100)}%`;
                piece.style.backgroundColor = colors[i % colors.length];
                piece.style.animationDelay = `${(Math.random() * 0.45).toFixed(2)}s`;
                piece.style.animationDuration = `${(1.6 + Math.random() * 0.9).toFixed(2)}s`;
                stage.appendChild(piece);
            }
        }

        overlay.classList.add('is-open');
    },

    closePaymentSuccess() {
        const overlay = document.getElementById('savora-pay-success-overlay');
        if (overlay) overlay.classList.remove('is-open');
        const stage = document.getElementById('savora-pay-confetti');
        if (stage) stage.innerHTML = '';
        const cb = this._paymentSuccessOnClose;
        this._paymentSuccessOnClose = null;
        if (typeof cb === 'function') cb();
    },

    loadLayout() {
        const toggle = document.getElementById('theme-toggle');
        if (toggle && window.SavoraTheme) SavoraTheme.bind(toggle);
        this.initHeaderNavigation();
    }
};

document.addEventListener('DOMContentLoaded', () => SavoraApp.loadLayout());
