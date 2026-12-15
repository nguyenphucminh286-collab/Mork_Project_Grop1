/**
 * SAVORA — Gemini AI Assistant & Restaurant Concierge Chatbox
 * Supports multi-turn conversation, live Savora database context, token telemetry, and local fallback.
 */
document.addEventListener('DOMContentLoaded', () => {
    const launcher = document.getElementById('savora-chat-launcher');
    const win = document.getElementById('savora-chat-window');
    const closeBtn = document.getElementById('savora-chat-close');
    const clearBtn = document.getElementById('savora-chat-clear');
    const subtitleEl = document.getElementById('savora-chat-subtitle');
    const msgBox = document.getElementById('savora-chat-messages');
    const form = document.getElementById('savora-chat-form');
    const input = document.getElementById('savora-chat-input');
    const sendBtn = document.getElementById('savora-chat-send');
    const chipsBox = document.getElementById('savora-chat-chips');

    if (!launcher || !win || !msgBox) return;

    const HISTORY_KEY = 'savora_ai_chat_history_v3';
    const MAX_STORED_TURNS = 12;
    let conversationHistory = [];
    let isSending = false;
    let currentGuestName = '';
    let currentGuestAuthenticated = false;

    const escapeHtml = (str) => String(str ?? '')
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;');

    const formatMarkdownText = (text) => {
        if (!text) return '';
        const codeBlocks = [];
        let processed = String(text).replace(/```(?:\w+)?\n?([\s\S]*?)```/g, (_, code) => {
            const idx = codeBlocks.length;
            codeBlocks.push(`<pre class="savora-chat-code-block"><code>${escapeHtml(code.trim())}</code></pre>`);
            return `__SAVORA_CODE_BLOCK_${idx}__`;
        });

        processed = escapeHtml(processed)
            .replace(/`([^`\n]+)`/g, '<code class="savora-chat-inline-code">$1</code>')
            .replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>')
            .replace(/\*(.+?)\*/g, '<em>$1</em>')
            .replace(/\n/g, '<br>');

        codeBlocks.forEach((blockHtml, idx) => {
            processed = processed.replace(`__SAVORA_CODE_BLOCK_${idx}__`, blockHtml);
        });
        return processed;
    };

    const loadStoredHistory = () => {
        try {
            const raw = sessionStorage.getItem(HISTORY_KEY);
            const parsed = raw ? JSON.parse(raw) : [];
            return Array.isArray(parsed) ? parsed.slice(-MAX_STORED_TURNS) : [];
        } catch {
            return [];
        }
    };

    const saveStoredHistory = () => {
        try {
            sessionStorage.setItem(HISTORY_KEY, JSON.stringify(conversationHistory.slice(-MAX_STORED_TURNS)));
        } catch {
        }
    };

    const appendMessage = (sender, text, links = [], blocked = false, meta = null) => {
        const div = document.createElement('div');
        div.className = `savora-chat-msg ${sender === 'user' ? 'savora-chat-msg--user' : 'savora-chat-msg--bot'} ${blocked ? 'savora-chat-msg--blocked' : ''}`;

        let html = `<div>${formatMarkdownText(text)}</div>`;
        if (sender === 'bot' && Array.isArray(links) && links.length > 0) {
            html += `<div class="savora-chat-nav-links">` +
                links.map((l) => `<a href="${escapeHtml(l.url)}" class="savora-chat-nav-link">${escapeHtml(l.label)} →</a>`).join('') +
                `</div>`;
        }
        if (sender === 'bot' && meta && meta.label) {
            html += `<div class="savora-chat-meta">${escapeHtml(meta.label)}</div>`;
        }
        div.innerHTML = html;

        div.querySelectorAll('.savora-chat-nav-link').forEach((a) => {
            a.addEventListener('click', (e) => {
                const href = a.getAttribute('href') || '';
                if (href.includes('#')) {
                    const [pathPart, hashPart] = href.split('#');
                    const curPath = window.location.pathname === '/' ? '/home' : window.location.pathname;
                    if ((!pathPart || pathPart === curPath) && hashPart) {
                        const targetEl = document.getElementById(hashPart);
                        if (targetEl) {
                            e.preventDefault();
                            if (typeof SavoraApp !== 'undefined' && typeof SavoraApp.scrollToHomeHash === 'function') {
                                SavoraApp.scrollToHomeHash(`#${hashPart}`, true);
                            } else {
                                targetEl.scrollIntoView({ behavior: 'smooth', block: 'start' });
                            }
                        }
                    }
                }
            });
        });

        msgBox.appendChild(div);
        msgBox.scrollTop = msgBox.scrollHeight;
    };

    const renderWelcomeMessage = () => {
        const welcomeText = (currentGuestAuthenticated && currentGuestName)
            ? `👋 Welcome back, **${currentGuestName}**!\nIt is always our pleasure to host a **valued customer** of **Savora Fine Dining & Lounge**. I can assist you with your **bookings & wallet**, **signature menu dishes**, **live tables**, **pre-order deposits & event discounts**, **Table QR ordering**, and **feedback**.\n\nHow may I assist you today?`
            : '👋 Welcome to **Savora AI**!\nI am dedicated exclusively to **Savora Restaurant’s website** (available & sold-out menu dishes, live tables, pre-order menu & booking deposits, Birthday & Event discounts, Savora Wallet 1.5s VietQR top-up, Table QR ordering & 1–5★ dish ratings, VietQR/Cash checkout, vouchers, OTP password reset, and feedback).\n\nHow can I help you with Savora today?';
        appendMessage(
            'bot',
            welcomeText,
            [
                { label: '🪑 Book a Table', url: '/home#tables-section' },
                ...(currentGuestAuthenticated ? [{ label: '📅 My Bookings', url: '/customer/reservations' }] : []),
                { label: '💳 Savora Wallet', url: '/customer/wallet' },
                { label: '🍽️ Signature Menu', url: '/home#menu' },
                { label: '🎁 Voucher & Event Deals', url: '/home#deals' },
                { label: '✉️ Contact & Feedback', url: '/contact' }
            ]
        );
    };

    const restoreOrWelcome = () => {
        msgBox.innerHTML = '';
        renderWelcomeMessage();
        conversationHistory = loadStoredHistory();
        conversationHistory.forEach((item) => {
            appendMessage(item.role === 'bot' ? 'bot' : 'user', item.text, item.links || [], Boolean(item.blocked), item.meta || null);
        });
    };

    const refreshAiStatus = async () => {
        if (!subtitleEl || typeof SavoraApp === 'undefined') return;
        try {
            const res = await SavoraApp.fetchApi('/api/public/chatbot/status');
            const data = res?.data || {};
            const prevName = currentGuestName;
            const prevAuth = currentGuestAuthenticated;
            currentGuestAuthenticated = Boolean(data.authenticated && data.guestName);
            currentGuestName = currentGuestAuthenticated ? String(data.guestName).trim() : '';

            subtitleEl.textContent = currentGuestAuthenticated
                ? `🟢 Savora AI • Welcome, ${currentGuestName}`
                : '🟢 Savora AI • Online';
            subtitleEl.style.color = '#a5d6a7';

            if (conversationHistory.length === 0 && (prevName !== currentGuestName || prevAuth !== currentGuestAuthenticated)) {
                restoreOrWelcome();
            }
        } catch {
            subtitleEl.textContent = '🟢 Savora AI • Online';
            subtitleEl.style.color = '#a5d6a7';
        }
    };

    const clientFallbackReply = (question) => {
        const lower = question.toLowerCase();
        const isVi = /[^\x00-\x7F]/.test(question) || /(anh|em|nạp|ví|cọc|món|bàn|thanh toán|đánh giá|quên mật khẩu|sinh nhật|kỷ niệm|hẹn hò)/i.test(lower);

        if (/(you know me|know me|recognize me|recognise me|remember me|who am i|what'?s my name|my name|biết tôi|biết anh|biết chị|biết em|biết mình|tôi là ai|anh là ai|tên tôi|tên anh|khách hàng trân quý|khách hàng chân quý)/i.test(lower)) {
            if (currentGuestAuthenticated && currentGuestName) {
                return {
                    blocked: false,
                    answer: isVi
                        ? `✨ Dạ tất nhiên rồi ạ! Chào mừng **${currentGuestName}** — bạn luôn là **khách hàng trân quý** của **Savora Fine Dining & Lounge**! Rất hân hạnh được đồng hành cùng bạn hôm nay.`
                        : `✨ Yes, of course! Welcome back, **${currentGuestName}** — you are a **valued guest** of **Savora Fine Dining & Lounge**! How may I assist you today?`,
                    links: [
                        { label: '📅 My Bookings', url: '/customer/reservations' },
                        { label: '💳 Savora Wallet', url: '/customer/wallet' },
                        { label: '🪑 Book a Table', url: '/home#tables-section' }
                    ]
                };
            }
            return {
                blocked: false,
                answer: isVi
                    ? '✨ Bạn luôn là **vị khách trân quý** của **Savora Fine Dining & Lounge**! Hãy **Đăng nhập** để mình nhận ra tên và kiểm tra **Ví Savora / Đặt bàn** giúp bạn nhé.'
                    : '✨ You are always a **valued guest** of **Savora Fine Dining & Lounge**! Please **Sign In** so I can greet you by name and access your **Wallet & Bookings**.',
                links: [
                    { label: '🔐 Sign In', url: '/login' },
                    { label: '🪑 Book a Table', url: '/home#tables-section' }
                ]
            };
        }

        if (/(birthday|sinh nhật|sinh nhat|anniversary|kỷ niệm|ky niem|dating|hẹn hò|business|corporate|event discount|giảm giá sự kiện|sự kiện)/i.test(lower)) {
            return {
                blocked: false,
                answer: isVi
                    ? '🎂 **Ưu Đãi Giảm Giá Theo Sự Kiện Tại Savora:**\n• **Birthday:** -15% • **Anniversary:** -10% • **Business:** -10% • **Dating:** -5% *(Family Dining: 0%)*.\n• Chọn ngay trên form đặt bàn `/home`, tự hiện trên hóa đơn **Table QR**, và Waiter có thể áp dụng/cập nhật khi **Checkout**!'
                    : '🎂 **Savora Event & Occasion Discounts:**\n• **Birthday:** -15% • **Anniversary:** -10% • **Business:** -10% • **Dating:** -5% *(Family Dining: 0%)*.\n• Select when booking on `/home`, view live on **Table QR**, or have Waiters apply/adjust right inside **Checkout**!',
                links: [
                    { label: '🪑 Book with Event Discount', url: '/home#tables-section' },
                    { label: '🎁 Voucher Deals', url: '/home#deals' }
                ]
            };
        }

        if (/(wallet|savora wallet|top\s?-?up|topup|nạp ví|nạp tiền|nạp vào ví|vào ví|số dư)/i.test(lower)
            && !/(hoàn tiền|hoàn cọc|hủy bàn|refund)/i.test(lower)) {
            return {
                blocked: false,
                answer: isVi
                    ? '💳 **Cách Nạp Ví Savora (`/customer/wallet`):**\n1. Đăng nhập → mở `/customer/wallet` hoặc bấm **Top Up QR →** trong form đặt bàn.\n2. Nhập **50,000 – 50,000,000 VND** để tạo **VietQR MBBank** (`68686888686888` – **NGUYEN THANH LONG**, hiệu lực **15 phút**).\n3. Chuyển khoản đúng mã `NAP-SAV-...` — hệ thống tự xác nhận qua SePay trong **1–2 giây** (kèm animation) hoặc Admin duyệt thủ công.'
                    : '💳 **Savora Wallet Top-Up (`/customer/wallet`):**\n1. Sign in → open `/customer/wallet` or click **Top Up QR →**.\n2. Enter **50,000 – 50,000,000 VND** for a 15-min **MBBank VietQR** (`68686888686888` – **NGUYEN THANH LONG**).\n3. Transfer with `NAP-SAV-...` — auto-confirms in **1–2 seconds** via SePay (no refresh needed) or Admin manual approval.',
                links: [
                    { label: '💳 Savora Wallet & Top Up', url: '/customer/wallet' },
                    { label: '🪑 Book a Table', url: '/home#tables-section' }
                ]
            };
        }

        if (/(đặt cọc|tiền cọc|\bcọc\b|deposit|pre-?order|đặt món trước|hoàn tiền|hoàn cọc|refund|hủy bàn|đến sớm|early check-?in)/i.test(lower)) {
            return {
                blocked: false,
                answer: isVi
                    ? '🧾 **Đặt Cọc, Đặt Món Trước & Hoàn Tiền:**\n• Bàn **VIP Zone** hoặc nhóm **≥ 6 khách** cọc **200,000 VND**; món đặt trước qua **Browse & Select Dishes from Menu** cọc **50%**.\n• Thanh toán qua **Savora Wallet** *(duyệt ngay)* hoặc **VietQR (15 phút, tự xác nhận 1–2s)**.\n• Hủy **≥ 2 giờ** trước giờ hẹn được **hoàn 100% về Ví Savora**; có thể **check-in sớm tối đa 120 phút**.'
                    : '🧾 **Deposits, Pre-Order Menu & Refunds:**\n• **200,000 VND** hold for VIP / `≥ 6` guests; **50% dish deposit** when selecting pre-order dishes via **Browse & Select Dishes from Menu**.\n• Pay via **Savora Wallet** *(instant)* or **VietQR (15m Hold, auto-confirms in 1–2s)**.\n• Cancel **≥ 2 hours** prior for a **100% Wallet refund**; check in up to **120 mins early**.',
                links: [
                    { label: '🪑 Book & Pre-Order', url: '/home#tables-section' },
                    { label: '💳 Savora Wallet', url: '/customer/wallet' }
                ]
            };
        }

        if (/(đánh giá|chấm sao|rating|rate dish|review|mấy sao|5 sao)/i.test(lower)) {
            return {
                blocked: false,
                answer: isVi
                    ? '⭐ **Đánh Giá Món 1–5★ Trên Table QR:**\nMón đã chuyển trạng thái **SERVED** trên `/qr/table/{tableCode}?token=...` sẽ mở nút **chấm 1–5★ không cần đăng nhập**, đồng bộ ngay lên thực đơn `/home#menu`.'
                    : '⭐ **Instant 1–5★ Dish Rating on Table QR:**\nOnce a dish becomes **SERVED** on `/qr/table/{tableCode}?token=...`, guests can submit **1–5★ ratings without signing in**, synced live to `/home#menu`.',
                links: [
                    { label: '🍽️ View Menu & Ratings', url: '/home#menu' },
                    { label: '🪑 Book a Table', url: '/home#tables-section' }
                ]
            };
        }

        if (/(card|thẻ|vnpay|vietqr|cash|tiền mặt|thanh toán|payment|qr|kitchen|bill|invoice|sold out|hết hàng)/i.test(lower)) {
            return {
                blocked: false,
                answer: isVi
                    ? '📱 **Table QR, Món Hết Hàng & Thanh Toán Tại Bàn:**\n• Hóa đơn tại bàn **CHỈ hỗ trợ VietQR MBBank (15 phút, tự xác nhận 1–2s)** và **Tiền mặt (Cash)** — không hỗ trợ Thẻ hay VNPay.\n• Trên **Table QR** (`/qr/table/{tableCode}?token=...`), món **hết hàng (`OUT_OF_STOCK`)** hiện màu xám & khóa chọn, không còn nút *Show Table QR Code*, và Admin nhận đơn trực tiếp theo **số bàn**.'
                    : '📱 **Table QR, Sold-Out Items & Checkout:**\n• Final dine-in bills accept **ONLY VietQR Bank Transfer (15m QR, auto-confirms in 1–2s)** and **Cash Payment** — **Card / VNPay** are not accepted.\n• On **Table QR** (`/qr/table/{tableCode}?token=...`), **sold-out (`OUT_OF_STOCK`) dishes** appear grayed out & non-selectable, no *Show Table QR Code* button is displayed, and Admin receives live orders by **table number**.',
                links: [
                    { label: '🍽️ Signature Menu', url: '/home#menu' },
                    { label: '🪑 Book a Table', url: '/home#tables-section' }
                ]
            };
        }

        if (/(quên mật khẩu|forgot password|reset password|otp)/i.test(lower)) {
            return {
                blocked: false,
                answer: isVi
                    ? '🔑 **Khôi Phục Mật Khẩu OTP (`/forgot-password`):** Nhập email để nhận mã OTP 6 số (hiệu lực **90 giây**, gửi lại sau **20 giây**).'
                    : '🔑 **Password Reset OTP (`/forgot-password`):** Enter your email to receive a 6-digit OTP (**90s** validity, **20s** cooldown).',
                links: [
                    { label: '🔑 Reset Password (OTP)', url: '/forgot-password' },
                    { label: '🔐 Sign In', url: '/login' }
                ]
            };
        }

        if (/(voucher|deal|discount|promo|offer|khuyến mãi|giảm giá)/i.test(lower)) {
            return {
                blocked: false,
                answer: '🎁 **Active Savora Promotional Vouchers:**\n• **VIPPARTY20 (-20%)**: 20% OFF VIP Suite & group bookings\n• **WELCOME50 (-15%)**: 15% OFF first online table reservation\n• **SAVORA10 (-10%)**: 10% OFF total dine-in bill',
                links: [
                    { label: '🎁 Claim Promotional Deals', url: '/home#deals' },
                    { label: '🪑 Book Table with Deal', url: '/home#tables-section' }
                ]
            };
        }

        if (/(table|seat|available|floor|vip|terrace|zone|capacity|book|reserve|reservation|bàn|đặt bàn)/i.test(lower)) {
            return {
                blocked: false,
                answer: '🪑 **Savora Online Table Booking & Floor Map:**\n• **3 Dining Zones:** 1st Floor (Main Hall), 2nd Floor (Garden Terrace), and VIP Private Suites.\n• **Booking Hours:** 10:30 – 21:00 daily (120 mins dining + 10 mins cleaning turnaround). Pre-order dishes & pay deposits via Wallet or VietQR.',
                links: [
                    { label: '🪑 Live Floor Map & Booking', url: '/home#tables-section' },
                    { label: '💳 Savora Wallet', url: '/customer/wallet' },
                    { label: '📅 My Table Bookings', url: '/customer/reservations' }
                ]
            };
        }

        if (/(menu|dish|food|eat|drink|steak|tenderloin|salmon|lobster|hotpot|soup|dessert|price|món|thực đơn)/i.test(lower)) {
            return {
                blocked: false,
                answer: '🍽️ **Savora Chef’s Signature Menu:**\n• **Pan-Seared Norwegian Salmon Salad** — 149,000 VND *(★ Signature)*\n• **Lava-Stone Grilled Australian Tenderloin (250g)** — 389,000 VND *(★ Signature)*\n• **Oven-Baked Spiny Lobster with Mozzarella** — 650,000 VND *(★ Signature)*\n• **Savora Royal Seafood Hotpot Set** — 450,000 VND *(★ Signature)*',
                links: [
                    { label: '🍽️ Browse Full Menu', url: '/home#menu' },
                    { label: '🪑 Reserve & Pre-Order', url: '/home#tables-section' }
                ]
            };
        }

        if (/(contact|feedback|email|where|location|address|hour|open|phone|hotline|địa chỉ|liên hệ)/i.test(lower)) {
            return {
                blocked: false,
                answer: '📍 **Savora Location, Opening Hours & Feedback:**\n• **Address:** Hoa Lac Hi-Tech Park, Thach That, Hanoi\n• **Opening Hours:** 10:00 AM – 10:30 PM Daily\n• **Hotline:** 1900 6868 • **Email:** concierge@savora.vn',
                links: [
                    { label: '✉️ Contact & Feedback Page', url: '/contact' },
                    { label: '🏠 Home Page', url: '/home' }
                ]
            };
        }

        return {
            blocked: true,
            answer: '🚫 **Out-of-Scope Question**\nI only answer questions related to the **Savora Restaurant website** (menu, tables, reservations & pre-order deposits, Savora Wallet, vouchers, QR ordering & 1–5★ dish ratings, VietQR/Cash payments, and contact/feedback).',
            links: [
                { label: '🍽️ Signature Menu', url: '/home#menu' },
                { label: '🪑 Book a Table', url: '/home#tables-section' },
                { label: '💳 Savora Wallet', url: '/customer/wallet' },
                { label: '🎁 Voucher Deals', url: '/home#deals' },
                { label: '✉️ Contact & Feedback', url: '/contact' }
            ]
        };
    };

    const showTypingIndicator = () => {
        const el = document.createElement('div');
        el.className = 'savora-chat-msg savora-chat-msg--bot';
        el.innerHTML = `<div class="savora-chat-typing" aria-label="Savora AI is typing"><span></span><span></span><span></span></div>`;
        msgBox.appendChild(el);
        msgBox.scrollTop = msgBox.scrollHeight;
        return el;
    };

    const sendQuestion = async (questionText) => {
        const q = (questionText || '').trim();
        if (!q || isSending) return;

        isSending = true;
        if (sendBtn) sendBtn.disabled = true;

        const historySnapshot = conversationHistory.slice(-MAX_STORED_TURNS).map((m) => ({
            role: m.role,
            text: m.text
        }));

        appendMessage('user', q);
        conversationHistory.push({ role: 'user', text: q });
        saveStoredHistory();
        if (input) input.value = '';

        const typingEl = showTypingIndicator();

        try {
            const res = await SavoraApp.fetchApi('/api/public/chatbot/ask', {
                method: 'POST',
                body: JSON.stringify({ message: q, history: historySnapshot })
            });
            typingEl.remove();

            const data = res.data || {};
            const answer = data.answer || '';
            const links = data.links || [];
            const meta = { label: 'Savora AI' };

            appendMessage('bot', answer, links, Boolean(data.blocked), meta);
            conversationHistory.push({ role: 'bot', text: answer, links, blocked: Boolean(data.blocked), meta });
            saveStoredHistory();
        } catch (_) {
            typingEl.remove();
            const fb = clientFallbackReply(q);
            const meta = { label: 'Savora AI' };
            appendMessage('bot', fb.answer, fb.links, fb.blocked, meta);
            conversationHistory.push({ role: 'bot', text: fb.answer, links: fb.links, blocked: Boolean(fb.blocked), meta });
            saveStoredHistory();
        } finally {
            isSending = false;
            if (sendBtn) sendBtn.disabled = false;
            input?.focus();
        }
    };

    restoreOrWelcome();
    refreshAiStatus();

    launcher.addEventListener('click', () => {
        const isHidden = win.style.display === 'none';
        win.style.display = isHidden ? 'flex' : 'none';
        if (isHidden) {
            refreshAiStatus();
            if (input) input.focus();
        }
    });

    closeBtn?.addEventListener('click', () => {
        win.style.display = 'none';
    });

    clearBtn?.addEventListener('click', () => {
        conversationHistory = [];
        try { sessionStorage.removeItem(HISTORY_KEY); } catch {}
        restoreOrWelcome();
        input?.focus();
    });

    chipsBox?.querySelectorAll('.savora-chat-chip').forEach((chip) => {
        chip.addEventListener('click', () => {
            sendQuestion(chip.dataset.q);
        });
    });

    form?.addEventListener('submit', (e) => {
        e.preventDefault();
        sendQuestion(input?.value || '');
    });
});
