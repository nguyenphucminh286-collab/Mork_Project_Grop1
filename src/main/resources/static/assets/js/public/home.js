document.addEventListener('DOMContentLoaded', () => {
    const esc = (v) => SavoraApp.escapeHtml(v);
    const safeImg = (u) => esc(SavoraApp.safeMediaUrl(u));
    let activeCategory = 'ALL', searchKeyword = '', activeZone = 'ALL';
    let allTables = [], currentTables = [], currentDishes = [], selectedTableId = null;
    let flashedDishId = null;
    let lastDishStats = new Map();
    let preOrderCart = [];
    let draftPreOrderCart = [];
    let preorderModalCategory = 'ALL';
    let preorderModalSearch = '';
    let walletSignedIn = false;
    let walletBalance = 0;
    let vietQrConfig = {
        bankId: 'MB',
        bankName: 'MB Bank',
        accountNo: '68686888686888',
        accountName: 'NGUYEN THANH LONG'
    };
    let hideLowBalanceAfterBook = false;
    let lastWalletBookingNote = '';
    let currentDepositAmount = 0;
    let activeQrReservationId = null;
    let activeQrDepositMeta = null;
    let lastSeenTableId = null;
    let qrCountdownTimer = null;
    let qrStatusPollTimer = null;
    let qrPollInFlight = false;
    const celebratedReservationIds = new Set();

    const formatCountdown = (sec) => {
        const s = Math.max(0, Math.floor(sec));
        const m = Math.floor(s / 60);
        const r = s % 60;
        return `${String(m).padStart(2, '0')}:${String(r).padStart(2, '0')}`;
    };

    const stopQrCountdown = () => {
        if (qrCountdownTimer) {
            clearInterval(qrCountdownTimer);
            qrCountdownTimer = null;
        }
        if (qrStatusPollTimer) {
            clearInterval(qrStatusPollTimer);
            qrStatusPollTimer = null;
        }
        qrPollInFlight = false;
    };

    const $ = (id) => document.getElementById(id);
    const dateInput = $('pasgo-date'), timeInput = $('pasgo-time');
    const adultsSelect = $('pasgo-adults'), childrenSelect = $('pasgo-children');
    const tableSelect = $('pasgo-table-select'), voucherSelect = $('pasgo-voucher-select');
    const occasionInput = $('pasgo-occasion'), slotWindowLabel = $('slot-window-label');
    const capHintLabel = $('selected-table-cap-hint');

    const getLocalDateStr = (d = new Date()) =>
        `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;

    if (dateInput) {
        dateInput.value = dateInput.min = getLocalDateStr();
    }

    const updateSlotWindowLabel = (t) => {
        if (!slotWindowLabel || !t) return;
        const [hh, mm] = t.split(':').map(Number);
        slotWindowLabel.textContent = `✓ ${t} – ${String((hh + 2) % 24).padStart(2, '0')}:${String(mm).padStart(2, '0')} (120m)`;
    };

    const syncTimeSlots = () => {
        const btns = [...document.querySelectorAll('.timeslot-btn')];
        if (!btns.length || !dateInput) return;

        const today = getLocalDateStr();
        const isToday = (dateInput.value || today) === today;
        const now = new Date();
        const curMins = now.getHours() * 60 + now.getMinutes();
        let activeValid = false;

        btns.forEach((btn) => {
            const [hh, mm] = (btn.dataset.time || '19:00').split(':').map(Number);
            const isPast = isToday && (hh * 60 + mm) <= curMins;
            btn.disabled = isPast;
            btn.classList.toggle('past-slot', isPast);
            if (btn.classList.contains('active')) {
                if (isPast) btn.classList.remove('active');
                else activeValid = true;
            }
        });

        if (!activeValid) {
            const nextBtn = btns.find((b) => !b.disabled);
            if (nextBtn) {
                nextBtn.classList.add('active');
                if (timeInput) timeInput.value = nextBtn.dataset.time;
                updateSlotWindowLabel(nextBtn.dataset.time);
            } else if (isToday) {
                const tmr = new Date();
                tmr.setDate(tmr.getDate() + 1);
                dateInput.value = getLocalDateStr(tmr);
                syncTimeSlots();
            }
        }
    };

    const getBookingHoldMeta = () => {
        const a = parseInt(adultsSelect?.value || '2', 10);
        const c = parseInt(childrenSelect?.value || '0', 10);
        const totalGuests = a + c;
        const sel = allTables.find((t) => t.tableId === selectedTableId);
        const isVip = Boolean(sel && sel.area && sel.area.toUpperCase().includes('VIP'));
        const baseHold = (isVip || totalGuests >= 6) ? 200000 : 0;
        const baseLabel = isVip ? 'VIP Zone Hold' : (totalGuests >= 6 ? 'Party ≥ 6 Guests Hold' : 'Table Hold');
        return { isVip, totalGuests, baseHold, baseLabel };
    };

    const updateDepositEstimate = () => {
        if (lastSeenTableId !== null && selectedTableId !== lastSeenTableId) {
            hideLowBalanceAfterBook = false;
            const inlineBox = $('pasgo-booking-success-inline');
            if (inlineBox) inlineBox.style.display = 'none';
        }
        lastSeenTableId = selectedTableId;
        const { isVip, baseHold } = getBookingHoldMeta();
        const preOrderTotal = preOrderCart.reduce((acc, item) => acc + (Number(item.unitPrice) * Number(item.quantity)), 0);
        const preOrderDeposit = Math.round(preOrderTotal * 0.5);
        const totalDeposit = baseHold + preOrderDeposit;
        currentDepositAmount = totalDeposit;

        const amtEl = $('pasgo-deposit-amount');
        const noteEl = $('pasgo-deposit-note');
        const methodWrap = $('pasgo-deposit-method-wrap');
        const methodEl = $('pasgo-deposit-method');
        const warningEl = $('pasgo-wallet-warning');
        const submitBtn = $('btn-pasgo-submit');
        const method = methodEl ? methodEl.value : 'WALLET';

        if (amtEl) amtEl.textContent = totalDeposit > 0 ? SavoraApp.formatCurrency(totalDeposit) : 'Free (0 VND)';
        if (noteEl) {
            const parts = [];
            if (baseHold > 0) parts.push(`${isVip ? 'VIP Zone' : 'Party ≥ 6 guests'} hold: ${SavoraApp.formatCurrency(baseHold)}`);
            if (preOrderDeposit > 0) parts.push(`50% of pre-order (${SavoraApp.formatCurrency(preOrderTotal)}): ${SavoraApp.formatCurrency(preOrderDeposit)}`);
            noteEl.textContent = parts.length
                ? `${parts.join(' + ')}. Deducted from final bill; 100% refundable to Savora Wallet if cancelled ≥ 2h prior (for PAID deposits).`
                : 'No deposit needed unless VIP table, ≥ 6 guests, or pre-order dishes selected.';
        }
        if (methodWrap) methodWrap.style.display = totalDeposit > 0 ? 'block' : 'none';

        const cardWallet = $('pasgo-method-card-wallet');
        const cardQr = $('pasgo-method-card-qr');
        if (cardWallet) {
            const active = method === 'WALLET';
            cardWallet.style.border = active ? '2px solid #2e7d32' : '1.5px solid #d1d5db';
            cardWallet.style.background = active ? 'rgba(46, 125, 50, 0.08)' : '#ffffff';
        }
        if (cardQr) {
            const active = method === 'BANK_TRANSFER';
            cardQr.style.border = active ? '2px solid #b45309' : '1.5px solid #d1d5db';
            cardQr.style.background = active ? 'rgba(180, 83, 9, 0.08)' : '#ffffff';
        }

        const lowBalance = walletSignedIn && totalDeposit > 0 && method === 'WALLET' && walletBalance < totalDeposit;
        if (warningEl) {
            if (lowBalance && !hideLowBalanceAfterBook) {
                warningEl.innerHTML = `Insufficient Savora Wallet balance (${SavoraApp.formatCurrency(walletBalance)} &lt; ${SavoraApp.formatCurrency(totalDeposit)}). <a href="/customer/wallet" style="color:#b91c1c;font-weight:700;text-decoration:underline;">Top Up Wallet</a> or <button type="button" id="btn-switch-vietqr-inline" style="background:none;border:none;padding:0;color:#b45309;font-weight:800;text-decoration:underline;cursor:pointer;font-size:inherit;">switch to 2. VietQR Code (15m)</button>.`;
                warningEl.style.display = 'block';
                $('btn-switch-vietqr-inline')?.addEventListener('click', () => {
                    if (methodEl) methodEl.value = 'BANK_TRANSFER';
                    resetPostBookingFlag();
                });
            } else {
                warningEl.style.display = 'none';
            }
        }

        if (submitBtn) {
            submitBtn.disabled = Boolean(lowBalance && !hideLowBalanceAfterBook);
            if (totalDeposit > 0) {
                submitBtn.textContent = method === 'WALLET'
                    ? `Pay ${SavoraApp.formatCurrency(totalDeposit)} from Wallet & Confirm`
                    : `Reserve & Generate VietQR (${SavoraApp.formatCurrency(totalDeposit)})`;
            } else {
                submitBtn.textContent = 'Reserve Table Now (Free)';
            }
        }
    };

    const loadWalletStatus = async () => {
        try {
            const res = await SavoraApp.fetchApi('/api/public/pasgo/wallet-status');
            const data = res?.data || {};
            walletSignedIn = Boolean(data.signedIn);
            walletBalance = Number(data.walletBalance || 0);
            if (data.accountNo) {
                vietQrConfig = {
                    bankId: data.bankId || 'MB',
                    bankName: data.bankName || 'MB Bank',
                    accountNo: data.accountNo || '68686888686888',
                    accountName: data.accountName || 'NGUYEN THANH LONG'
                };
            }
        } catch (_) {
            walletSignedIn = false;
            walletBalance = 0;
        }
        const qrBankLabel = $('pasgo-qr-bank-label');
        const qrAcctLabel = $('pasgo-qr-acct-label');
        if (qrBankLabel) qrBankLabel.textContent = `${vietQrConfig.bankName} — ${vietQrConfig.accountName}`;
        if (qrAcctLabel) qrAcctLabel.textContent = vietQrConfig.accountNo;
        const hintEl = $('pasgo-wallet-balance-hint');
        const cardBadgeEl = $('pasgo-wallet-card-badge');
        if (hintEl) {
            if (walletSignedIn) {
                hintEl.textContent = `Wallet balance: ${SavoraApp.formatCurrency(walletBalance)}`;
                hintEl.style.color = '#1b5e20';
            } else {
                hintEl.innerHTML = '<a href="/login" style="color:#c62828;font-weight:700;">Sign in</a> to check Wallet balance';
                hintEl.style.color = '#6b7280';
            }
        }
        if (cardBadgeEl) {
            cardBadgeEl.textContent = walletSignedIn ? SavoraApp.formatCurrency(walletBalance) : 'Sign in';
        }
        updateDepositEstimate();
    };

    const triggerQrDepositSuccess = (matched, refCode, rawAmount) => {
        const resIdNum = Number(matched.reservationId || activeQrReservationId || 0);
        if (resIdNum && celebratedReservationIds.has(resIdNum)) return;
        if (resIdNum) celebratedReservationIds.add(resIdNum);

        activeQrReservationId = null;
        activeQrDepositMeta = null;
        stopQrCountdown();

        const modalEl = $('pasgo-qr-deposit-modal');
        if (modalEl) modalEl.style.display = 'none';
        if ($('pasgo-qr-img-wrap')) $('pasgo-qr-img-wrap').innerHTML = '';

        const paidCode = matched.reservationCode || refCode || '';
        const paidAmt = Number(matched.depositAmount || rawAmount || 0);
        const inlineBox = $('pasgo-booking-success-inline');
        if (inlineBox) {
            inlineBox.textContent = `🎉 VietQR deposit received automatically for ${paidCode}! Reservation is now CONFIRMED.`;
            inlineBox.style.display = 'block';
        }

        if (window.SavoraApp && typeof SavoraApp.showPaymentSuccess === 'function') {
            SavoraApp.showPaymentSuccess({
                badge: 'Auto-Verified • VietQR Booking Deposit',
                title: 'Table Deposit Confirmed!',
                amountText: SavoraApp.formatCurrency(paidAmt),
                subtitle: 'Your VietQR deposit has been received and your table booking is confirmed.',
                rows: [
                    { label: 'Booking Code:', value: paidCode },
                    { label: 'Table / Area:', value: `${matched.tableCode || ''} (${matched.preferredArea || ''})` },
                    { label: 'Date & Time:', value: `${matched.reservationDate || ''} • ${matched.reservationTime || ''}` },
                    { label: 'Status:', value: `${matched.status || 'CONFIRMED'} • ${matched.depositStatus || 'PAID'}`, color: '#1b5e20' }
                ],
                secondaryHref: '/customer/reservations',
                secondaryLabel: 'View Bookings',
                primaryLabel: 'Great • Close'
            });
        }

        SavoraApp.notifyRealtimeSync('reservation-deposit-paid');
        loadWalletStatus();
        loadTables();
    };

    const pollQrDepositStatus = async () => {
        if (!activeQrReservationId || qrPollInFlight) return;
        const modalEl = $('pasgo-qr-deposit-modal');
        if (!modalEl || modalEl.style.display !== 'flex') return;
        qrPollInFlight = true;
        try {
            const res = await SavoraApp.fetchApi(`/api/customer/reservations?_t=${Date.now()}`);
            const matched = (res?.data || []).find((r) => Number(r.reservationId) === Number(activeQrReservationId));
            if (matched && (matched.depositStatus === 'PAID' || matched.status === 'CONFIRMED')) {
                const meta = activeQrDepositMeta || {};
                triggerQrDepositSuccess(matched, meta.refCode, meta.amount);
            }
        } catch (_) {
        } finally {
            qrPollInFlight = false;
        }
    };

    const openQrDepositModal = (t) => {
        stopQrCountdown();
        activeQrReservationId = t.reservationId;
        const refCode = (t.reservationCode || 'SAVORA').trim();
        const rawAmount = Math.max(0, Math.round(Number(t.depositAmount || 0)));
        activeQrDepositMeta = { refCode, amount: rawAmount };
        const qrUrl = `https://img.vietqr.io/image/${encodeURIComponent(vietQrConfig.bankId)}-${encodeURIComponent(vietQrConfig.accountNo)}-qr_only.png?amount=${rawAmount}&addInfo=${encodeURIComponent(refCode)}&accountName=${encodeURIComponent(vietQrConfig.accountName)}`;
        const qrBankLabel = $('pasgo-qr-bank-label');
        const qrAcctLabel = $('pasgo-qr-acct-label');
        if (qrBankLabel) qrBankLabel.textContent = `${vietQrConfig.bankName} — ${vietQrConfig.accountName}`;
        if (qrAcctLabel) qrAcctLabel.textContent = vietQrConfig.accountNo;

        if ($('pasgo-qr-title')) $('pasgo-qr-title').textContent = `Scan VietQR Deposit — ${refCode}`;
        if ($('pasgo-qr-amount')) $('pasgo-qr-amount').textContent = SavoraApp.formatCurrency(rawAmount);
        if ($('pasgo-qr-ref')) $('pasgo-qr-ref').textContent = refCode;
        if ($('pasgo-qr-summary')) {
            const parts = [`Table ${t.tableCode || '-'} • ${t.reservationDate || ''} (${t.reservationTime || t.timeSlot || ''})`];
            if (t.preOrderSummary) parts.push(`Pre-order: ${t.preOrderSummary}`);
            $('pasgo-qr-summary').textContent = parts.join(' | ');
        }
        if ($('pasgo-qr-img-wrap')) {
            $('pasgo-qr-img-wrap').innerHTML = `<img src="${qrUrl}" alt="VietQR Deposit ${esc(refCode)}" style="width:100%;height:100%;object-fit:contain;border-radius:8px;background:#fff;">`;
        }

        const sentBtn = $('btn-pasgo-qr-sent');
        if (sentBtn) {
            sentBtn.disabled = false;
            sentBtn.textContent = "I've Sent Transfer (Notify Admin)";
        }

        const countdownEl = $('pasgo-qr-countdown');
        let remainingSec = Number(t.depositExpiresInSeconds != null ? t.depositExpiresInSeconds : 900);
        const renderTick = () => {
            if (!countdownEl) return;
            if (remainingSec <= 0) {
                countdownEl.textContent = '⏱ QR Expired (15m limit) — reservation auto-cancelling';
                if (sentBtn) sentBtn.disabled = true;
                stopQrCountdown();
                return;
            }
            countdownEl.textContent = `⏱ Expires in ${formatCountdown(remainingSec)} (15m hold)`;
            remainingSec -= 1;
        };
        renderTick();
        qrCountdownTimer = setInterval(renderTick, 1000);

        qrStatusPollTimer = setInterval(() => {
            if (!document.hidden) pollQrDepositStatus();
        }, 1500);

        if ($('pasgo-qr-deposit-modal')) {
            $('pasgo-qr-deposit-modal').style.display = 'flex';
        }
    };

    const resetAfterPreOrderChange = () => {
        hideLowBalanceAfterBook = false;
        const inlineSuccess = $('pasgo-booking-success-inline');
        if (inlineSuccess) inlineSuccess.style.display = 'none';
    };

    const renderPreOrderChips = () => {
        const triggerTitle = $('pasgo-preorder-trigger-title');
        const triggerSub = $('pasgo-preorder-trigger-sub');
        const triggerBadge = $('pasgo-preorder-trigger-badge');
        const totalQty = preOrderCart.reduce((sum, i) => sum + Number(i.quantity || 0), 0);
        const foodTotal = preOrderCart.reduce((sum, i) => sum + Number(i.unitPrice || 0) * Number(i.quantity || 0), 0);
        const dishDeposit = Math.round(foodTotal * 0.5);

        if (preOrderCart.length > 0) {
            if (triggerTitle) triggerTitle.textContent = `Edit Pre-Order Dishes (${totalQty} selected)`;
            if (triggerSub) triggerSub.textContent = `Subtotal: ${SavoraApp.formatCurrency(foodTotal)} (+${SavoraApp.formatCurrency(dishDeposit)} deposit)`;
            if (triggerBadge) triggerBadge.textContent = 'Change Dishes';
        } else {
            if (triggerTitle) triggerTitle.textContent = 'Browse & Select Dishes from Menu';
            if (triggerSub) {
                triggerSub.textContent = currentDishes.length
                    ? `View all ${currentDishes.length} dishes with photos & add to pre-order`
                    : 'View all menu dishes with photos & add to pre-order';
            }
            if (triggerBadge) triggerBadge.textContent = 'Open Menu';
        }

        const box = $('pasgo-preorder-list');
        if (!box) return;
        if (!preOrderCart.length) {
            box.innerHTML = '';
            return;
        }

        box.innerHTML = `
            <div class="pasgo-preorder-header-row">
                <strong>Selected Pre-Order (${totalQty} ${totalQty === 1 ? 'item' : 'items'}):</strong>
                <button type="button" class="pasgo-preorder-clear-btn" id="btn-clear-preorder-list">Clear all</button>
            </div>
            ${preOrderCart.map((item, idx) => `
                <div class="pasgo-chosen-item">
                    <div class="pasgo-chosen-item__info">
                        <img src="${safeImg(item.thumbnailUrl)}" alt="${esc(item.dishName)}" class="pasgo-chosen-item__thumb" loading="lazy">
                        <div class="pasgo-chosen-item__meta">
                            <span class="pasgo-chosen-item__name">${esc(item.dishName)}</span>
                            <span class="pasgo-chosen-item__sub">${SavoraApp.formatCurrency(item.unitPrice)} × ${Number(item.quantity)} = <strong>${SavoraApp.formatCurrency(Number(item.unitPrice) * Number(item.quantity))}</strong></span>
                        </div>
                    </div>
                    <div class="pasgo-chosen-item__ctrl">
                        <button type="button" class="pasgo-chosen-step-btn" data-idx="${idx}" data-delta="-1" aria-label="Decrease quantity">−</button>
                        <span class="pasgo-chosen-qty">${Number(item.quantity)}</span>
                        <button type="button" class="pasgo-chosen-step-btn" data-idx="${idx}" data-delta="1" aria-label="Increase quantity">+</button>
                        <button type="button" class="pasgo-chosen-rm-btn btn-rm-preorder" data-idx="${idx}" aria-label="Remove dish">×</button>
                    </div>
                </div>
            `).join('')}
            <div class="pasgo-preorder-subtotal-row">
                <span>Pre-order Food Subtotal:</span>
                <strong style="color:var(--text-main);">${SavoraApp.formatCurrency(foodTotal)}</strong>
            </div>
        `;

        $('btn-clear-preorder-list')?.addEventListener('click', () => {
            preOrderCart = [];
            resetAfterPreOrderChange();
            renderPreOrderChips();
            updateDepositEstimate();
        });

        box.querySelectorAll('.pasgo-chosen-step-btn').forEach((btn) => {
            btn.onclick = () => {
                const idx = Number(btn.dataset.idx);
                const delta = Number(btn.dataset.delta);
                if (!preOrderCart[idx]) return;
                preOrderCart[idx].quantity += delta;
                if (preOrderCart[idx].quantity <= 0) preOrderCart.splice(idx, 1);
                resetAfterPreOrderChange();
                renderPreOrderChips();
                updateDepositEstimate();
            };
        });

        box.querySelectorAll('.btn-rm-preorder').forEach((btn) => {
            btn.onclick = () => {
                preOrderCart.splice(Number(btn.dataset.idx), 1);
                resetAfterPreOrderChange();
                renderPreOrderChips();
                updateDepositEstimate();
            };
        });
    };

    const updateSummaryBanner = () => {
        const el = $('table-slot-summary');
        if (!el) return;
        const a = parseInt(adultsSelect?.value || '2', 10), c = parseInt(childrenSelect?.value || '0', 10);
        const sel = allTables.find((t) => t.tableId === selectedTableId);
        el.innerHTML = `Availability for <strong>${dateInput?.value}</strong> at <strong>${timeInput?.value}</strong> • Party of <strong>${a + c}</strong> (${a} Adults, ${c} Children)` +
            (sel ? ` • Selected: <strong>${sel.tableCode} (Max ${sel.capacity} seats)</strong>` : '');
        updateDepositEstimate();
    };

    const getMaxPartyCapacity = () => {
        const tableCaps = allTables.map((t) => Number(t.capacity || 0));
        return Math.max(16, ...tableCaps);
    };

    const syncChildren = (maxCap, adults) => {
        if (!childrenSelect) return;
        const maxChild = Math.max(0, maxCap - adults);
        const curChild = Math.min(parseInt(childrenSelect.value || '0', 10), maxChild);
        childrenSelect.innerHTML = Array.from({ length: maxChild + 1 }, (_, c) =>
            `<option value="${c}" ${c === curChild ? 'selected' : ''}>${c === 1 ? '1 Child' : `${c} Children`}</option>`
        ).join('');
        updateSummaryBanner();
    };

    const syncGuestCapacity = () => {
        const sel = allTables.find((t) => t.tableId === selectedTableId);
        const maxSiteCap = getMaxPartyCapacity();
        if (capHintLabel) {
            capHintLabel.textContent = sel ? `Max ${sel.capacity} seats` : 'No fitting table';
        }
        if (!adultsSelect) return;

        const curAdults = Math.min(Math.max(1, parseInt(adultsSelect.value || '2', 10)), maxSiteCap);
        adultsSelect.innerHTML = Array.from({ length: maxSiteCap }, (_, i) => {
            const a = i + 1;
            return `<option value="${a}" ${a === curAdults ? 'selected' : ''}>${a === 1 ? '1 Adult' : `${a} Adults`}</option>`;
        }).join('');
        syncChildren(maxSiteCap, curAdults);
    };

    const renderTables = () => {
        currentTables = activeZone === 'ALL' ? allTables : allTables.filter((t) => t.area === activeZone);
        const bookable = currentTables.filter((t) => t.bookableForSlot);
        if (!bookable.some((t) => t.tableId === selectedTableId)) {
            selectedTableId = bookable[0]?.tableId || null;
        }

        if (tableSelect) {
            tableSelect.innerHTML = bookable.length
                ? bookable.map((t) => `<option value="${t.tableId}" ${t.tableId === selectedTableId ? 'selected' : ''}>${t.tableCode} — ${t.tableName} (Max ${t.capacity} seats)</option>`).join('')
                : `<option value="">No available tables for this slot</option>`;
        }

        syncGuestCapacity();

        const grid = $('table-grid');
        if (!grid) return;
        grid.innerHTML = currentTables.map((t) => {
            const sel = t.bookableForSlot && t.tableId === selectedTableId;
            return `
                <div class="table-card ${t.bookableForSlot ? `bookable ${sel ? 'selected-table' : ''}` : 'unbookable'}" data-id="${Number(t.tableId)}">
                    <div>
                        <div class="table-card__top">
                            <span class="table-card__code">${esc(t.tableCode)}</span>
                            <span class="table-status-badge badge-status-${esc(t.operationalStatus)}">${esc(t.operationalStatus)}</span>
                        </div>
                        <h4 class="table-card__name" style="margin-top:8px;">${esc(t.tableName)}</h4>
                        <div class="table-card__meta" style="margin-top:4px;">
                            <span>📍 ${esc(t.area)}</span><span>👥 Max ${Number(t.capacity)} Seats</span>
                        </div>
                        ${t.bookableForSlot
                            ? `<p style="font-size:0.78rem;color:var(--text-muted);margin-top:6px;">${esc(t.note || 'Ready for reservation')}</p>`
                            : `<p class="table-card__reason" style="margin-top:6px;">⚠ ${esc(t.unavailableReason || 'Unavailable')}</p>`}
                    </div>
                    <div style="margin-top:8px;">
                        <button type="button" class="btn ${t.bookableForSlot ? (sel ? 'btn-primary' : 'btn-outline') : ''}"
                            ${t.bookableForSlot ? '' : 'disabled'} style="width:100%;padding:7px 12px;font-size:0.8rem;">
                            ${t.bookableForSlot ? (sel ? '✓ Selected for Booking' : 'Select This Table') : 'Not Eligible'}
                        </button>
                    </div>
                </div>`;
        }).join('');

        grid.querySelectorAll('.table-card.bookable').forEach((card) => {
            card.onclick = () => {
                selectedTableId = parseInt(card.dataset.id, 10);
                if (tableSelect) tableSelect.value = String(selectedTableId);
                syncGuestCapacity();
                renderTables();
            };
        });
    };

    const renderZones = () => {
        const box = document.querySelector('.zone-filter-pills');
        if (!box) return;
        const areas = [...new Set(allTables.map((t) => t.area).filter(Boolean))];
        if (activeZone !== 'ALL' && !areas.includes(activeZone)) activeZone = 'ALL';

        box.innerHTML = [
            `<button type="button" class="zone-pill ${activeZone === 'ALL' ? 'active' : ''}" data-area="ALL">All Zones (${allTables.length})</button>`,
            ...areas.map((a) => `<button type="button" class="zone-pill ${activeZone === a ? 'active' : ''}" data-area="${esc(a)}">${esc(a)}</button>`)
        ].join('');

        box.querySelectorAll('.zone-pill').forEach((pill) => {
            pill.onclick = () => {
                activeZone = pill.dataset.area || 'ALL';
                renderZones();
                renderTables();
            };
        });
    };

    let loadTablesSeq = 0;

    const loadTables = async () => {
        const seq = ++loadTablesSeq;
        const q = `/api/public/pasgo/tables?date=${encodeURIComponent(dateInput?.value || getLocalDateStr())}&time=${encodeURIComponent(timeInput?.value || '19:00')}&adults=${adultsSelect?.value || 2}&children=${childrenSelect?.value || 0}&area=ALL`;
        const res = await SavoraApp.fetchApi(q);
        if (seq !== loadTablesSeq) return;
        allTables = res.data || [];
        renderZones();
        renderTables();
    };

    const renderMenu = () => {
        const grid = $('menu-grid');
        if (!grid) return;
        const list = currentDishes.filter((d) =>
            (activeCategory === 'ALL' || d.categoryName === activeCategory) &&
            (!searchKeyword || `${d.dishName} ${d.description || ''}`.toLowerCase().includes(searchKeyword))
        );
        grid.innerHTML = list.length ? list.map((d) => `
            <article class="menu-card">
                <div class="menu-card__media">
                    <img src="${safeImg(d.thumbnailUrl)}" alt="${esc(d.dishName)}" class="menu-card__img" loading="lazy">
                    ${d.isSignature ? '<span class="menu-card__badge">★ SIGNATURE</span>' : ''}
                </div>
                <div class="menu-card__body">
                    <span class="menu-card__cat">${esc(d.categoryName)}</span>
                    <h3 class="menu-card__title">${esc(d.dishName)}</h3>
                    ${SavoraApp.renderDishRatingBadge(d, Number(d.dishId) === flashedDishId)}
                    <p class="menu-card__desc">${esc(d.description || '')}</p>
                    <div class="menu-card__footer">
                        <div>
                            <span class="menu-card__price">${SavoraApp.formatCurrency(d.discountPrice || d.price)}</span>
                            ${d.discountPrice ? `<span class="menu-card__old-price">${SavoraApp.formatCurrency(d.price)}</span>` : ''}
                        </div>
                    </div>
                </div>
            </article>`).join('') : `<p style="color:var(--text-muted);grid-column:1/-1;text-align:center;padding:24px 0;">No dishes found.</p>`;

        grid.querySelectorAll('[data-dish-reviews]').forEach((btn) => {
            btn.onclick = () => SavoraApp.openDishReviewModal(Number(btn.dataset.dishReviews));
        });
    };

    const loadOverallRating = async () => {
        const tag = $('home-overall-rating-tag');
        if (!tag) return;
        try {
            const res = await SavoraApp.fetchApi('/api/public/pasgo/menu/rating-summary');
            const d = res.data || {};
            const avg = Number(d.averageRating || 0);
            const cnt = Number(d.reviewCount || 0);
            tag.textContent = `★ ${avg.toFixed(1)} / 5.0 (${cnt} Verified ${cnt === 1 ? 'Review' : 'Reviews'})`;
        } catch (_) {
        }
    };

    const loadMenu = async () => {
        const res = await SavoraApp.fetchApi('/api/public/pasgo/menu');
        const nextDishes = res.data || [];
        flashedDishId = null;
        if (lastDishStats.size > 0) {
            for (const d of nextDishes) {
                const prev = lastDishStats.get(d.dishId);
                if (prev && (prev.avg !== Number(d.averageRating || 0) || prev.cnt !== Number(d.reviewCount || 0))) {
                    flashedDishId = Number(d.dishId);
                    break;
                }
            }
        }
        lastDishStats = new Map(nextDishes.map((d) => [d.dishId, {
            avg: Number(d.averageRating || 0),
            cnt: Number(d.reviewCount || 0)
        }]));
        currentDishes = nextDishes;
        const box = document.querySelector('.category-tabs');
        if (box && currentDishes.length) {
            const cats = [...new Set(currentDishes.map((d) => d.categoryName).filter(Boolean))];
            if (activeCategory !== 'ALL' && !cats.includes(activeCategory)) {
                activeCategory = 'ALL';
            }
            box.innerHTML = [`<button type="button" class="category-tab ${activeCategory === 'ALL' ? 'active' : ''}" data-category="ALL">All</button>`,
                ...cats.map((c) => `<button type="button" class="category-tab ${activeCategory === c ? 'active' : ''}" data-category="${esc(c)}">${esc(c)}</button>`)].join('');
            box.querySelectorAll('.category-tab').forEach((tab) => {
                tab.onclick = () => {
                    box.querySelectorAll('.category-tab').forEach((t) => t.classList.remove('active'));
                    tab.classList.add('active');
                    activeCategory = tab.dataset.category || 'ALL';
                    renderMenu();
                };
            });
        }
        renderMenu();
        if (flashedDishId != null) {
            setTimeout(() => { flashedDishId = null; }, 1000);
        }
        const preSel = $('pasgo-preorder-dish');
        if (preSel) {
            preSel.innerHTML = currentDishes.length
                ? currentDishes.map((d) => `<option value="${Number(d.dishId)}">${esc(d.dishName)} (${SavoraApp.formatCurrency(d.discountPrice || d.price)})</option>`).join('')
                : '<option value="">No dishes available</option>';
        }
        renderPreOrderChips();
    };

    const updatePreorderModalFooter = () => {
        const totalQty = draftPreOrderCart.reduce((s, i) => s + Number(i.quantity || 0), 0);
        const foodTotal = draftPreOrderCart.reduce((s, i) => s + Number(i.unitPrice || 0) * Number(i.quantity || 0), 0);
        const dishDeposit = Math.round(foodTotal * 0.5);
        if ($('preorder-modal-count')) $('preorder-modal-count').textContent = `${totalQty} ${totalQty === 1 ? 'dish' : 'dishes'}`;
        if ($('preorder-modal-food')) $('preorder-modal-food').textContent = SavoraApp.formatCurrency(foodTotal);
        if ($('preorder-modal-deposit')) $('preorder-modal-deposit').textContent = `+${SavoraApp.formatCurrency(dishDeposit)}`;
        const resetBtn = $('btn-preorder-modal-reset');
        if (resetBtn) resetBtn.style.display = totalQty > 0 ? 'inline-block' : 'none';
    };

    const renderPreorderModalGrid = () => {
        const tabsEl = $('preorder-modal-category-tabs');
        if (tabsEl) {
            const cats = ['ALL', ...new Set(currentDishes.map((d) => d.categoryName).filter(Boolean))];
            if (preorderModalCategory !== 'ALL' && !cats.includes(preorderModalCategory)) {
                preorderModalCategory = 'ALL';
            }
            tabsEl.innerHTML = cats.map((cat) => `
                <button type="button" class="category-tab ${preorderModalCategory === cat ? 'active' : ''}" data-preorder-cat="${esc(cat)}">
                    ${cat === 'ALL' ? `All Dishes (${currentDishes.length})` : esc(cat)}
                </button>
            `).join('');
            tabsEl.querySelectorAll('[data-preorder-cat]').forEach((btn) => {
                btn.onclick = () => {
                    preorderModalCategory = btn.dataset.preorderCat || 'ALL';
                    renderPreorderModalGrid();
                };
            });
        }

        const grid = $('preorder-modal-grid');
        if (!grid) return;

        const kw = preorderModalSearch.trim().toLowerCase();
        const filtered = currentDishes.filter((d) =>
            (preorderModalCategory === 'ALL' || d.categoryName === preorderModalCategory) &&
            (!kw || `${d.dishName} ${d.description || ''} ${d.categoryName || ''}`.toLowerCase().includes(kw))
        );

        if (!filtered.length) {
            grid.innerHTML = `<p style="grid-column:1 / -1;text-align:center;color:var(--text-muted);font-size:0.85rem;padding:36px 0;">No dishes match "${esc(preorderModalSearch)}".</p>`;
            updatePreorderModalFooter();
            return;
        }

        grid.innerHTML = filtered.map((d) => {
            const unitPrice = Number(d.discountPrice || d.price || 0);
            const found = draftPreOrderCart.find((i) => Number(i.dishId) === Number(d.dishId));
            const qty = found ? Number(found.quantity || 0) : 0;
            const avg = Number(d.averageRating || 0);
            const cnt = Number(d.reviewCount || 0);
            const prep = Number(d.prepTime || 15);

            return `
                <article class="preorder-dish-card ${qty > 0 ? 'is-selected' : ''}">
                    <div class="preorder-dish-card__media">
                        <img src="${safeImg(d.thumbnailUrl)}" alt="${esc(d.dishName)}" loading="lazy">
                        ${d.isSignature ? '<span class="menu-card__badge">★ SIGNATURE</span>' : ''}
                        <span class="preorder-dish-card__prep">~${prep}m</span>
                    </div>
                    <div class="preorder-dish-card__body">
                        <div class="preorder-dish-card__top">
                            <span class="preorder-dish-card__cat">${esc(d.categoryName || 'Menu')}</span>
                            <span class="preorder-dish-card__rate">★ ${avg.toFixed(1)} (${cnt})</span>
                        </div>
                        <h4 class="preorder-dish-card__title">${esc(d.dishName)}</h4>
                        <p class="preorder-dish-card__desc">${esc(d.description || '')}</p>
                        <div class="preorder-dish-card__footer">
                            <div>
                                <span class="preorder-dish-card__price">${SavoraApp.formatCurrency(unitPrice)}</span>
                                ${d.discountPrice ? `<span class="preorder-dish-card__old">${SavoraApp.formatCurrency(d.price)}</span>` : ''}
                            </div>
                            ${qty === 0 ? `
                                <button type="button" class="preorder-btn-add" data-preorder-add="${Number(d.dishId)}">+ Add</button>
                            ` : `
                                <div class="preorder-qty-stepper">
                                    <button type="button" class="preorder-qty-btn" data-preorder-step="-1" data-id="${Number(d.dishId)}" aria-label="Decrease quantity">−</button>
                                    <span class="preorder-qty-val">${qty}</span>
                                    <button type="button" class="preorder-qty-btn is-plus" data-preorder-step="1" data-id="${Number(d.dishId)}" aria-label="Increase quantity">+</button>
                                </div>
                            `}
                        </div>
                    </div>
                </article>
            `;
        }).join('');

        grid.querySelectorAll('[data-preorder-add]').forEach((btn) => {
            btn.onclick = () => {
                const dishId = Number(btn.dataset.preorderAdd);
                const dish = currentDishes.find((x) => Number(x.dishId) === dishId);
                if (!dish) return;
                draftPreOrderCart.push({
                    dishId,
                    dishName: dish.dishName,
                    unitPrice: Number(dish.discountPrice || dish.price || 0),
                    quantity: 1,
                    thumbnailUrl: dish.thumbnailUrl
                });
                renderPreorderModalGrid();
            };
        });

        grid.querySelectorAll('[data-preorder-step]').forEach((btn) => {
            btn.onclick = () => {
                const dishId = Number(btn.dataset.id);
                const delta = Number(btn.dataset.preorderStep);
                const idx = draftPreOrderCart.findIndex((x) => Number(x.dishId) === dishId);
                if (idx < 0) return;
                draftPreOrderCart[idx].quantity += delta;
                if (draftPreOrderCart[idx].quantity <= 0) draftPreOrderCart.splice(idx, 1);
                renderPreorderModalGrid();
            };
        });

        updatePreorderModalFooter();
    };

    const openPreorderMenuModal = async () => {
        if (!currentDishes.length) {
            await loadMenu();
        }
        draftPreOrderCart = preOrderCart.map((i) => ({ ...i }));
        preorderModalCategory = 'ALL';
        preorderModalSearch = '';
        if ($('preorder-modal-search')) $('preorder-modal-search').value = '';
        renderPreorderModalGrid();
        if ($('pasgo-preorder-menu-modal')) $('pasgo-preorder-menu-modal').style.display = 'flex';
    };

    const closePreorderMenuModal = () => {
        if ($('pasgo-preorder-menu-modal')) $('pasgo-preorder-menu-modal').style.display = 'none';
    };

    const openPreorderConfirmModal = () => {
        const { baseHold, baseLabel } = getBookingHoldMeta();
        const foodTotal = draftPreOrderCart.reduce((s, i) => s + Number(i.unitPrice || 0) * Number(i.quantity || 0), 0);
        const dishDeposit = Math.round(foodTotal * 0.5);
        const totalDeposit = baseHold + dishDeposit;

        const itemsEl = $('preorder-confirm-items');
        if (itemsEl) {
            itemsEl.innerHTML = draftPreOrderCart.length ? draftPreOrderCart.map((it) => `
                <div class="preorder-confirm-item-row">
                    <div class="pasgo-chosen-item__info">
                        <img src="${safeImg(it.thumbnailUrl)}" alt="${esc(it.dishName)}" class="pasgo-chosen-item__thumb" loading="lazy">
                        <div class="pasgo-chosen-item__meta">
                            <span class="pasgo-chosen-item__name">${esc(it.dishName)}</span>
                            <span class="pasgo-chosen-item__sub">${SavoraApp.formatCurrency(it.unitPrice)} × ${Number(it.quantity)}</span>
                        </div>
                    </div>
                    <strong>${SavoraApp.formatCurrency(Number(it.unitPrice) * Number(it.quantity))}</strong>
                </div>
            `).join('') : `
                <div style="padding:12px;border-radius:10px;border:1px dashed var(--border-color);text-align:center;color:var(--text-muted);">
                    No pre-order dishes selected. Click agree to apply without pre-order items.
                </div>
            `;
        }

        if ($('preorder-confirm-food')) $('preorder-confirm-food').textContent = SavoraApp.formatCurrency(foodTotal);
        if ($('preorder-confirm-dish-dep')) $('preorder-confirm-dish-dep').textContent = `+${SavoraApp.formatCurrency(dishDeposit)}`;
        if ($('preorder-confirm-base-row')) $('preorder-confirm-base-row').style.display = baseHold > 0 ? 'flex' : 'none';
        if ($('preorder-confirm-base-label')) $('preorder-confirm-base-label').textContent = `${baseLabel}:`;
        if ($('preorder-confirm-base-dep')) $('preorder-confirm-base-dep').textContent = SavoraApp.formatCurrency(baseHold);
        if ($('preorder-confirm-total-dep')) {
            $('preorder-confirm-total-dep').textContent = totalDeposit > 0 ? SavoraApp.formatCurrency(totalDeposit) : 'Free (0 VND)';
        }

        if ($('pasgo-preorder-confirm-modal')) $('pasgo-preorder-confirm-modal').style.display = 'flex';
    };

    const closePreorderConfirmModal = () => {
        if ($('pasgo-preorder-confirm-modal')) $('pasgo-preorder-confirm-modal').style.display = 'none';
    };

    $('btn-open-preorder-menu')?.addEventListener('click', openPreorderMenuModal);
    $('btn-preorder-menu-close')?.addEventListener('click', closePreorderMenuModal);
    $('btn-preorder-modal-cancel')?.addEventListener('click', closePreorderMenuModal);
    $('pasgo-preorder-menu-modal')?.addEventListener('click', (e) => {
        if (e.target === $('pasgo-preorder-menu-modal')) closePreorderMenuModal();
    });
    $('btn-preorder-modal-reset')?.addEventListener('click', () => {
        draftPreOrderCart = [];
        renderPreorderModalGrid();
    });
    $('preorder-modal-search')?.addEventListener('input', (e) => {
        preorderModalSearch = e.target.value || '';
        renderPreorderModalGrid();
    });
    $('btn-preorder-modal-confirm')?.addEventListener('click', openPreorderConfirmModal);

    $('btn-preorder-confirm-back')?.addEventListener('click', closePreorderConfirmModal);
    $('pasgo-preorder-confirm-modal')?.addEventListener('click', (e) => {
        if (e.target === $('pasgo-preorder-confirm-modal')) closePreorderConfirmModal();
    });
    $('btn-preorder-confirm-agree')?.addEventListener('click', () => {
        preOrderCart = draftPreOrderCart.map((i) => ({ ...i }));
        closePreorderConfirmModal();
        closePreorderMenuModal();
        resetAfterPreOrderChange();
        renderPreOrderChips();
        updateDepositEstimate();
    });

    document.addEventListener('keydown', (e) => {
        if (e.key !== 'Escape') return;
        const confirmModal = $('pasgo-preorder-confirm-modal');
        const menuModal = $('pasgo-preorder-menu-modal');
        if (confirmModal && confirmModal.style.display === 'flex') {
            closePreorderConfirmModal();
        } else if (menuModal && menuModal.style.display === 'flex') {
            closePreorderMenuModal();
        }
    });

    const loadVouchers = async () => {
        const res = await SavoraApp.fetchApi('/api/public/pasgo/vouchers');
        const vouchers = res.data || [];
        const box = $('pasgo-deals-container');
        if (box) {
            if (vouchers.length) {
                box.innerHTML = vouchers.map((v, i) => {
                    const rules = [];
                    if (v.minOrderValue && Number(v.minOrderValue) > 0) rules.push(`Min bill ${SavoraApp.formatCurrency(v.minOrderValue)}`);
                    if (v.maxDiscountAmount && Number(v.maxDiscountAmount) > 0) rules.push(`Max off ${SavoraApp.formatCurrency(v.maxDiscountAmount)}`);
                    const ruleTxt = rules.length ? rules.join(' • ') : '';
                    return `
                <div class="pasgo-deal-item ${i === 0 ? 'selected' : ''}" data-voucher-id="${Number(v.voucherId)}" data-voucher-code="${esc(v.voucherCode)}">
                    <div>
                        <span class="pasgo-deal-badge">SAVE ${Number(v.discountPercent)}%</span>
                        <div class="pasgo-deal-title">Code: ${esc(v.voucherCode)} — ${Number(v.discountPercent)}% OFF</div>
                        <div class="pasgo-deal-desc">${esc(v.description || '')}${ruleTxt ? ` <strong style="color:var(--primary-color);">(${esc(ruleTxt)})</strong>` : ''}</div>
                    </div>
                    <button type="button" class="btn ${i === 0 ? 'btn-primary' : 'btn-outline'} btn-select-deal"
                            data-voucher-id="${Number(v.voucherId)}" data-voucher-code="${esc(v.voucherCode)}"
                            style="padding:8px 16px;font-size:0.82rem;white-space:nowrap;">
                        ${i === 0 ? '✓ Selected' : 'Apply Deal'}
                    </button>
                </div>`;
                }).join('');
            } else {
                box.innerHTML = '<div style="padding:14px;font-size:0.84rem;color:var(--text-muted);">No promotional deals are currently active.</div>';
            }
        }
        if (voucherSelect) {
            voucherSelect.innerHTML = (vouchers.length
                ? vouchers.map((v, i) => {
                    const minHint = v.minOrderValue && Number(v.minOrderValue) > 0
                        ? ` • Min ${SavoraApp.formatCurrency(v.minOrderValue)}`
                        : '';
                    return `<option value="${Number(v.voucherId)}" ${i === 0 ? 'selected' : ''}>${esc(v.voucherCode)} (-${Number(v.discountPercent)}%${esc(minHint)})</option>`;
                }).join('')
                : '') + `<option value="" ${vouchers.length ? '' : 'selected'}>No offer</option>`;
        }
        const syncDealCards = (voucherIdStr) => {
            document.querySelectorAll('.pasgo-deal-item').forEach((el) => {
                const matched = Boolean(voucherIdStr) && String(el.dataset.voucherId) === String(voucherIdStr);
                el.classList.toggle('selected', matched);
            });
            document.querySelectorAll('.btn-select-deal').forEach((b) => {
                const matched = Boolean(voucherIdStr) && String(b.dataset.voucherId) === String(voucherIdStr);
                b.className = matched ? 'btn btn-primary btn-select-deal' : 'btn btn-outline btn-select-deal';
                b.textContent = matched ? '✓ Selected' : 'Apply Deal';
            });
        };

        document.querySelectorAll('.btn-select-deal').forEach((btn) => {
            btn.onclick = () => {
                if (voucherSelect) voucherSelect.value = btn.dataset.voucherId;
                syncDealCards(btn.dataset.voucherId);
            };
        });

        if (voucherSelect) {
            voucherSelect.onchange = () => syncDealCards(voucherSelect.value);
        }
    };

    // Event bindings
    document.querySelectorAll('.timeslot-btn').forEach((btn) => {
        btn.onclick = () => {
            if (btn.disabled) return;
            document.querySelectorAll('.timeslot-btn').forEach((b) => b.classList.remove('active'));
            btn.classList.add('active');
            if (timeInput) timeInput.value = btn.dataset.time;
            updateSlotWindowLabel(btn.dataset.time);
            loadTables();
        };
    });

    document.querySelectorAll('.occasion-pill').forEach((pill) => {
        pill.onclick = () => {
            document.querySelectorAll('.occasion-pill').forEach((p) => p.classList.remove('active'));
            pill.classList.add('active');
            if (occasionInput) occasionInput.value = pill.dataset.occasion;
        };
    });

    dateInput?.addEventListener('change', () => { syncTimeSlots(); loadTables(); });
    adultsSelect?.addEventListener('change', () => {
        syncChildren(getMaxPartyCapacity(), parseInt(adultsSelect.value || '1', 10));
        loadTables().catch((err) => showToast(err.message, true));
    });
    childrenSelect?.addEventListener('change', () => {
        updateSummaryBanner();
        loadTables().catch((err) => showToast(err.message, true));
    });
    tableSelect?.addEventListener('change', () => {
        selectedTableId = parseInt(tableSelect.value, 10) || null;
        syncGuestCapacity();
        renderTables();
    });
    $('menu-search-input')?.addEventListener('input', (e) => {
        searchKeyword = e.target.value.trim().toLowerCase();
        renderMenu();
    });

    $('pasgo-booking-form')?.addEventListener('submit', async (e) => {
        e.preventDefault();
        const alertBox = $('pasgo-form-alert'), submitBtn = $('btn-pasgo-submit');
        if (alertBox) alertBox.style.display = 'none';

        const payload = {
            adultCount: parseInt(adultsSelect.value, 10),
            childCount: parseInt(childrenSelect.value, 10),
            reservationDate: dateInput.value,
            reservationTime: timeInput.value,
            preferredArea: activeZone === 'ALL' ? null : activeZone,
            tableId: parseInt(tableSelect.value, 10),
            voucherId: voucherSelect.value ? parseInt(voucherSelect.value, 10) : null,
            occasion: occasionInput.value,
            customerName: $('pasgo-name').value.trim(),
            customerPhone: $('pasgo-phone').value.trim(),
            customerEmail: $('pasgo-email').value.trim(),
            specialRequest: $('pasgo-note').value.trim(),
            depositPaymentMethod: $('pasgo-deposit-method') ? $('pasgo-deposit-method').value : 'WALLET',
            preOrderItems: preOrderCart.map((i) => ({ dishId: i.dishId, quantity: i.quantity }))
        };

        hideLowBalanceAfterBook = false;
        const inlineSuccessBox = $('pasgo-booking-success-inline');
        if (inlineSuccessBox) inlineSuccessBox.style.display = 'none';
        if (payload.depositPaymentMethod === 'WALLET' && walletSignedIn && currentDepositAmount > 0 && walletBalance < currentDepositAmount) {
            updateDepositEstimate();
            return;
        }
        const prevWalletBalance = walletBalance;

        submitBtn.disabled = true;
        try {
            const res = await SavoraApp.fetchApi('/api/customer/reservations', {
                method: 'POST',
                body: JSON.stringify(payload)
            });
            const t = res.data;
            if (t.depositStatus === 'FAILED') {
                if (alertBox) {
                    alertBox.textContent = t.depositPolicyNote || 'Deposit payment failed. Reservation was not confirmed.';
                    alertBox.style.display = 'block';
                }
                return;
            }
            if (t.depositStatus === 'PENDING') {
                preOrderCart = [];
                renderPreOrderChips();
                updateDepositEstimate();
                openQrDepositModal(t);
                await loadTables();
                return;
            }
            const depositHtml = Number(t.depositAmount || 0) > 0
                ? `<div class="pasgo-ticket-row"><span>Deposit Paid (${esc(t.depositPaymentMethod || 'WALLET')}):</span><strong style="color:#2e7d32;">${SavoraApp.formatCurrency(t.depositAmount)} (${esc(t.depositStatus)})</strong></div>`
                : `<div class="pasgo-ticket-row"><span>Deposit:</span><strong>Free (No deposit)</strong></div>`;
            const preOrderHtml = t.preOrderSummary
                ? `<div class="pasgo-ticket-row"><span>Pre-Ordered Dishes:</span><strong>${esc(t.preOrderSummary)} (${SavoraApp.formatCurrency(t.preOrderTotal)})</strong></div>`
                : '';

            $('pasgo-modal-details').innerHTML = `
                <div class="pasgo-ticket-row"><span>Booking Code:</span><strong style="color:#d32f2f;">${esc(t.reservationCode)}</strong></div>
                <div class="pasgo-ticket-row"><span>Guest:</span><strong>${esc(t.customerName)} (${esc(t.customerPhone)})</strong></div>
                <div class="pasgo-ticket-row"><span>Date &amp; Slot:</span><strong>${esc(t.reservationDate)} | ${esc(t.reservationTime)} – ${esc(t.endTime)}</strong></div>
                <div class="pasgo-ticket-row"><span>Party Size:</span><strong>${Number(t.guestCount)} Guests (${Number(t.adultCount)} Adults, ${Number(t.childCount)} Children)</strong></div>
                <div class="pasgo-ticket-row"><span>Table:</span><strong>${esc(t.tableCode)} — ${esc(t.tableName)}</strong></div>
                <div class="pasgo-ticket-row"><span>Offer:</span><strong style="color:#2e7d32;">${t.voucherCode ? `${esc(t.voucherCode)} (-${Number(t.discountPercent)}%)` : 'Standard'}</strong></div>
                ${Number(t.eventDiscountPercent || 0) > 0 ? `<div class="pasgo-ticket-row"><span>Event Discount:</span><strong style="color:#059669;">${esc(t.eventDiscountLabel || t.occasion)} (Applied at checkout)</strong></div>` : ''}
                ${depositHtml}
                ${preOrderHtml}
                <div style="display:flex;gap:12px;margin-top:20px;">
                    <a href="/customer/reservations" class="btn btn-primary" style="flex:1;text-align:center;">View My Bookings</a>
                    <button type="button" class="btn btn-outline" id="btn-close-pasgo-modal" style="flex:1;">Done</button>
                </div>`;
            const isWalletPaid = t.depositPaymentMethod === 'WALLET' && t.depositStatus === 'PAID' && Number(t.depositAmount || 0) > 0;
            if (isWalletPaid) {
                hideLowBalanceAfterBook = true;
                await loadWalletStatus();
                lastWalletBookingNote = `Wallet payment successful! Deducted ${SavoraApp.formatCurrency(t.depositAmount)} for ${t.reservationCode}. Remaining balance: ${SavoraApp.formatCurrency(walletBalance)}.`;
                if ($('pasgo-modal-title')) $('pasgo-modal-title').textContent = 'Wallet Payment & Reservation Confirmed!';
                if ($('pasgo-modal-subtitle')) $('pasgo-modal-subtitle').textContent = 'Your deposit was paid from Savora Wallet and your reservation is confirmed.';
                const detailsEl = $('pasgo-modal-details');
                if (detailsEl) {
                    detailsEl.insertAdjacentHTML(
                        'beforeend',
                        `<div class="pasgo-ticket-row"><span>Wallet Balance (Before → After):</span><strong style="color:#1b5e20;">${SavoraApp.formatCurrency(prevWalletBalance)} → ${SavoraApp.formatCurrency(walletBalance)}</strong></div>`
                    );
                }
                if (inlineSuccessBox) {
                    inlineSuccessBox.textContent = lastWalletBookingNote;
                    inlineSuccessBox.style.display = 'block';
                }
            } else {
                if ($('pasgo-modal-title')) $('pasgo-modal-title').textContent = 'Reservation Confirmed!';
                if ($('pasgo-modal-subtitle')) $('pasgo-modal-subtitle').textContent = 'Present your booking code to the receptionist upon arrival.';
                if (inlineSuccessBox) {
                    inlineSuccessBox.textContent = `Reservation ${t.reservationCode} confirmed.`;
                    inlineSuccessBox.style.display = 'block';
                }
            }
            preOrderCart = [];
            renderPreOrderChips();
            updateDepositEstimate();
            $('pasgo-success-modal').style.display = 'flex';
            $('btn-close-pasgo-modal').onclick = () => { $('pasgo-success-modal').style.display = 'none'; };
            await loadTables();
        } catch (err) {
            if (err.message && err.message.toLowerCase().includes('please sign in')) {
                const promptModal = $('signin-prompt-modal');
                if (promptModal) promptModal.style.display = 'flex';
            } else if (alertBox) {
                alertBox.textContent = err.message;
                alertBox.style.display = 'block';
            }
        } finally {
            submitBtn.disabled = false;
        }
    });

    $('btn-signin-yes')?.addEventListener('click', () => {
        window.location.href = '/login';
    });
    $('btn-signin-cancel')?.addEventListener('click', () => {
        const promptModal = $('signin-prompt-modal');
        if (promptModal) promptModal.style.display = 'none';
    });

    // Floating Back-to-Top Arrow Button with 60fps Butter-Smooth Easing & Progress Ring
    const backToTopBtn = $('btn-back-to-top');
    const progressCircle = $('btt-progress-circle');
    const CIRCUMFERENCE = 2 * Math.PI * 24; // r = 24 => ~150.8

    if (backToTopBtn) {
        const updateBackToTopState = () => {
            const scrollTop = window.scrollY || document.documentElement.scrollTop;
            const docHeight = Math.max(1, document.documentElement.scrollHeight - window.innerHeight);
            const progress = Math.min(1, Math.max(0, scrollTop / docHeight));

            if (progressCircle) {
                progressCircle.style.strokeDashoffset = String(CIRCUMFERENCE * (1 - progress));
            }

            if (scrollTop > 220) {
                backToTopBtn.classList.add('visible');
            } else {
                backToTopBtn.classList.remove('visible');
            }
        };

        window.addEventListener('scroll', updateBackToTopState, { passive: true });
        updateBackToTopState();

        // Custom requestAnimationFrame smooth glide (easeInOutCubic / easeOutQuart)
        let scrollAnimId = null;
        const smoothGlideToTop = () => {
            if (scrollAnimId) cancelAnimationFrame(scrollAnimId);
            const startY = window.scrollY || document.documentElement.scrollTop;
            if (startY <= 0) return;

            backToTopBtn.classList.remove('launching');
            void backToTopBtn.offsetWidth; // trigger reflow for animation restart
            backToTopBtn.classList.add('launching');

            // Dynamic duration between 520ms and 780ms based on scroll distance
            const duration = Math.min(780, Math.max(520, startY * 0.32));
            const startTime = performance.now();

            // Buttery easeOutQuart curve: fast initial lift, silky deceleration at the top
            const easeOutQuart = (t) => 1 - Math.pow(1 - t, 4);

            const step = (now) => {
                const elapsed = now - startTime;
                const t = Math.min(1, elapsed / duration);
                const eased = easeOutQuart(t);
                window.scrollTo(0, Math.round(startY * (1 - eased)));

                if (t < 1) {
                    scrollAnimId = requestAnimationFrame(step);
                } else {
                    scrollAnimId = null;
                    setTimeout(() => backToTopBtn.classList.remove('launching'), 150);
                }
            };

            scrollAnimId = requestAnimationFrame(step);
        };

        // Cancel auto-scroll if user manually scrolls with mouse wheel or touch during glide
        const cancelGlideOnUserInput = () => {
            if (scrollAnimId) {
                cancelAnimationFrame(scrollAnimId);
                scrollAnimId = null;
            }
        };
        window.addEventListener('wheel', cancelGlideOnUserInput, { passive: true });
        window.addEventListener('touchstart', cancelGlideOnUserInput, { passive: true });

        backToTopBtn.addEventListener('click', smoothGlideToTop);
    }

    syncTimeSlots();
    setInterval(syncTimeSlots, 30000);
    loadWalletStatus();

    const resetPostBookingFlag = () => {
        if (hideLowBalanceAfterBook) {
            hideLowBalanceAfterBook = false;
            const inlineBox = $('pasgo-booking-success-inline');
            if (inlineBox) inlineBox.style.display = 'none';
        }
        updateDepositEstimate();
    };
    adultsSelect?.addEventListener('change', resetPostBookingFlag);
    childrenSelect?.addEventListener('change', resetPostBookingFlag);
    $('pasgo-deposit-method')?.addEventListener('change', resetPostBookingFlag);
    $('pasgo-method-card-wallet')?.addEventListener('click', () => {
        if ($('pasgo-deposit-method')) $('pasgo-deposit-method').value = 'WALLET';
        resetPostBookingFlag();
    });
    $('pasgo-method-card-qr')?.addEventListener('click', () => {
        if ($('pasgo-deposit-method')) $('pasgo-deposit-method').value = 'BANK_TRANSFER';
        resetPostBookingFlag();
    });

    $('btn-pasgo-qr-sent')?.addEventListener('click', async () => {
        if (!activeQrReservationId) return;
        const btn = $('btn-pasgo-qr-sent');
        if (btn) btn.disabled = true;
        try {
            const res = await SavoraApp.fetchApi(`/api/customer/reservations/${activeQrReservationId}/confirm-qr`, {
                method: 'POST',
                body: JSON.stringify({})
            });
            const t = res?.data || {};
            stopQrCountdown();
            if ($('pasgo-qr-deposit-modal')) $('pasgo-qr-deposit-modal').style.display = 'none';
            const inlineBox = $('pasgo-booking-success-inline');
            if (inlineBox) {
                inlineBox.textContent = `Transfer notification recorded for ${t.reservationCode || 'your reservation'}. Admin is verifying your VietQR deposit (15m hold).`;
                inlineBox.style.display = 'block';
            }
            await loadTables();
        } catch (err) {
            if (btn) btn.disabled = false;
            if (alertBox) {
                alertBox.textContent = err.message || 'Failed to record transfer confirmation.';
                alertBox.style.display = 'block';
            }
        }
    });

    $('btn-pasgo-qr-later')?.addEventListener('click', () => {
        activeQrReservationId = null;
        activeQrDepositMeta = null;
        stopQrCountdown();
        if ($('pasgo-qr-deposit-modal')) $('pasgo-qr-deposit-modal').style.display = 'none';
        const inlineBox = $('pasgo-booking-success-inline');
        if (inlineBox) {
            inlineBox.innerHTML = 'Reservation created with <strong>PENDING</strong> deposit (15m hold). Visit <a href="/customer/reservations" style="color:#1b5e20;font-weight:700;text-decoration:underline;">My Reservations</a> to reopen the QR code.';
            inlineBox.style.display = 'block';
        }
    });

    document.addEventListener('visibilitychange', () => {
        if (!document.hidden && activeQrReservationId) pollQrDepositStatus();
    });
    window.addEventListener('focus', () => {
        if (activeQrReservationId) pollQrDepositStatus();
    });

    Promise.allSettled([loadVouchers(), loadTables(), loadMenu(), loadOverallRating()]).then(() => {
        if (window.location.hash && typeof SavoraApp?.scrollToHomeHash === 'function') {
            SavoraApp.scrollToHomeHash(window.location.hash, false);
        }
    });
    if (typeof SavoraApp?.onRealtimeSync === 'function') {
        let syncHomeTimer = null;
        SavoraApp.onRealtimeSync(() => {
            clearTimeout(syncHomeTimer);
            syncHomeTimer = setTimeout(() => {
                loadMenu();
                loadOverallRating();
                loadWalletStatus();
                loadTables();
            }, 120);
        });
    }
});
