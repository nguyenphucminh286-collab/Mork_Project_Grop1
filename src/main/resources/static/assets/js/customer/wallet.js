document.addEventListener('DOMContentLoaded', () => {
    const $ = (id) => document.getElementById(id);
    const esc = (v) => SavoraApp.escapeHtml(v);
    let walletData = null;
    let activeTopupTxId = null;
    let activeFilter = 'ALL';
    let countdownInterval = null;
    let pendingPollInterval = null;
    let pollInFlight = false;
    let knownPendingTopups = new Map();
    const celebratedTxIds = new Set();

    const triggerConfetti = () => {
        const stage = $('wallet-confetti-stage');
        if (!stage) return;
        stage.innerHTML = '';
        const colors = ['#10b981', '#f59e0b', '#b85c38', '#34d399', '#fbbf24', '#38bdf8'];
        for (let i = 0; i < 36; i++) {
            const piece = document.createElement('span');
            piece.className = 'wallet-confetti-piece';
            piece.style.left = `${Math.round(Math.random() * 100)}%`;
            piece.style.backgroundColor = colors[i % colors.length];
            piece.style.animationDelay = `${(Math.random() * 0.45).toFixed(2)}s`;
            piece.style.animationDuration = `${(1.6 + Math.random() * 0.9).toFixed(2)}s`;
            stage.appendChild(piece);
        }
    };

    const showSuccessCelebration = (tx, latestBalance) => {
        const overlay = $('wallet-success-overlay');
        const qrBox = $('wallet-active-qr-box');
        const imgWrap = $('wallet-qr-img-wrap');
        if (qrBox) qrBox.style.display = 'none';
        if (imgWrap) {
            imgWrap.innerHTML = '';
            delete imgWrap.dataset.qrRef;
        }
        const balEl = $('wallet-balance-val');
        if (balEl) {
            balEl.classList.remove('is-credited');
            void balEl.offsetWidth;
            balEl.classList.add('is-credited');
        }
        if ($('wallet-success-amt')) {
            $('wallet-success-amt').textContent = `+${SavoraApp.formatCurrency(tx.amount || 0)}`;
        }
        if ($('wallet-success-ref')) {
            $('wallet-success-ref').textContent = tx.txCode || '';
        }
        if ($('wallet-success-balance')) {
            $('wallet-success-balance').textContent = SavoraApp.formatCurrency(latestBalance != null ? latestBalance : (tx.balanceAfter || 0));
        }
        if (overlay) {
            triggerConfetti();
            overlay.classList.add('is-open');
        }
        showToast(`🎉 Nạp thành công +${SavoraApp.formatCurrency(tx.amount)} vào Ví Savora!`);
    };

    const closeSuccessCelebration = () => {
        const overlay = $('wallet-success-overlay');
        if (overlay) overlay.classList.remove('is-open');
        const stage = $('wallet-confetti-stage');
        if (stage) stage.innerHTML = '';
    };

    const showToast = (msg) => {
        const t = $('home-toast');
        if (!t) return;
        t.textContent = msg;
        t.style.display = 'block';
        clearTimeout(window.__walletToastTimer);
        window.__walletToastTimer = setTimeout(() => { t.style.display = 'none'; }, 3400);
    };

    const showAlert = (msg) => {
        const box = $('wallet-alert');
        if (!box) return;
        if (!msg) {
            box.style.display = 'none';
            box.textContent = '';
            return;
        }
        box.textContent = msg;
        box.style.display = 'block';
    };

    const formatMmSs = (seconds) => {
        const s = Math.max(0, Number(seconds || 0));
        const mm = String(Math.floor(s / 60)).padStart(2, '0');
        const ss = String(s % 60).padStart(2, '0');
        return `${mm}:${ss}`;
    };

    const buildQrImageHtml = (url, code) => {
        const fallbackSvg = `data:image/svg+xml;utf8,${encodeURIComponent(
            `<svg xmlns="http://www.w3.org/2000/svg" width="180" height="180" viewBox="0 0 180 180">
                <rect width="180" height="180" fill="#ffffff"/>
                <rect x="14" y="14" width="44" height="44" fill="none" stroke="#181512" stroke-width="6"/>
                <rect x="26" y="26" width="20" height="20" fill="#181512"/>
                <rect x="122" y="14" width="44" height="44" fill="none" stroke="#181512" stroke-width="6"/>
                <rect x="134" y="26" width="20" height="20" fill="#181512"/>
                <rect x="14" y="122" width="44" height="44" fill="none" stroke="#181512" stroke-width="6"/>
                <rect x="26" y="134" width="20" height="20" fill="#181512"/>
                <rect x="74" y="74" width="32" height="32" rx="6" fill="#b85c38"/>
                <text x="90" y="94" font-family="Arial" font-size="10" font-weight="bold" fill="#fff" text-anchor="middle">VIETQR</text>
                <text x="90" y="170" font-family="Arial" font-size="9" fill="#6e655f" text-anchor="middle">${code}</text>
            </svg>`
        )}`;
        return `<img src="${esc(url)}" alt="VietQR ${esc(code)}" onerror="this.onerror=null;this.src='${fallbackSvg}';">`;
    };

    const renderActiveQrBox = () => {
        const box = $('wallet-active-qr-box');
        if (!box || !walletData) return;
        const tx = (walletData.transactions || []).find((t) => Number(t.txId) === Number(activeTopupTxId));
        if (!tx || tx.status === 'APPROVED' || tx.status === 'REJECTED' || tx.status === 'CANCELLED') {
            box.style.display = 'none';
            return;
        }
        box.style.display = 'block';
        $('wallet-qr-amount-text').textContent = SavoraApp.formatCurrency(tx.amount);
        $('wallet-qr-bank').textContent = `${walletData.bankName || 'MB Bank'} — ${walletData.accountName || 'NGUYEN THANH LONG'}`;
        $('wallet-qr-acct').textContent = walletData.accountNo || '68686888686888';
        $('wallet-qr-ref').textContent = tx.txCode;

        const badge = $('wallet-qr-status-badge');
        const timerEl = $('wallet-qr-countdown');
        const imgWrap = $('wallet-qr-img-wrap');
        const sendBtn = $('btn-wallet-confirm-sent');

        const remaining = tx._remainingSec != null ? tx._remainingSec : Number(tx.expiresInSeconds ?? 0);
        if (tx.status === 'EXPIRED' || remaining <= 0) {
            badge.className = 'w-pill w-pill--EXPIRED';
            badge.textContent = 'EXPIRED (15m LIMIT REACHED)';
            timerEl.textContent = '⏱ 00:00';
            imgWrap.innerHTML = `<div style="padding:14px;color:#c62828;font-weight:700;font-size:0.8rem;">VietQR code ${esc(tx.txCode)} expired after 15 minutes.<br>Please generate a new QR code.</div>`;
            sendBtn.disabled = true;
            sendBtn.textContent = 'QR Expired — Generate a New Code';
        } else {
            badge.className = 'w-pill w-pill--PENDING';
            badge.textContent = tx.customerNotified ? 'TRANSFER NOTIFIED • AWAITING ADMIN' : 'VALID FOR 15 MINUTES';
            timerEl.textContent = `⏱ ${formatMmSs(remaining)}`;
            if (!imgWrap.querySelector('img') || imgWrap.dataset.qrRef !== tx.txCode) {
                imgWrap.innerHTML = buildQrImageHtml(tx.vietQrUrl, tx.txCode);
                imgWrap.dataset.qrRef = tx.txCode;
            }
            sendBtn.disabled = Boolean(tx.customerNotified);
            sendBtn.textContent = tx.customerNotified
                ? '✓ Transfer Reported — Awaiting Admin Approval'
                : '✓ I Have Transferred → Notify Admin';
        }
    };

    const renderLedger = () => {
        const tbody = $('wallet-ledger-tbody');
        if (!tbody || !walletData) return;
        const list = (walletData.transactions || []).filter((t) => activeFilter === 'ALL' || t.status === activeFilter);
        if (!list.length) {
            tbody.innerHTML = `<tr><td colspan="6" style="text-align:center;padding:24px;color:var(--text-muted);">No wallet transactions found for this filter.</td></tr>`;
            return;
        }

        const typeLabels = {
            TOPUP: 'VietQR Top-Up',
            DEPOSIT_HOLD: 'Booking Deposit Hold',
            DEPOSIT_REFUND: 'Deposit Refund (+)'
        };

        tbody.innerHTML = list.map((t) => {
            const isDebit = t.txType === 'DEPOSIT_HOLD';
            const rem = t._remainingSec != null ? t._remainingSec : Number(t.expiresInSeconds ?? 0);
            const showTimer = t.txType === 'TOPUP' && t.status === 'PENDING' && rem > 0;
            const detailNote = t.rejectReason
                ? `Reason: ${t.rejectReason}`
                : (t.transferNote || (t.reservationCode ? `Booking ${t.reservationCode}` : ''));

            return `
                <tr>
                    <td>
                        <strong>${esc(t.txCode)}</strong>
                        <div style="font-size:0.72rem;color:var(--text-muted);">${esc(t.createdAt || '')}</div>
                        ${showTimer ? `<div style="font-size:0.72rem;font-weight:800;color:#c62828;" data-tx-timer="${Number(t.txId)}">⏱ ${formatMmSs(rem)} left</div>` : ''}
                    </td>
                    <td>${esc(typeLabels[t.txType] || t.txType)}</td>
                    <td>
                        <strong style="color:${isDebit ? '#c62828' : '#2e7d32'};">
                            ${isDebit ? '-' : '+'}${SavoraApp.formatCurrency(t.amount)}
                        </strong>
                    </td>
                    <td>${t.balanceAfter != null ? SavoraApp.formatCurrency(t.balanceAfter) : '—'}</td>
                    <td><span class="w-pill w-pill--${esc(t.status)}">${esc(t.status)}</span></td>
                    <td style="font-size:0.77rem;">
                        <div style="color:var(--text-muted);">${esc(detailNote)}</div>
                        ${t.txType === 'TOPUP' && t.status === 'PENDING' ? `
                            <div style="display:flex;gap:6px;flex-wrap:wrap;margin-top:6px;">
                                <button type="button" class="btn btn-outline btn-view-tx-qr" data-id="${Number(t.txId)}" style="padding:3px 9px;font-size:0.72rem;">View QR</button>
                                <button type="button" class="btn btn-outline btn-cancel-tx" data-id="${Number(t.txId)}" style="padding:3px 9px;font-size:0.72rem;color:#c62828;border-color:#c62828;">Cancel</button>
                            </div>` : ''}
                    </td>
                </tr>`;
        }).join('');

        tbody.querySelectorAll('.btn-view-tx-qr').forEach((btn) => {
            btn.onclick = () => {
                activeTopupTxId = Number(btn.dataset.id);
                renderActiveQrBox();
            };
        });

        tbody.querySelectorAll('.btn-cancel-tx').forEach((btn) => {
            btn.onclick = async () => {
                const txId = Number(btn.dataset.id);
                try {
                    await SavoraApp.fetchApi(`/api/customer/wallet/topups/${txId}/cancel`, { method: 'POST' });
                    showToast('Top-up request cancelled.');
                    await loadWalletOverview();
                } catch (err) {
                    showAlert(err.message);
                }
            };
        });
    };

    const renderOverview = () => {
        if (!walletData) return;
        $('wallet-balance-val').textContent = SavoraApp.formatCurrency(walletData.walletBalance || 0);
        $('wallet-pending-sum').textContent = SavoraApp.formatCurrency(walletData.pendingTopupTotal || 0);
        $('wallet-approved-sum').textContent = SavoraApp.formatCurrency(walletData.approvedTopupTotal || 0);
        $('wallet-held-sum').textContent = SavoraApp.formatCurrency(walletData.heldDepositTotal || 0);

        if (!activeTopupTxId) {
            const firstPending = (walletData.transactions || []).find((t) => t.txType === 'TOPUP' && t.status === 'PENDING');
            if (firstPending) activeTopupTxId = Number(firstPending.txId);
        }
        renderLedger();
        renderActiveQrBox();
    };

    const startTick = () => {
        if (countdownInterval) clearInterval(countdownInterval);
        countdownInterval = setInterval(async () => {
            if (!walletData || !(walletData.transactions || []).length) return;
            let hitZero = false;
            walletData.transactions.forEach((tx) => {
                if (tx.txType === 'TOPUP' && tx.status === 'PENDING') {
                    const cur = tx._remainingSec != null ? tx._remainingSec : Number(tx.expiresInSeconds ?? 0);
                    const next = Math.max(0, cur - 1);
                    tx._remainingSec = next;
                    if (cur > 0 && next === 0) hitZero = true;
                }
            });
            document.querySelectorAll('[data-tx-timer]').forEach((el) => {
                const tx = walletData.transactions.find((t) => Number(t.txId) === Number(el.dataset.txTimer));
                if (tx) el.textContent = `⏱ ${formatMmSs(tx._remainingSec)} left`;
            });
            renderActiveQrBox();
            if (hitZero) {
                await loadWalletOverview();
            }
        }, 1000);
    };

    const syncPendingPolling = () => {
        const hasPending = Boolean(
            activeTopupTxId
            || (walletData && (walletData.transactions || []).some((t) => t.txType === 'TOPUP' && t.status === 'PENDING'))
        );
        if (hasPending && !pendingPollInterval) {
            pendingPollInterval = setInterval(() => {
                if (!document.hidden) {
                    loadWalletOverview(true);
                }
            }, 1500);
        } else if (!hasPending && pendingPollInterval) {
            clearInterval(pendingPollInterval);
            pendingPollInterval = null;
        }
    };

    const loadWalletOverview = async (silent = false) => {
        if (silent && pollInFlight) return;
        if (silent) pollInFlight = true;
        try {
            const res = await SavoraApp.fetchApi(`/api/customer/wallet?_t=${Date.now()}`);
            const fresh = res.data;
            const txs = fresh.transactions || [];
            let approvedTxToCelebrate = null;

            if (knownPendingTopups.size > 0) {
                for (const [prevId] of knownPendingTopups.entries()) {
                    const updated = txs.find((t) => Number(t.txId) === Number(prevId));
                    if (updated && updated.status === 'APPROVED' && !celebratedTxIds.has(Number(updated.txId))) {
                        approvedTxToCelebrate = updated;
                        break;
                    }
                }
            }
            if (!approvedTxToCelebrate && activeTopupTxId) {
                const activeMatch = txs.find((t) => Number(t.txId) === Number(activeTopupTxId));
                if (activeMatch && activeMatch.status === 'APPROVED' && !celebratedTxIds.has(Number(activeMatch.txId))) {
                    approvedTxToCelebrate = activeMatch;
                }
            }

            if (approvedTxToCelebrate) {
                const approvedId = Number(approvedTxToCelebrate.txId);
                celebratedTxIds.add(approvedId);
                if (Number(activeTopupTxId) === approvedId) {
                    activeTopupTxId = null;
                }
            }

            const nextPending = new Map();
            txs.forEach((tx) => {
                if (tx.expiresInSeconds != null) tx._remainingSec = Number(tx.expiresInSeconds);
                if (tx.txType === 'TOPUP' && tx.status === 'PENDING') {
                    nextPending.set(Number(tx.txId), { txCode: tx.txCode, amount: tx.amount });
                }
            });
            knownPendingTopups = nextPending;
            walletData = fresh;
            renderOverview();
            startTick();
            syncPendingPolling();

            if (approvedTxToCelebrate) {
                showSuccessCelebration(approvedTxToCelebrate, fresh.walletBalance);
            }
        } catch (err) {
            if (!silent) {
                showAlert(err.message || 'Unable to load Savora Wallet.');
            }
        } finally {
            if (silent) pollInFlight = false;
        }
    };

    $('btn-wallet-success-close')?.addEventListener('click', closeSuccessCelebration);
    $('wallet-success-overlay')?.addEventListener('click', (e) => {
        if (e.target && e.target.id === 'wallet-success-overlay') {
            closeSuccessCelebration();
        }
    });
    document.addEventListener('keydown', (e) => {
        if (e.key === 'Escape') closeSuccessCelebration();
    });
    document.addEventListener('visibilitychange', () => {
        if (!document.hidden && (activeTopupTxId || knownPendingTopups.size > 0)) {
            loadWalletOverview(true);
        }
    });
    window.addEventListener('focus', () => {
        if (activeTopupTxId || knownPendingTopups.size > 0) {
            loadWalletOverview(true);
        }
    });

    document.querySelectorAll('#wallet-preset-btns .wallet-preset-btn').forEach((btn) => {
        btn.onclick = () => {
            document.querySelectorAll('#wallet-preset-btns .wallet-preset-btn').forEach((b) => b.classList.remove('active'));
            btn.classList.add('active');
            $('wallet-topup-amount').value = btn.dataset.amt;
        };
    });

    document.querySelectorAll('#wallet-filter-bar .wallet-filter-btn').forEach((btn) => {
        btn.onclick = () => {
            activeFilter = btn.dataset.wfilter || 'ALL';
            document.querySelectorAll('#wallet-filter-bar .wallet-filter-btn').forEach((b) => b.classList.remove('active'));
            btn.classList.add('active');
            renderLedger();
        };
    });

    $('btn-create-topup-qr')?.addEventListener('click', async () => {
        showAlert(null);
        const amount = Number($('wallet-topup-amount')?.value || 0);
        const btn = $('btn-create-topup-qr');
        btn.disabled = true;
        try {
            const res = await SavoraApp.fetchApi('/api/customer/wallet/topup', {
                method: 'POST',
                body: JSON.stringify({ amount })
            });
            activeTopupTxId = Number(res.data?.txId);
            showToast(`Created 15-minute VietQR code ${res.data?.txCode}!`);
            await loadWalletOverview();
        } catch (err) {
            showAlert(err.message);
        } finally {
            btn.disabled = false;
        }
    });

    $('btn-wallet-confirm-sent')?.addEventListener('click', async () => {
        if (!activeTopupTxId) return;
        showAlert(null);
        const btn = $('btn-wallet-confirm-sent');
        btn.disabled = true;
        try {
            await SavoraApp.fetchApi(`/api/customer/wallet/topups/${activeTopupTxId}/confirm-sent`, { method: 'POST' });
            showToast('Transfer reported! Admin will verify and credit your wallet shortly.');
            await loadWalletOverview();
        } catch (err) {
            showAlert(err.message);
            await loadWalletOverview();
        }
    });

    document.querySelectorAll('.wallet-copy-btn').forEach((btn) => {
        btn.onclick = () => {
            const el = $(btn.dataset.copyTarget);
            if (!el) return;
            navigator.clipboard?.writeText(el.textContent.trim());
            showToast(`Copied ${el.textContent.trim()}`);
        };
    });

    loadWalletOverview();
});
