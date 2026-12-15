/**
 * SAVORA — Waiter Floor & Table Order Workspace
 * 100% English UI, SVG iconography, Interactive KPI Filters,
 * Segmented Inspector Tabs, Serve All Ready & Sticky Checkout
 */
document.addEventListener('DOMContentLoaded', () => {
    const $ = (id) => document.getElementById(id);
    let allTables = [];
    let allDishes = [];
    let activeZone = 'ALL';
    let activeStatus = 'ALL';
    let readyOnlyFilter = false;
    let selectedTableCode = null;
    let currentSession = null;

    // Inspector UI state preserved across 3s auto-sync refreshes
    let activeInspTab = 'bookings'; // 'bookings' | 'orders' | 'add'
    let activeDishCategory = 'ALL';
    const quickQtyMap = new Map();
    const QR_STORAGE_KEY = 'savora_waiter_qr_cache_v1';
    const generatedQrCache = new Map(); // orderCode -> { amount, url }
    try {
        const saved = JSON.parse(sessionStorage.getItem(QR_STORAGE_KEY) || '{}');
        Object.entries(saved).forEach(([k, v]) => {
            if (v && typeof v.amount === 'number' && typeof v.url === 'string') {
                generatedQrCache.set(k, v);
            }
        });
    } catch (_) {}
    const persistQrCache = () => {
        try {
            sessionStorage.setItem(QR_STORAGE_KEY, JSON.stringify(Object.fromEntries(generatedQrCache)));
        } catch (_) {}
    };
    let currentBillTableCode = '';
    let currentBillOrderCode = '';
    let currentBillAmount = 0;
    let qrGenerated = false;
    let pendingVietQrUrl = '';
    let billQrExpiresAt = 0;
    let billQrTimer = null;
    let billFastPollTimer = null;
    let floorPollInFlight = false;
    const celebratedOrderCodes = new Set();

    const formatBillCountdown = (sec) => {
        const s = Math.max(0, Math.floor(sec));
        const m = Math.floor(s / 60);
        const r = s % 60;
        return `${String(m).padStart(2, '0')}:${String(r).padStart(2, '0')}`;
    };

    const stopBillQrTimer = () => {
        if (billQrTimer) {
            clearInterval(billQrTimer);
            billQrTimer = null;
        }
    };

    const stopBillFastPoll = () => {
        if (billFastPollTimer) {
            clearInterval(billFastPollTimer);
            billFastPollTimer = null;
        }
    };

    const startBillQrTimer = (onExpired) => {
        stopBillQrTimer();
        const timerEl = $('bill-vietqr-timer');
        const tick = () => {
            if (!qrGenerated || billQrExpiresAt <= 0) {
                stopBillQrTimer();
                return;
            }
            const remSec = Math.ceil((billQrExpiresAt - Date.now()) / 1000);
            if (remSec <= 0) {
                qrGenerated = false;
                billQrExpiresAt = 0;
                if (currentBillOrderCode) {
                    generatedQrCache.delete(currentBillOrderCode);
                    persistQrCache();
                }
                if (timerEl) {
                    timerEl.textContent = '⏱ QR Expired (15m limit) — Click Generate QR Code again';
                }
                stopBillQrTimer();
                if (typeof onExpired === 'function') onExpired();
                return;
            }
            if (timerEl) {
                timerEl.textContent = `⏱ QR expires in ${formatBillCountdown(remSec)} (15m limit)`;
            }
        };
        tick();
        billQrTimer = setInterval(tick, 1000);
    };
    let currentModalHasUnserved = false;
    let confirmModalAction = null;

    const W_SVG = {
        pin: '<svg class="w-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M20 10c0 6-8 12-8 12s-8-6-8-12a8 8 0 0 1 16 0Z"/><circle cx="12" cy="10" r="3"/></svg>',
        users: '<svg class="w-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><path d="M22 21v-2a4 4 0 0 0-3-3.87"/><path d="M16 3.13a4 4 0 0 1 0 7.75"/></svg>',
        calendar: '<svg class="w-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="3" y="4" width="18" height="18" rx="2"/><path d="M16 2v4"/><path d="M8 2v4"/><path d="M3 10h18"/></svg>',
        receipt: '<svg class="w-svg" viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4 2v20l2-1 2 1 2-1 2 1 2-1 2 1 2-1 2 1V2l-2 1-2-1-2 1-2-1-2 1-2-1-2 1Z"/><path d="M16 8h-6a2 2 0 1 0 0 4h4a2 2 0 1 1 0 4H8"/><path d="M12 17.5v-11"/></svg>',
        bell: '<svg class="w-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9"/><path d="M10.3 21a1.94 1.94 0 0 0 3.4 0"/></svg>',
        clock: '<svg class="w-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="10"/><polyline points="12 6 12 12 16 14"/></svg>',
        sparkles: '<svg class="w-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m12 3-1.912 5.813a2 2 0 0 1-1.275 1.275L3 12l5.813 1.912a2 2 0 0 1 1.275 1.275L12 21l1.912-5.813a2 2 0 0 1 1.275-1.275L21 12l-5.813-1.912a2 2 0 0 1-1.275-1.275L12 3Z"/></svg>',
        ticket: '<svg class="w-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M2 9a3 3 0 0 1 0 6v2a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2v-2a3 3 0 0 1 0-6V7a2 2 0 0 0-2-2H4a2 2 0 0 0-2 2Z"/></svg>',
        note: '<svg class="w-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/><line x1="16" y1="13" x2="8" y2="13"/><line x1="16" y1="17" x2="8" y2="17"/></svg>',
        trash: '<svg class="w-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3 6h18"/><path d="M19 6v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6"/><path d="M8 6V4c0-1 1-2 2-2h4c1 0 2 1 2 2v2"/></svg>',
        check: '<svg class="w-svg" viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M22 11.08V12a10 10 0 1 1-5.93-9.14"/><polyline points="22 4 12 14.01 9 11.01"/></svg>',
        xCircle: '<svg class="w-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="10"/><line x1="15" y1="9" x2="9" y2="15"/><line x1="9" y1="9" x2="15" y2="15"/></svg>',
        seat: '<svg class="w-svg" viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><line x1="19" y1="8" x2="19" y2="14"/><line x1="22" y1="11" x2="16" y2="11"/></svg>',
        broom: '<svg class="w-svg" viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m13 11 9-9"/><path d="M14.6 12.6c.8.8.9 2.1.2 3L10 22l-8-8 6.4-4.8c.9-.7 2.2-.6 3 .2Z"/></svg>'
    };

    const escapeHtml = (value) => String(value ?? '')
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#39;');

    const showToast = (msg) => {
        const toast = $('home-toast');
        if (!toast) return;
        toast.textContent = msg;
        toast.style.display = 'block';
        clearTimeout(window.__waiterToastTimer);
        window.__waiterToastTimer = setTimeout(() => { toast.style.display = 'none'; }, 3200);
    };

    const showAlert = (msg) => {
        const box = $('waiter-alert');
        if (!box) return;
        if (!msg) {
            box.style.display = 'none';
            return;
        }
        box.textContent = msg;
        box.style.display = 'block';
    };

    const openConfirmModal = (title, desc, confirmLabel, onConfirm) => {
        const modal = $('waiter-confirm-modal');
        if (!modal) {
            if (onConfirm) onConfirm();
            return;
        }
        if ($('waiter-confirm-title')) $('waiter-confirm-title').textContent = title || 'Confirm Action';
        if ($('waiter-confirm-desc')) $('waiter-confirm-desc').textContent = desc || '';
        if ($('btn-waiter-confirm-ok')) $('btn-waiter-confirm-ok').textContent = confirmLabel || 'Confirm';
        confirmModalAction = onConfirm;
        modal.style.display = 'flex';
    };

    $('btn-waiter-confirm-cancel')?.addEventListener('click', () => {
        if ($('waiter-confirm-modal')) $('waiter-confirm-modal').style.display = 'none';
        confirmModalAction = null;
    });

    $('btn-waiter-confirm-ok')?.addEventListener('click', async () => {
        const fn = confirmModalAction;
        confirmModalAction = null;
        if ($('waiter-confirm-modal')) $('waiter-confirm-modal').style.display = 'none';
        if (fn) await fn();
    });

    const invokeTableStatusAction = async (tableCode, action, reservationId = null, successToast = null) => {
        showAlert(null);
        const res = await SavoraApp.fetchApi(`/api/staff/tables/${encodeURIComponent(tableCode)}/status`, {
            method: 'POST',
            body: JSON.stringify({
                action,
                reservationId
            })
        });
        currentSession = res.data;
        if (successToast) showToast(successToast);
        await loadFloorTables(false);
        return res.data;
    };

    const switchInspectorTab = (tabName) => {
        activeInspTab = tabName;
        ['orders', 'add', 'bookings'].forEach((name) => {
            const pane = $(`insp-pane-${name}`);
            if (pane) pane.hidden = name !== activeInspTab;
        });
        document.querySelectorAll('.waiter-insp-tab').forEach((btn) => {
            const match = btn.dataset.inspTab === activeInspTab;
            btn.classList.toggle('active', match);
            btn.setAttribute('aria-selected', String(match));
        });
    };

    const renderDishCategories = () => {
        const box = $('waiter-dish-cats');
        if (!box) return;
        const cats = [...new Set(allDishes.map((d) => d.categoryName).filter(Boolean))];
        if (activeDishCategory !== 'ALL' && !cats.includes(activeDishCategory)) {
            activeDishCategory = 'ALL';
        }
        box.innerHTML = [
            `<button type="button" class="waiter-cat-pill ${activeDishCategory === 'ALL' ? 'active' : ''}" data-cat="ALL">All</button>`,
            ...cats.map((c) => `
                <button type="button" class="waiter-cat-pill ${activeDishCategory === c ? 'active' : ''}" data-cat="${escapeHtml(c)}">
                    ${escapeHtml(c)}
                </button>`)
        ].join('');

        box.querySelectorAll('.waiter-cat-pill').forEach((pill) => {
            pill.onclick = () => {
                activeDishCategory = pill.dataset.cat || 'ALL';
                renderDishCategories();
                renderQuickMenu();
            };
        });
    };

    const renderQuickMenu = () => {
        const listEl = $('waiter-quick-menu');
        if (!listEl) return;

        const q = ($('waiter-dish-search')?.value || '').trim().toLowerCase();
        const filtered = allDishes.filter((d) => {
            const matchCat = activeDishCategory === 'ALL' || d.categoryName === activeDishCategory;
            const matchQ = !q || [d.dishName, d.categoryName].filter(Boolean).join(' ').toLowerCase().includes(q);
            return matchCat && matchQ;
        });

        if (!filtered.length) {
            listEl.innerHTML = '<div style="text-align:center;padding:20px;font-size:0.8rem;color:var(--text-muted);">No menu dishes match your search.</div>';
            return;
        }

        listEl.innerHTML = filtered.map((d) => {
            const price = d.discountPrice || d.price;
            const qty = quickQtyMap.get(d.dishId) || 1;
            const isSoldOut = d.status === 'OUT_OF_STOCK';
            return `
                <div class="waiter-quick-dish-row ${isSoldOut ? 'is-sold-out' : ''}">
                    <div class="waiter-quick-dish-info">
                        <div class="waiter-quick-dish-name">
                            ${escapeHtml(d.dishName)}
                            ${isSoldOut ? '<span class="waiter-soldout-tag">SOLD OUT</span>' : ''}
                        </div>
                        <div class="waiter-quick-dish-meta">
                            ${escapeHtml(d.categoryName || 'Menu')} • <strong>${SavoraApp.formatCurrency(price)}</strong>
                        </div>
                    </div>
                    <div class="waiter-quick-dish-actions">
                        <div class="waiter-qty-stepper">
                            <button type="button" class="waiter-qty-step-btn" data-step="-1" data-id="${d.dishId}" aria-label="Decrease quantity" ${isSoldOut ? 'disabled' : ''}>−</button>
                            <span class="waiter-qty-val">${qty}</span>
                            <button type="button" class="waiter-qty-step-btn" data-step="1" data-id="${d.dishId}" aria-label="Increase quantity" ${isSoldOut ? 'disabled' : ''}>+</button>
                        </div>
                        <button type="button" class="btn-quick-add-dish" data-id="${d.dishId}" data-sold-out="${isSoldOut}" ${isSoldOut ? 'disabled' : ''}>${isSoldOut ? 'Sold Out' : 'Add'}</button>
                    </div>
                </div>
            `;
        }).join('');

        listEl.querySelectorAll('.waiter-qty-step-btn').forEach((btn) => {
            btn.onclick = () => {
                if (btn.disabled) return;
                const id = Number(btn.dataset.id);
                const delta = Number(btn.dataset.step);
                const nextQty = Math.max(1, Math.min(20, (quickQtyMap.get(id) || 1) + delta));
                quickQtyMap.set(id, nextQty);
                renderQuickMenu();
            };
        });

        listEl.querySelectorAll('.btn-quick-add-dish').forEach((btn) => {
            btn.onclick = async () => {
                if (btn.dataset.soldOut === 'true' || btn.disabled) return;
                if (!selectedTableCode) {
                    showAlert('Please select a dining table first.');
                    return;
                }
                const dishId = Number(btn.dataset.id);
                const quantity = quickQtyMap.get(dishId) || 1;
                const note = $('waiter-dish-note')?.value.trim() || null;

                btn.disabled = true;
                btn.textContent = 'Adding...';
                showAlert(null);
                try {
                    const res = await SavoraApp.fetchApi('/api/staff/tables/order', {
                        method: 'POST',
                        body: JSON.stringify({
                            tableCode: selectedTableCode,
                            items: [{ dishId, quantity, note }]
                        })
                    });
                    currentSession = res.data;
                    quickQtyMap.set(dishId, 1);
                    if ($('waiter-dish-note')) $('waiter-dish-note').value = '';
                    showToast(`Added dish to Table ${selectedTableCode}!`);
                    switchInspectorTab('orders');
                    await loadFloorTables(false);
                } catch (err) {
                    showAlert(err.message);
                } finally {
                    btn.disabled = false;
                    btn.textContent = 'Add';
                }
            };
        });
    };

    const loadMenuDishes = async () => {
        try {
            const res = await SavoraApp.fetchApi(`/api/public/pasgo/menu?includeSoldOut=true&_t=${Date.now()}`);
            allDishes = res.data || [];
            renderDishCategories();
            renderQuickMenu();
        } catch (_) {}
    };

    const pickDefaultTabForTable = (sessionData) => {
        if (!sessionData) return 'bookings';
        if (sessionData.placedItems && sessionData.placedItems.length > 0) return 'orders';
        return 'bookings';
    };

    const showVietQrBillCelebration = (paidCode, paidTable, paidAmt, isAuto = true) => {
        const msg = isAuto
            ? `🎉 VietQR payment received automatically for ${paidCode}! Table ${paidTable} is now CLEANING.`
            : `🎉 VietQR payment confirmed for ${paidCode}! Table ${paidTable} moved to CLEANING.`;
        showToast(msg);
        if (window.SavoraApp && typeof SavoraApp.showPaymentSuccess === 'function') {
            SavoraApp.showPaymentSuccess({
                badge: isAuto ? 'Auto-Verified • VietQR Bill Settlement' : 'Confirmed • VietQR Bill Settlement',
                title: 'Bill Payment Successful!',
                amountText: SavoraApp.formatCurrency(paidAmt || 0),
                subtitle: isAuto
                    ? `VietQR bank transfer received automatically for table ${paidTable}.`
                    : `VietQR invoice for table ${paidTable} has been confirmed as paid.`,
                rows: [
                    { label: 'Order Code:', value: paidCode || '—' },
                    { label: 'Table:', value: paidTable || '—' },
                    { label: 'Table Status:', value: 'CLEANING', color: '#1b5e20' }
                ],
                primaryLabel: 'Great • Close'
            });
        }
    };

    const startBillFastPoll = () => {
        stopBillFastPoll();
        billFastPollTimer = setInterval(() => {
            const modalEl = $('waiter-bill-modal');
            if (!modalEl || modalEl.style.display !== 'flex' || !currentBillOrderCode) {
                stopBillFastPoll();
                return;
            }
            if (!document.hidden) {
                loadFloorTables(false, true);
            }
        }, 1500);
    };

    const loadFloorTables = async (chooseSmartTab = false, silent = false) => {
        if (silent && floorPollInFlight) return;
        floorPollInFlight = true;
        try {
            const res = await SavoraApp.fetchApi(`/api/staff/tables?_t=${Date.now()}`);
            allTables = res.data || [];
            updateKpisAndFilterUi();
            renderZonePills();
            renderTableGrid();

            const billModal = $('waiter-bill-modal');
            if (billModal && billModal.style.display === 'flex' && currentBillTableCode && currentBillOrderCode) {
                const activeBillTbl = allTables.find((t) => t.tableCode === currentBillTableCode);
                if (activeBillTbl && activeBillTbl.orderCode !== currentBillOrderCode) {
                    const paidCode = currentBillOrderCode;
                    const paidTable = currentBillTableCode;
                    const paidAmt = currentBillAmount;
                    currentBillOrderCode = null;
                    currentBillTableCode = '';
                    qrGenerated = false;
                    stopBillQrTimer();
                    stopBillFastPoll();
                    generatedQrCache.delete(paidCode);
                    persistQrCache();
                    const qrImg = $('bill-vietqr-img');
                    if (qrImg) qrImg.removeAttribute('src');
                    if ($('bill-vietqr-box')) $('bill-vietqr-box').style.display = 'none';
                    billModal.style.display = 'none';
                    if (!celebratedOrderCodes.has(paidCode)) {
                        celebratedOrderCodes.add(paidCode);
                        showVietQrBillCelebration(paidCode, paidTable, paidAmt, true);
                    }
                    SavoraApp.notifyRealtimeSync('table-bill-paid');
                }
            }

            if (!selectedTableCode && allTables.length) {
                const firstActive = allTables.find((t) => (t.readyItemsCount || 0) > 0)
                    || allTables.find((t) => t.status === 'OCCUPIED' || t.status === 'RESERVED');
                selectedTableCode = (firstActive || allTables[0]).tableCode;
                chooseSmartTab = true;
            }
            if (selectedTableCode) {
                await loadSelectedTableSession(selectedTableCode, chooseSmartTab);
            }
        } catch (err) {
            if (!silent) showAlert(err.message);
        } finally {
            floorPollInFlight = false;
        }
    };

    const updateKpisAndFilterUi = () => {
        const countBy = (st) => allTables.filter((t) => t.status === st).length;
        const readyDishesTotal = allTables.reduce((sum, t) => sum + (t.readyItemsCount || 0), 0);
        const readyTablesTotal = allTables.filter((t) => (t.readyItemsCount || 0) > 0).length;

        if ($('kpi-available')) $('kpi-available').textContent = String(countBy('AVAILABLE'));
        if ($('kpi-reserved')) $('kpi-reserved').textContent = String(countBy('RESERVED'));
        if ($('kpi-occupied')) $('kpi-occupied').textContent = String(countBy('OCCUPIED'));
        if ($('kpi-cleaning')) $('kpi-cleaning').textContent = String(countBy('CLEANING'));
        if ($('kpi-ready-dishes')) $('kpi-ready-dishes').textContent = String(readyDishesTotal);
        if ($('waiter-ready-tables-cnt')) $('waiter-ready-tables-cnt').textContent = String(readyTablesTotal);

        const readyBtn = $('btn-waiter-ready-filter');
        if (readyBtn) {
            readyBtn.classList.toggle('active', readyOnlyFilter);
            readyBtn.setAttribute('aria-pressed', String(readyOnlyFilter));
        }

        document.querySelectorAll('.waiter-kpi').forEach((card) => {
            const st = card.dataset.kpiStatus;
            const active = st === 'READY_ONLY'
                ? readyOnlyFilter
                : (!readyOnlyFilter && activeStatus === st);
            card.classList.toggle('active', active);
            card.setAttribute('aria-pressed', String(active));
        });
    };

    const renderZonePills = () => {
        const box = $('waiter-zone-pills');
        if (!box) return;
        const zones = [...new Set(allTables.map((t) => t.area).filter(Boolean))];
        if (activeZone !== 'ALL' && !zones.includes(activeZone)) activeZone = 'ALL';

        box.innerHTML = [
            `<button type="button" class="zone-pill ${activeZone === 'ALL' ? 'active' : ''}" data-zone="ALL">All Zones (${allTables.length})</button>`,
            ...zones.map((z) => `<button type="button" class="zone-pill ${activeZone === z ? 'active' : ''}" data-zone="${escapeHtml(z)}">${escapeHtml(z)}</button>`)
        ].join('');

        box.querySelectorAll('.zone-pill').forEach((pill) => {
            pill.onclick = () => {
                activeZone = pill.dataset.zone || 'ALL';
                renderZonePills();
                renderTableGrid();
            };
        });
    };

    const getTodayIsoDate = () => {
        const now = new Date();
        const yyyy = now.getFullYear();
        const mm = String(now.getMonth() + 1).padStart(2, '0');
        const dd = String(now.getDate()).padStart(2, '0');
        return `${yyyy}-${mm}-${dd}`;
    };

    const filterUpcomingBookings = (list) => {
        if (!Array.isArray(list)) return [];
        const todayIso = getTodayIsoDate();
        return list.filter((r) => !r.reservationDate || r.reservationDate >= todayIso);
    };

    const renderTableGrid = () => {
        const grid = $('waiter-table-grid');
        if (!grid) return;

        const filtered = allTables.filter((t) =>
            (activeZone === 'ALL' || t.area === activeZone) &&
            (activeStatus === 'ALL' || t.status === activeStatus) &&
            (!readyOnlyFilter || (t.readyItemsCount || 0) > 0)
        );

        if (!filtered.length) {
            grid.innerHTML = '<div style="grid-column:1 / -1;text-align:center;padding:36px 14px;color:var(--text-muted);font-size:0.84rem;">No dining tables match the current filter.</div>';
            return;
        }

        grid.innerHTML = filtered.map((t) => {
            const isSel = t.tableCode === selectedTableCode;
            const servingTagHtml = t.servingMode === 'WALK_IN'
                ? `<div class="w-serving-tag w-serving-tag--walkin">${W_SVG.users}<span>SERVING: WALK-IN GUEST</span></div>`
                : (t.servingMode === 'BOOKING'
                    ? `<div class="w-serving-tag w-serving-tag--booking">${W_SVG.calendar}<span>SERVING: ${escapeHtml(t.reservationCode)} • ${escapeHtml(t.reservedCustomerName)}</span></div>`
                    : '');

            const previewBooking = t.servingMode === 'BOOKING' && t.reservationCode
                ? {
                    code: t.reservationCode,
                    slot: t.reservedTimeSlot,
                    name: t.reservedCustomerName,
                    label: 'Active Booking'
                }
                : (t.nextBookingCode
                    ? {
                        code: t.nextBookingCode,
                        slot: t.nextBookingTimeSlot,
                        name: t.nextBookingCustomerName,
                        label: 'Next Booking'
                    }
                    : null);

            return `
                <div class="w-table-card st-${escapeHtml(t.status)} ${isSel ? 'active-table' : ''}" data-code="${escapeHtml(t.tableCode)}">
                    <div>
                        <div class="table-card__top">
                            <span class="table-card__code">${escapeHtml(t.tableCode)}</span>
                            <span class="table-status-badge badge-status-${escapeHtml(t.status)}">${escapeHtml(t.status)}</span>
                        </div>
                        <h4 class="table-card__name" style="margin-top: 8px;">${escapeHtml(t.tableName)}</h4>
                        <div class="table-card__meta" style="margin-top: 4px;">
                            <span class="w-card-meta-inline">${W_SVG.pin}<span>${escapeHtml(t.area)}</span></span>
                            <span class="w-card-meta-inline">${W_SVG.users}<span>${Number(t.capacity)} Seats</span></span>
                        </div>

                        ${servingTagHtml}

                        ${previewBooking ? `
                            <div class="w-res-box" style="margin-top: 8px;">
                                <div class="w-card-meta-inline" style="font-weight:700;">
                                    ${W_SVG.calendar}
                                    <span>${escapeHtml(previewBooking.label)}: ${escapeHtml(previewBooking.code)} (${escapeHtml(previewBooking.slot)})</span>
                                </div>
                                <div style="margin-top:2px;">${escapeHtml(previewBooking.name)}</div>
                            </div>` : ''}

                        ${t.orderCode ? `
                            <div class="w-order-box" style="margin-top: 8px;">
                                <div style="display:flex;justify-content:space-between;font-weight:700;">
                                    <span class="w-card-meta-inline">${W_SVG.receipt}<span>${escapeHtml(t.orderCode)}</span></span>
                                    <span style="color:var(--primary-color);">${SavoraApp.formatCurrency(t.totalAmount)}</span>
                                </div>
                                <div style="font-size:0.72rem;color:var(--text-muted);margin-top:3px;">
                                    ${t.pendingItemsCount} Pending • ${t.cookingItemsCount} Cooking • ${t.servedItemsCount} Served
                                </div>
                                ${t.readyItemsCount > 0 ? `<span class="w-ready-alert">${W_SVG.bell}<span>${t.readyItemsCount} READY TO SERVE</span></span>` : ''}
                            </div>` : ''}
                    </div>
                </div>`;
        }).join('');

        grid.querySelectorAll('.w-table-card').forEach((card) => {
            card.onclick = () => {
                const clickedCode = card.dataset.code;
                const changedTable = clickedCode !== selectedTableCode;
                selectedTableCode = clickedCode;
                renderTableGrid();
                loadSelectedTableSession(selectedTableCode, changedTable);
            };
        });
    };

    const loadSelectedTableSession = async (tableCode, chooseSmartTab = false) => {
        showAlert(null);
        try {
            const res = await SavoraApp.fetchApi(`/api/staff/tables/${encodeURIComponent(tableCode)}/session`);
            currentSession = res.data;
            if (chooseSmartTab) {
                switchInspectorTab(pickDefaultTabForTable(currentSession));
            }
            renderInspector();
        } catch (err) {
            showAlert(err.message);
        }
    };

    const renderInspector = () => {
        if (!currentSession) return;
        const s = currentSession;
        if ($('insp-table-title')) $('insp-table-title').textContent = `${s.tableCode} — ${s.tableName}`;
        if ($('insp-table-meta')) {
            $('insp-table-meta').innerHTML = `
                <span class="w-card-meta-inline">${W_SVG.pin}<span>${escapeHtml(s.area)}</span></span>
                <span class="w-card-meta-inline">${W_SVG.users}<span>Max ${Number(s.capacity)} Seats</span></span>
            `;
        }

        const badge = $('insp-table-status');
        if (badge) {
            badge.className = `table-status-badge badge-status-${s.tableStatus}`;
            badge.textContent = s.tableStatus;
        }

        const items = s.placedItems || [];

        // Explicit Currently Serving Status Strip
        const servingBanner = $('insp-serving-banner');
        if (servingBanner) {
            if (s.servingMode === 'WALK_IN') {
                servingBanner.className = 'waiter-serving-banner is-walkin';
                servingBanner.innerHTML = `
                    <div class="waiter-serving-banner__title">Currently Serving: Walk-in Guest</div>
                    <div class="waiter-serving-banner__sub">${escapeHtml(s.walkInStatusReason || 'No booking voucher attached • Scheduled reservations remain untouched.')}</div>
                `;
            } else if (s.servingMode === 'BOOKING') {
                servingBanner.className = 'waiter-serving-banner is-booking';
                const voucherTag = s.reservedVoucherCode ? ` • Voucher: ${escapeHtml(s.reservedVoucherCode)} (-${Number(s.reservedDiscountPercent)}%)` : '';
                servingBanner.innerHTML = `
                    <div class="waiter-serving-banner__title">Currently Serving: Booking ${escapeHtml(s.reservationCode)}</div>
                    <div class="waiter-serving-banner__sub">Guest: <strong>${escapeHtml(s.reservedCustomerName)}</strong> (${escapeHtml(s.reservedTimeSlot)})${voucherTag}</div>
                `;
            } else {
                servingBanner.className = 'waiter-serving-banner is-idle';
                servingBanner.innerHTML = `
                    <div class="waiter-serving-banner__title">Currently Serving: Not Seated Yet</div>
                    <div class="waiter-serving-banner__sub">Select <strong>Walk-in Guest</strong> or a specific <strong>Booking</strong> in the Guests tab below.</div>
                `;
            }
        }

        // Operational Table Status Buttons (Cleaning / Cancel Empty Seating / Table QR)
        const actionBox = $('insp-status-actions');
        if (actionBox) {
            let btns = '';
            if (s.tableStatus === 'OCCUPIED' && items.length === 0) {
                btns += `<button type="button" class="btn-insp-status btn-table-action" data-action="CANCEL_SEATING">${W_SVG.xCircle}<span>Cancel Seating</span></button>`;
                btns += `<button type="button" class="btn-insp-status btn-table-action" data-action="CLOSE_TO_CLEANING">${W_SVG.broom}<span>Set Cleaning</span></button>`;
            }
            if (s.tableStatus === 'CLEANING') {
                btns += `<button type="button" class="btn-insp-status btn-insp-status--success btn-table-action" data-action="SET_AVAILABLE">${W_SVG.check}<span>Complete Cleaning (Set Available)</span></button>`;
            }
            if (s.qrToken) {
                const qrHref = `/qr/table/${encodeURIComponent(s.tableCode)}?token=${encodeURIComponent(s.qrToken)}`;
                btns += `<a href="${qrHref}" target="_blank" rel="noopener" class="btn-insp-status" style="text-decoration:none;"><span>📱 Open Table QR</span></a>`;
            }
            actionBox.innerHTML = btns;
            actionBox.querySelectorAll('.btn-table-action').forEach((b) => {
                b.onclick = async () => {
                    const act = b.dataset.action;
                    b.disabled = true;
                    try {
                        await invokeTableStatusAction(s.tableCode, act, null, `Updated Table ${s.tableCode} status!`);
                    } catch (err) {
                        showAlert(err.message);
                    } finally {
                        b.disabled = false;
                    }
                };
            });
        }

        // Tab: Guests (Walk-in >=60m Rule + Today's Bookings Selector)
        const bookings = filterUpcomingBookings(s.tableReservations);
        if ($('insp-booking-count')) $('insp-booking-count').textContent = String(bookings.length);

        const walkinBox = $('insp-walkin-box');
        if (walkinBox) {
            const isWalkInActive = s.servingMode === 'WALK_IN';
            const chipCls = isWalkInActive ? 'is-active' : (s.walkInAllowed ? 'is-ok' : 'is-locked');
            let chipText = 'Ready';
            if (isWalkInActive) {
                chipText = 'Active Now';
            } else if (s.tableStatus === 'CLEANING' || s.tableStatus === 'MAINTENANCE') {
                chipText = s.tableStatus;
            } else if (s.servingMode === 'BOOKING') {
                chipText = 'Booking Active';
            } else if (s.minutesUntilNextBooking != null) {
                chipText = s.minutesUntilNextBooking > 0
                    ? `${s.minutesUntilNextBooking}m to booking`
                    : 'Booking due now';
            } else {
                chipText = 'Free All Day';
            }

            const walkinCardCls = isWalkInActive ? 'is-active' : (s.walkInAllowed ? '' : 'is-locked');
            const disableWalkinBtn = !s.walkInAllowed || isWalkInActive || (s.servingMode === 'BOOKING' && items.length > 0);
            const walkinBtnText = s.walkInAllowed
                ? 'Serve Walk-in Guest'
                : (s.servingMode === 'BOOKING'
                    ? 'Table Serving a Booking'
                    : (s.tableStatus === 'CLEANING' || s.tableStatus === 'MAINTENANCE'
                        ? `Table is ${s.tableStatus}`
                        : 'Walk-in Locked (< 60m to Booking)'));

            walkinBox.innerHTML = `
                <div class="waiter-section-heading">
                    <span>1. Walk-in Service (&ge; 60m Rule)</span>
                    <span class="waiter-walkin-chip ${chipCls}">${escapeHtml(chipText)}</span>
                </div>
                <div class="waiter-walkin-card ${walkinCardCls}">
                    <div style="display:flex;justify-content:space-between;align-items:center;gap:6px;">
                        <strong>Walk-in Guest (Unbooked)</strong>
                        ${isWalkInActive ? '<span class="waiter-serving-pill" style="background:#0277bd;">ACTIVE</span>' : ''}
                    </div>
                    <div style="margin-top:4px;color:var(--text-muted);">${escapeHtml(s.walkInStatusReason || '')}</div>
                    ${!isWalkInActive ? `
                        <button type="button" class="btn-walkin-seat" id="btn-seat-walkin" ${disableWalkinBtn ? 'disabled' : ''}>
                            ${W_SVG.seat}<span>${escapeHtml(walkinBtnText)}</span>
                        </button>` : ''}
                </div>
            `;

            $('btn-seat-walkin')?.addEventListener('click', async () => {
                const btn = $('btn-seat-walkin');
                if (!btn) return;
                btn.disabled = true;
                try {
                    await invokeTableStatusAction(
                        s.tableCode,
                        'SEAT_WALKIN',
                        null,
                        `Table ${s.tableCode} is now serving a Walk-in Guest!`
                    );
                } catch (err) {
                    showAlert(err.message);
                    btn.disabled = false;
                }
            });
        }

        const resBox = $('insp-reservation-box');
        if (resBox) {
            if (bookings.length > 0) {
                resBox.innerHTML = bookings.map((r) => {
                    const isCancelled = r.status === 'CANCELLED';
                    const isNoShow = r.status === 'NO_SHOW';
                    const isCompleted = r.status === 'COMPLETED';
                    const isCurrentlyServing = s.servingMode === 'BOOKING' && s.reservationId === r.reservationId;
                    const badgeStyle = (isCancelled || isNoShow)
                        ? 'background:rgba(198,40,40,0.14);color:#c62828;'
                        : (r.status === 'SEATED' ? 'background:rgba(21,101,192,0.14);color:#1565c0;'
                        : (isCompleted ? 'background:rgba(117,117,117,0.15);color:#616161;' : 'background:rgba(46,125,50,0.14);color:#2e7d32;'));

                    const minsEarly = r.minutesUntilStart != null ? Number(r.minutesUntilStart) : null;
                    const earlyTag = !isCurrentlyServing && r.canCheckIn && minsEarly != null && minsEarly > 30
                        ? `<span style="font-size:0.71rem;color:#b45309;font-weight:700;"> (in ${minsEarly}m)</span>`
                        : '';
                    const isBlockedByWalkInDishes = s.servingMode === 'WALK_IN' && items.length > 0;
                    const canSelect = r.canCheckIn && !isCurrentlyServing && !isBlockedByWalkInDishes && s.tableStatus !== 'CLEANING' && s.tableStatus !== 'MAINTENANCE';

                    return `
                        <div class="waiter-booking-card ${isCancelled ? 'is-cancelled' : ''} ${isNoShow ? 'is-noshow' : ''} ${isCurrentlyServing ? 'is-serving' : ''}">
                            <div style="display:flex;justify-content:space-between;align-items:center;gap:6px;">
                                <span class="w-card-meta-inline"><strong>${W_SVG.clock}</strong><strong>${r.reservationDate ? `<span style="display:inline-block;padding:1px 6px;border-radius:999px;font-size:0.68rem;margin-right:4px;background:${r.reservationDate === getTodayIsoDate() ? 'rgba(46,125,50,0.12)' : 'rgba(21,101,192,0.12)'};color:${r.reservationDate === getTodayIsoDate() ? '#2e7d32' : '#1565c0'};">${r.reservationDate === getTodayIsoDate() ? 'Today' : escapeHtml(r.reservationDate)}</span>` : ''}${escapeHtml(r.timeSlot)} (${escapeHtml(r.reservationCode)})</strong></span>
                                <span style="padding:2px 8px;border-radius:999px;font-size:0.68rem;font-weight:800;${badgeStyle}">${escapeHtml(r.status)}</span>
                            </div>
                            <div style="margin-top:4px;">
                                <strong>${escapeHtml(r.customerName)}</strong> ${r.customerPhone ? `(${escapeHtml(r.customerPhone)})` : ''} • ${Number(r.guestCount)} guests${earlyTag}
                            </div>
                            ${r.occasion || r.voucherCode ? `
                                <div style="display:flex;gap:8px;flex-wrap:wrap;margin-top:4px;font-size:0.72rem;">
                                    ${r.occasion ? `<span class="w-card-meta-inline">${W_SVG.sparkles}<span>${escapeHtml(r.occasion)}</span></span>` : ''}
                                    ${r.voucherCode ? `<span class="w-card-meta-inline" style="color:var(--primary-color);font-weight:700;">${W_SVG.ticket}<span>${escapeHtml(r.voucherCode)} (-${Number(r.discountPercent)}%)</span></span>` : ''}
                                </div>` : ''}
                            <div class="w-card-meta-inline" style="margin-top:4px;color:var(--text-muted);align-items:flex-start;">
                                ${W_SVG.note}<span>${r.specialRequest && r.specialRequest.trim() ? escapeHtml(r.specialRequest) : 'No special request'}</span>
                            </div>
                            ${(isCancelled || isNoShow) ? `
                                <div class="waiter-cancel-note">
                                    ${W_SVG.xCircle}<span>${isNoShow ? 'No-Show' : 'Cancel Reason'}: "${escapeHtml(r.cancelReason && r.cancelReason.trim() ? r.cancelReason : 'Cancelled by customer')}"</span>
                                </div>` : ''}
                            <div class="waiter-booking-actions">
                                ${isCurrentlyServing ? `
                                    <span class="waiter-serving-pill">${W_SVG.check}<span>Currently Serving</span></span>` : ''}
                                ${canSelect ? `
                                    <button type="button" class="btn-serve-booking" data-res-id="${r.reservationId}" data-res-code="${escapeHtml(r.reservationCode)}" data-res-name="${escapeHtml(r.customerName)}" data-res-slot="${escapeHtml(r.timeSlot)}" data-early-mins="${minsEarly != null ? minsEarly : 0}" data-voucher="${escapeHtml(r.voucherCode || '')}">
                                        ${W_SVG.seat}<span>Serve This Booking</span>
                                    </button>` : ''}
                                ${r.canCheckIn && isBlockedByWalkInDishes ? `
                                    <span style="font-size:0.72rem;color:#b45309;font-weight:700;">Checkout Walk-in dishes first</span>` : ''}
                                ${r.canMarkNoShow && !isCurrentlyServing ? `
                                    <button type="button" class="btn-mark-noshow" data-res-id="${r.reservationId}" data-res-code="${escapeHtml(r.reservationCode)}" data-res-name="${escapeHtml(r.customerName)}" data-res-slot="${escapeHtml(r.timeSlot)}">
                                        Mark No-Show
                                    </button>` : ''}
                            </div>
                        </div>
                    `;
                }).join('');

                resBox.querySelectorAll('.btn-serve-booking').forEach((btn) => {
                    btn.onclick = () => {
                        const resId = Number(btn.dataset.resId);
                        const resCode = btn.dataset.resCode;
                        const resName = btn.dataset.resName;
                        const resSlot = btn.dataset.resSlot;
                        const earlyMins = Number(btn.dataset.earlyMins || 0);
                        const voucher = btn.dataset.voucher;

                        const doSeat = async () => {
                            try {
                                await invokeTableStatusAction(
                                    s.tableCode,
                                    'SEAT_BOOKING',
                                    resId,
                                    `Now serving booking ${resCode} (${resName})${voucher ? ` with voucher ${voucher}` : ''}!`
                                );
                            } catch (err) {
                                showAlert(err.message);
                            }
                        };

                        if (s.servingMode === 'WALK_IN' && items.length > 0) {
                            showAlert(`Table ${s.tableCode} already has ${items.length} Walk-in dish(es). Complete checkout before serving booking ${resCode}.`);
                            return;
                        } else if (earlyMins > 30) {
                            openConfirmModal(
                                `Early Check-in (${resCode})`,
                                `Booking ${resCode} for ${resName} is scheduled at ${resSlot} (${earlyMins} mins from now). Confirm this booked guest actually arrived early so a Walk-in guest does not consume this booking?`,
                                'Confirm Early Check-in',
                                doSeat
                            );
                        } else {
                            doSeat();
                        }
                    };
                });

                resBox.querySelectorAll('.btn-mark-noshow').forEach((btn) => {
                    btn.onclick = () => {
                        const resId = Number(btn.dataset.resId);
                        const resCode = btn.dataset.resCode;
                        const resName = btn.dataset.resName;
                        const resSlot = btn.dataset.resSlot;

                        openConfirmModal(
                            `Mark Booking ${resCode} as No-Show?`,
                            `This cancels ${resName}'s reservation (${resSlot}) as NO_SHOW and immediately releases Table ${s.tableCode} for Walk-in guests.`,
                            'Mark No-Show',
                            async () => {
                                try {
                                    await invokeTableStatusAction(
                                        s.tableCode,
                                        'MARK_NO_SHOW',
                                        resId,
                                        `Marked ${resCode} (${resName}) as NO_SHOW. Table ${s.tableCode} released.`
                                    );
                                } catch (err) {
                                    showAlert(err.message);
                                }
                            }
                        );
                    };
                });
            } else {
                resBox.innerHTML = '<div style="text-align:center;padding:18px 10px;color:var(--text-muted);font-size:0.78rem;">No bookings scheduled for this table today or upcoming.</div>';
            }
        }

        // Guard banner in Add Dish tab when table is idle & locked for Walk-in
        const addGuard = $('waiter-add-guard');
        if (addGuard) {
            if (s.servingMode === 'IDLE' && !s.walkInAllowed) {
                addGuard.hidden = false;
                addGuard.textContent = s.walkInStatusReason || 'Select Serve This Booking or Mark No-Show in the Guests tab before taking dishes.';
            } else {
                addGuard.hidden = true;
            }
        }

        // Tab: Ordered Dishes + Ready Banner
        const readyItems = items.filter((i) => i.itemStatus === 'READY');

        if ($('insp-item-count')) $('insp-item-count').textContent = String(items.reduce((sum, i) => sum + i.quantity, 0));
        if ($('insp-order-code')) $('insp-order-code').textContent = s.orderCode ? `Order: ${s.orderCode}` : 'No active order';

        const noteTag = $('insp-order-note-tag');
        if (noteTag) {
            if (s.orderNote && s.orderNote.trim()) {
                noteTag.hidden = false;
                noteTag.textContent = `Note: ${s.orderNote}`;
            } else {
                noteTag.hidden = true;
            }
        }

        const readyBanner = $('insp-ready-banner');
        if (readyBanner) {
            readyBanner.hidden = readyItems.length === 0;
            if ($('insp-ready-count')) $('insp-ready-count').textContent = String(readyItems.length);
        }

        const listBox = $('insp-items-list');
        if (listBox) {
            listBox.innerHTML = items.length ? items.map((i) => `
                <div class="waiter-item-card ${i.itemStatus === 'READY' ? 'is-ready' : ''}">
                    <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;">
                        <strong style="font-size:0.86rem;">${Number(i.quantity)}x ${escapeHtml(i.dishName)}</strong>
                        <span class="kitchen-badge k-status-${escapeHtml(i.itemStatus)}">${escapeHtml(i.itemStatus)}</span>
                    </div>
                    <div style="display:flex;justify-content:space-between;font-size:0.76rem;color:var(--text-muted);margin-top:4px;">
                        <span>${i.note ? escapeHtml(i.note) : 'Standard prep'} ${i.orderedAt ? `• ${escapeHtml(i.orderedAt)}` : ''}</span>
                        <strong style="color:var(--text-main);">${SavoraApp.formatCurrency(i.lineTotal)}</strong>
                    </div>
                    <div class="waiter-item-actions">
                        ${i.itemStatus === 'PENDING' ? `
                            <button type="button" class="btn-remove-pending" data-item-id="${i.orderItemId}" data-dish-name="${escapeHtml(i.dishName)}">
                                ${W_SVG.trash}<span>Remove (Pending)</span>
                            </button>` : ''}
                        ${i.itemStatus === 'READY' ? `
                            <button type="button" class="btn-serve-item" data-item-id="${i.orderItemId}">
                                ${W_SVG.check}<span>Mark Served</span>
                            </button>` : ''}
                    </div>
                </div>`).join('')
                : '<p style="text-align:center;color:var(--text-muted);font-size:0.82rem;padding:24px 0;">No dishes ordered for this table yet. Switch to the Add Dish tab to take an order.</p>';

            listBox.querySelectorAll('.btn-remove-pending').forEach((btn) => {
                btn.onclick = async () => {
                    const itemId = btn.dataset.itemId;
                    const dishName = btn.dataset.dishName;
                    btn.disabled = true;
                    try {
                        const res = await SavoraApp.fetchApi(`/api/staff/order-items/${itemId}`, { method: 'DELETE' });
                        currentSession = res.data;
                        showToast(`Removed pending dish "${dishName}" from Table ${s.tableCode}!`);
                        await loadFloorTables(false);
                    } catch (err) {
                        showAlert(err.message);
                        btn.disabled = false;
                    }
                };
            });

            listBox.querySelectorAll('.btn-serve-item').forEach((btn) => {
                btn.onclick = async () => {
                    const itemId = btn.dataset.itemId;
                    btn.disabled = true;
                    try {
                        const res = await SavoraApp.fetchApi(`/api/staff/order-items/${itemId}/serve`, { method: 'POST' });
                        currentSession = res.data;
                        showToast(`Dish marked as SERVED at Table ${s.tableCode}!`);
                        await loadFloorTables(false);
                    } catch (err) {
                        showAlert(err.message);
                        btn.disabled = false;
                    }
                };
            });
        }

        // Sticky Checkout Footer (automatically applies booking voucher + event discount)
        const billBox = $('insp-bill-summary');
        if (billBox) {
            if (s.orderId && items.length > 0) {
                const unservedCount = items.filter((i) => i.itemStatus !== 'SERVED').length;
                const showMinHint = s.appliedVoucherCode
                    && s.voucherMinOrderValue
                    && Number(s.voucherMinOrderValue) > 0
                    && Number(s.subtotalAmount || 0) < Number(s.voucherMinOrderValue);
                const voucherDiscAmt = Number(s.voucherDiscountAmount ?? (s.appliedVoucherCode ? s.discountAmount : 0) ?? 0);
                const eventPct = Number(s.eventDiscountPercent || 0);
                const eventAmt = Number(s.eventDiscountAmount || 0);

                billBox.hidden = false;
                billBox.innerHTML = `
                    <div class="qr-bill-row"><span>Subtotal:</span><strong>${SavoraApp.formatCurrency(s.subtotalAmount)}</strong></div>
                    ${s.appliedVoucherCode ? `<div class="qr-bill-row"><span>Voucher (${escapeHtml(s.appliedVoucherCode)} -${Number(s.appliedDiscountPercent)}%):</span><strong style="color:#2e7d32;">-${SavoraApp.formatCurrency(voucherDiscAmt)}</strong></div>` : ''}
                    ${eventPct > 0 ? `<div class="qr-bill-row"><span>Event (${escapeHtml(s.eventDiscountLabel || s.eventOccasion || '')}):</span><strong style="color:#059669;">-${SavoraApp.formatCurrency(eventAmt)}</strong></div>` : ''}
                    ${!s.appliedVoucherCode && eventPct === 0 ? `<div class="qr-bill-row"><span>Discount:</span><strong>-${SavoraApp.formatCurrency(s.discountAmount)}</strong></div>` : ''}
                    ${Number(s.depositPaidAmount || 0) > 0 ? `<div class="qr-bill-row"><span>Booking Deposit Paid:</span><strong style="color:#2e7d32;">-${SavoraApp.formatCurrency(s.depositPaidAmount)}</strong></div>` : ''}
                    ${showMinHint ? `
                        <div style="font-size:0.71rem;color:#b45309;font-weight:700;margin:-2px 0 4px;">
                            Min order ${SavoraApp.formatCurrency(s.voucherMinOrderValue)} required for ${escapeHtml(s.appliedVoucherCode)}
                        </div>` : ''}
                    <div class="qr-bill-row qr-bill-row--total"><span>${Number(s.depositPaidAmount || 0) > 0 ? 'Balance Due:' : 'Total Table Bill:'}</span><span>${SavoraApp.formatCurrency(Number(s.depositPaidAmount || 0) > 0 ? s.remainingBalanceDue : s.totalAmount)}</span></div>
                    ${unservedCount > 0 ? `
                        <div class="waiter-checkout-lock-note">
                            ${unservedCount} dish(es) not SERVED yet — all dishes must be served before payment.
                        </div>` : ''}
                    <button type="button" class="btn-generate-bill" id="btn-open-bill-modal" ${unservedCount > 0 ? 'disabled' : ''}>
                        ${W_SVG.receipt}<span>${unservedCount > 0 ? 'Serve All Dishes to Pay' : 'Proceed to Payment'}</span>
                    </button>`;
                if (unservedCount === 0) {
                    $('btn-open-bill-modal')?.addEventListener('click', () => openBillModal(s));
                }
            } else {
                billBox.hidden = true;
                billBox.innerHTML = '';
            }
        }
    };

    // Serve All Ready Items for current table
    $('btn-waiter-serve-all')?.addEventListener('click', async () => {
        if (!currentSession || !currentSession.placedItems) return;
        const readyIds = currentSession.placedItems
            .filter((i) => i.itemStatus === 'READY')
            .map((i) => i.orderItemId);
        if (!readyIds.length) return;

        const btn = $('btn-waiter-serve-all');
        btn.disabled = true;
        btn.textContent = 'Serving...';
        try {
            let okCount = 0;
            for (const id of readyIds) {
                try {
                    await SavoraApp.fetchApi(`/api/staff/order-items/${id}/serve`, { method: 'POST' });
                    okCount++;
                } catch (_) {
                    // Continue serving remaining ready dishes
                }
            }
            showToast(`Marked ${okCount} dish(es) as SERVED at Table ${currentSession.tableCode}!`);
            await loadFloorTables(false);
        } catch (err) {
            showAlert(err.message);
        } finally {
            btn.disabled = false;
            btn.textContent = 'Serve All Ready';
        }
    });

    // Open Official Bill & Checkout Modal
    const openBillModal = (s) => {
        const modal = $('waiter-bill-modal');
        if (!modal || !s) return;

        const nowStr = new Date().toLocaleString('en-GB', {
            year: 'numeric', month: '2-digit', day: '2-digit',
            hour: '2-digit', minute: '2-digit'
        });

        if ($('bill-header-table-badge')) {
            $('bill-header-table-badge').textContent = `TABLE: ${s.tableCode} — ${s.tableName || 'Dining Table'} (${s.area || 'Main Hall'})`;
        }

        if ($('bill-modal-meta')) {
            const guestDisplay = s.servingMode === 'BOOKING' && s.reservedCustomerName
                ? s.reservedCustomerName
                : 'Walk-in Guest';
            $('bill-modal-meta').innerHTML = `
                <div><strong>Bill / Order No:</strong> ${escapeHtml(s.orderCode)}</div>
                <div><strong>Date &amp; Time:</strong> ${escapeHtml(nowStr)}</div>
                <div><strong>Table Number:</strong> ${escapeHtml(s.tableCode)} (${escapeHtml(s.area)})</div>
                <div><strong>Guest:</strong> ${escapeHtml(guestDisplay)}</div>
                ${s.servingMode === 'BOOKING' && s.reservationCode ? `<div style="grid-column:1 / -1;"><strong>Linked Booking:</strong> ${escapeHtml(s.reservationCode)} (${escapeHtml(s.reservedTimeSlot)})</div>` : ''}
            `;
        }

        const items = s.placedItems || [];
        const unservedItems = items.filter((i) => i.itemStatus !== 'SERVED');
        currentModalHasUnserved = unservedItems.length > 0;
        const warnBox = $('bill-modal-warning');

        if (warnBox) {
            if (currentModalHasUnserved) {
                warnBox.style.display = 'block';
                warnBox.textContent = `Notice: ${unservedItems.length} dish(es) are not marked as SERVED yet (${unservedItems.map((u) => `${u.dishName} [${u.itemStatus}]`).join(', ')}). Please mark all dishes SERVED or remove PENDING items before completing payment.`;
            } else {
                warnBox.style.display = 'none';
            }
        }

        if ($('bill-modal-items')) {
            $('bill-modal-items').innerHTML = items.map((i) => `
                <tr>
                    <td>
                        <strong>${escapeHtml(i.dishName)}</strong>
                        <span style="font-size:0.7rem;color:var(--text-muted);display:block;">Status: ${escapeHtml(i.itemStatus)}</span>
                    </td>
                    <td style="text-align:center;font-weight:700;">${Number(i.quantity)}</td>
                    <td style="text-align:right;">${SavoraApp.formatCurrency(i.unitPrice)}</td>
                    <td style="text-align:right;font-weight:700;">${SavoraApp.formatCurrency(i.lineTotal)}</td>
                </tr>
            `).join('');
        }

        const renderBillTotalsAndAmount = (sessionDto) => {
            const subAmt = Number(sessionDto.subtotalAmount || 0);
            const minReq = Number(sessionDto.voucherMinOrderValue || 0);
            const showMinHint = Boolean(sessionDto.appliedVoucherCode && minReq > 0 && subAmt < minReq);
            const missingAmt = Math.max(0, minReq - subAmt);
            const voucherDiscAmt = Number(sessionDto.voucherDiscountAmount ?? (sessionDto.appliedVoucherCode ? sessionDto.discountAmount : 0) ?? 0);
            const eventPct = Number(sessionDto.eventDiscountPercent || 0);
            const eventAmt = Number(sessionDto.eventDiscountAmount || 0);
            const depositPaid = Number(sessionDto.depositPaidAmount || 0);
            const finalDue = depositPaid > 0 ? Number(sessionDto.remainingBalanceDue ?? 0) : Number(sessionDto.totalAmount || 0);

            if ($('bill-modal-totals')) {
                $('bill-modal-totals').innerHTML = `
                    <div class="qr-bill-row"><span>Subtotal:</span><strong>${SavoraApp.formatCurrency(sessionDto.subtotalAmount)}</strong></div>
                    ${sessionDto.appliedVoucherCode ? `<div class="qr-bill-row"><span>Voucher Discount (${escapeHtml(sessionDto.appliedVoucherCode)} -${Number(sessionDto.appliedDiscountPercent)}%):</span><strong style="color:#2e7d32;">-${SavoraApp.formatCurrency(voucherDiscAmt)}</strong></div>` : ''}
                    ${eventPct > 0 ? `<div class="qr-bill-row"><span>Event Discount (${escapeHtml(sessionDto.eventDiscountLabel || sessionDto.eventOccasion || '')}):</span><strong style="color:#059669;">-${SavoraApp.formatCurrency(eventAmt)}</strong></div>` : ''}
                    ${!sessionDto.appliedVoucherCode && eventPct === 0 ? `<div class="qr-bill-row"><span>Discount:</span><strong>-${SavoraApp.formatCurrency(sessionDto.discountAmount)}</strong></div>` : ''}
                    ${depositPaid > 0 ? `<div class="qr-bill-row"><span>Booking Deposit Deducted:</span><strong style="color:#2e7d32;">-${SavoraApp.formatCurrency(depositPaid)}</strong></div>` : ''}
                    ${showMinHint ? `
                        <div style="font-size:0.76rem;color:#b45309;font-weight:700;margin:2px 0 6px;padding:6px 9px;border-radius:7px;background:rgba(237,108,2,0.1);border:1px dashed rgba(237,108,2,0.4);">
                            Not yet eligible: ${escapeHtml(sessionDto.appliedVoucherCode)} requires a minimum order of ${SavoraApp.formatCurrency(minReq)} (add ${SavoraApp.formatCurrency(missingAmt)} more to apply).
                        </div>` : ''}
                    <div class="qr-bill-row qr-bill-row--total" style="font-size:1.05rem;margin-top:6px;padding-top:8px;border-top:1.5px solid var(--border-color);">
                        <span>${depositPaid > 0 ? 'REMAINING BALANCE DUE:' : 'TOTAL AMOUNT DUE:'}</span>
                        <span style="color:#d32f2f;font-weight:800;">${SavoraApp.formatCurrency(finalDue)}</span>
                    </div>
                `;
            }

            const eventSel = $('bill-event-occasion-select');
            const eventPill = $('bill-event-active-badge');
            if (eventSel) {
                eventSel.value = sessionDto.eventOccasion || 'NONE';
            }
            if (eventPill) {
                eventPill.hidden = eventPct <= 0;
                eventPill.textContent = eventPct > 0 ? `-${eventPct}%` : '';
            }

            const payableNow = depositPaid > 0 ? Number(sessionDto.remainingBalanceDue ?? 0) : Number(sessionDto.totalAmount || 0);
            const rawAmount = Math.max(0, Math.round(payableNow));
            const billCode = (sessionDto.orderCode || 'SAVORA').trim();
            currentBillTableCode = (sessionDto.tableCode || '').trim();
            currentBillOrderCode = billCode;
            currentBillAmount = rawAmount;
            pendingVietQrUrl = `https://img.vietqr.io/image/MB-68686888686888-qr_only.png?amount=${rawAmount}&addInfo=${encodeURIComponent(billCode)}&accountName=${encodeURIComponent('NGUYEN THANH LONG')}`;

            const cachedQr = generatedQrCache.get(billCode);
            const serverRemSec = Number(sessionDto.paymentQrExpiresInSeconds || 0);
            const nowMs = Date.now();
            stopBillQrTimer();
            if (serverRemSec > 0) {
                billQrExpiresAt = nowMs + serverRemSec * 1000;
                qrGenerated = true;
                generatedQrCache.set(billCode, { amount: rawAmount, url: pendingVietQrUrl, expiresAt: billQrExpiresAt });
                persistQrCache();
                startBillQrTimer(() => syncPaymentMethodView());
            } else {
                billQrExpiresAt = 0;
                qrGenerated = false;
                if (cachedQr) {
                    generatedQrCache.delete(billCode);
                    persistQrCache();
                }
            }
            if (qrGenerated && cachedQr?.url) {
                pendingVietQrUrl = cachedQr.url;
            }

            const img = $('bill-vietqr-img');
            if (img) {
                if (qrGenerated) img.src = pendingVietQrUrl;
                else img.removeAttribute('src');
            }
            if ($('bill-qr-prompt-amount')) $('bill-qr-prompt-amount').textContent = SavoraApp.formatCurrency(rawAmount);
            if ($('bill-vietqr-amount')) $('bill-vietqr-amount').textContent = SavoraApp.formatCurrency(rawAmount);
            if ($('bill-vietqr-addinfo')) $('bill-vietqr-addinfo').textContent = billCode;
            if ($('bill-cash-amount')) $('bill-cash-amount').textContent = SavoraApp.formatCurrency(rawAmount);
        };

        // Require explicit payment method selection; reuse QR if already generated for this order
        document.querySelectorAll('#bill-method-options input[name="waiterPaymentMethod"]').forEach((radio) => {
            radio.checked = false;
            radio.closest('.bill-method-option')?.classList.remove('active');
        });
        renderBillTotalsAndAmount(s);

        const eventSelectEl = $('bill-event-occasion-select');
        if (eventSelectEl) {
            eventSelectEl.onchange = async () => {
                if (!currentBillTableCode) return;
                eventSelectEl.disabled = true;
                try {
                    const res = await SavoraApp.fetchApi(`/api/staff/tables/${encodeURIComponent(currentBillTableCode)}/event-discount`, {
                        method: 'POST',
                        body: JSON.stringify({ eventOccasion: eventSelectEl.value || 'NONE' })
                    });
                    if (res?.data) {
                        currentSession = res.data;
                        renderBillTotalsAndAmount(res.data);
                        syncPaymentMethodView();
                        showToast(res.message || 'Updated event discount on bill!');
                        await loadFloorTables(false, true);
                    }
                } catch (err) {
                    showAlert(err.message || 'Unable to apply event discount.');
                } finally {
                    eventSelectEl.disabled = false;
                }
            };
        }

        syncPaymentMethodView();
        modal.style.display = 'flex';
        startBillFastPoll();
    };

    const syncPaymentMethodView = () => {
        const selectedMethod = document.querySelector('input[name="waiterPaymentMethod"]:checked')?.value || null;
        const hintEl = $('bill-method-hint');
        const qrPromptBox = $('bill-vietqr-prompt');
        const qrBox = $('bill-vietqr-box');
        const cashBox = $('bill-cash-box');
        const confirmBtn = $('btn-bill-confirm-pay');

        if (!selectedMethod) {
            if (hintEl) hintEl.style.display = 'block';
            if (qrPromptBox) qrPromptBox.style.display = 'none';
            if (qrBox) qrBox.style.display = 'none';
            if (cashBox) cashBox.style.display = 'none';
            if (confirmBtn) confirmBtn.disabled = true;
            return;
        }

        if (hintEl) hintEl.style.display = 'none';

        if (selectedMethod === 'BANK_TRANSFER') {
            if (cashBox) cashBox.style.display = 'none';
            if (qrGenerated) {
                const img = $('bill-vietqr-img');
                if (img && pendingVietQrUrl && img.getAttribute('src') !== pendingVietQrUrl) {
                    img.src = pendingVietQrUrl;
                }
                if (qrPromptBox) qrPromptBox.style.display = 'none';
                if (qrBox) qrBox.style.display = 'block';
                if (confirmBtn) confirmBtn.disabled = currentModalHasUnserved;
            } else {
                if (qrPromptBox) qrPromptBox.style.display = 'block';
                if (qrBox) qrBox.style.display = 'none';
                if (confirmBtn) confirmBtn.disabled = true;
            }
        } else {
            if (qrPromptBox) qrPromptBox.style.display = 'none';
            if (qrBox) qrBox.style.display = 'none';
            if (cashBox) cashBox.style.display = 'block';
            if (confirmBtn) confirmBtn.disabled = currentModalHasUnserved;
        }
    };

    $('btn-generate-vietqr')?.addEventListener('click', async () => {
        if (!pendingVietQrUrl) return;
        const genBtn = $('btn-generate-vietqr');
        if (genBtn) genBtn.disabled = true;
        try {
            let expiresInSec = 900;
            if (currentBillTableCode) {
                const res = await SavoraApp.fetchApi(`/api/staff/tables/${encodeURIComponent(currentBillTableCode)}/payment-qr`, {
                    method: 'POST',
                    body: JSON.stringify({})
                });
                const dto = res?.data || {};
                if (Number(dto.paymentQrExpiresInSeconds || 0) > 0) {
                    expiresInSec = Number(dto.paymentQrExpiresInSeconds);
                }
            }
            const img = $('bill-vietqr-img');
            if (img) img.src = pendingVietQrUrl;
            qrGenerated = true;
            billQrExpiresAt = Date.now() + expiresInSec * 1000;
            if (currentBillOrderCode) {
                generatedQrCache.set(currentBillOrderCode, { amount: currentBillAmount, url: pendingVietQrUrl, expiresAt: billQrExpiresAt });
                persistQrCache();
            }
            startBillQrTimer(() => syncPaymentMethodView());
            startBillFastPoll();
            syncPaymentMethodView();
        } catch (err) {
            alert(err.message || 'Unable to generate 15-minute settlement VietQR.');
        } finally {
            if (genBtn) genBtn.disabled = false;
        }
    });

    document.querySelectorAll('#bill-method-options input[name="waiterPaymentMethod"]').forEach((radio) => {
        radio.addEventListener('change', () => {
            document.querySelectorAll('#bill-method-options .bill-method-option').forEach((lbl) => lbl.classList.remove('active'));
            radio.closest('.bill-method-option')?.classList.add('active');
            syncPaymentMethodView();
        });
    });

    $('btn-bill-close')?.addEventListener('click', () => {
        stopBillQrTimer();
        stopBillFastPoll();
        if ($('waiter-bill-modal')) $('waiter-bill-modal').style.display = 'none';
    });

    $('btn-bill-print')?.addEventListener('click', () => {
        const card = $('printable-receipt-area');
        if (card) card.scrollTop = 0;
        window.print();
    });

    $('btn-bill-confirm-pay')?.addEventListener('click', async () => {
        if (!currentSession || !currentSession.tableCode) return;
        const selectedMethod = document.querySelector('input[name="waiterPaymentMethod"]:checked')?.value || null;
        if (!selectedMethod) {
            showToast('Please select a payment method first.');
            return;
        }
        if (selectedMethod === 'BANK_TRANSFER' && !qrGenerated) {
            showToast('Please click Generate QR Code before confirming bank transfer.');
            return;
        }
        if (currentModalHasUnserved) {
            showToast('All dishes must be marked as SERVED before payment.');
            return;
        }

        const btn = $('btn-bill-confirm-pay');
        const labelEl = $('btn-bill-confirm-label');
        btn.disabled = true;
        if (labelEl) labelEl.textContent = 'Processing Payment...';

        try {
            const paidOrderCode = currentSession.orderCode;
            const paidTableCode = currentSession.tableCode;
            const paidAmount = currentBillAmount;
            const selectedEvent = $('bill-event-occasion-select')?.value;
            const checkoutPayload = { paymentMethod: selectedMethod };
            if (selectedEvent) {
                checkoutPayload.eventOccasion = selectedEvent;
            }
            const res = await SavoraApp.fetchApi(`/api/staff/tables/${encodeURIComponent(paidTableCode)}/checkout`, {
                method: 'POST',
                body: JSON.stringify(checkoutPayload)
            });
            stopBillQrTimer();
            stopBillFastPoll();
            currentBillOrderCode = null;
            currentBillTableCode = '';
            qrGenerated = false;
            if (paidOrderCode) {
                generatedQrCache.delete(paidOrderCode);
                persistQrCache();
            }
            const img = $('bill-vietqr-img');
            if (img) img.removeAttribute('src');
            if ($('bill-vietqr-box')) $('bill-vietqr-box').style.display = 'none';
            currentSession = res.data;
            if ($('waiter-bill-modal')) $('waiter-bill-modal').style.display = 'none';

            if (selectedMethod === 'BANK_TRANSFER' && paidOrderCode && !celebratedOrderCodes.has(paidOrderCode)) {
                celebratedOrderCodes.add(paidOrderCode);
                showVietQrBillCelebration(paidOrderCode, paidTableCode, paidAmount, false);
            } else {
                showToast(`Bill paid (${selectedMethod})! Table ${currentSession.tableCode} is now set to CLEANING.`);
            }
            await loadFloorTables(false);
        } catch (err) {
            const warnBox = $('bill-modal-warning');
            if (warnBox) {
                warnBox.style.display = 'block';
                warnBox.textContent = err.message;
            }
        } finally {
            if (labelEl) labelEl.textContent = 'Confirm Payment';
            syncPaymentMethodView();
        }
    });

    // Event bindings for Tabs, Search, KPI Filter Cards, Ready Filter
    document.querySelectorAll('.waiter-insp-tab').forEach((btn) => {
        btn.addEventListener('click', () => switchInspectorTab(btn.dataset.inspTab || 'orders'));
    });

    $('waiter-dish-search')?.addEventListener('input', renderQuickMenu);

    $('waiter-status-filter')?.addEventListener('change', (e) => {
        readyOnlyFilter = false;
        activeStatus = e.target.value || 'ALL';
        updateKpisAndFilterUi();
        renderTableGrid();
    });

    $('btn-waiter-ready-filter')?.addEventListener('click', () => {
        readyOnlyFilter = !readyOnlyFilter;
        if (readyOnlyFilter) {
            activeStatus = 'ALL';
            if ($('waiter-status-filter')) $('waiter-status-filter').value = 'ALL';
        }
        updateKpisAndFilterUi();
        renderTableGrid();
    });

    document.querySelectorAll('.waiter-kpi').forEach((card) => {
        card.addEventListener('click', () => {
            const st = card.dataset.kpiStatus;
            if (st === 'READY_ONLY') {
                readyOnlyFilter = !readyOnlyFilter;
                if (readyOnlyFilter) {
                    activeStatus = 'ALL';
                    if ($('waiter-status-filter')) $('waiter-status-filter').value = 'ALL';
                }
            } else {
                readyOnlyFilter = false;
                activeStatus = activeStatus === st ? 'ALL' : st;
                if ($('waiter-status-filter')) $('waiter-status-filter').value = activeStatus;
            }
            updateKpisAndFilterUi();
            renderTableGrid();
        });
    });

    $('btn-waiter-refresh')?.addEventListener('click', async (event) => {
        const btn = event.currentTarget;
        btn.disabled = true;
        btn.classList.add('is-refreshing');
        try {
            await loadFloorTables(false);
            showToast('Refreshed floor & kitchen status!');
        } finally {
            btn.disabled = false;
            btn.classList.remove('is-refreshing');
        }
    });

    document.addEventListener('visibilitychange', () => {
        const modalEl = $('waiter-bill-modal');
        if (!document.hidden && modalEl && modalEl.style.display === 'flex' && currentBillOrderCode) {
            loadFloorTables(false, true);
        }
    });
    window.addEventListener('focus', () => {
        const modalEl = $('waiter-bill-modal');
        if (modalEl && modalEl.style.display === 'flex' && currentBillOrderCode) {
            loadFloorTables(false, true);
        }
    });

    loadMenuDishes();
    loadFloorTables(true);
    if (window.SavoraApp && SavoraApp.onRealtimeSync) {
        SavoraApp.onRealtimeSync(() => loadFloorTables(false, true));
    }
    setInterval(() => loadFloorTables(false, true), 3000);
});
