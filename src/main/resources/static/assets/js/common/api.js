const SavoraRealtimeChannel = (() => {
    try {
        return typeof BroadcastChannel !== 'undefined' ? new BroadcastChannel('savora-realtime-sync') : null;
    } catch {
        return null;
    }
})();

const SavoraApp = {
    getBaseUrl: () => ['5500', '5501'].includes(window.location.port) ? 'http://localhost:8083' : '',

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
        if (!isSafeMethod && !this.getCsrfToken()) {
            await this.ensureCsrfToken(false);
        }
        const res = await fetch(this.getBaseUrl() + endpoint, {
            credentials: 'include',
            ...options,
            headers: {
                'Content-Type': 'application/json',
                ...this.getCsrfHeaders(method),
                ...(options.headers || {})
            }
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

    loadLayout() {
        const toggle = document.getElementById('theme-toggle');
        if (toggle && window.SavoraTheme) SavoraTheme.bind(toggle);
        this.initHeaderNavigation();
    }
};

document.addEventListener('DOMContentLoaded', () => SavoraApp.loadLayout());
