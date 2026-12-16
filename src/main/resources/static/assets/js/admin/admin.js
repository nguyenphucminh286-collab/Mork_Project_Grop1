/**
 * SAVORA — Executive Admin Portal & Analytics Dashboard
 */
document.addEventListener('DOMContentLoaded', () => {
    const $ = (id) => document.getElementById(id);
    const escapeHtml = (str) => (window.SavoraApp?.escapeHtml ? window.SavoraApp.escapeHtml(str) : String(str ?? '')
        .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;').replace(/'/g, '&#39;'));
    const safeImgUrl = (url) => escapeHtml(window.SavoraApp?.safeMediaUrl ? window.SavoraApp.safeMediaUrl(url) : url);
    let overviewData = {
        walletTopUps: [],
        kpis: {},
        orders: [],
        reservations: [],
        dishes: [],
        categories: [],
        tables: [],
        vouchers: [],
        users: [],
        activityLogs: []
    };

    const SVG_ICONS = {
        calendar: '<svg class="adm-svg" viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="3" y="4" width="18" height="18" rx="2"/><path d="M16 2v4"/><path d="M8 2v4"/><path d="M3 10h18"/></svg>',
        clock: '<svg class="adm-svg" viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="10"/><polyline points="12 6 12 12 16 14"/></svg>',
        phone: '<svg class="adm-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M22 16.92v3a2 2 0 0 1-2.18 2 19.79 19.79 0 0 1-8.63-3.07 19.5 19.5 0 0 1-6-6 19.79 19.79 0 0 1-3.07-8.67A2 2 0 0 1 4.11 2h3a2 2 0 0 1 2 1.72 12.84 12.84 0 0 0 .7 2.81 2 2 0 0 1-.45 2.11L8.09 9.91a16 16 0 0 0 6 6l1.27-1.27a2 2 0 0 1 2.11-.45 12.84 12.84 0 0 0 2.81.7A2 2 0 0 1 22 16.92z"/></svg>',
        users: '<svg class="adm-svg" viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><path d="M22 21v-2a4 4 0 0 0-3-3.87"/><path d="M16 3.13a4 4 0 0 1 0 7.75"/></svg>',
        sparkles: '<svg class="adm-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m12 3-1.912 5.813a2 2 0 0 1-1.275 1.275L3 12l5.813 1.912a2 2 0 0 1 1.275 1.275L12 21l1.912-5.813a2 2 0 0 1 1.275-1.275L21 12l-5.813-1.912a2 2 0 0 1-1.275-1.275L12 3Z"/></svg>',
        ticket: '<svg class="adm-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M2 9a3 3 0 0 1 0 6v2a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2v-2a3 3 0 0 1 0-6V7a2 2 0 0 0-2-2H4a2 2 0 0 0-2 2Z"/></svg>',
        note: '<svg class="adm-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/><line x1="16" y1="13" x2="8" y2="13"/><line x1="16" y1="17" x2="8" y2="17"/></svg>',
        xCircle: '<svg class="adm-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="10"/><line x1="15" y1="9" x2="9" y2="15"/><line x1="9" y1="9" x2="15" y2="15"/></svg>',
        edit: '<svg class="adm-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 20h9"/><path d="M16.5 3.5a2.12 2.12 0 0 1 3 3L7 19l-4 1 1-4Z"/></svg>',
        soldOut: '<svg class="adm-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="10"/><path d="m4.9 4.9 14.2 14.2"/></svg>',
        checkCircle: '<svg class="adm-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M22 11.08V12a10 10 0 1 1-5.93-9.14"/><polyline points="22 4 12 14.01 9 11.01"/></svg>',
        trash: '<svg class="adm-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3 6h18"/><path d="M19 6v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6"/><path d="M8 6V4c0-1 1-2 2-2h4c1 0 2 1 2 2v2"/></svg>',
        receipt: '<svg class="adm-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4 2v20l2-1 2 1 2-1 2 1 2-1 2 1 2-1 2 1V2l-2 1-2-1-2 1-2-1-2 1-2-1-2 1Z"/><path d="M16 8h-6a2 2 0 1 0 0 4h4a2 2 0 1 1 0 4H8"/><path d="M12 17.5v-11"/></svg>',
        shield: '<svg class="adm-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10Z"/></svg>',
        lock: '<svg class="adm-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect width="18" height="11" x="3" y="11" rx="2" ry="2"/><path d="M7 11V7a5 5 0 0 1 10 0v4"/></svg>',
        unlock: '<svg class="adm-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect width="18" height="11" x="3" y="11" rx="2" ry="2"/><path d="M7 11V7a5 5 0 0 1 9.9-1"/></svg>',
        login: '<svg class="adm-svg" viewBox="0 0 24 24" width="12" height="12" fill="none" stroke="currentColor" stroke-width="2.1" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M15 3h4a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-4"/><polyline points="10 17 15 12 10 7"/><line x1="15" y1="12" x2="3" y2="12"/></svg>',
        compass: '<svg class="adm-svg" viewBox="0 0 24 24" width="12" height="12" fill="none" stroke="currentColor" stroke-width="2.1" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="10"/><polygon points="16.24 7.76 14.12 14.12 7.76 16.24 9.88 9.88 16.24 7.76"/></svg>',
        pin: '<svg class="adm-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M20 10c0 6-8 12-8 12s-8-6-8-12a8 8 0 0 1 16 0Z"/><circle cx="12" cy="10" r="3"/></svg>',
        monitor: '<svg class="adm-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect width="20" height="14" x="2" y="3" rx="2"/><line x1="8" y1="21" x2="16" y2="21"/><line x1="12" y1="17" x2="12" y2="21"/></svg>',
        qr: '<svg class="adm-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect width="5" height="5" x="3" y="3" rx="1"/><rect width="5" height="5" x="16" y="3" rx="1"/><rect width="5" height="5" x="3" y="16" rx="1"/><path d="M21 16h-3a2 2 0 0 0-2 2v3"/><path d="M21 21v.01"/><path d="M12 7v3a2 2 0 0 1-2 2H7"/><path d="M3 12h.01"/><path d="M12 3h.01"/><path d="M12 16v.01"/><path d="M16 12h1"/><path d="M21 12v.01"/><path d="M12 21v-1"/></svg>',
        mail: '<svg class="adm-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect width="20" height="16" x="2" y="4" rx="2"/><path d="m22 7-8.97 5.7a1.94 1.94 0 0 1-2.06 0L2 7"/></svg>',
        send: '<svg class="adm-svg" viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><line x1="22" y1="2" x2="11" y2="13"/><polygon points="22 2 15 22 11 13 2 9 22 2"/></svg>',
        bank: '<svg class="adm-svg" viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><line x1="3" y1="22" x2="21" y2="22"/><line x1="6" y1="18" x2="6" y2="11"/><line x1="10" y1="18" x2="10" y2="11"/><line x1="14" y1="18" x2="14" y2="11"/><line x1="18" y1="18" x2="18" y2="11"/><polygon points="12 2 20 7 4 7"/></svg>',
        cash: '<svg class="adm-svg" viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect width="20" height="12" x="2" y="6" rx="2"/><circle cx="12" cy="12" r="2"/><path d="M6 12h.01M18 12h.01"/></svg>',
        trophy: '<svg class="adm-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M6 9H4.5a2.5 2.5 0 0 1 0-5H6"/><path d="M18 9h1.5a2.5 2.5 0 0 0 0-5H18"/><path d="M4 22h16"/><path d="M10 14.66V17c0 .55-.47.98-.97 1.21C7.85 18.75 7 20.24 7 22"/><path d="M14 14.66V17c0 .55.47.98.97 1.21C16.15 18.75 17 20.24 17 22"/><path d="M18 2H6v7a6 6 0 0 0 12 0V2Z"/></svg>',
        zap: '<svg class="adm-svg" viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><polygon points="13 2 3 14 12 14 11 22 21 10 12 10 13 2"/></svg>',
        alert: '<svg class="adm-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m21.73 18-8-14a2 2 0 0 0-3.48 0l-8 14A2 2 0 0 0 4 21h16a2 2 0 0 0 1.73-3Z"/><path d="M12 9v4"/><path d="M12 17h.01"/></svg>'
    };

    const iconEl = (tag, svgHtml, value, className) => {
        const element = document.createElement(tag);
        if (className) element.className = className;
        element.innerHTML = svgHtml;
        const label = document.createElement('span');
        label.textContent = value;
        element.appendChild(label);
        return element;
    };

    const showToast = (msg) => {
        const toast = $('home-toast');
        if (!toast) return;
        toast.textContent = msg;
        toast.style.display = 'block';
        clearTimeout(window.__admToastTimer);
        window.__admToastTimer = setTimeout(() => { toast.style.display = 'none'; }, 3400);
    };

    const sectionLinks = [...document.querySelectorAll('#admin-tabs-nav [data-tab]')];
    const menuToggle = $('admin-nav-toggle');
    let activeSection;
    let dishesCurrentPage = 1;
    let tablesCurrentPage = 1;
    let dishesViewMode = 'grid';
    let tablesViewMode = 'grid';
    let lastDishCatSig = '';
    const DEFAULT_DISH_PREVIEW = 'https://images.unsplash.com/photo-1544025162-d76694265947?auto=format&fit=crop&w=600&q=80';

    const syncViewModeButtons = () => {
        const mode = activeSection === 'tab-tables' ? tablesViewMode : dishesViewMode;
        $('btn-adm-view-grid')?.classList.toggle('active', mode === 'grid');
        $('btn-adm-view-table')?.classList.toggle('active', mode === 'table');
    };

    function openSection(id, focusHeading = false) {
        const link = sectionLinks.find(item => item.dataset.tab === id) || sectionLinks[0];
        activeSection = link.dataset.tab;
        sectionLinks.forEach(item => {
            item.classList.toggle('active', item === link);
            if (item === link) item.setAttribute('aria-current', 'page');
            else item.removeAttribute('aria-current');
        });
        document.querySelectorAll('.admin-tab-pane').forEach(pane => {
            pane.classList.toggle('active', pane.id === activeSection);
        });
        const title = (link.querySelector('.adm-nav-title')?.textContent || link.textContent || '').trim();
        $('admin-section-group').textContent = link.closest('.admin-nav-group').querySelector('h2').textContent;
        $('admin-page-title').textContent = title;
        document.title = title + ' — Savora Admin';
        menuToggle.setAttribute('aria-expanded', 'false');

        const isDishesOrTables = activeSection === 'tab-dishes' || activeSection === 'tab-tables';
        const quickCreateBtn = $('btn-adm-quick-create');
        const quickCreateLabel = $('btn-adm-quick-create-label');
        const viewSwitch = $('adm-view-mode-switch');
        if (quickCreateBtn) {
            quickCreateBtn.hidden = !isDishesOrTables;
            if (quickCreateLabel) {
                quickCreateLabel.textContent = activeSection === 'tab-tables' ? 'Add Table' : 'Add Dish';
            }
        }
        if (viewSwitch) {
            viewSwitch.hidden = !isDishesOrTables;
            syncViewModeButtons();
        }

        if (focusHeading) {
            $('admin-page-title').focus({preventScroll: true});
            window.scrollTo(0, 0);
        }
        if (activeSection === 'tab-feedback') loadFeedback();
        if (activeSection === 'tab-ai') loadAiSettings();
    }
    sectionLinks.forEach(link => link.addEventListener('click', event => {
        if (event.ctrlKey || event.metaKey || event.shiftKey || event.altKey) return;
        event.preventDefault();
        if (location.hash !== link.hash) history.pushState(null, '', link.hash);
        openSection(link.dataset.tab, true);
    }));
    menuToggle.addEventListener('click', () => {
        menuToggle.setAttribute('aria-expanded', String(menuToggle.getAttribute('aria-expanded') !== 'true'));
    });
    window.addEventListener('popstate', () => openSection(location.hash.slice(1), true));

    let adminOverviewPollInFlight = false;
    let knownActiveOrdersMap = null;

    const loadAdminOverview = async (silent = false) => {
        if (silent && adminOverviewPollInFlight) return;
        adminOverviewPollInFlight = true;
        try {
            const res = await SavoraApp.fetchApi(`/api/admin/overview?_t=${Date.now()}`);
            const fresh = res.data || overviewData;
            const liveStatuses = new Set(['OPEN', 'PREPARING', 'SERVED']);
            const activeOrders = (fresh.orders || []).filter((o) => liveStatuses.has(o.status));

            if (knownActiveOrdersMap !== null) {
                for (const o of activeOrders) {
                    const prevQty = knownActiveOrdersMap.get(o.orderCode);
                    const nextQty = Number(o.totalQty || 0);
                    if (prevQty === undefined) {
                        showToast(`🔔 New order received from Table ${o.tableCode}: ${o.orderCode} (${nextQty} dish(es))!`);
                        break;
                    }
                    if (nextQty > prevQty) {
                        showToast(`🔔 Table ${o.tableCode} updated order ${o.orderCode} (+${nextQty - prevQty} dish)!`);
                        break;
                    }
                }
            }
            knownActiveOrdersMap = new Map(activeOrders.map((o) => [o.orderCode, Number(o.totalQty || 0)]));

            overviewData = fresh;
            overviewLoadedAtMs = Date.now();
            renderKpis();
            renderWalletApprovalsTab();
            renderRevenueCharts();
            renderOrderTableFilterOptions();
            renderLiveOrdersPanel();
            renderOrdersTable();
            renderReservationTableFilterOptions();
            renderReservationsTable();
            renderCategoryOptions();
            renderDishesTable();
            renderTablesTable();
            renderVouchersTable();
            renderUsersTable();
            renderTrackingTables();
        } catch (err) {
            if (!silent) showToast(err.message || 'Unable to load admin overview.');
        } finally {
            adminOverviewPollInFlight = false;
        }
    };

    const renderKpis = () => {
        const k = overviewData.kpis || {};
        if ($('adm-kpi-revenue')) $('adm-kpi-revenue').textContent = SavoraApp.formatCurrency(k.totalRevenue || 0);
        if ($('adm-kpi-today-revenue')) $('adm-kpi-today-revenue').textContent = `Today: ${SavoraApp.formatCurrency(k.todayRevenue || 0)}`;
        if ($('adm-kpi-orders')) $('adm-kpi-orders').textContent = String(k.paidOrdersCount || 0);
        if ($('adm-kpi-active-orders')) $('adm-kpi-active-orders').textContent = `${k.totalOrdersCount || 0} total · ${k.activeOrdersCount || 0} active`;
        if ($('adm-kpi-bookings')) $('adm-kpi-bookings').textContent = String(k.totalReservationsCount || 0);
        if ($('adm-kpi-dishes-sub')) $('adm-kpi-dishes-sub').textContent = `${k.availableDishesCount || 0} available on menu`;
        if ($('adm-kpi-tables-sub')) $('adm-kpi-tables-sub').textContent = `${k.availableTablesCount || 0} available • ${k.occupiedTablesCount || 0} occupied`;
        const navActiveOrdersBadge = $('adm-nav-active-orders');
        if (navActiveOrdersBadge) {
            const activeCnt = Number(k.activeOrdersCount || 0);
            navActiveOrdersBadge.hidden = activeCnt <= 0;
            navActiveOrdersBadge.textContent = String(activeCnt);
        }
    };

    // 0. Interactive Daily Revenue & Payment Channel Charts
    const renderRevenueCharts = () => {
        const dailyBox = $('adm-daily-revenue-chart');
        const breakdownBox = $('adm-payment-breakdown-chart');
        const chartKpis = $('adm-chart-kpis');
        if (!dailyBox || !breakdownBox) return;

        const paidOrders = (overviewData.orders || []).filter(
            (o) => o.status === 'PAID' || o.status === 'CLOSED'
        );

        // Build last 7 days array ending today
        const days = [];
        const now = new Date();
        for (let i = 6; i >= 0; i--) {
            const d = new Date(now.getFullYear(), now.getMonth(), now.getDate() - i);
            const yyyy = d.getFullYear();
            const mm = String(d.getMonth() + 1).padStart(2, '0');
            const dd = String(d.getDate()).padStart(2, '0');
            const key = `${yyyy}-${mm}-${dd}`;
            const label = d.toLocaleDateString('en-GB', { day: '2-digit', month: '2-digit' });
            const weekday = d.toLocaleDateString('en-US', { weekday: 'short' });
            days.push({ key, label: `${weekday} ${label}`, revenue: 0, bills: 0, isToday: i === 0 });
        }

        let bankRevenue = 0;
        let cashRevenue = 0;
        let otherRevenue = 0;
        let olderHistoryRevenue = 0;
        let olderHistoryBills = 0;
        const dishRevMap = {};

        paidOrders.forEach((o) => {
            const amt = Number(o.totalAmount || 0);
            const rawDate = (o.closedAt || o.createdAt || '').slice(0, 10);
            const daySlot = days.find((d) => d.key === rawDate);
            if (daySlot) {
                daySlot.revenue += amt;
                daySlot.bills += 1;
            } else {
                // Không dồn đơn cũ hơn 7 ngày vào cột đầu tiên (VĐ-UI-04)
                olderHistoryRevenue += amt;
                olderHistoryBills += 1;
            }

            if (o.paymentMethod === 'BANK_TRANSFER') {
                bankRevenue += amt;
            } else if (o.paymentMethod === 'CASH') {
                cashRevenue += amt;
            } else {
                otherRevenue += amt;
            }

            (o.items || []).forEach((it) => {
                const name = it.dishName || 'Dish';
                if (!dishRevMap[name]) dishRevMap[name] = { qty: 0, rev: 0 };
                dishRevMap[name].qty += Number(it.quantity || 1);
                dishRevMap[name].rev += Number(it.lineTotal || 0);
            });
        });

        const grandRevenue = bankRevenue + cashRevenue + otherRevenue;
        const totalRev = Math.max(1, grandRevenue);
        const maxDayRev = Math.max(1, ...days.map((d) => d.revenue));
        const avgBill = paidOrders.length ? Math.round(grandRevenue / paidOrders.length) : 0;

        if (chartKpis) {
            chartKpis.innerHTML = `
                <span class="adm-chart-pill">Average invoice: <strong>${SavoraApp.formatCurrency(avgBill)}</strong></span>
                <span class="adm-chart-pill">Peak day (7d): <strong>${SavoraApp.formatCurrency(Math.max(...days.map(d => d.revenue)))}</strong></span>
                ${olderHistoryBills > 0 ? `<span class="adm-chart-pill">Earlier: <strong>${olderHistoryBills} bill(s)</strong> (${SavoraApp.formatCurrency(olderHistoryRevenue)})</span>` : ''}
            `;
        }

        dailyBox.innerHTML = `
            <div class="adm-bars-grid">
                ${days.map((d) => {
                    const heightPct = (d.revenue / maxDayRev) * 100;
                    const shortAmt = d.revenue >= 1000000
                        ? `${(d.revenue / 1000000).toFixed(2)}M`
                        : (d.revenue > 0 ? `${Math.round(d.revenue / 1000)}k` : '0');
                    return `
                        <div class="adm-bar-col" title="${escapeHtml(d.label)}: ${SavoraApp.formatCurrency(d.revenue)} (${d.bills} paid bill(s))">
                            <span class="adm-bar-amount">${shortAmt}</span>
                            <div class="adm-bar-track">
                                <div class="adm-bar-fill ${d.isToday ? 'is-today' : ''}" style="height: ${heightPct}%;"></div>
                            </div>
                        </div>
                    `;
                }).join('')}
            </div>
            <div class="adm-bar-labels">
                ${days.map((d) => `
                    <div>
                        <div class="adm-bar-day">${d.isToday ? 'Today' : escapeHtml(d.label)}</div>
                        <div class="adm-bar-bills">${d.bills} bill${d.bills === 1 ? '' : 's'}</div>
                    </div>
                `).join('')}
            </div>
        `;

        const bankPct = grandRevenue > 0 ? Math.round((bankRevenue / totalRev) * 100) : 0;
        const otherPct = grandRevenue > 0 ? Math.round((otherRevenue / totalRev) * 100) : 0;
        const cashPct = (grandRevenue > 0 && cashRevenue > 0) ? Math.max(0, 100 - bankPct - otherPct) : 0;

        const topDishes = Object.entries(dishRevMap)
            .sort((a, b) => b[1].rev - a[1].rev)
            .slice(0, 3);

        breakdownBox.innerHTML = `
            <div class="adm-breakdown-section">
                <div class="adm-breakdown-item">
                    <div class="adm-breakdown-head">
                        <span class="adm-inline-icon">${SVG_ICONS.bank} <span>VietQR Bank Transfer</span></span>
                        <span style="color:#1565c0;">${SavoraApp.formatCurrency(bankRevenue)} (${bankPct}%)</span>
                    </div>
                    <div class="adm-progress-track">
                        <div class="adm-progress-fill" style="width:${bankPct}%;background:linear-gradient(90deg,#1976d2,#42a5f5);"></div>
                    </div>
                </div>

                <div class="adm-breakdown-item">
                    <div class="adm-breakdown-head">
                        <span class="adm-inline-icon">${SVG_ICONS.cash} <span>Cash Payment</span></span>
                        <span style="color:#2e7d32;">${SavoraApp.formatCurrency(cashRevenue)} (${cashPct}%)</span>
                    </div>
                    <div class="adm-progress-track">
                        <div class="adm-progress-fill" style="width:${cashPct}%;background:linear-gradient(90deg,#2e7d32,#66bb6a);"></div>
                    </div>
                </div>

                ${otherRevenue > 0 ? `
                <div class="adm-breakdown-item">
                    <div class="adm-breakdown-head">
                        <span class="adm-inline-icon">${SVG_ICONS.clock} <span>Other / Legacy Settlement</span></span>
                        <span style="color:#b45309;">${SavoraApp.formatCurrency(otherRevenue)} (${otherPct}%)</span>
                    </div>
                    <div class="adm-progress-track">
                        <div class="adm-progress-fill" style="width:${otherPct}%;background:linear-gradient(90deg,#ed6c02,#ffb74d);"></div>
                    </div>
                </div>` : ''}
            </div>

            <div class="adm-top-dishes-box">
                <div class="adm-inline-icon adm-inline-icon--accent" style="font-size:0.74rem;font-weight:800;color:var(--text-muted);text-transform:uppercase;margin-bottom:6px;">
                    ${SVG_ICONS.trophy} <span>Top Revenue Dishes</span>
                </div>
                ${topDishes.length ? topDishes.map(([name, info], idx) => `
                    <div class="adm-top-dish-row">
                        <span style="font-weight:700;">${idx + 1}. ${escapeHtml(name)} <small style="color:var(--text-muted);">(${Number(info.qty)}x)</small></span>
                        <strong style="color:var(--primary-color);">${SavoraApp.formatCurrency(info.rev)}</strong>
                    </div>
                `).join('') : `<div style="font-size:0.78rem;color:var(--text-muted);">No paid dishes recorded yet.</div>`}
            </div>
        `;
    };

    // 1. Live Incoming Table Orders & Billing Invoices (with Filter by Table, Status, and Search)
    const renderLiveOrdersPanel = () => {
        const pillsEl = $('adm-order-table-pills');
        const gridEl = $('adm-live-orders-grid');
        const sumEl = $('adm-live-orders-summary');
        const tbSel = $('adm-order-table-filter');
        const selectedTable = tbSel?.value || 'ALL';

        const liveStatuses = new Set(['OPEN', 'PREPARING', 'SERVED']);
        const allLive = (overviewData.orders || []).filter((o) => liveStatuses.has(o.status));
        const liveByTable = new Map();
        allLive.forEach((o) => {
            if (!liveByTable.has(o.tableCode)) liveByTable.set(o.tableCode, o);
        });

        if (sumEl) {
            sumEl.innerHTML = `<strong>${allLive.length}</strong> active table order(s) across <strong>${liveByTable.size}</strong> table(s)`;
        }

        if (pillsEl) {
            const tableCodes = (overviewData.tables || []).map((t) => t.tableCode).filter(Boolean);
            const pills = [
                `<button type="button" class="adm-table-filter-pill ${selectedTable === 'ALL' ? 'active' : ''}" data-adm-table="ALL">All Tables (${allLive.length} Live)</button>`,
                ...tableCodes.map((code) => {
                    const hasLive = liveByTable.has(code);
                    return `
                        <button type="button" class="adm-table-filter-pill ${hasLive ? 'has-live' : ''} ${selectedTable === code ? 'active' : ''}" data-adm-table="${escapeHtml(code)}">
                            ${hasLive ? '<span class="adm-table-live-dot" aria-hidden="true"></span>' : ''}
                            <span>${escapeHtml(code)}</span>
                        </button>`;
                })
            ];
            pillsEl.innerHTML = pills.join('');
            pillsEl.querySelectorAll('[data-adm-table]').forEach((btn) => {
                btn.onclick = () => {
                    if (tbSel) tbSel.value = btn.dataset.admTable || 'ALL';
                    ordersCurrentPage = 1;
                    renderLiveOrdersPanel();
                    renderOrdersTable();
                };
            });
        }

        if (!gridEl) return;
        const visibleLive = selectedTable === 'ALL'
            ? allLive
            : allLive.filter((o) => o.tableCode === selectedTable);

        if (!visibleLive.length) {
            gridEl.innerHTML = `<div style="grid-column:1 / -1;text-align:center;padding:18px;font-size:0.84rem;color:var(--text-muted);background:var(--subtle-surface);border-radius:10px;border:1px dashed var(--border-color);">No active incoming orders${selectedTable === 'ALL' ? '' : ` on Table ${escapeHtml(selectedTable)}`} right now. New QR/Waiter table orders appear automatically.</div>`;
            return;
        }

        gridEl.innerHTML = visibleLive.map((o) => {
            const itemsHtml = (o.items || []).map((i) => `
                <div class="adm-live-item-row">
                    <span><strong>${Number(i.quantity)}x</strong> ${escapeHtml(i.dishName)}</span>
                    <span class="adm-badge ${i.itemStatus === 'SERVED' ? 'adm-badge-green' : (i.itemStatus === 'READY' ? 'adm-badge-blue' : 'adm-badge-amber')}">${escapeHtml(i.itemStatus)}</span>
                </div>
            `).join('') || `<div style="color:var(--text-muted);">No dishes yet</div>`;
            const stBadge = o.status === 'SERVED' ? 'adm-badge-green' : (o.status === 'PREPARING' ? 'adm-badge-amber' : 'adm-badge-blue');
            return `
                <article class="adm-live-order-card">
                    <div class="adm-live-order-head">
                        <div>
                            <div class="adm-live-table-num">TABLE ${escapeHtml(o.tableCode)}</div>
                            <div style="font-size:0.74rem;color:var(--text-muted);">${escapeHtml(o.tableName || '')} ${o.area ? `• ${escapeHtml(o.area)}` : ''}</div>
                        </div>
                        <span class="adm-badge ${stBadge}">${escapeHtml(o.status)}</span>
                    </div>
                    <div style="font-size:0.77rem;display:flex;justify-content:space-between;gap:8px;flex-wrap:wrap;">
                        <span><strong>${escapeHtml(o.orderCode)}</strong> • ${escapeHtml(o.guestName || 'Guest')}</span>
                        <span style="color:var(--text-muted);">${escapeHtml(o.createdAt || '')}</span>
                    </div>
                    ${o.eventDiscountLabel ? `<div><span class="adm-badge adm-badge-green">🎉 ${escapeHtml(o.eventDiscountLabel)}</span></div>` : ''}
                    <div class="adm-live-items-list">${itemsHtml}</div>
                    <div class="adm-live-order-foot">
                        <div>
                            <div style="font-size:0.71rem;color:var(--text-muted);">Running Total ${Number(o.discountAmount || 0) > 0 ? `(-${SavoraApp.formatCurrency(o.discountAmount)})` : ''}</div>
                            <strong style="color:var(--primary-color);font-size:0.95rem;">${SavoraApp.formatCurrency(o.totalAmount)}</strong>
                        </div>
                        <button type="button" class="adm-btn-xs btn-live-view-bill" data-id="${Number(o.orderId)}">${SVG_ICONS.receipt} <span>View Order</span></button>
                    </div>
                </article>
            `;
        }).join('');

        gridEl.querySelectorAll('.btn-live-view-bill').forEach((btn) => {
            btn.onclick = () => {
                const order = (overviewData.orders || []).find((x) => String(x.orderId) === String(btn.dataset.id));
                if (order) openAdminInvoiceModal(order);
            };
        });
    };

    const renderOrderTableFilterOptions = () => {
        const sel = $('adm-order-table-filter');
        if (!sel) return;
        const currentVal = sel.value || 'ALL';

        const tableMap = new Map();
        (overviewData.tables || []).forEach((t) => {
            if (t.tableCode) {
                tableMap.set(t.tableCode, `${t.tableCode} — ${t.tableName || ''} (${t.area || ''})`);
            }
        });
        (overviewData.orders || []).forEach((o) => {
            if (o.tableCode && !tableMap.has(o.tableCode)) {
                tableMap.set(o.tableCode, o.tableCode);
            }
        });

        const countByTable = {};
        (overviewData.orders || []).forEach((o) => {
            const c = o.tableCode || 'TAKEAWAY';
            countByTable[c] = (countByTable[c] || 0) + 1;
        });

        const options = [`<option value="ALL">All Tables (${(overviewData.orders || []).length} bills)</option>`];
        Array.from(tableMap.entries()).forEach(([code, label]) => {
            const cnt = countByTable[code] || 0;
            options.push(`<option value="${escapeHtml(code)}">${escapeHtml(label)} (${cnt} bill${cnt === 1 ? '' : 's'})</option>`);
        });

        sel.innerHTML = options.join('');
        if ([...tableMap.keys(), 'ALL'].includes(currentVal)) {
            sel.value = currentVal;
        }
    };

    let ordersCurrentPage = 1;
    const ORDERS_PAGE_SIZE = 10;

    const renderOrdersTable = () => {
        const tbody = $('adm-orders-tbody');
        if (!tbody) return;
        const q = ($('adm-order-search')?.value || '').trim().toLowerCase();
        const st = $('adm-order-status-filter')?.value || 'ALL';
        const tb = $('adm-order-table-filter')?.value || 'ALL';
        const fromDate = $('adm-order-from')?.value || '';
        const toDate = $('adm-order-to')?.value || '';

        const filtered = (overviewData.orders || []).filter((o) => {
            const matchSt = st === 'ALL' || o.status === st;
            const matchTb = tb === 'ALL' || o.tableCode === tb;
            const matchQ = !q || [o.orderCode, o.tableCode, o.guestName, o.reservationCode, o.eventOccasion].filter(Boolean).join(' ').toLowerCase().includes(q);
            const orderDate = (o.closedAt || o.createdAt || '').slice(0, 10);
            const matchFrom = !fromDate || (orderDate && orderDate >= fromDate);
            const matchTo = !toDate || (orderDate && orderDate <= toDate);
            return matchSt && matchTb && matchQ && matchFrom && matchTo;
        });

        const sumFiltered = filtered.reduce((acc, o) => acc + Number(o.totalAmount || 0), 0);
        if ($('adm-order-filter-summary')) {
            $('adm-order-filter-summary').innerHTML = `${tb === 'ALL' ? 'All Tables' : `Table <strong>${escapeHtml(tb)}</strong>`}: <strong>${filtered.length}</strong> bill(s) • Total: <strong>${SavoraApp.formatCurrency(sumFiltered)}</strong>`;
        }

        const totalPages = Math.max(1, Math.ceil(filtered.length / ORDERS_PAGE_SIZE));
        if (ordersCurrentPage > totalPages) ordersCurrentPage = totalPages;
        if (ordersCurrentPage < 1) ordersCurrentPage = 1;
        const pageSlice = filtered.slice((ordersCurrentPage - 1) * ORDERS_PAGE_SIZE, ordersCurrentPage * ORDERS_PAGE_SIZE);

        if (!pageSlice.length) {
            tbody.innerHTML = `<tr><td colspan="11" style="text-align:center;padding:24px;color:var(--text-muted);">No invoices found for ${tb === 'ALL' ? 'the current filter' : `Table ${escapeHtml(tb)}`}.</td></tr>`;
            if ($('adm-orders-pagination')) $('adm-orders-pagination').innerHTML = '';
            return;
        }

        tbody.innerHTML = pageSlice.map((o) => {
            const stBadge = o.status === 'PAID' ? 'adm-badge-green'
                : (o.status === 'OPEN' || o.status === 'PREPARING' ? 'adm-badge-amber' : 'adm-badge-gray');
            const itemsSummary = (o.items || []).map((i) => `${Number(i.quantity)}x ${i.dishName || ''}`).join(', ') || 'No items';
            return `
                <tr>
                    <td><strong>${escapeHtml(o.orderCode)}</strong></td>
                    <td><span class="adm-badge adm-badge-blue">${escapeHtml(o.tableCode)}</span></td>
                    <td>
                        <strong>${escapeHtml(o.guestName)}</strong>
                        ${o.reservationCode ? `<div style="font-size:0.72rem;color:var(--text-muted);">Booking: ${escapeHtml(o.reservationCode)}</div>` : ''}
                        ${o.eventDiscountLabel ? `<div style="font-size:0.7rem;color:#059669;font-weight:700;">🎉 ${escapeHtml(o.eventDiscountLabel)}</div>` : ''}
                    </td>
                    <td style="max-width:240px;">
                        <div style="font-weight:700;">${Number(o.totalQty || 0)} dish(es)</div>
                        <div style="font-size:0.73rem;color:var(--text-muted);white-space:nowrap;overflow:hidden;text-overflow:ellipsis;" title="${escapeHtml(itemsSummary)}">${escapeHtml(itemsSummary)}</div>
                    </td>
                    <td>${SavoraApp.formatCurrency(o.subtotalAmount)}</td>
                    <td style="color:#2e7d32;">
                        -${SavoraApp.formatCurrency(o.discountAmount)}
                        ${o.voucherCode ? `<div style="font-size:0.68rem;">${escapeHtml(o.voucherCode)} (-${Number(o.discountPercent || 0)}%)</div>` : ''}
                    </td>
                    <td><strong style="color:var(--primary-color);">${SavoraApp.formatCurrency(o.totalAmount)}</strong></td>
                    <td>
                        <span class="adm-badge adm-badge-purple">${escapeHtml(o.paymentMethod)}</span>
                        ${o.transactionRef ? `<div style="font-size:0.68rem;color:var(--text-muted);">${escapeHtml(o.transactionRef)}</div>` : ''}
                    </td>
                    <td><span class="adm-badge ${stBadge}">${escapeHtml(o.status)}</span></td>
                    <td style="font-size:0.74rem;color:var(--text-muted);">${escapeHtml(o.closedAt || o.createdAt)}</td>
                    <td>
                        <button type="button" class="adm-btn-xs btn-view-invoice" data-id="${Number(o.orderId)}">${SVG_ICONS.receipt} <span>View Bill</span></button>
                    </td>
                </tr>
            `;
        }).join('');

        tbody.querySelectorAll('.btn-view-invoice').forEach((btn) => {
            btn.onclick = () => {
                const order = (overviewData.orders || []).find((x) => String(x.orderId) === String(btn.dataset.id));
                if (order) openAdminInvoiceModal(order);
            };
        });

        buildPaginationHtml('adm-orders-pagination', filtered.length, ordersCurrentPage, ORDERS_PAGE_SIZE, 'invoices', (newPage) => {
            ordersCurrentPage = newPage;
            renderOrdersTable();
        });
    };

    const openAdminInvoiceModal = (o) => {
        const modal = $('admin-bill-modal');
        if (!modal) return;
        if ($('adm-bill-table-badge')) {
            $('adm-bill-table-badge').textContent = `TABLE: ${o.tableCode} — ${o.tableName || ''} (${o.area || 'Main Hall'})`;
        }
        if ($('adm-bill-meta')) {
            $('adm-bill-meta').innerHTML = `
                <div><strong>Bill / Order No:</strong> ${escapeHtml(o.orderCode)}</div>
                <div><strong>Status:</strong> ${escapeHtml(o.status)} (${escapeHtml(o.paymentMethod)})</div>
                <div><strong>Guest:</strong> ${escapeHtml(o.guestName)}</div>
                <div><strong>Timestamp:</strong> ${escapeHtml(o.closedAt || o.createdAt)}</div>
                ${o.eventDiscountLabel ? `<div style="grid-column:1 / -1;"><strong>Event Discount:</strong> <span style="color:#059669;font-weight:700;">🎉 ${escapeHtml(o.eventDiscountLabel)}</span></div>` : ''}
                ${o.transactionRef ? `<div style="grid-column:1 / -1;"><strong>Transaction Ref:</strong> ${escapeHtml(o.transactionRef)}</div>` : ''}
            `;
        }
        if ($('adm-bill-items')) {
            $('adm-bill-items').innerHTML = (o.items || []).map((i) => `
                <tr>
                    <td><strong>${escapeHtml(i.dishName)}</strong></td>
                    <td style="text-align:center;font-weight:700;">${Number(i.quantity)}</td>
                    <td style="text-align:right;">${SavoraApp.formatCurrency(i.unitPrice)}</td>
                    <td style="text-align:right;font-weight:700;">${SavoraApp.formatCurrency(i.lineTotal)}</td>
                </tr>
            `).join('');
        }
        if ($('adm-bill-totals')) {
            $('adm-bill-totals').innerHTML = `
                <div class="qr-bill-row"><span>Subtotal:</span><strong>${SavoraApp.formatCurrency(o.subtotalAmount)}</strong></div>
                <div class="qr-bill-row"><span>Discount ${o.voucherCode ? `(${escapeHtml(o.voucherCode)} -${Number(o.discountPercent || 0)}%)` : ''}${o.eventDiscountLabel ? ` ${o.voucherCode ? '+ ' : '('}${escapeHtml(o.eventDiscountLabel)}${o.voucherCode ? '' : ')'}` : ''}:</span><strong style="color:#2e7d32;">-${SavoraApp.formatCurrency(o.discountAmount)}</strong></div>
                <div class="qr-bill-row qr-bill-row--total" style="font-size:1.05rem;margin-top:6px;padding-top:8px;border-top:1.5px solid var(--border-color);">
                    <span>TOTAL BILL AMOUNT:</span>
                    <span style="color:#d32f2f;font-weight:800;">${SavoraApp.formatCurrency(o.totalAmount)}</span>
                </div>
            `;
        }
        modal.style.display = 'flex';
    };

    $('btn-adm-bill-close')?.addEventListener('click', () => {
        if ($('admin-bill-modal')) $('admin-bill-modal').style.display = 'none';
    });
    $('btn-adm-bill-print')?.addEventListener('click', () => window.print());
    $('adm-order-search')?.addEventListener('input', () => { ordersCurrentPage = 1; renderOrdersTable(); });
    $('adm-order-from')?.addEventListener('change', () => { ordersCurrentPage = 1; renderOrdersTable(); });
    $('adm-order-to')?.addEventListener('change', () => { ordersCurrentPage = 1; renderOrdersTable(); });
    $('adm-order-table-filter')?.addEventListener('change', () => { ordersCurrentPage = 1; renderLiveOrdersPanel(); renderOrdersTable(); });
    $('adm-order-status-filter')?.addEventListener('change', () => { ordersCurrentPage = 1; renderOrdersTable(); });

    // 1B. Online Table Reservations Filtered by Dining Table (with Pagination)
    let resCurrentPage = 1;
    const RES_PAGE_SIZE = 8;

    const renderReservationTableFilterOptions = () => {
        const sel = $('adm-res-table-filter');
        if (!sel) return;
        const currentVal = sel.value || 'ALL';

        const tableMap = new Map();
        (overviewData.tables || []).forEach((t) => {
            if (t.tableCode) {
                tableMap.set(t.tableCode, `${t.tableCode} — ${t.tableName || ''} (${t.area || ''})`);
            }
        });
        (overviewData.reservations || []).forEach((r) => {
            if (r.tableCode && !tableMap.has(r.tableCode)) {
                tableMap.set(r.tableCode, r.tableCode);
            }
        });

        const countByTable = {};
        (overviewData.reservations || []).forEach((r) => {
            const c = r.tableCode || 'TBD';
            countByTable[c] = (countByTable[c] || 0) + 1;
        });

        const options = [`<option value="ALL">All Dining Tables (${(overviewData.reservations || []).length} bookings)</option>`];
        Array.from(tableMap.entries()).forEach(([code, label]) => {
            const cnt = countByTable[code] || 0;
            options.push(`<option value="${escapeHtml(code)}">${escapeHtml(label)} (${cnt} booking${cnt === 1 ? '' : 's'})</option>`);
        });

        sel.innerHTML = options.join('');
        if ([...tableMap.keys(), 'ALL'].includes(currentVal)) {
            sel.value = currentVal;
        }
    };

    const renderReservationsTable = () => {
        const tbody = $('adm-reservations-tbody');
        if (!tbody) return;

        const q = ($('adm-res-search')?.value || '').trim().toLowerCase();
        const tb = $('adm-res-table-filter')?.value || 'ALL';
        const st = $('adm-res-status-filter')?.value || 'ALL';

        const filtered = (overviewData.reservations || []).filter((r) => {
            const matchTb = tb === 'ALL' || r.tableCode === tb;
            const matchSt = st === 'ALL' || r.status === st;
            const matchQ = !q || [r.reservationCode, r.tableCode, r.customerName, r.customerPhone, r.specialRequest, r.cancelReason]
                .filter(Boolean).join(' ').toLowerCase().includes(q);
            return matchTb && matchSt && matchQ;
        });

        if ($('adm-res-filter-summary')) {
            const activeCnt = filtered.filter((r) => r.status === 'CONFIRMED' || r.status === 'SEATED' || r.status === 'PENDING').length;
            const cancelCnt = filtered.filter((r) => r.status === 'CANCELLED').length;
            $('adm-res-filter-summary').innerHTML = `${tb === 'ALL' ? 'All Tables' : `Table <strong>${escapeHtml(tb)}</strong>`}: <strong>${filtered.length}</strong> booking(s) • <strong>${activeCnt}</strong> Active • <strong>${cancelCnt}</strong> Cancelled`;
        }

        const totalPages = Math.max(1, Math.ceil(filtered.length / RES_PAGE_SIZE));
        if (resCurrentPage > totalPages) resCurrentPage = totalPages;
        const slice = filtered.slice((resCurrentPage - 1) * RES_PAGE_SIZE, resCurrentPage * RES_PAGE_SIZE);

        if (!slice.length) {
            tbody.innerHTML = `<tr><td colspan="8" style="text-align:center;padding:24px;color:var(--text-muted);">No table reservations found for ${tb === 'ALL' ? 'the selected filter' : `Table ${escapeHtml(tb)}`}.</td></tr>`;
            if ($('adm-reservations-pagination')) $('adm-reservations-pagination').innerHTML = '';
            return;
        }

        tbody.innerHTML = slice.map((r) => {
            const stBadge = r.status === 'CONFIRMED' ? 'adm-badge-green'
                : (r.status === 'SEATED' ? 'adm-badge-blue'
                : (r.status === 'CANCELLED' ? 'adm-badge-red'
                : (r.status === 'PENDING' ? 'adm-badge-amber' : 'adm-badge-gray')));

            return `
                <tr>
                    <td style="white-space:nowrap;"><strong>${escapeHtml(r.reservationCode)}</strong></td>
                    <td>
                        <span class="adm-badge adm-badge-blue">${escapeHtml(r.tableCode)}</span>
                        <div style="font-size:0.71rem;color:var(--text-muted);margin-top:2px;white-space:nowrap;">${escapeHtml(r.area || '')}</div>
                    </td>
                    <td style="white-space:nowrap;">
                        <div class="adm-inline-icon"><strong>${SVG_ICONS.calendar}</strong><strong>${escapeHtml(r.reservationDate)}</strong></div>
                        <div class="adm-inline-icon adm-inline-icon--accent" style="font-size:0.75rem;color:var(--primary-color);font-weight:700;margin-top:2px;">${SVG_ICONS.clock}<span>${escapeHtml(r.timeSlot)}</span></div>
                    </td>
                    <td>
                        <strong>${escapeHtml(r.customerName)}</strong>
                        <div class="adm-inline-icon" style="font-size:0.73rem;color:var(--text-muted);margin-top:2px;">${SVG_ICONS.phone}<span>${escapeHtml(r.customerPhone || '—')}</span></div>
                    </td>
                    <td>
                        <div class="adm-inline-icon"><strong>${SVG_ICONS.users}</strong><strong>${Number(r.guestCount)} Guests</strong> <small style="color:var(--text-muted);">(${Number(r.adultCount || r.guestCount)}A, ${Number(r.childCount || 0)}C)</small></div>
                        ${r.occasion ? `<div class="adm-inline-icon" style="font-size:0.72rem;color:var(--text-muted);margin-top:2px;">${SVG_ICONS.sparkles}<span>${escapeHtml(r.occasion)}</span></div>` : ''}
                    </td>
                    <td>
                        ${r.voucherCode ? `<span class="adm-badge adm-badge-amber adm-inline-icon">${SVG_ICONS.ticket}<span>${escapeHtml(r.voucherCode)} (-${Number(r.discountPercent || 0)}%)</span></span>` : `<span style="color:var(--text-muted);font-size:0.75rem;">None</span>`}
                        ${Number(r.depositAmount || 0) > 0 ? `<div style="font-size:0.71rem;margin-top:3px;font-weight:700;color:#2e7d32;">Deposit: ${SavoraApp.formatCurrency(r.depositAmount)} (${escapeHtml(r.depositStatus)})</div>` : ''}
                    </td>
                    <td style="max-width:210px;">
                        <div class="adm-inline-icon" style="font-size:0.76rem;align-items:flex-start;max-width:210px;">${SVG_ICONS.note}<span>${r.specialRequest && r.specialRequest.trim() ? escapeHtml(r.specialRequest) : '<span style="color:var(--text-muted);">No special note</span>'}</span></div>
                        ${r.status === 'CANCELLED' ? `<div class="adm-cancel-reason">${SVG_ICONS.xCircle}<span>Cancel Reason: "${escapeHtml(r.cancelReason || 'Cancelled by customer')}"</span></div>` : ''}
                    </td>
                    <td><span class="adm-badge ${stBadge}">${escapeHtml(r.status)}</span></td>
                </tr>
            `;
        }).join('');

        buildPaginationHtml('adm-reservations-pagination', filtered.length, resCurrentPage, RES_PAGE_SIZE, 'bookings', (newPage) => {
            resCurrentPage = newPage;
            renderReservationsTable();
        });
    };

    $('adm-res-search')?.addEventListener('input', () => {
        resCurrentPage = 1;
        renderReservationsTable();
    });
    $('adm-res-table-filter')?.addEventListener('change', () => {
        resCurrentPage = 1;
        renderReservationsTable();
    });
    $('adm-res-status-filter')?.addEventListener('change', () => {
        resCurrentPage = 1;
        renderReservationsTable();
    });

    const buildPaginationHtml = (containerId, totalItems, currentPage, pageSize, labelNoun, onPageSelect) => {
        const box = $(containerId);
        if (!box) return;
        if (totalItems === 0) {
            box.innerHTML = '';
            return;
        }
        const totalPages = Math.max(1, Math.ceil(totalItems / pageSize));
        const safePage = Math.min(totalPages, Math.max(1, currentPage));
        const startIdx = (safePage - 1) * pageSize + 1;
        const endIdx = Math.min(totalItems, safePage * pageSize);

        const pageButtons = [];
        pageButtons.push(`<button type="button" class="adm-page-btn" data-page="${safePage - 1}" ${safePage <= 1 ? 'disabled' : ''}>« Prev</button>`);

        const maxVisible = 5;
        let startPage = Math.max(1, safePage - 2);
        let endPage = Math.min(totalPages, startPage + maxVisible - 1);
        if (endPage - startPage + 1 < maxVisible) {
            startPage = Math.max(1, endPage - maxVisible + 1);
        }

        for (let p = startPage; p <= endPage; p++) {
            pageButtons.push(`<button type="button" class="adm-page-btn ${p === safePage ? 'active' : ''}" data-page="${p}">${p}</button>`);
        }

        pageButtons.push(`<button type="button" class="adm-page-btn" data-page="${safePage + 1}" ${safePage >= totalPages ? 'disabled' : ''}>Next »</button>`);

        box.innerHTML = `
            <div class="adm-page-info">
                Showing <strong>${startIdx}–${endIdx}</strong> of <strong>${totalItems}</strong> ${labelNoun} (Page ${safePage}/${totalPages})
            </div>
            <div class="adm-page-controls">
                ${pageButtons.join('')}
            </div>
        `;

        box.querySelectorAll('.adm-page-btn').forEach((btn) => {
            btn.onclick = () => {
                if (btn.disabled) return;
                const targetPage = parseInt(btn.dataset.page, 10);
                if (targetPage >= 1 && targetPage <= totalPages) {
                    onPageSelect(targetPage);
                }
            };
        });
    };

    // 2. Menu & Dishes (Style 3 Gallery Grid + Compact Table + Pagination + Create/Edit Modals)
    const renderCategoryOptions = () => {
        const cats = overviewData.categories || [];
        const catSig = cats.map((c) => `${c.categoryId}:${c.categoryName}`).join('|');
        if (catSig === lastDishCatSig) return;
        lastDishCatSig = catSig;

        const formSel = $('adm-dish-category');
        if (formSel) {
            const prevFormVal = formSel.value;
            formSel.innerHTML = cats.map((c) =>
                `<option value="${Number(c.categoryId)}">${escapeHtml(c.categoryName)}</option>`
            ).join('');
            if (prevFormVal && cats.some((c) => String(c.categoryId) === String(prevFormVal))) {
                formSel.value = prevFormVal;
            }
        }

        const filterSel = $('adm-dish-filter-cat');
        if (filterSel) {
            const prevFilterVal = filterSel.value || 'ALL';
            filterSel.innerHTML = '<option value="ALL">All Categories</option>' + cats.map((c) =>
                `<option value="${escapeHtml(c.categoryName)}">${escapeHtml(c.categoryName)}</option>`
            ).join('');
            if (cats.some((c) => c.categoryName === prevFilterVal)) {
                filterSel.value = prevFilterVal;
            } else {
                filterSel.value = 'ALL';
            }
        }
    };

    const resetDishFormToCreateMode = () => {
        $('adm-dish-form')?.reset();
        if ($('adm-dish-id')) $('adm-dish-id').value = '';
        if ($('adm-dish-file')) $('adm-dish-file').value = '';
        if ($('adm-upload-status')) $('adm-upload-status').style.display = 'none';
        if ($('adm-dish-preview')) $('adm-dish-preview').src = DEFAULT_DISH_PREVIEW;
        const head = $('adm-dish-modal-head');
        if (head) {
            head.classList.remove('is-edit-mode');
            head.classList.add('is-create-mode');
        }
        if ($('adm-dish-mode-pill')) $('adm-dish-mode-pill').textContent = 'NEW DISH';
        if ($('adm-dish-form-title')) $('adm-dish-form-title').textContent = 'Add New Menu Dish';
        if ($('btn-adm-dish-save-label')) $('btn-adm-dish-save-label').textContent = 'Create Menu Dish';
    };

    const openDishModal = (dish = null) => {
        const modal = $('adm-dish-modal');
        if (!modal) return;
        if (!dish) {
            resetDishFormToCreateMode();
        } else {
            if ($('adm-dish-file')) $('adm-dish-file').value = '';
            if ($('adm-upload-status')) $('adm-upload-status').style.display = 'none';
            if ($('adm-dish-id')) $('adm-dish-id').value = dish.dishId;
            if ($('adm-dish-name')) $('adm-dish-name').value = dish.dishName || '';
            if ($('adm-dish-category')) $('adm-dish-category').value = dish.categoryId || '';
            if ($('adm-dish-prep')) $('adm-dish-prep').value = dish.prepTime || 15;
            if ($('adm-dish-price')) $('adm-dish-price').value = dish.price || '';
            if ($('adm-dish-discount')) $('adm-dish-discount').value = dish.discountPrice || '';
            if ($('adm-dish-status')) $('adm-dish-status').value = dish.status || 'AVAILABLE';
            if ($('adm-dish-signature')) $('adm-dish-signature').value = String(Boolean(dish.isSignature));
            if ($('adm-dish-thumb')) $('adm-dish-thumb').value = dish.thumbnailUrl || '';
            if ($('adm-dish-preview')) {
                $('adm-dish-preview').src = dish.thumbnailUrl
                    ? (window.SavoraApp?.safeMediaUrl ? window.SavoraApp.safeMediaUrl(dish.thumbnailUrl) : dish.thumbnailUrl)
                    : DEFAULT_DISH_PREVIEW;
            }
            if ($('adm-dish-desc')) $('adm-dish-desc').value = dish.description || '';

            const head = $('adm-dish-modal-head');
            if (head) {
                head.classList.remove('is-create-mode');
                head.classList.add('is-edit-mode');
            }
            if ($('adm-dish-mode-pill')) $('adm-dish-mode-pill').textContent = `EDIT DISH #${dish.dishId}`;
            if ($('adm-dish-form-title')) $('adm-dish-form-title').textContent = `Edit Dish — ${dish.dishName || `#${dish.dishId}`}`;
            if ($('btn-adm-dish-save-label')) $('btn-adm-dish-save-label').textContent = 'Update Menu Dish';
        }
        modal.style.display = 'flex';
        $('adm-dish-name')?.focus();
    };

    const closeDishModal = () => {
        if ($('adm-dish-modal')) $('adm-dish-modal').style.display = 'none';
    };

    const wireDishActionButtons = (containerEl) => {
        if (!containerEl) return;
        containerEl.querySelectorAll('.btn-edit-dish').forEach((btn) => {
            btn.onclick = () => {
                const d = (overviewData.dishes || []).find((x) => String(x.dishId) === String(btn.dataset.id));
                if (d) openDishModal(d);
            };
        });

        containerEl.querySelectorAll('.btn-toggle-dish').forEach((btn) => {
            btn.onclick = async () => {
                try {
                    await SavoraApp.fetchApi(`/api/admin/dishes/${btn.dataset.id}/toggle`, { method: 'POST' });
                    showToast('Updated dish availability!');
                    await loadAdminOverview();
                } catch (err) {
                    showToast(err.message);
                }
            };
        });

        containerEl.querySelectorAll('.btn-delete-dish').forEach((btn) => {
            btn.onclick = async () => {
                const dishName = btn.dataset.name || 'this dish';
                if (!window.confirm(`Are you sure you want to delete dish "${dishName}"?`)) return;
                try {
                    const res = await SavoraApp.fetchApi(`/api/admin/dishes/${btn.dataset.id}`, { method: 'DELETE' });
                    showToast(res.message || `Deleted dish "${dishName}"!`);
                    await loadAdminOverview();
                } catch (err) {
                    showToast(err.message);
                }
            };
        });
    };

    const renderDishesTable = () => {
        const gridEl = $('adm-dishes-grid');
        const tableWrapEl = $('adm-dishes-table-wrap');
        const tbody = $('adm-dishes-tbody');
        if (!gridEl && !tbody) return;

        const keyword = ($('adm-dish-search')?.value || '').trim().toLowerCase();
        const catFilter = $('adm-dish-filter-cat')?.value || 'ALL';
        const statusFilter = $('adm-dish-filter-status')?.value || 'ALL';

        const filtered = (overviewData.dishes || []).filter((d) => {
            if (catFilter !== 'ALL' && d.categoryName !== catFilter) return false;
            if (statusFilter === 'SIGNATURE' && !d.isSignature) return false;
            if (statusFilter !== 'ALL' && statusFilter !== 'SIGNATURE' && d.status !== statusFilter) return false;
            if (keyword && !`${d.dishName || ''} ${d.categoryName || ''} ${d.description || ''}`.toLowerCase().includes(keyword)) {
                return false;
            }
            return true;
        });

        const pageSize = Math.max(1, parseInt($('adm-dishes-page-size')?.value || '6', 10));
        const totalPages = Math.max(1, Math.ceil(filtered.length / pageSize));
        if (dishesCurrentPage > totalPages) dishesCurrentPage = totalPages;
        const paged = filtered.slice((dishesCurrentPage - 1) * pageSize, dishesCurrentPage * pageSize);

        const isGrid = dishesViewMode === 'grid';
        if (gridEl) gridEl.hidden = !isGrid;
        if (tableWrapEl) tableWrapEl.hidden = isGrid;

        if (isGrid && gridEl) {
            gridEl.innerHTML = paged.length ? paged.map((d) => {
                const isSoldOut = d.status === 'OUT_OF_STOCK';
                const stClass = d.status === 'AVAILABLE' ? 'adm-badge-green' : (isSoldOut ? 'adm-badge-red' : 'adm-badge-gray');
                const dishIdNum = Number(d.dishId);
                return `
                    <article class="adm-dish-card ${isSoldOut ? 'is-sold-out' : ''}">
                        <div class="adm-dish-card__media">
                            <img src="${safeImgUrl(d.thumbnailUrl)}" alt="${escapeHtml(d.dishName)}" loading="lazy">
                            ${d.isSignature ? `<span class="adm-dish-card__sig">★ Signature</span>` : ''}
                            <span class="adm-badge ${stClass} adm-dish-card__status">${isSoldOut ? 'SOLD OUT' : escapeHtml(d.status)}</span>
                        </div>
                        <div class="adm-dish-card__body">
                            <div class="adm-dish-card__meta">${escapeHtml(d.categoryName)} • ${Number(d.prepTime || 15)}m</div>
                            <h4 class="adm-dish-card__title">${escapeHtml(d.dishName)}</h4>
                            <p class="adm-dish-card__desc">${escapeHtml(d.description || 'Prepared fresh to order by Savora Executive Chef.')}</p>
                            <div class="adm-dish-card__price-row">
                                <span class="adm-dish-card__price">${SavoraApp.formatCurrency(d.discountPrice || d.price)}</span>
                                ${d.discountPrice ? `<span class="adm-dish-card__old-price">${SavoraApp.formatCurrency(d.price)}</span>` : ''}
                            </div>
                            <div class="adm-dish-card__actions">
                                <button type="button" class="adm-btn-xs btn-edit-dish" data-id="${dishIdNum}">${SVG_ICONS.edit} <span>Edit</span></button>
                                <button type="button" class="adm-btn-xs btn-toggle-dish" data-id="${dishIdNum}">
                                    ${d.status === 'AVAILABLE' ? `${SVG_ICONS.soldOut} <span>Sold Out</span>` : `${SVG_ICONS.checkCircle} <span>Available</span>`}
                                </button>
                                <button type="button" class="adm-btn-xs adm-btn-danger btn-delete-dish" data-id="${dishIdNum}" data-name="${escapeHtml(d.dishName)}" title="Delete dish">
                                    ${SVG_ICONS.trash}
                                </button>
                            </div>
                        </div>
                    </article>
                `;
            }).join('') : `<p style="grid-column:1/-1;text-align:center;padding:28px 0;color:var(--text-muted);font-weight:600;">No dishes match your filter.</p>`;
            wireDishActionButtons(gridEl);
        } else if (tbody) {
            tbody.innerHTML = paged.length ? paged.map((d) => {
                const stClass = d.status === 'AVAILABLE' ? 'adm-badge-green' : (d.status === 'OUT_OF_STOCK' ? 'adm-badge-red' : 'adm-badge-gray');
                const dishIdNum = Number(d.dishId);
                return `
                    <tr>
                        <td>
                            <div style="display:flex;align-items:center;gap:12px;">
                                <img src="${safeImgUrl(d.thumbnailUrl)}" alt="${escapeHtml(d.dishName)}" class="admin-dish-thumb">
                                <div>
                                    <strong>${escapeHtml(d.dishName)}</strong>
                                    ${d.isSignature ? `<span class="adm-badge adm-badge-amber" style="margin-left:4px;">${SVG_ICONS.sparkles} <span>Signature</span></span>` : ''}
                                    ${d.description ? `<div style="font-size:0.74rem;color:var(--text-muted);max-width:300px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;margin-top:2px;">${escapeHtml(d.description)}</div>` : ''}
                                </div>
                            </div>
                        </td>
                        <td>${escapeHtml(d.categoryName)}</td>
                        <td>
                            <strong>${SavoraApp.formatCurrency(d.discountPrice || d.price)}</strong>
                            ${d.discountPrice ? `<div style="font-size:0.72rem;text-decoration:line-through;color:var(--text-muted);">${SavoraApp.formatCurrency(d.price)}</div>` : ''}
                        </td>
                        <td>${Number(d.prepTime || 15)}m</td>
                        <td><span class="adm-badge ${stClass}">${d.status === 'OUT_OF_STOCK' ? 'SOLD OUT' : escapeHtml(d.status)}</span></td>
                        <td>
                            <div style="display:flex;gap:6px;flex-wrap:wrap;">
                                <button type="button" class="adm-btn-xs btn-edit-dish" data-id="${dishIdNum}">${SVG_ICONS.edit} <span>Edit</span></button>
                                <button type="button" class="adm-btn-xs btn-toggle-dish" data-id="${dishIdNum}">
                                    ${d.status === 'AVAILABLE' ? `${SVG_ICONS.soldOut} <span>Sold Out</span>` : `${SVG_ICONS.checkCircle} <span>Set Available</span>`}
                                </button>
                                <button type="button" class="adm-btn-xs adm-btn-danger btn-delete-dish" data-id="${dishIdNum}" data-name="${escapeHtml(d.dishName)}">
                                    ${SVG_ICONS.trash} <span>Delete</span>
                                </button>
                            </div>
                        </td>
                    </tr>
                `;
            }).join('') : `<tr><td colspan="6" style="text-align:center;padding:24px;color:var(--text-muted);">No dishes match your filter.</td></tr>`;
            wireDishActionButtons(tbody);
        }

        buildPaginationHtml('adm-dishes-pagination', filtered.length, dishesCurrentPage, pageSize, 'dishes', (newPage) => {
            dishesCurrentPage = newPage;
            renderDishesTable();
        });
    };

    $('adm-dish-search')?.addEventListener('input', () => {
        dishesCurrentPage = 1;
        renderDishesTable();
    });
    $('adm-dish-filter-cat')?.addEventListener('change', () => {
        dishesCurrentPage = 1;
        renderDishesTable();
    });
    $('adm-dish-filter-status')?.addEventListener('change', () => {
        dishesCurrentPage = 1;
        renderDishesTable();
    });
    $('adm-dishes-page-size')?.addEventListener('change', () => {
        dishesCurrentPage = 1;
        renderDishesTable();
    });

    // Cloudinary Automatic Image File Upload Handler
    $('adm-dish-file')?.addEventListener('change', async (e) => {
        const file = e.target.files?.[0];
        if (!file) return;
        const statusEl = $('adm-upload-status');
        const saveBtn = $('btn-adm-dish-save');
        if (file.size > 5 * 1024 * 1024) {
            const msg = 'Image size exceeds the maximum limit of 5MB.';
            if (statusEl) {
                statusEl.style.display = 'block';
                statusEl.textContent = `Upload failed: ${msg}`;
            }
            showToast(msg);
            e.target.value = '';
            return;
        }
        if (statusEl) {
            statusEl.style.display = 'block';
            statusEl.textContent = 'Uploading image to Cloudinary (dej5mxdrt)...';
        }
        if (saveBtn) saveBtn.disabled = true;

        try {
            const formData = new FormData();
            formData.append('file', file);
            formData.append('folder', 'savora/dishes');

            const json = await SavoraApp.fetchApi('/api/admin/upload-image', {
                method: 'POST',
                body: formData
            });
            const imageUrl = json.data?.imageUrl;
            if (imageUrl) {
                $('adm-dish-thumb').value = imageUrl;
                if ($('adm-dish-preview')) $('adm-dish-preview').src = imageUrl;
                if (statusEl) statusEl.textContent = 'Uploaded to Cloudinary successfully!';
                showToast('Image uploaded to Cloudinary!');
            }
        } catch (err) {
            if (statusEl) statusEl.textContent = `Upload failed: ${err.message}`;
            showToast(err.message);
        } finally {
            if (saveBtn) saveBtn.disabled = false;
        }
    });

    $('adm-dish-thumb')?.addEventListener('input', (e) => {
        const val = e.target.value.trim();
        if ($('adm-dish-preview')) {
            $('adm-dish-preview').src = val
                ? (window.SavoraApp?.safeMediaUrl ? window.SavoraApp.safeMediaUrl(val) : val)
                : DEFAULT_DISH_PREVIEW;
        }
    });

    $('btn-adm-dish-reset')?.addEventListener('click', resetDishFormToCreateMode);
    $('btn-adm-dish-modal-close')?.addEventListener('click', closeDishModal);
    $('btn-adm-dish-cancel')?.addEventListener('click', closeDishModal);
    $('adm-dish-modal')?.addEventListener('click', (e) => {
        if (e.target === $('adm-dish-modal')) closeDishModal();
    });

    $('adm-dish-form')?.addEventListener('submit', async (e) => {
        e.preventDefault();
        const wasCreate = !$('adm-dish-id')?.value;
        try {
            await SavoraApp.fetchApi('/api/admin/dishes', {
                method: 'POST',
                body: JSON.stringify({
                    dishId: $('adm-dish-id').value || null,
                    dishName: $('adm-dish-name').value,
                    categoryId: $('adm-dish-category').value,
                    prepTime: $('adm-dish-prep').value,
                    price: $('adm-dish-price').value,
                    discountPrice: $('adm-dish-discount').value,
                    status: $('adm-dish-status').value,
                    isSignature: $('adm-dish-signature').value,
                    thumbnailUrl: $('adm-dish-thumb').value,
                    description: $('adm-dish-desc').value
                })
            });
            showToast(wasCreate ? 'Created new dish successfully!' : 'Updated dish successfully!');
            closeDishModal();
            resetDishFormToCreateMode();
            if (wasCreate) dishesCurrentPage = 1;
            await loadAdminOverview();
        } catch (err) {
            showToast(err.message);
        }
    });

    // 3. Dining Tables & QR (Style 3 Card Grid + Compact Table + Pagination + Create/Edit Modals)
    const resetTableFormToCreateMode = () => {
        $('adm-table-form')?.reset();
        if ($('adm-table-id')) $('adm-table-id').value = '';
        if ($('adm-table-qr-banner')) $('adm-table-qr-banner').hidden = true;
        const head = $('adm-table-modal-head');
        if (head) {
            head.classList.remove('is-edit-mode');
            head.classList.add('is-create-mode');
        }
        if ($('adm-table-mode-pill')) $('adm-table-mode-pill').textContent = 'NEW TABLE';
        if ($('adm-table-form-title')) $('adm-table-form-title').textContent = 'Add New Dining Table';
        if ($('btn-adm-table-save-label')) $('btn-adm-table-save-label').textContent = 'Create Dining Table';
    };

    const openTableModal = (table = null) => {
        const modal = $('adm-table-modal');
        if (!modal) return;
        if (!table) {
            resetTableFormToCreateMode();
        } else {
            if ($('adm-table-id')) $('adm-table-id').value = table.tableId;
            if ($('adm-table-code')) $('adm-table-code').value = table.tableCode || '';
            if ($('adm-table-name')) $('adm-table-name').value = table.tableName || '';
            if ($('adm-table-area')) $('adm-table-area').value = table.area || '1st Floor';
            if ($('adm-table-capacity')) $('adm-table-capacity').value = table.capacity || 4;
            if ($('adm-table-status')) $('adm-table-status').value = table.status || 'AVAILABLE';
            if ($('adm-table-note')) $('adm-table-note').value = table.note || '';

            const qrUrl = `/qr/table/${encodeURIComponent(table.tableCode || '')}?token=${encodeURIComponent(table.qrToken || '')}`;
            if ($('adm-table-qr-banner')) $('adm-table-qr-banner').hidden = false;
            if ($('adm-table-qr-url-preview')) $('adm-table-qr-url-preview').textContent = qrUrl;
            if ($('adm-table-qr-open-link')) $('adm-table-qr-open-link').href = qrUrl;

            const head = $('adm-table-modal-head');
            if (head) {
                head.classList.remove('is-create-mode');
                head.classList.add('is-edit-mode');
            }
            if ($('adm-table-mode-pill')) $('adm-table-mode-pill').textContent = `EDIT TABLE`;
            if ($('adm-table-form-title')) $('adm-table-form-title').textContent = `Edit Table ${table.tableCode}`;
            if ($('btn-adm-table-save-label')) $('btn-adm-table-save-label').textContent = 'Update Dining Table';
        }
        modal.style.display = 'flex';
        $('adm-table-code')?.focus();
    };

    const closeTableModal = () => {
        if ($('adm-table-modal')) $('adm-table-modal').style.display = 'none';
    };

    const wireTableActionButtons = (containerEl) => {
        if (!containerEl) return;
        containerEl.querySelectorAll('.btn-view-table-bookings').forEach((btn) => {
            btn.onclick = () => {
                const code = btn.dataset.code;
                const tabBtn = document.querySelector('#admin-tabs-nav .admin-tab-btn[data-tab="tab-reservations"]');
                if (tabBtn) tabBtn.click();
                const sel = $('adm-res-table-filter');
                if (sel && code) {
                    sel.value = code;
                    resCurrentPage = 1;
                    renderReservationsTable();
                }
            };
        });

        containerEl.querySelectorAll('.btn-edit-table').forEach((btn) => {
            btn.onclick = () => {
                const t = (overviewData.tables || []).find((x) => String(x.tableId) === String(btn.dataset.id));
                if (t) openTableModal(t);
            };
        });

        containerEl.querySelectorAll('.btn-delete-table').forEach((btn) => {
            btn.onclick = async () => {
                const code = btn.dataset.code || 'this table';
                if (!window.confirm(`Are you sure you want to delete Dining Table "${code}"?`)) return;
                try {
                    const res = await SavoraApp.fetchApi(`/api/admin/tables/${btn.dataset.id}`, { method: 'DELETE' });
                    showToast(res.message || `Deleted Dining Table "${code}"!`);
                    await loadAdminOverview();
                } catch (err) {
                    showToast(err.message);
                }
            };
        });
    };

    const renderTablesTable = () => {
        const gridEl = $('adm-tables-grid');
        const tableWrapEl = $('adm-tables-table-wrap');
        const tbody = $('adm-tables-tbody');
        if (!gridEl && !tbody) return;

        const keyword = ($('adm-table-search')?.value || '').trim().toLowerCase();
        const zoneFilter = $('adm-table-filter-zone')?.value || 'ALL';
        const statusFilter = $('adm-table-filter-status')?.value || 'ALL';

        const filtered = (overviewData.tables || []).filter((t) => {
            if (zoneFilter !== 'ALL' && t.area !== zoneFilter) return false;
            if (statusFilter !== 'ALL' && t.status !== statusFilter) return false;
            if (keyword && !`${t.tableCode || ''} ${t.tableName || ''} ${t.area || ''} ${t.note || ''}`.toLowerCase().includes(keyword)) {
                return false;
            }
            return true;
        });

        const pageSize = Math.max(1, parseInt($('adm-tables-page-size')?.value || '6', 10));
        const totalPages = Math.max(1, Math.ceil(filtered.length / pageSize));
        if (tablesCurrentPage > totalPages) tablesCurrentPage = totalPages;
        const paged = filtered.slice((tablesCurrentPage - 1) * pageSize, tablesCurrentPage * pageSize);

        const isGrid = tablesViewMode === 'grid';
        if (gridEl) gridEl.hidden = !isGrid;
        if (tableWrapEl) tableWrapEl.hidden = isGrid;

        if (isGrid && gridEl) {
            gridEl.innerHTML = paged.length ? paged.map((t) => `
                <article class="adm-table-card">
                    <div class="adm-table-card__head">
                        <div class="adm-table-card__ident">
                            <span class="adm-table-card__code">${escapeHtml(t.tableCode)}</span>
                            <div style="min-width:0;">
                                <div class="adm-table-card__name">${escapeHtml(t.tableName)}</div>
                                <div class="adm-table-card__meta">${escapeHtml(t.area)} • 👥 ${Number(t.capacity)} Seats</div>
                            </div>
                        </div>
                        <span class="table-status-badge badge-status-${escapeHtml(t.status)}">${escapeHtml(t.status)}</span>
                    </div>
                    <p class="adm-table-card__note">${escapeHtml(t.note || 'Standard fine dining table ready for QR service')}</p>
                    <div class="adm-table-card__actions">
                        <button type="button" class="adm-btn-xs adm-btn-info btn-view-table-bookings" data-code="${escapeHtml(t.tableCode)}">${SVG_ICONS.calendar} <span>Bookings</span></button>
                        <button type="button" class="adm-btn-xs btn-edit-table" data-id="${Number(t.tableId)}">${SVG_ICONS.edit} <span>Edit</span></button>
                        <a href="/qr/table/${encodeURIComponent(t.tableCode || '')}?token=${encodeURIComponent(t.qrToken || '')}" target="_blank" class="adm-btn-xs" style="text-decoration:none;">${SVG_ICONS.qr} <span>Table QR</span></a>
                        <button type="button" class="adm-btn-xs adm-btn-danger btn-delete-table" data-id="${Number(t.tableId)}" data-code="${escapeHtml(t.tableCode)}">${SVG_ICONS.trash} <span>Delete</span></button>
                    </div>
                </article>
            `).join('') : `<p style="grid-column:1/-1;text-align:center;padding:28px 0;color:var(--text-muted);font-weight:600;">No dining tables match your filter.</p>`;
            wireTableActionButtons(gridEl);
        } else if (tbody) {
            tbody.innerHTML = paged.length ? paged.map((t) => `
                <tr>
                    <td><strong>${escapeHtml(t.tableCode)}</strong></td>
                    <td>${escapeHtml(t.tableName)}</td>
                    <td>${escapeHtml(t.area)}</td>
                    <td><span class="adm-inline-icon" style="white-space:nowrap;">${SVG_ICONS.users} <span>${Number(t.capacity)} Seats</span></span></td>
                    <td><span class="table-status-badge badge-status-${escapeHtml(t.status)}">${escapeHtml(t.status)}</span></td>
                    <td>
                        <div class="adm-table-actions-grid">
                            <button type="button" class="adm-btn-xs adm-btn-info btn-view-table-bookings" data-code="${escapeHtml(t.tableCode)}">${SVG_ICONS.calendar} <span>Bookings</span></button>
                            <button type="button" class="adm-btn-xs btn-edit-table" data-id="${Number(t.tableId)}">${SVG_ICONS.edit} <span>Edit</span></button>
                            <a href="/qr/table/${encodeURIComponent(t.tableCode || '')}?token=${encodeURIComponent(t.qrToken || '')}" target="_blank" class="adm-btn-xs" style="text-decoration:none;">${SVG_ICONS.qr} <span>Table QR</span></a>
                            <button type="button" class="adm-btn-xs adm-btn-danger btn-delete-table" data-id="${Number(t.tableId)}" data-code="${escapeHtml(t.tableCode)}">${SVG_ICONS.trash} <span>Delete</span></button>
                        </div>
                    </td>
                </tr>
            `).join('') : `<tr><td colspan="6" style="text-align:center;padding:24px;color:var(--text-muted);">No dining tables match your filter.</td></tr>`;
            wireTableActionButtons(tbody);
        }

        buildPaginationHtml('adm-tables-pagination', filtered.length, tablesCurrentPage, pageSize, 'dining tables', (newPage) => {
            tablesCurrentPage = newPage;
            renderTablesTable();
        });
    };

    $('adm-table-search')?.addEventListener('input', () => {
        tablesCurrentPage = 1;
        renderTablesTable();
    });
    $('adm-table-filter-zone')?.addEventListener('change', () => {
        tablesCurrentPage = 1;
        renderTablesTable();
    });
    $('adm-table-filter-status')?.addEventListener('change', () => {
        tablesCurrentPage = 1;
        renderTablesTable();
    });
    $('adm-tables-page-size')?.addEventListener('change', () => {
        tablesCurrentPage = 1;
        renderTablesTable();
    });

    $('btn-adm-table-reset')?.addEventListener('click', resetTableFormToCreateMode);
    $('btn-adm-table-modal-close')?.addEventListener('click', closeTableModal);
    $('btn-adm-table-cancel')?.addEventListener('click', closeTableModal);
    $('adm-table-modal')?.addEventListener('click', (e) => {
        if (e.target === $('adm-table-modal')) closeTableModal();
    });

    $('adm-table-form')?.addEventListener('submit', async (e) => {
        e.preventDefault();
        const wasCreate = !$('adm-table-id')?.value;
        try {
            await SavoraApp.fetchApi('/api/admin/tables', {
                method: 'POST',
                body: JSON.stringify({
                    tableId: $('adm-table-id').value || null,
                    tableCode: $('adm-table-code').value,
                    tableName: $('adm-table-name').value,
                    area: $('adm-table-area').value,
                    capacity: $('adm-table-capacity').value,
                    status: $('adm-table-status').value,
                    note: $('adm-table-note').value
                })
            });
            showToast(wasCreate ? 'Created dining table successfully!' : 'Updated dining table successfully!');
            closeTableModal();
            resetTableFormToCreateMode();
            if (wasCreate) tablesCurrentPage = 1;
            await loadAdminOverview();
        } catch (err) {
            showToast(err.message);
        }
    });

    // Header + Quick Create & View Switch (Menu / Tables & QR)
    $('btn-adm-quick-create')?.addEventListener('click', () => {
        if (activeSection === 'tab-tables') openTableModal(null);
        else openDishModal(null);
    });
    $('btn-adm-view-grid')?.addEventListener('click', () => {
        if (activeSection === 'tab-tables') {
            tablesViewMode = 'grid';
            syncViewModeButtons();
            renderTablesTable();
        } else if (activeSection === 'tab-dishes') {
            dishesViewMode = 'grid';
            syncViewModeButtons();
            renderDishesTable();
        }
    });
    $('btn-adm-view-table')?.addEventListener('click', () => {
        if (activeSection === 'tab-tables') {
            tablesViewMode = 'table';
            syncViewModeButtons();
            renderTablesTable();
        } else if (activeSection === 'tab-dishes') {
            dishesViewMode = 'table';
            syncViewModeButtons();
            renderDishesTable();
        }
    });
    document.addEventListener('keydown', (e) => {
        if (e.key !== 'Escape') return;
        if ($('adm-dish-modal')?.style.display === 'flex') closeDishModal();
        else if ($('adm-table-modal')?.style.display === 'flex') closeTableModal();
    });

    // 4. Promotional Vouchers
    const renderVouchersTable = () => {
        const tbody = $('adm-vouchers-tbody');
        if (!tbody) return;
        tbody.innerHTML = (overviewData.vouchers || []).map((v) => `
            <tr>
                <td><strong>${escapeHtml(v.voucherCode)}</strong></td>
                <td><span class="adm-badge adm-badge-amber">-${Number(v.discountPercent)}%</span></td>
                <td><strong>${Number(v.quantity ?? 0)}</strong></td>
                <td>${escapeHtml(v.description || '')}</td>
                <td style="font-size:0.75rem;color:var(--text-muted);">${escapeHtml(v.startDate)} → ${escapeHtml(v.endDate)}</td>
                <td><span class="adm-badge ${v.status === 'ACTIVE' ? 'adm-badge-green' : 'adm-badge-gray'}">${escapeHtml(v.status)}</span></td>
                <td>
                    <div class="adm-table-actions-row">
                        <button type="button" class="adm-btn-xs btn-edit-voucher" data-id="${Number(v.voucherId)}">${SVG_ICONS.edit} <span>Edit</span></button>
                        <button type="button" class="adm-btn-xs btn-toggle-voucher" data-id="${Number(v.voucherId)}">
                            ${v.status === 'ACTIVE' ? SVG_ICONS.xCircle : SVG_ICONS.checkCircle}
                            <span>${v.status === 'ACTIVE' ? 'Disable' : 'Activate'}</span>
                        </button>
                    </div>
                </td>
            </tr>
        `).join('');

        tbody.querySelectorAll('.btn-edit-voucher').forEach((btn) => {
            btn.onclick = () => {
                const v = (overviewData.vouchers || []).find((x) => String(x.voucherId) === String(btn.dataset.id));
                if (!v) return;
                $('adm-voucher-id').value = v.voucherId;
                $('adm-voucher-code').value = v.voucherCode;
                $('adm-voucher-pct').value = v.discountPercent;
                $('adm-voucher-max').value = v.maxDiscountAmount ?? 300000;
                $('adm-voucher-min').value = v.minOrderValue ?? 0;
                if ($('adm-voucher-qty')) $('adm-voucher-qty').value = v.quantity ?? 100;
                if ($('adm-voucher-status')) $('adm-voucher-status').value = v.status || 'ACTIVE';
                if ($('adm-voucher-start')) $('adm-voucher-start').value = v.startDate || '';
                if ($('adm-voucher-end')) $('adm-voucher-end').value = v.endDate || '';
                $('adm-voucher-desc').value = v.description || '';
            };
        });

        tbody.querySelectorAll('.btn-toggle-voucher').forEach((btn) => {
            btn.onclick = async () => {
                try {
                    await SavoraApp.fetchApi(`/api/admin/vouchers/${btn.dataset.id}/toggle`, { method: 'POST' });
                    showToast('Updated voucher status!');
                    await loadAdminOverview();
                } catch (err) {
                    showToast(err.message);
                }
            };
        });
    };

    const setDefaultVoucherDates = () => {
        const now = new Date();
        const future = new Date(now);
        future.setMonth(future.getMonth() + 6);
        if ($('adm-voucher-start') && !$('adm-voucher-start').value) {
            $('adm-voucher-start').value = now.toISOString().slice(0, 10);
        }
        if ($('adm-voucher-end') && !$('adm-voucher-end').value) {
            $('adm-voucher-end').value = future.toISOString().slice(0, 10);
        }
    };
    setDefaultVoucherDates();

    $('btn-adm-voucher-reset')?.addEventListener('click', () => {
        $('adm-voucher-form')?.reset();
        $('adm-voucher-id').value = '';
        if ($('adm-voucher-qty')) $('adm-voucher-qty').value = 100;
        if ($('adm-voucher-status')) $('adm-voucher-status').value = 'ACTIVE';
        setDefaultVoucherDates();
    });

    $('adm-voucher-form')?.addEventListener('submit', async (e) => {
        e.preventDefault();
        try {
            await SavoraApp.fetchApi('/api/admin/vouchers', {
                method: 'POST',
                body: JSON.stringify({
                    voucherId: $('adm-voucher-id').value || null,
                    voucherCode: $('adm-voucher-code').value,
                    discountPercent: $('adm-voucher-pct').value,
                    maxDiscountAmount: $('adm-voucher-max').value,
                    minOrderValue: $('adm-voucher-min').value,
                    quantity: $('adm-voucher-qty') ? $('adm-voucher-qty').value : 100,
                    status: $('adm-voucher-status') ? $('adm-voucher-status').value : 'ACTIVE',
                    startDate: $('adm-voucher-start') ? $('adm-voucher-start').value : null,
                    endDate: $('adm-voucher-end') ? $('adm-voucher-end').value : null,
                    description: $('adm-voucher-desc').value
                })
            });
            showToast('Saved promotional voucher!');
            $('btn-adm-voucher-reset')?.click();
            await loadAdminOverview();
        } catch (err) {
            showToast(err.message);
        }
    });

    // 5. Staff & User Accounts (Role Summary Counts + Filter by Role / Search / Status)
    let activeUserRoleFilter = 'ALL';

    const syncUserRoleFilterUi = () => {
        document.querySelectorAll('#adm-user-role-cards .user-role-kpi').forEach((card) => {
            const match = card.dataset.role === activeUserRoleFilter;
            card.classList.toggle('active', match);
            card.setAttribute('aria-pressed', String(match));
        });
        document.querySelectorAll('#adm-user-role-tabs .fb-filter-pill').forEach((tab) => {
            const match = tab.dataset.role === activeUserRoleFilter;
            tab.classList.toggle('active', match);
            tab.setAttribute('aria-selected', String(match));
        });
    };

    const renderUsersTable = () => {
        const tbody = $('adm-users-tbody');
        if (!tbody) return;

        const allUsers = overviewData.users || [];
        const counts = {
            ALL: allUsers.length,
            CUSTOMER: 0,
            STAFF: 0,
            CHEF: 0,
            ADMIN: 0
        };
        let activeCount = 0;
        let lockedCount = 0;

        allUsers.forEach((u) => {
            const role = String(u.roleName || 'CUSTOMER').toUpperCase();
            if (Object.prototype.hasOwnProperty.call(counts, role)) {
                counts[role] += 1;
            }
            if (u.status === 'ACTIVE') activeCount += 1;
            else if (u.status === 'LOCKED') lockedCount += 1;
        });

        if ($('adm-usr-kpi-total')) $('adm-usr-kpi-total').textContent = String(counts.ALL);
        if ($('adm-usr-kpi-total-sub')) {
            $('adm-usr-kpi-total-sub').textContent = `${activeCount} active · ${lockedCount} locked`;
        }
        if ($('adm-usr-kpi-customer')) $('adm-usr-kpi-customer').textContent = String(counts.CUSTOMER);
        if ($('adm-usr-kpi-staff')) $('adm-usr-kpi-staff').textContent = String(counts.STAFF);
        if ($('adm-usr-kpi-chef')) $('adm-usr-kpi-chef').textContent = String(counts.CHEF);
        if ($('adm-usr-kpi-admin')) $('adm-usr-kpi-admin').textContent = String(counts.ADMIN);

        if ($('adm-tab-cnt-all')) $('adm-tab-cnt-all').textContent = String(counts.ALL);
        if ($('adm-tab-cnt-customer')) $('adm-tab-cnt-customer').textContent = String(counts.CUSTOMER);
        if ($('adm-tab-cnt-staff')) $('adm-tab-cnt-staff').textContent = String(counts.STAFF);
        if ($('adm-tab-cnt-chef')) $('adm-tab-cnt-chef').textContent = String(counts.CHEF);
        if ($('adm-tab-cnt-admin')) $('adm-tab-cnt-admin').textContent = String(counts.ADMIN);

        syncUserRoleFilterUi();

        const searchQ = ($('adm-user-search')?.value || '').trim().toLowerCase();
        const statusFilter = $('adm-user-status-filter')?.value || 'ALL';

        const filtered = allUsers.filter((u) => {
            const role = String(u.roleName || 'CUSTOMER').toUpperCase();
            const matchRole = activeUserRoleFilter === 'ALL' || role === activeUserRoleFilter;
            const matchStatus = statusFilter === 'ALL' || u.status === statusFilter;
            const matchQ = !searchQ || [u.fullName, u.email, u.phone, role, `#${u.userId}`]
                .filter(Boolean).join(' ').toLowerCase().includes(searchQ);
            return matchRole && matchStatus && matchQ;
        });

        if ($('adm-user-filter-summary')) {
            const roleLabel = activeUserRoleFilter === 'ALL' ? 'All Roles' : activeUserRoleFilter;
            $('adm-user-filter-summary').innerHTML = `${escapeHtml(roleLabel)}: <strong>${filtered.length}</strong> account(s)`;
        }

        if (!filtered.length) {
            const emptyRow = document.createElement('tr');
            const emptyCell = document.createElement('td');
            emptyCell.colSpan = 6;
            emptyCell.style.textAlign = 'center';
            emptyCell.style.padding = '24px';
            emptyCell.style.color = 'var(--text-muted)';
            emptyCell.textContent = `No accounts found for ${activeUserRoleFilter === 'ALL' ? 'the current filter' : `${activeUserRoleFilter} role`}.`;
            emptyRow.appendChild(emptyCell);
            tbody.replaceChildren(emptyRow);
            return;
        }

        const rows = filtered.map((u) => {
            const role = String(u.roleName || 'CUSTOMER').toUpperCase();
            const isAdmin = role === 'ADMIN' || Number(u.roleId) === 1;
            const roleBadge = role === 'ADMIN' ? 'adm-badge-red'
                : (role === 'STAFF' ? 'adm-badge-blue'
                : (role === 'CHEF' ? 'adm-badge-amber' : 'adm-badge-green'));

            const tr = document.createElement('tr');

            const tdId = textNode('td', `#${u.userId}`);

            const tdName = document.createElement('td');
            tdName.appendChild(textNode('strong', u.fullName || 'User'));

            const tdContact = document.createElement('td');
            tdContact.appendChild(textNode('div', u.email || ''));
            const phoneDiv = textNode('div', u.phone || '—');
            phoneDiv.style.fontSize = '0.73rem';
            phoneDiv.style.color = 'var(--text-muted)';
            tdContact.appendChild(phoneDiv);

            const tdRole = document.createElement('td');
            tdRole.appendChild(textNode('span', role, `adm-badge ${roleBadge}`));

            const tdStatus = document.createElement('td');
            const statusClass = u.status === 'ACTIVE' ? 'adm-badge-green'
                : (u.status === 'PENDING' ? 'adm-badge-amber' : 'adm-badge-red');
            tdStatus.appendChild(textNode('span', u.status || 'ACTIVE', `adm-badge ${statusClass}`));

            const tdAction = document.createElement('td');
            if (isAdmin) {
                tdAction.appendChild(iconEl('span', SVG_ICONS.shield, 'Protected', 'adm-badge adm-badge-gray'));
            } else {
                const actionWrap = document.createElement('div');
                actionWrap.className = 'adm-table-actions-row';

                const toggleBtn = iconEl(
                    'button',
                    u.status === 'ACTIVE' ? SVG_ICONS.lock : SVG_ICONS.unlock,
                    u.status === 'ACTIVE' ? 'Lock' : 'Unlock',
                    'adm-btn-xs btn-toggle-user'
                );
                toggleBtn.type = 'button';
                toggleBtn.dataset.id = u.userId;

                const delBtn = iconEl(
                    'button',
                    SVG_ICONS.trash,
                    'Delete',
                    'adm-btn-xs adm-btn-danger btn-delete-user'
                );
                delBtn.type = 'button';
                delBtn.dataset.id = u.userId;

                toggleBtn.addEventListener('click', async () => {
                    toggleBtn.disabled = true;
                    delBtn.disabled = true;
                    try {
                        await SavoraApp.fetchApi(`/api/admin/users/${u.userId}/toggle-status`, { method: 'POST' });
                        showToast('Updated account status!');
                        await loadAdminOverview();
                    } catch (err) {
                        showToast(err.message);
                        toggleBtn.disabled = false;
                        delBtn.disabled = false;
                    }
                });

                delBtn.addEventListener('click', async () => {
                    const label = u.fullName ? `"${u.fullName}" (${u.email || `#${u.userId}`})` : (u.email || `#${u.userId}`);
                    if (!window.confirm(`Are you sure you want to delete account ${label}? Past orders and bookings will be kept safely.`)) return;
                    toggleBtn.disabled = true;
                    delBtn.disabled = true;
                    try {
                        const res = await SavoraApp.fetchApi(`/api/admin/users/${u.userId}`, { method: 'DELETE' });
                        showToast(res.message || `Deleted account ${label}!`);
                        await loadAdminOverview();
                    } catch (err) {
                        showToast(err.message || 'Unable to delete account.');
                        toggleBtn.disabled = false;
                        delBtn.disabled = false;
                    }
                });

                actionWrap.append(toggleBtn, delBtn);
                tdAction.appendChild(actionWrap);
            }

            tr.append(tdId, tdName, tdContact, tdRole, tdStatus, tdAction);
            return tr;
        });

        tbody.replaceChildren(...rows);
    };

    document.querySelectorAll('#adm-user-role-cards .user-role-kpi, #adm-user-role-tabs .fb-filter-pill').forEach((el) => {
        el.addEventListener('click', () => {
            activeUserRoleFilter = el.dataset.role || 'ALL';
            renderUsersTable();
        });
    });
    $('adm-user-search')?.addEventListener('input', renderUsersTable);
    $('adm-user-status-filter')?.addEventListener('change', renderUsersTable);

    $('adm-user-form')?.addEventListener('submit', async (e) => {
        e.preventDefault();
        try {
            const createdRole = $('adm-user-role').value;
            await SavoraApp.fetchApi('/api/admin/users', {
                method: 'POST',
                body: JSON.stringify({
                    firstName: $('adm-user-fname').value,
                    lastName: $('adm-user-lname').value,
                    email: $('adm-user-email').value,
                    phone: $('adm-user-phone').value,
                    password: $('adm-user-pass').value,
                    roleName: createdRole
                })
            });
            showToast('Created new account successfully!');
            $('adm-user-form')?.reset();
            if (createdRole) activeUserRoleFilter = createdRole;
            await loadAdminOverview();
        } catch (err) {
            showToast(err.message);
        }
    });

    $('btn-admin-refresh')?.addEventListener('click', async event => {
        const button = event.currentTarget;
        button.disabled = true;
        button.classList.add('is-refreshing');
        try {
            if (activeSection === 'tab-feedback') await loadFeedback();
            else if (activeSection === 'tab-ai') await loadAiSettings();
            else await loadAdminOverview();
        } finally {
            button.disabled = false;
            button.classList.remove('is-refreshing');
        }
    });

    // 6. User Login Date/Time, Locations & Page Navigation Tracking Dashboard (with Pagination)
    let loginCurrentPage = 1;
    let visitsCurrentPage = 1;
    let activeTrackingPart = 'logins';

    const switchTrackingPart = (part) => {
        activeTrackingPart = part === 'visits' ? 'visits' : 'logins';
        const isLogins = activeTrackingPart === 'logins';
        if ($('adm-trk-pane-logins')) $('adm-trk-pane-logins').hidden = !isLogins;
        if ($('adm-trk-pane-visits')) $('adm-trk-pane-visits').hidden = isLogins;

        document.querySelectorAll('#adm-tracking-part-tabs .fb-filter-pill').forEach((tab) => {
            const match = tab.dataset.trkPart === activeTrackingPart;
            tab.classList.toggle('active', match);
            tab.setAttribute('aria-selected', String(match));
        });
        document.querySelectorAll('#tab-tracking .tracking-kpi-btn').forEach((btn) => {
            const match = btn.dataset.trkPart === activeTrackingPart;
            btn.classList.toggle('active', match);
            btn.setAttribute('aria-pressed', String(match));
        });
    };

    document.querySelectorAll('#adm-tracking-part-tabs .fb-filter-pill, #tab-tracking .tracking-kpi-btn').forEach((el) => {
        el.addEventListener('click', () => switchTrackingPart(el.dataset.trkPart));
    });

    const roleBadgeClass = (role) => {
        if (role === 'ADMIN') return 'adm-badge-red';
        if (role === 'STAFF') return 'adm-badge-blue';
        if (role === 'CHEF') return 'adm-badge-amber';
        if (role === 'CUSTOMER') return 'adm-badge-green';
        return 'adm-badge-purple';
    };

    const renderTrackingTables = () => {
        const logs = overviewData.activityLogs || [];
        const loginLogs = logs.filter((l) => l.actionType === 'LOGIN');
        const visitLogs = logs.filter((l) => l.actionType === 'PAGE_VISIT');

        if ($('adm-trk-logins')) $('adm-trk-logins').textContent = String(loginLogs.length);
        if ($('adm-trk-tab-logins')) $('adm-trk-tab-logins').textContent = String(loginLogs.length);
        if ($('adm-trk-last-login')) {
            $('adm-trk-last-login').textContent = loginLogs.length
                ? `Latest: ${loginLogs[0].userFullName} (${loginLogs[0].createdAt.slice(11, 16)})`
                : 'No logins recorded';
        }
        if ($('adm-trk-visits')) $('adm-trk-visits').textContent = String(visitLogs.length);
        if ($('adm-trk-tab-visits')) $('adm-trk-tab-visits').textContent = String(visitLogs.length);

        const uniqueLocations = new Set(logs.map((l) => l.location).filter(Boolean));
        if ($('adm-trk-locations')) $('adm-trk-locations').textContent = String(uniqueLocations.size);

        const pageCounts = {};
        visitLogs.forEach((l) => {
            const p = l.pagePath || '/home';
            pageCounts[p] = (pageCounts[p] || 0) + 1;
        });
        const topPageEntry = Object.entries(pageCounts).sort((a, b) => b[1] - a[1])[0];
        if ($('adm-trk-top-page')) $('adm-trk-top-page').textContent = topPageEntry ? topPageEntry[0] : '/home';
        if ($('adm-trk-top-page-sub')) {
            $('adm-trk-top-page-sub').textContent = topPageEntry ? `${topPageEntry[1]} recorded visit(s)` : 'Top route';
        }

        // Section A: Paginated User Login History Table
        const loginTbody = $('adm-login-history-tbody');
        const loginPageSize = Math.max(1, parseInt($('adm-login-page-size')?.value || '5', 10));
        const loginTotalPages = Math.max(1, Math.ceil(loginLogs.length / loginPageSize));
        if (loginCurrentPage > loginTotalPages) loginCurrentPage = loginTotalPages;
        const loginSlice = loginLogs.slice((loginCurrentPage - 1) * loginPageSize, loginCurrentPage * loginPageSize);

        if (loginTbody) {
            loginTbody.innerHTML = loginSlice.length ? loginSlice.map((l) => `
                <tr>
                    <td><span class="adm-inline-icon" style="white-space:nowrap;">${SVG_ICONS.clock} <strong>${escapeHtml(l.createdAt)}</strong></span></td>
                    <td>
                        <strong>${escapeHtml(l.userFullName)}</strong>
                        <div style="font-size:0.73rem;color:var(--text-muted);">${escapeHtml(l.userEmail)}</div>
                    </td>
                    <td><span class="adm-badge ${roleBadgeClass(l.userRole)}">${escapeHtml(l.userRole)}</span></td>
                    <td>
                        <div class="adm-inline-icon" style="font-weight:700;">${SVG_ICONS.pin} <span>${escapeHtml(l.location)}</span></div>
                        <div style="font-size:0.72rem;color:var(--text-muted);">IP: ${escapeHtml(l.ipAddress)}</div>
                    </td>
                    <td><span class="adm-inline-icon">${SVG_ICONS.monitor} <span>${escapeHtml(l.deviceInfo)}</span></span></td>
                    <td>
                        <span class="adm-badge adm-badge-blue">${escapeHtml(l.pagePath)}</span>
                        <div style="font-size:0.72rem;color:var(--text-muted);margin-top:2px;">${escapeHtml(l.pageTitle || '')}</div>
                    </td>
                </tr>
            `).join('') : `<tr><td colspan="6" style="text-align:center;padding:20px;color:var(--text-muted);">No login sessions recorded yet.</td></tr>`;

            buildPaginationHtml('adm-login-pagination', loginLogs.length, loginCurrentPage, loginPageSize, 'login records', (newPage) => {
                loginCurrentPage = newPage;
                renderTrackingTables();
            });
        }

        // Section B: Paginated & Filtered Specific Pages & Sites Visited Log
        const visitsTbody = $('adm-page-visits-tbody');
        if (!visitsTbody) return;

        const q = ($('adm-track-search')?.value || '').trim().toLowerCase();
        const typeFilter = $('adm-track-type-filter')?.value || 'ALL';
        const roleFilter = $('adm-track-role-filter')?.value || 'ALL';

        const filtered = logs.filter((l) => {
            const matchType = typeFilter === 'ALL' || l.actionType === typeFilter;
            const matchRole = roleFilter === 'ALL' || l.userRole === roleFilter;
            const matchQ = !q || [l.userFullName, l.userEmail, l.location, l.ipAddress, l.pagePath, l.pageTitle, l.deviceInfo]
                .filter(Boolean).join(' ').toLowerCase().includes(q);
            return matchType && matchRole && matchQ;
        });

        const visitsPageSize = Math.max(1, parseInt($('adm-visits-page-size')?.value || '8', 10));
        const visitsTotalPages = Math.max(1, Math.ceil(filtered.length / visitsPageSize));
        if (visitsCurrentPage > visitsTotalPages) visitsCurrentPage = visitsTotalPages;
        const visitsSlice = filtered.slice((visitsCurrentPage - 1) * visitsPageSize, visitsCurrentPage * visitsPageSize);

        visitsTbody.innerHTML = visitsSlice.length ? visitsSlice.map((l) => {
            const isLogin = l.actionType === 'LOGIN';
            return `
                <tr>
                    <td style="white-space:nowrap;"><strong>${escapeHtml(l.createdAt)}</strong></td>
                    <td>
                        <span class="adm-badge ${isLogin ? 'adm-badge-amber' : 'adm-badge-green'}">
                            ${isLogin ? SVG_ICONS.login : SVG_ICONS.compass}
                            <span>${isLogin ? 'LOGIN' : 'PAGE VISIT'}</span>
                        </span>
                    </td>
                    <td>
                        <strong>${escapeHtml(l.userFullName)}</strong>
                        <div style="font-size:0.72rem;color:var(--text-muted);">${escapeHtml(l.userEmail)}</div>
                    </td>
                    <td><span class="adm-badge ${roleBadgeClass(l.userRole)}">${escapeHtml(l.userRole)}</span></td>
                    <td>
                        <div class="adm-inline-icon" style="font-weight:600;">${SVG_ICONS.pin} <span>${escapeHtml(l.location)}</span></div>
                        <div style="font-size:0.71rem;color:var(--text-muted);">IP: ${escapeHtml(l.ipAddress)}</div>
                    </td>
                    <td>
                        <span class="adm-badge adm-badge-blue" style="font-family:monospace;font-size:0.75rem;">${escapeHtml(l.pagePath)}</span>
                        <div style="font-size:0.74rem;font-weight:700;color:var(--text-main);margin-top:3px;">${escapeHtml(l.pageTitle || '')}</div>
                    </td>
                    <td style="font-size:0.76rem;color:var(--text-muted);">${escapeHtml(l.deviceInfo)}</td>
                </tr>
            `;
        }).join('') : `<tr><td colspan="7" style="text-align:center;padding:22px;color:var(--text-muted);">No activity logs match your filter.</td></tr>`;

        buildPaginationHtml('adm-visits-pagination', filtered.length, visitsCurrentPage, visitsPageSize, 'activity logs', (newPage) => {
            visitsCurrentPage = newPage;
            renderTrackingTables();
        });
    };

    $('adm-login-page-size')?.addEventListener('change', () => {
        loginCurrentPage = 1;
        renderTrackingTables();
    });
    $('adm-visits-page-size')?.addEventListener('change', () => {
        visitsCurrentPage = 1;
        renderTrackingTables();
    });
    $('adm-track-search')?.addEventListener('input', () => {
        visitsCurrentPage = 1;
        renderTrackingTables();
    });
    $('adm-track-type-filter')?.addEventListener('change', () => {
        visitsCurrentPage = 1;
        renderTrackingTables();
    });
    $('adm-track-role-filter')?.addEventListener('change', () => {
        visitsCurrentPage = 1;
        renderTrackingTables();
    });

    let feedbackPage = 0;
    let feedbackStatusFilter = 'ALL';
    let feedbackRequest = 0;
    let searchTimer;
    let feedbackItems = [];
    let selectedFeedbackId = null;
    let renderedDetailFeedbackId = null;
    const feedbackPages = document.querySelector('.feedback-pages');

    function textNode(tag, value, className) {
        const element = document.createElement(tag);
        element.textContent = value;
        if (className) element.className = className;
        return element;
    }

    function formatFeedbackDate(isoStr) {
        if (!isoStr) return '';
        const date = new Date(isoStr);
        if (Number.isNaN(date.getTime())) return String(isoStr);
        return date.toLocaleString(undefined, { dateStyle: 'medium', timeStyle: 'short' });
    }

    function getSelectedFeedback() {
        return feedbackItems.find((item) => String(item.id) === String(selectedFeedbackId)) || null;
    }

    let overviewLoadedAtMs = Date.now();
    let walletApprovalFilter = 'PENDING';
    let selectedWalletApprovalKey = null;
    let walletApprovalCountdownInterval = null;

    const formatWalletCountdown = (sec) => {
        const s = Math.max(0, Math.floor(sec));
        const m = Math.floor(s / 60);
        const r = s % 60;
        return `${String(m).padStart(2, '0')}:${String(r).padStart(2, '0')}`;
    };

    const getRemainingExpirySeconds = (item) => {
        if (!item || item.baseStatus !== 'PENDING' || item.rawExpiresInSeconds == null) return null;
        const elapsed = Math.floor((Date.now() - overviewLoadedAtMs) / 1000);
        return Math.max(0, Number(item.rawExpiresInSeconds) - elapsed);
    };

    const getEffectiveApprovalStatus = (item) => {
        if (item.baseStatus === 'PENDING') {
            const rem = getRemainingExpirySeconds(item);
            if (rem !== null && rem <= 0) return 'EXPIRED';
        }
        return item.baseStatus;
    };

    const getWalletApprovalItems = () => {
        const items = [];
        (overviewData.walletTopUps || []).forEach((tx) => {
            items.push({
                key: `TOPUP-${tx.txId}`,
                kind: 'TOPUP',
                id: tx.txId,
                code: tx.txCode || `TX-${tx.txId}`,
                customerName: tx.customerName || 'Customer',
                customerPhone: tx.customerPhone || '',
                customerEmail: tx.customerEmail || '',
                amount: Number(tx.amount || 0),
                baseStatus: tx.status || 'PENDING',
                rawExpiresInSeconds: tx.expiresInSeconds != null ? Number(tx.expiresInSeconds) : null,
                expiresAt: tx.expiresAt || '',
                createdAt: tx.createdAt || '',
                customerNotified: Boolean(tx.customerNotified),
                rejectReason: tx.rejectReason || '',
                summary: `Wallet Top-Up • Current customer wallet: ${SavoraApp.formatCurrency(tx.customerWalletBalance || 0)}${tx.transferNote ? ` • Note: ${tx.transferNote}` : ''}`
            });
        });

        (overviewData.reservations || []).forEach((r) => {
            const depAmt = Number(r.depositAmount || 0);
            if (depAmt <= 0) return;
            const depSt = r.depositStatus || 'NOT_REQUIRED';
            if (depSt !== 'PENDING' && depSt !== 'PAID' && depSt !== 'FAILED') return;

            let baseStatus = 'APPROVED';
            if (r.status === 'PENDING' && depSt === 'PENDING') {
                baseStatus = 'PENDING';
            } else if (depSt === 'FAILED') {
                const reasonLow = String(r.cancelReason || '').toLowerCase();
                baseStatus = (reasonLow.includes('15 min') || reasonLow.includes('expired')) ? 'EXPIRED' : 'REJECTED';
            }

            items.push({
                key: `QRRES-${r.reservationId}`,
                kind: 'QRRES',
                id: r.reservationId,
                code: r.reservationCode || `RES-${r.reservationId}`,
                customerName: r.customerName || 'Guest',
                customerPhone: r.customerPhone || '',
                customerEmail: r.customerEmail || '',
                amount: depAmt,
                baseStatus,
                rawExpiresInSeconds: r.depositExpiresInSeconds != null ? Number(r.depositExpiresInSeconds) : null,
                expiresAt: r.depositExpiresAt || '',
                createdAt: r.createdAt || '',
                customerNotified: Boolean(r.customerNotified),
                rejectReason: r.cancelReason || '',
                summary: `Table ${r.tableCode || 'TBD'} • ${r.reservationDate || ''} (${r.timeSlot || ''})${r.preOrderSummary ? ` • Pre-order: ${r.preOrderSummary}` : ''}`
            });
        });

        items.sort((a, b) => String(b.createdAt || '').localeCompare(String(a.createdAt || '')));
        return items;
    };

    const getFilteredWalletApprovals = () => {
        const q = ($('adm-w-search')?.value || '').trim().toLowerCase();
        return getWalletApprovalItems().filter((item) => {
            const effStatus = getEffectiveApprovalStatus(item);
            if (walletApprovalFilter === 'PENDING' && effStatus !== 'PENDING') return false;
            if (walletApprovalFilter === 'TOPUP' && item.kind !== 'TOPUP') return false;
            if (walletApprovalFilter === 'QRRES' && item.kind !== 'QRRES') return false;
            if (walletApprovalFilter === 'EXPIRED' && effStatus !== 'EXPIRED') return false;
            if (q) {
                const hay = `${item.code} ${item.customerName} ${item.customerPhone} ${item.customerEmail} ${item.summary}`.toLowerCase();
                if (!hay.includes(q)) return false;
            }
            return true;
        });
    };

    const renderWalletApprovalDetail = (item) => {
        const emptyBox = $('adm-w-detail-empty');
        const detailBox = $('adm-w-detail-content');
        const actionsCard = $('adm-w-actions-card');
        const resCard = $('adm-w-resolution-card');
        const resBody = $('adm-w-resolution-body');

        if (!item) {
            if (emptyBox) emptyBox.hidden = false;
            if (detailBox) detailBox.hidden = true;
            return;
        }
        if (emptyBox) emptyBox.hidden = true;
        if (detailBox) detailBox.hidden = false;

        const effStatus = getEffectiveApprovalStatus(item);
        const remSec = getRemainingExpirySeconds(item);
        const initials = (item.customerName || 'S').trim().split(/\s+/).slice(0, 2).map((w) => w[0]).join('').toUpperCase() || 'S';

        if ($('adm-w-detail-avatar')) $('adm-w-detail-avatar').textContent = initials;
        if ($('adm-w-detail-name')) $('adm-w-detail-name').textContent = item.customerName || 'Guest';
        if ($('adm-w-detail-code')) $('adm-w-detail-code').textContent = item.code;

        const badge = $('adm-w-detail-status-badge');
        if (badge) {
            const cls = effStatus === 'APPROVED'
                ? 'adm-badge-green'
                : (effStatus === 'PENDING' ? 'adm-badge-amber' : 'adm-badge-red');
            badge.className = `adm-badge ${cls}`;
            badge.textContent = `${item.kind === 'TOPUP' ? 'TOP-UP' : 'BOOKING QR'} • ${effStatus}`;
        }

        if ($('adm-w-detail-meta')) {
            $('adm-w-detail-meta').textContent = `${item.customerPhone || 'No phone'} • ${item.customerEmail || ''} • Created ${item.createdAt || '-'}`;
        }
        if ($('adm-w-detail-kind-label')) {
            $('adm-w-detail-kind-label').textContent = item.kind === 'TOPUP'
                ? 'Wallet Top-Up VietQR (Credit Balance)'
                : 'Booking Deposit VietQR (Confirm Reservation + Mark PAID)';
        }
        if ($('adm-w-detail-amount')) $('adm-w-detail-amount').textContent = SavoraApp.formatCurrency(item.amount);
        if ($('adm-w-detail-ref')) $('adm-w-detail-ref').textContent = item.code;
        if ($('adm-w-detail-notified')) {
            $('adm-w-detail-notified').textContent = item.customerNotified ? 'Customer clicked "I\'ve Sent"' : 'Not yet clicked (verify statement anyway)';
        }
        if ($('adm-w-detail-summary')) $('adm-w-detail-summary').textContent = item.summary;

        const timerEl = $('adm-w-detail-timer');
        if (timerEl) {
            if (effStatus === 'PENDING' && remSec !== null) {
                timerEl.textContent = `⏱ Expires in ${formatWalletCountdown(remSec)} (15m hold)`;
                timerEl.style.color = '#c62828';
            } else if (effStatus === 'EXPIRED') {
                timerEl.textContent = '⏱ Expired (> 15 minutes)';
                timerEl.style.color = '#b91c1c';
            } else if (effStatus === 'APPROVED') {
                timerEl.textContent = '✓ Verified & Approved';
                timerEl.style.color = '#1b5e20';
            } else {
                timerEl.textContent = `✕ ${effStatus}`;
                timerEl.style.color = '#b91c1c';
            }
        }

        if (actionsCard) actionsCard.hidden = effStatus !== 'PENDING';
        if (resCard && resBody) {
            if (effStatus === 'PENDING') {
                resCard.hidden = true;
            } else {
                resCard.hidden = false;
                resBody.textContent = effStatus === 'APPROVED'
                    ? `${item.kind === 'TOPUP' ? 'Credited to customer Savora Wallet.' : 'Booking confirmed & deposit marked PAID.'}`
                    : (item.rejectReason || `Marked as ${effStatus}.`);
            }
        }
    };

    const renderWalletApprovalsTab = () => {
        const k = overviewData.kpis || {};
        const items = getWalletApprovalItems();
        const pendingTopUps = items.filter((i) => i.kind === 'TOPUP' && getEffectiveApprovalStatus(i) === 'PENDING').length;
        const pendingQrRes = items.filter((i) => i.kind === 'QRRES' && getEffectiveApprovalStatus(i) === 'PENDING').length;
        const totalPending = pendingTopUps + pendingQrRes;

        if ($('adm-w-kpi-topup')) $('adm-w-kpi-topup').textContent = String(pendingTopUps);
        if ($('adm-w-kpi-res')) $('adm-w-kpi-res').textContent = String(pendingQrRes);
        if ($('adm-w-kpi-liquidity')) $('adm-w-kpi-liquidity').textContent = SavoraApp.formatCurrency(k.totalCustomerWalletHeld || 0);
        if ($('adm-w-kpi-today')) $('adm-w-kpi-today').textContent = SavoraApp.formatCurrency(k.approvedTopUpToday || 0);

        const navBadge = $('adm-kpi-wallet-pending');
        if (navBadge) {
            if (totalPending > 0) {
                navBadge.textContent = String(totalPending);
                navBadge.hidden = false;
            } else {
                navBadge.textContent = '';
                navBadge.hidden = true;
            }
        }

        const listEl = $('adm-w-inbox-list');
        const statusEl = $('adm-w-list-status');
        if (!listEl) return;

        const filtered = getFilteredWalletApprovals();
        if (statusEl) {
            statusEl.textContent = `${filtered.length} request(s) in view • ${totalPending} awaiting verification`;
        }
        if (!filtered.length) {
            listEl.replaceChildren(textNode('div', 'No top-up or QR deposit requests match this filter.', 'fb-thread-empty'));
            selectedWalletApprovalKey = null;
            renderWalletApprovalDetail(null);
            return;
        }
        if (!filtered.some((i) => i.key === selectedWalletApprovalKey)) {
            selectedWalletApprovalKey = filtered[0].key;
        }

        const nodes = filtered.map((item) => {
            const effStatus = getEffectiveApprovalStatus(item);
            const remSec = getRemainingExpirySeconds(item);
            const isSelected = item.key === selectedWalletApprovalKey;
            const btn = document.createElement('button');
            btn.type = 'button';
            btn.className = `fb-thread-item ${isSelected ? 'is-selected' : ''}`;
            btn.dataset.key = item.key;

            const top = document.createElement('div');
            top.className = 'fb-thread-item__top';
            const badgeCls = effStatus === 'APPROVED'
                ? 'adm-badge-green'
                : (effStatus === 'PENDING' ? 'adm-badge-amber' : 'adm-badge-red');
            const badgeLabel = effStatus === 'PENDING' && remSec !== null
                ? `PENDING (${formatWalletCountdown(remSec)})`
                : effStatus;
            top.append(
                textNode('span', `${item.kind === 'TOPUP' ? '💳 Top-Up' : '🍽 Booking QR'} • ${item.code}`, 'fb-thread-item__name'),
                textNode('span', badgeLabel, `adm-badge ${badgeCls}`)
            );

            const meta = document.createElement('div');
            meta.className = 'fb-thread-item__meta';
            meta.append(
                textNode('span', `${item.customerName} • ${SavoraApp.formatCurrency(item.amount)}`, 'fb-thread-item__email'),
                textNode('time', item.createdAt || '')
            );

            const preview = textNode('div', item.summary, 'fb-thread-item__preview');
            btn.append(top, meta, preview);

            if (item.customerNotified && effStatus === 'PENDING') {
                btn.append(textNode('div', '✓ Customer clicked "I\'ve Sent"', 'fb-thread-item__reply-tag'));
            }

            btn.addEventListener('click', () => {
                selectedWalletApprovalKey = item.key;
                renderWalletApprovalsTab();
            });
            return btn;
        });

        listEl.replaceChildren(...nodes);
        const current = filtered.find((i) => i.key === selectedWalletApprovalKey) || null;
        renderWalletApprovalDetail(current);

        if (!walletApprovalCountdownInterval) {
            walletApprovalCountdownInterval = setInterval(() => {
                const itemsNow = getFilteredWalletApprovals();
                const curNow = itemsNow.find((i) => i.key === selectedWalletApprovalKey);
                if (curNow && curNow.baseStatus === 'PENDING') {
                    renderWalletApprovalDetail(curNow);
                }
            }, 1000);
        }
    };

    $('adm-w-filter-pills')?.querySelectorAll('.fb-filter-pill').forEach((pill) => {
        pill.addEventListener('click', () => {
            $('adm-w-filter-pills').querySelectorAll('.fb-filter-pill').forEach((p) => p.classList.remove('active'));
            pill.classList.add('active');
            walletApprovalFilter = pill.dataset.filter || 'PENDING';
            renderWalletApprovalsTab();
        });
    });

    $('adm-w-search')?.addEventListener('input', renderWalletApprovalsTab);
    $('btn-adm-w-refresh')?.addEventListener('click', () => loadAdminOverview());

    $('btn-adm-w-approve')?.addEventListener('click', async () => {
        const items = getWalletApprovalItems();
        const item = items.find((i) => i.key === selectedWalletApprovalKey);
        if (!item) return;
        const btn = $('btn-adm-w-approve');
        if (btn) btn.disabled = true;
        try {
            const url = item.kind === 'TOPUP'
                ? `/api/admin/wallet/topups/${item.id}/approve`
                : `/api/admin/reservations/${item.id}/approve-deposit`;
            const res = await SavoraApp.fetchApi(url, { method: 'POST', body: JSON.stringify({}) });
            showToast(res.message || `Approved ${item.code}!`);
            await loadAdminOverview();
        } catch (err) {
            showToast(err.message || 'Unable to approve request.');
            await loadAdminOverview();
        } finally {
            if (btn) btn.disabled = false;
        }
    });

    $('btn-adm-w-reject')?.addEventListener('click', async () => {
        const items = getWalletApprovalItems();
        const item = items.find((i) => i.key === selectedWalletApprovalKey);
        if (!item) return;
        const reason = ($('adm-w-reject-reason')?.value || '').trim();
        const btn = $('btn-adm-w-reject');
        if (btn) btn.disabled = true;
        try {
            const url = item.kind === 'TOPUP'
                ? `/api/admin/wallet/topups/${item.id}/reject`
                : `/api/admin/reservations/${item.id}/reject-deposit`;
            const res = await SavoraApp.fetchApi(url, {
                method: 'POST',
                body: JSON.stringify({ reason })
            });
            if ($('adm-w-reject-reason')) $('adm-w-reject-reason').value = '';
            showToast(res.message || `Rejected ${item.code}.`);
            await loadAdminOverview();
        } catch (err) {
            showToast(err.message || 'Unable to reject request.');
            await loadAdminOverview();
        } finally {
            if (btn) btn.disabled = false;
        }
    });

    function renderFeedbackDetail(item) {
        const emptyBox = $('fb-detail-empty');
        const detailBox = $('fb-detail-content');
        const replyAlert = $('fb-reply-alert');
        const isSameItem = item && String(item.id) === String(renderedDetailFeedbackId);
        if (replyAlert && !isSameItem) replyAlert.hidden = true;

        if (!item) {
            renderedDetailFeedbackId = null;
            if (emptyBox) emptyBox.hidden = false;
            if (detailBox) detailBox.hidden = true;
            return;
        }
        if (emptyBox) emptyBox.hidden = true;
        if (detailBox) detailBox.hidden = false;

        const isReplied = item.status === 'REPLIED';
        const initials = (item.name || 'G').trim().split(/\s+/).slice(0, 2).map((w) => w[0]).join('').toUpperCase() || 'G';

        if ($('fb-detail-avatar')) $('fb-detail-avatar').textContent = initials;
        if ($('fb-detail-name')) $('fb-detail-name').textContent = item.name || 'Guest';
        if ($('fb-detail-code')) $('fb-detail-code').textContent = item.feedbackCode || `FB-${item.id}`;

        const stBadge = $('fb-detail-status-badge');
        if (stBadge) {
            stBadge.className = `adm-badge ${isReplied ? 'adm-badge-green' : 'adm-badge-amber'}`;
            stBadge.innerHTML = `${isReplied ? SVG_ICONS.checkCircle : SVG_ICONS.clock} <span>${isReplied ? 'REPLIED' : 'PENDING REPLY'}</span>`;
        }

        const emailLink = $('fb-detail-email');
        if (emailLink) {
            emailLink.textContent = item.email || '';
            emailLink.href = item.email ? `mailto:${item.email}` : '#';
        }
        if ($('fb-detail-time')) $('fb-detail-time').textContent = formatFeedbackDate(item.submittedAt);
        if ($('fb-guest-subtime')) $('fb-guest-subtime').textContent = formatFeedbackDate(item.submittedAt);
        if ($('fb-detail-message')) $('fb-detail-message').textContent = item.message || '';

        const savedCard = $('fb-saved-reply-card');
        if (savedCard) {
            if (isReplied && item.adminReply) {
                savedCard.hidden = false;
                if ($('fb-saved-reply-body')) $('fb-saved-reply-body').textContent = item.adminReply;
                if ($('fb-saved-reply-meta')) {
                    $('fb-saved-reply-meta').textContent =
                        `Replied by ${item.repliedBy || 'Savora Admin'} • ${formatFeedbackDate(item.repliedAt)}`;
                }
                const mailBadge = $('fb-reply-email-badge');
                if (mailBadge) {
                    mailBadge.className = `adm-badge ${item.emailSent ? 'adm-badge-green' : 'adm-badge-amber'}`;
                    mailBadge.innerHTML = `${item.emailSent ? SVG_ICONS.mail : SVG_ICONS.alert} <span>${item.emailSent ? 'Sent to Guest Email' : 'Email Delivery Pending/Failed'}</span>`;
                }
            } else {
                savedCard.hidden = true;
            }
        }

        if ($('fb-reply-heading')) {
            $('fb-reply-heading').textContent = isReplied ? 'Update & Resend Reply via Email' : 'Reply via Email';
        }
        if ($('fb-recipient-pill')) {
            $('fb-recipient-pill').textContent = `To: ${item.email || 'guest'}`;
        }
        if ($('fb-reply-input') && !isSameItem) {
            $('fb-reply-input').value = isReplied && item.adminReply ? item.adminReply : '';
        }
        if ($('btn-fb-send-reply')) {
            $('btn-fb-send-reply').innerHTML = `${SVG_ICONS.send} <span id="btn-fb-send-reply-label">${isReplied ? 'Resend Reply to Guest Email' : 'Send Reply to Guest Email'}</span>`;
        }
        renderedDetailFeedbackId = item.id;
    }

    function renderFeedbackList() {
        const list = $('feedback-messages');
        if (!list) return;
        if (!feedbackItems.length) {
            list.replaceChildren(textNode('div', 'No feedback messages match this view.', 'fb-thread-empty'));
            selectedFeedbackId = null;
            renderFeedbackDetail(null);
            return;
        }
        if (!feedbackItems.some((it) => String(it.id) === String(selectedFeedbackId))) {
            selectedFeedbackId = feedbackItems[0].id;
        }

        const nodes = feedbackItems.map((item) => {
            const isSelected = String(item.id) === String(selectedFeedbackId);
            const isReplied = item.status === 'REPLIED';

            const btn = document.createElement('button');
            btn.type = 'button';
            btn.className = `fb-thread-item ${isSelected ? 'is-selected' : ''}`;
            btn.dataset.id = item.id;

            const top = document.createElement('div');
            top.className = 'fb-thread-item__top';
            top.append(
                textNode('span', item.name || 'Guest', 'fb-thread-item__name'),
                iconEl('span', isReplied ? SVG_ICONS.checkCircle : SVG_ICONS.clock, isReplied ? 'Replied' : 'Pending', `adm-badge ${isReplied ? 'adm-badge-green' : 'adm-badge-amber'}`)
            );

            const meta = document.createElement('div');
            meta.className = 'fb-thread-item__meta';
            meta.append(
                textNode('span', `${item.feedbackCode || `FB-${item.id}`} • ${item.email || ''}`, 'fb-thread-item__email'),
                textNode('time', formatFeedbackDate(item.submittedAt))
            );

            const preview = textNode('div', item.message || '', 'fb-thread-item__preview');
            btn.append(top, meta, preview);

            if (isReplied && item.adminReply) {
                btn.append(textNode('div', `↪ Reply: ${item.adminReply}`, 'fb-thread-item__reply-tag'));
            }

            btn.addEventListener('click', () => {
                selectedFeedbackId = item.id;
                renderFeedbackList();
                renderFeedbackDetail(item);
            });
            return btn;
        });

        list.replaceChildren(...nodes);
        renderFeedbackDetail(getSelectedFeedback());
    }

    async function loadFeedback() {
        const request = ++feedbackRequest;
        const search = $('feedback-search')?.value.trim() || '';
        const parameters = new URLSearchParams({
            search,
            status: feedbackStatusFilter,
            page: feedbackPage
        });
        const status = $('feedback-status');
        const list = $('feedback-messages');
        if (status) status.textContent = 'Loading messages…';
        if (feedbackPages) feedbackPages.hidden = true;
        try {
            const { data } = await SavoraApp.fetchApi('/api/admin/feedback?' + parameters);
            if (request !== feedbackRequest) return;

            feedbackItems = data.items || [];
            const totalAll = data.totalAll ?? data.total ?? 0;
            const pendingCount = data.pendingCount ?? 0;
            const repliedCount = data.repliedCount ?? 0;

            if ($('fb-kpi-total')) $('fb-kpi-total').textContent = String(totalAll);
            if ($('fb-kpi-pending')) $('fb-kpi-pending').textContent = String(pendingCount);
            if ($('fb-kpi-replied')) $('fb-kpi-replied').textContent = String(repliedCount);
            const fbBadge = $('adm-kpi-feedback');
            if (fbBadge) {
                const unreadCount = Number(pendingCount || 0);
                if (unreadCount > 0) {
                    fbBadge.textContent = String(unreadCount);
                    fbBadge.hidden = false;
                } else {
                    fbBadge.textContent = '';
                    fbBadge.hidden = true;
                }
            }

            if (!data.total) {
                if (status) {
                    status.textContent = search || feedbackStatusFilter !== 'ALL'
                        ? 'No messages match your filter.'
                        : 'No feedback yet. Messages from the Contact form will appear here.';
                }
                if (list) renderFeedbackList();
                return;
            }
            if (status) {
                status.textContent = `${data.total} ${data.total === 1 ? 'message' : 'messages'} · Newest first`;
            }
            renderFeedbackList();

            if (feedbackPages) {
                feedbackPages.hidden = data.pages <= 1;
                if ($('feedback-page')) $('feedback-page').textContent = `Page ${data.page + 1} of ${data.pages}`;
                if ($('feedback-prev')) $('feedback-prev').disabled = data.page === 0;
                if ($('feedback-next')) $('feedback-next').disabled = data.page + 1 >= data.pages;
            }
        } catch (err) {
            if (request === feedbackRequest && status) {
                status.textContent = err.message || 'Unable to load feedback. Try Refresh.';
            }
        }
    }

    $('feedback-status-pills')?.querySelectorAll('.fb-filter-pill').forEach((pill) => {
        pill.addEventListener('click', () => {
            $('feedback-status-pills').querySelectorAll('.fb-filter-pill').forEach((p) => p.classList.remove('active'));
            pill.classList.add('active');
            feedbackStatusFilter = pill.dataset.status || 'ALL';
            feedbackPage = 0;
            loadFeedback();
        });
    });

    $('feedback-search')?.addEventListener('input', () => {
        feedbackPage = 0;
        ++feedbackRequest;
        clearTimeout(searchTimer);
        searchTimer = setTimeout(loadFeedback, 200);
    });
    $('feedback-prev')?.addEventListener('click', () => { feedbackPage--; loadFeedback(); });
    $('feedback-next')?.addEventListener('click', () => { feedbackPage++; loadFeedback(); });

    document.querySelectorAll('.fb-template-chip').forEach((chip) => {
        chip.addEventListener('click', () => {
            const item = getSelectedFeedback();
            const guestName = item?.name || 'Valued Guest';
            const templates = {
                thank: `Dear ${guestName},\n\nThank you very much for taking the time to share your valuable feedback with Savora Fine Dining & Lounge. We truly appreciate your kind words and look forward to welcoming you again soon!`,
                apology: `Dear ${guestName},\n\nThank you for bringing this to our attention. We sincerely apologize for any inconvenience you experienced during your visit. Our management team is reviewing this carefully to ensure a better experience on your next visit.`,
                invite: `Dear ${guestName},\n\nThank you for reaching out to Savora Fine Dining & Lounge! We would be delighted to welcome you back soon—please let us know if we can assist with reserving your preferred table.`
            };
            const input = $('fb-reply-input');
            if (input) {
                input.value = templates[chip.dataset.tpl] || '';
                input.focus();
            }
        });
    });

    $('fb-reply-form')?.addEventListener('submit', async (e) => {
        e.preventDefault();
        const item = getSelectedFeedback();
        if (!item) return;

        const replyInput = $('fb-reply-input');
        const btn = $('btn-fb-send-reply');
        const alertBox = $('fb-reply-alert');
        const replyMessage = (replyInput?.value || '').trim();
        if (!replyMessage) return;

        if (alertBox) alertBox.hidden = true;
        if (btn) {
            btn.disabled = true;
            btn.innerHTML = `${SVG_ICONS.send} <span id="btn-fb-send-reply-label">Sending Email…</span>`;
        }

        try {
            const res = await SavoraApp.fetchApi(`/api/admin/feedback/${item.id}/reply`, {
                method: 'POST',
                body: JSON.stringify({ replyMessage })
            });
            const updated = res.data?.feedback;
            const emailSent = res.data?.emailSent;
            if (updated) {
                const idx = feedbackItems.findIndex((x) => String(x.id) === String(updated.id));
                if (idx >= 0) feedbackItems[idx] = updated;
                selectedFeedbackId = updated.id;
            }
            if (alertBox) {
                alertBox.hidden = false;
                alertBox.className = `fb-reply-alert ${emailSent ? 'fb-reply-alert--success' : 'fb-reply-alert--warning'}`;
                alertBox.textContent = res.message || 'Reply saved!';
            }
            showToast(res.message || 'Reply sent!');
            await loadFeedback();
        } catch (err) {
            if (alertBox) {
                alertBox.hidden = false;
                alertBox.className = 'fb-reply-alert fb-reply-alert--error';
                alertBox.textContent = err.message || 'Failed to send reply.';
            }
            showToast(err.message || 'Failed to send reply.');
        } finally {
            if (btn) {
                btn.disabled = false;
                const current = getSelectedFeedback();
                btn.innerHTML = `${SVG_ICONS.send} <span id="btn-fb-send-reply-label">${current?.status === 'REPLIED' ? 'Resend Reply to Guest Email' : 'Send Reply to Guest Email'}</span>`;
            }
        }
    });

    $('btn-fb-delete')?.addEventListener('click', async () => {
        const item = getSelectedFeedback();
        if (!item) return;
        if (!window.confirm(`Delete feedback ${item.feedbackCode || `#${item.id}`} from ${item.name}?`)) return;
        try {
            await SavoraApp.fetchApi(`/api/admin/feedback/${item.id}`, { method: 'DELETE' });
            showToast('Deleted guest feedback.');
            selectedFeedbackId = null;
            await loadFeedback();
        } catch (err) {
            showToast(err.message || 'Unable to delete feedback.');
        }
    });

    // 8. Gemini AI Assistant & API Token Configuration
    const renderAiSettings = (data) => {
        if (!data) return;
        const summary = data.usageSummary || {};

        const statusVal = $('adm-ai-status-val');
        const statusSub = $('adm-ai-status-sub');
        const maskedPill = $('adm-ai-masked-pill');

        const sourceLabel = data.tokenSource === 'ADMIN_DB'
            ? 'Admin DB Token'
            : (data.tokenSource === 'ENV_CONFIG' ? 'Environment / Config' : 'Not Configured');

        if (statusVal) {
            statusVal.textContent = data.hasToken
                ? (data.aiEnabled ? 'Active (Gemini)' : 'Paused (Local)')
                : 'Local Fallback';
            statusVal.style.color = data.hasToken && data.aiEnabled ? '#2e7d32' : '#ed6c02';
        }
        if (statusSub) {
            statusSub.textContent = `${sourceLabel} · ${data.modelName || 'gemini-3.8-flash'}`;
        }
        if (maskedPill) {
            maskedPill.className = `adm-badge ${data.hasToken ? 'adm-badge-green' : 'adm-badge-amber'}`;
            maskedPill.textContent = data.hasToken ? `${sourceLabel}: ${data.maskedToken}` : 'No token saved';
        }

        if ($('adm-ai-total-tokens')) {
            $('adm-ai-total-tokens').textContent = Number(summary.totalTokens || 0).toLocaleString('en-US');
        }
        if ($('adm-ai-token-breakdown')) {
            $('adm-ai-token-breakdown').textContent =
                `${Number(summary.totalPromptTokens || 0).toLocaleString('en-US')} prompt · ${Number(summary.totalOutputTokens || 0).toLocaleString('en-US')} output`;
        }
        if ($('adm-ai-today-tokens')) {
            $('adm-ai-today-tokens').textContent = Number(summary.todayTokens || 0).toLocaleString('en-US');
        }
        if ($('adm-ai-total-requests')) {
            $('adm-ai-total-requests').textContent = Number(summary.totalRequests || 0).toLocaleString('en-US');
        }
        if ($('adm-ai-req-breakdown')) {
            $('adm-ai-req-breakdown').textContent =
                `${summary.successRequests || 0} Gemini · ${summary.blockedRequests || 0} Blocked · ${summary.fallbackRequests || 0} Fallback · ${summary.errorRequests || 0} Error`;
        }

        const modelSelect = $('adm-ai-model-select');
        const modelCustom = $('adm-ai-model-custom');
        const savedModel = data.modelName || 'gemini-3.8-flash';
        if (modelSelect) {
            const preset = [...modelSelect.options].some((o) => o.value === savedModel && o.value !== 'CUSTOM');
            if (preset) {
                modelSelect.value = savedModel;
                if (modelCustom) {
                    modelCustom.style.display = 'none';
                    modelCustom.value = '';
                }
            } else {
                modelSelect.value = 'CUSTOM';
                if (modelCustom) {
                    modelCustom.style.display = 'block';
                    modelCustom.value = savedModel;
                }
            }
        }

        if ($('adm-ai-temp')) $('adm-ai-temp').value = String(data.temperature ?? 0.7);
        if ($('adm-ai-max-tokens')) $('adm-ai-max-tokens').value = String(data.maxOutputTokens ?? 2048);
        if ($('adm-ai-enabled')) $('adm-ai-enabled').checked = data.aiEnabled !== false;
        if ($('adm-ai-system-prompt')) $('adm-ai-system-prompt').value = data.customSystemPrompt || '';

        const clearBtn = $('btn-adm-ai-clear-token');
        if (clearBtn) {
            clearBtn.disabled = !data.hasDbToken;
            clearBtn.style.opacity = data.hasDbToken ? '1' : '0.55';
        }

        const tbody = $('adm-ai-logs-tbody');
        if (tbody) {
            const logs = data.recentLogs || [];
            if (!logs.length) {
                tbody.innerHTML = `<tr><td colspan="8" style="text-align:center;padding:24px;color:var(--text-muted);">No AI chatbox requests logged yet.</td></tr>`;
            } else {
                tbody.innerHTML = logs.map((l) => {
                    const badgeCls = l.status === 'SUCCESS'
                        ? 'adm-badge-green'
                        : (l.status === 'FALLBACK' ? 'adm-badge-amber' : (l.status === 'BLOCKED' ? 'adm-badge-gray' : 'adm-badge-red'));
                    const note = l.errorMessage ? `${l.userMessagePreview || ''} — Error: ${l.errorMessage}` : (l.userMessagePreview || '');
                    return `
                        <tr>
                            <td style="font-size:0.74rem;color:var(--text-muted);white-space:nowrap;">${escapeHtml(l.createdAt)}</td>
                            <td><span class="adm-badge ${badgeCls}">${escapeHtml(l.status)}</span></td>
                            <td style="font-size:0.76rem;">${escapeHtml(l.modelName || l.provider)}</td>
                            <td>${Number(l.promptTokens || 0).toLocaleString('en-US')}</td>
                            <td>${Number(l.outputTokens || 0).toLocaleString('en-US')}</td>
                            <td><strong>${Number(l.totalTokens || 0).toLocaleString('en-US')}</strong></td>
                            <td style="font-size:0.76rem;">${l.latencyMs != null ? `${l.latencyMs} ms` : '–'}</td>
                            <td style="max-width:260px;font-size:0.76rem;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;" title="${escapeHtml(note)}">${escapeHtml(note)}</td>
                        </tr>
                    `;
                }).join('');
            }
        }
    };

    const loadAiSettings = async () => {
        try {
            const res = await SavoraApp.fetchApi('/api/admin/ai-settings');
            renderAiSettings(res.data);
        } catch (err) {
            showToast(err.message || 'Unable to load AI settings.');
        }
    };

    const resolveSelectedAiModel = () => {
        const sel = $('adm-ai-model-select')?.value || 'gemini-3.8-flash';
        if (sel === 'CUSTOM') {
            return ($('adm-ai-model-custom')?.value || '').trim() || 'gemini-3.8-flash';
        }
        return sel;
    };

    $('adm-ai-model-select')?.addEventListener('change', (e) => {
        const custom = $('adm-ai-model-custom');
        if (custom) {
            custom.style.display = e.target.value === 'CUSTOM' ? 'block' : 'none';
            if (e.target.value === 'CUSTOM') custom.focus();
        }
    });

    $('btn-adm-ai-toggle-vis')?.addEventListener('click', () => {
        const inp = $('adm-ai-token');
        if (!inp) return;
        inp.type = inp.type === 'password' ? 'text' : 'password';
    });

    $('adm-ai-form')?.addEventListener('submit', async (e) => {
        e.preventDefault();
        const saveBtn = $('btn-adm-ai-save');
        if (saveBtn) saveBtn.disabled = true;
        try {
            const payload = {
                apiToken: ($('adm-ai-token')?.value || '').trim(),
                modelName: resolveSelectedAiModel(),
                temperature: parseFloat($('adm-ai-temp')?.value || '0.7'),
                maxOutputTokens: parseInt($('adm-ai-max-tokens')?.value || '1024', 10),
                aiEnabled: Boolean($('adm-ai-enabled')?.checked),
                customSystemPrompt: ($('adm-ai-system-prompt')?.value || '').trim()
            };
            const res = await SavoraApp.fetchApi('/api/admin/ai-settings', {
                method: 'POST',
                body: JSON.stringify(payload)
            });
            if ($('adm-ai-token')) $('adm-ai-token').value = '';
            renderAiSettings(res.data);
            showToast(res.message || 'Saved Gemini AI settings!');
        } catch (err) {
            showToast(err.message || 'Failed to save AI settings.');
        } finally {
            if (saveBtn) saveBtn.disabled = false;
        }
    });

    $('btn-adm-ai-clear-token')?.addEventListener('click', async () => {
        if (!window.confirm('Remove the saved Gemini API token from database?')) return;
        try {
            const res = await SavoraApp.fetchApi('/api/admin/ai-settings', {
                method: 'POST',
                body: JSON.stringify({ clearToken: true })
            });
            if ($('adm-ai-token')) $('adm-ai-token').value = '';
            renderAiSettings(res.data);
            showToast('Cleared saved DB token.');
        } catch (err) {
            showToast(err.message || 'Unable to clear DB token.');
        }
    });

    $('btn-adm-ai-test')?.addEventListener('click', async () => {
        const btn = $('btn-adm-ai-test');
        const box = $('adm-ai-test-result');
        if (btn) {
            btn.disabled = true;
            btn.innerHTML = `${SVG_ICONS.zap} <span>Testing…</span>`;
        }
        if (box) box.hidden = true;
        try {
            const res = await SavoraApp.fetchApi('/api/admin/ai-settings/test', {
                method: 'POST',
                body: JSON.stringify({
                    apiToken: ($('adm-ai-token')?.value || '').trim(),
                    modelName: resolveSelectedAiModel()
                })
            });
            const d = res.data || {};
            if (box) {
                box.hidden = false;
                box.className = `ai-test-result ${d.connected ? 'ok' : 'err'}`;
                box.innerHTML = d.connected
                    ? `<strong>✓ Connected (${escapeHtml(d.model)})</strong> · ${d.latencyMs} ms · ${d.totalTokens} tokens (${d.promptTokens} in / ${d.outputTokens} out)<br><em>"${escapeHtml(d.reply)}"</em>`
                    : `<strong>✕ Connection Failed (${escapeHtml(d.model)})</strong><br>${escapeHtml(d.errorMessage || 'Unknown error')}`;
            }
            await loadAiSettings();
        } catch (err) {
            if (box) {
                box.hidden = false;
                box.className = 'ai-test-result err';
                box.textContent = err.message || 'Test failed.';
            }
        } finally {
            if (btn) {
                btn.disabled = false;
                btn.innerHTML = `${SVG_ICONS.zap} <span>Test Token</span>`;
            }
        }
    });

    $('btn-adm-ai-clear-logs')?.addEventListener('click', async () => {
        if (!window.confirm('Clear all AI token usage logs?')) return;
        try {
            await SavoraApp.fetchApi('/api/admin/ai-settings/logs', { method: 'DELETE' });
            await loadAiSettings();
            showToast('Cleared AI token usage logs.');
        } catch (err) {
            showToast(err.message || 'Unable to clear AI logs.');
        }
    });

    openSection(location.hash.slice(1));
    loadAdminOverview(false);
    if (activeSection !== 'tab-feedback') loadFeedback();
    if (activeSection === 'tab-ai') loadAiSettings();

    const activeOrdersKpiCard = $('adm-kpi-orders')?.closest('.admin-kpi-card');
    if (activeOrdersKpiCard) {
        activeOrdersKpiCard.style.cursor = 'pointer';
        activeOrdersKpiCard.title = 'Click to view Live Table Orders & Bills';
        activeOrdersKpiCard.addEventListener('click', () => openSection('tab-orders', true));
    }

    if (typeof SavoraApp !== 'undefined' && SavoraApp.onRealtimeSync) {
        SavoraApp.onRealtimeSync(() => {
            loadAdminOverview(true);
            loadFeedback();
        });
    }
    document.addEventListener('visibilitychange', () => {
        if (!document.hidden) loadAdminOverview(true);
    });
    window.addEventListener('focus', () => loadAdminOverview(true));
    setInterval(() => {
        if (!document.hidden) loadAdminOverview(true);
    }, 2500);
});
