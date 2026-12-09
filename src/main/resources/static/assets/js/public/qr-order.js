document.addEventListener('DOMContentLoaded', () => {
    const $ = (id) => document.getElementById(id);
    const esc = (v) => SavoraApp.escapeHtml(v);
    const safeImg = (u) => esc(SavoraApp.safeMediaUrl(u));
    const currentTableCode = document.body.dataset.initialTable || 'T1-B01';
    const currentQrToken = (document.body.dataset.qrToken || new URLSearchParams(window.location.search).get('token') || '').trim();
    let currentSession = null, allDishes = [], activeCategory = 'ALL', searchKeyword = '';
    let hasValidQrSession = false;
    let cart = [];
    let lastKitchenSignature = '';
    let flashedDishId = null;
    const ratingInFlightIds = new Set();

    const showToast = (msg) => {
        const toast = $('home-toast');
        if (!toast) return;
        toast.textContent = msg;
        toast.style.display = 'block';
        clearTimeout(window.__qrToastTimer);
        window.__qrToastTimer = setTimeout(() => { toast.style.display = 'none'; }, 3000);
    };

    const switchPanelTab = (tabName) => {
        const isCart = tabName === 'cart';
        $('tab-btn-cart')?.classList.toggle('active', isCart);
        $('tab-btn-kitchen')?.classList.toggle('active', !isCart);
        if ($('tab-content-cart')) $('tab-content-cart').style.display = isCart ? 'block' : 'none';
        if ($('tab-content-kitchen')) $('tab-content-kitchen').style.display = isCart ? 'none' : 'block';
    };

    $('tab-btn-cart')?.addEventListener('click', () => switchPanelTab('cart'));
    $('tab-btn-kitchen')?.addEventListener('click', () => switchPanelTab('kitchen'));

    let prevItemStatuses = new Map();
    const celebratedSettledOrders = new Set();

    const loadTableSession = async (silent = true) => {
        try {
            const prevOrderCode = currentSession?.orderCode || null;
            const prevTableStatus = currentSession?.tableStatus || null;
            const prevPayableAmt = currentSession
                ? (Number(currentSession.depositPaidAmount || 0) > 0
                    ? Number(currentSession.remainingBalanceDue ?? currentSession.totalAmount ?? 0)
                    : Number(currentSession.totalAmount || 0))
                : 0;
            const tokenParam = currentQrToken ? `&token=${encodeURIComponent(currentQrToken)}` : '';
            const res = await SavoraApp.fetchApi(`/api/public/qr/session?table=${encodeURIComponent(currentTableCode)}${tokenParam}&_t=${Date.now()}`);
            const nextSession = res.data;

            if (prevOrderCode && prevTableStatus === 'OCCUPIED'
                    && !nextSession?.orderId
                    && nextSession?.tableStatus === 'CLEANING'
                    && !celebratedSettledOrders.has(prevOrderCode)) {
                celebratedSettledOrders.add(prevOrderCode);
                if (window.SavoraApp && typeof SavoraApp.showPaymentSuccess === 'function') {
                    SavoraApp.showPaymentSuccess({
                        badge: 'VietQR / Table Bill Settled',
                        title: 'Hóa Đơn Bàn Đã Thanh Toán!',
                        amountText: SavoraApp.formatCurrency(prevPayableAmt),
                        subtitle: `Cảm ơn quý khách đã dùng bữa tại Savora! Bàn ${currentTableCode} đã hoàn tất thanh toán.`,
                        rows: [
                            { label: 'Mã hóa đơn:', value: prevOrderCode },
                            { label: 'Bàn phục vụ:', value: currentTableCode },
                            { label: 'Trạng thái:', value: 'ĐÃ THANH TOÁN', color: '#1b5e20' }
                        ],
                        primaryLabel: 'Cảm ơn • Đóng'
                    });
                }
            }

            // Detect real-time dish status transitions (PENDING -> COOKING -> READY -> SERVED)
            if (nextSession && Array.isArray(nextSession.placedItems) && prevItemStatuses.size > 0) {
                nextSession.placedItems.forEach((item) => {
                    const oldStatus = prevItemStatuses.get(item.orderItemId);
                    if (oldStatus && oldStatus !== item.itemStatus) {
                        showToast(`🔔 Kitchen Update: "${item.dishName}" is now ${item.itemStatus}!`);
                    }
                });
            }

            prevItemStatuses = new Map(
                (nextSession?.placedItems || []).map((i) => [i.orderItemId, i.itemStatus])
            );

            const wasLocked = !hasValidQrSession;
            hasValidQrSession = true;
            currentSession = nextSession;
            if ($('qr-access-error-banner')) $('qr-access-error-banner').style.display = 'none';
            renderSessionBanner();
            renderKitchenTracker();
            if (wasLocked) renderMenu();
        } catch (err) {
            const wasUnlocked = hasValidQrSession;
            hasValidQrSession = false;
            currentSession = null;
            const statusBadge = $('qr-table-status');
            if (statusBadge) {
                statusBadge.className = 'table-status-badge badge-status-MAINTENANCE';
                statusBadge.textContent = 'QR LOCKED';
            }
            if ($('btn-show-qr-modal')) $('btn-show-qr-modal').style.display = 'none';
            const alertBox = $('qr-order-alert');
            if (alertBox) {
                alertBox.textContent = $('qr-access-error-banner')
                    ? 'Valid table QR token is required to sync orders with this table. Open via Waiter/Admin → Table QR or scan the physical table QR.'
                    : err.message;
                alertBox.style.display = 'block';
                alertBox.dataset.fromServerError = 'true';
            }
            const submitBtn = $('btn-submit-qr-order');
            if (submitBtn) {
                submitBtn.disabled = true;
                submitBtn.textContent = '🔒 Valid Table QR Required';
            }
            const hasEnabledAddBtn = document.querySelector('#qr-dish-grid .btn-add-qr-dish:not(:disabled)') != null;
            if (wasUnlocked || hasEnabledAddBtn) renderMenu();
            if (!silent) showToast(err.message);
        }
    };

    const renderSessionBanner = () => {
        if (!currentSession) return;
        const s = currentSession;
        if ($('qr-breadcrumb-table')) $('qr-breadcrumb-table').textContent = s.tableCode;
        if ($('qr-badge-code')) $('qr-badge-code').textContent = s.tableCode;
        if ($('qr-table-name')) $('qr-table-name').textContent = `${s.tableCode} — ${s.tableName}`;
        if ($('qr-table-area')) $('qr-table-area').textContent = `📍 ${s.area}`;
        if ($('qr-table-capacity')) $('qr-table-capacity').textContent = `👥 Max ${s.capacity} Seats`;
        if ($('qr-table-note')) $('qr-table-note').textContent = s.tableNote || 'Scan QR at table to order directly to the kitchen';

        const statusBadge = $('qr-table-status');
        if (statusBadge) {
            statusBadge.className = `table-status-badge badge-status-${s.tableStatus}`;
            statusBadge.textContent = s.tableStatus;
        }

        const resPill = $('qr-linked-reservation');
        if (resPill) {
            if (s.servingMode === 'BOOKING' && s.reservationCode) {
                resPill.style.display = 'inline-flex';
                const guestTag = s.reservedCustomerName ? ` • Guest: <strong>${esc(s.reservedCustomerName)}</strong>` : '';
                resPill.innerHTML = `✓ Linked Booking: <strong>${esc(s.reservationCode)}</strong>${guestTag} (${esc(s.reservedTimeSlot)})` +
                    (s.reservedVoucherCode ? ` • Deal: <strong>${esc(s.reservedVoucherCode)} (-${Number(s.reservedDiscountPercent || 0)}%)</strong>` : '');
            } else if (s.servingMode === 'WALK_IN') {
                resPill.style.display = 'inline-flex';
                resPill.innerHTML = s.nextBookingCode
                    ? `✓ Walk-in Session • Next booking at <strong>${esc(s.nextBookingTimeSlot)}</strong>`
                    : `✓ Walk-in Dining Session`;
            } else if (s.servingMode === 'IDLE' && !s.walkInAllowed) {
                resPill.style.display = 'inline-flex';
                resPill.innerHTML = `⏳ Held for Booking: <strong>${esc(s.nextBookingCode || '')}</strong> (${esc(s.nextBookingTimeSlot || '')}) — Please ask Staff to check in`;
            } else if (s.servingMode === 'IDLE' && s.walkInAllowed && s.nextBookingCode) {
                resPill.style.display = 'inline-flex';
                resPill.innerHTML = `✓ Walk-in Available (&ge;60m) • Next booking: <strong>${esc(s.nextBookingTimeSlot)}</strong>`;
            } else {
                resPill.style.display = 'none';
            }
        }

        const submitBtn = $('btn-submit-qr-order');
        const alertBox = $('qr-order-alert');
        const qrHeld = (s.tableStatus === 'CLEANING' || s.tableStatus === 'MAINTENANCE')
            || (s.servingMode === 'IDLE' && !s.walkInAllowed);
        if (submitBtn) {
            submitBtn.disabled = qrHeld;
            submitBtn.textContent = qrHeld ? '⏳ Ask Staff to Seat Table First' : '🔥 Send Order to Kitchen';
        }
        if (alertBox) {
            if (qrHeld) {
                alertBox.textContent = s.walkInStatusReason || 'This table is held for an upcoming reservation. Please contact Staff.';
                alertBox.style.display = 'block';
            } else if (alertBox.dataset.fromServerError !== 'true') {
                alertBox.style.display = 'none';
            }
        }

        renderCart();
    };

    const buildKitchenSignature = (s) => {
        if (!s) return 'empty';
        const itemsSig = (s.placedItems || []).map((i) =>
            `${i.orderItemId}:${i.itemStatus}:${i.myRating ?? ''}:${i.lineTotal}`
        ).join('|');
        return [
            s.orderId ?? '',
            s.orderStatus ?? '',
            s.servingMode ?? '',
            s.appliedVoucherCode ?? '',
            s.eventOccasion ?? '',
            s.eventDiscountAmount ?? '',
            s.subtotalAmount ?? '',
            s.discountAmount ?? '',
            s.totalAmount ?? '',
            itemsSig
        ].join('::');
    };

    const submitInstantDishRating = async (orderItemId, rating, dishName) => {
        if (!orderItemId || ratingInFlightIds.has(orderItemId)) return;
        ratingInFlightIds.add(orderItemId);
        renderKitchenTracker(true);

        try {
            const res = await SavoraApp.fetchApi('/api/public/qr/rate', {
                method: 'POST',
                body: JSON.stringify({
                    tableCode: currentTableCode,
                    qrToken: currentQrToken,
                    orderItemId,
                    rating
                })
            });
            const data = res.data || {};
            if (data.session) {
                currentSession = data.session;
                prevItemStatuses = new Map(
                    (currentSession.placedItems || []).map((i) => [i.orderItemId, i.itemStatus])
                );
            }
            const info = data.rating || {};
            const ratedDishId = Number(info.dishId || 0);
            if (ratedDishId > 0) {
                const targetDish = allDishes.find((d) => Number(d.dishId) === ratedDishId);
                if (targetDish) {
                    targetDish.averageRating = Number(info.averageRating || rating);
                    targetDish.reviewCount = Number(info.reviewCount || 1);
                }
                flashedDishId = ratedDishId;
            }
            ratingInFlightIds.delete(orderItemId);
            renderKitchenTracker(true);
            renderMenu();
            const avgText = Number(info.averageRating || rating).toFixed(1);
            const cntNum = Number(info.reviewCount || 1);
            showToast(`★ Rated "${dishName}" ${rating}/5 — Menu updated (${avgText}/5 · ${cntNum} ${cntNum === 1 ? 'review' : 'reviews'})!`);
            if (flashedDishId != null) {
                setTimeout(() => { flashedDishId = null; }, 1000);
            }
            loadMenu();
        } catch (err) {
            ratingInFlightIds.delete(orderItemId);
            renderKitchenTracker(true);
            showToast(err.message || 'Unable to save dish rating.');
        }
    };

    const renderKitchenTracker = (forceRender = false) => {
        if (!currentSession) return;
        const items = currentSession.placedItems || [];
        if ($('qr-placed-count')) $('qr-placed-count').textContent = String(items.reduce((sum, i) => sum + i.quantity, 0));
        if ($('qr-active-order-code')) {
            $('qr-active-order-code').textContent = currentSession.orderCode
                ? `Order: ${currentSession.orderCode} (${currentSession.orderStatus})`
                : 'No active order yet';
        }

        const nextSig = `${buildKitchenSignature(currentSession)}::busy:${[...ratingInFlightIds].join(',')}`;
        if (!forceRender && nextSig === lastKitchenSignature) {
            return;
        }
        lastKitchenSignature = nextSig;

        const listBox = $('qr-kitchen-items-list');
        if (listBox) {
            listBox.innerHTML = items.length ? items.map((i) => {
                const itemIdNum = Number(i.orderItemId);
                const isServed = i.itemStatus === 'SERVED';
                const currentRating = Number(i.myRating || 0);
                const isSaving = ratingInFlightIds.has(itemIdNum);

                let rateHtml = '';
                if (!isServed) {
                    rateHtml = `
                        <div class="qr-rate-row qr-rate-row--locked">
                            <span>Preparing...</span>
                            <span>Rate opens when SERVED</span>
                        </div>
                    `;
                } else {
                    const starsHtml = [1, 2, 3, 4, 5].map((star) => `
                        <button type="button"
                                class="qr-rate-star-btn ${star <= currentRating ? 'is-active' : ''}"
                                data-rate-item="${itemIdNum}"
                                data-rate-star="${star}"
                                data-dish-name="${esc(i.dishName)}"
                                title="Rate ${star}/5 stars"
                                aria-label="Rate ${esc(i.dishName)} ${star} stars"
                                ${isSaving ? 'disabled' : ''}>★</button>
                    `).join('');
                    const statusLabel = isSaving
                        ? 'Saving...'
                        : (currentRating > 0 ? `✓ ${currentRating}/5` : 'Tap ★');
                    rateHtml = `
                        <div class="qr-rate-row">
                            <span class="qr-rate-label">${currentRating > 0 ? 'Your rating:' : 'Rate dish:'}</span>
                            <div class="qr-rate-controls" data-star-group="${itemIdNum}" data-current-rating="${currentRating}">
                                <div class="qr-rate-stars">${starsHtml}</div>
                                <span class="qr-rate-status ${currentRating > 0 && !isSaving ? 'is-rated' : ''}">${statusLabel}</span>
                            </div>
                        </div>
                    `;
                }

                return `
                    <div class="kitchen-item">
                        <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;">
                            <strong style="font-size:0.88rem;">${Number(i.quantity)}x ${esc(i.dishName)}</strong>
                            <span class="kitchen-badge k-status-${esc(i.itemStatus)}">${esc(i.itemStatus)}</span>
                        </div>
                        <div style="display:flex;justify-content:space-between;font-size:0.78rem;color:var(--text-muted);margin-top:4px;">
                            <span>${i.note ? `📝 ${esc(i.note)}` : 'Standard prep'} ${i.orderedAt ? `• ${esc(i.orderedAt)}` : ''}</span>
                            <strong>${SavoraApp.formatCurrency(i.lineTotal)}</strong>
                        </div>
                        ${rateHtml}
                    </div>
                `;
            }).join('')
                : `<p style="text-align:center;color:var(--text-muted);font-size:0.85rem;padding:24px 0;">No dishes sent to the kitchen yet.</p>`;

            listBox.querySelectorAll('.qr-rate-controls').forEach((group) => {
                const curRating = Number(group.dataset.currentRating || 0);
                const stars = [...group.querySelectorAll('.qr-rate-star-btn')];
                const paintStars = (limit) => {
                    stars.forEach((btn) => {
                        btn.classList.toggle('is-active', Number(btn.dataset.rateStar) <= limit);
                    });
                };
                stars.forEach((btn) => {
                    const starVal = Number(btn.dataset.rateStar);
                    btn.addEventListener('mouseenter', () => paintStars(starVal));
                    btn.addEventListener('click', () => {
                        submitInstantDishRating(
                            Number(btn.dataset.rateItem),
                            starVal,
                            btn.dataset.dishName || 'Dish'
                        );
                    });
                });
                group.addEventListener('mouseleave', () => paintStars(curRating));
            });
        }

        const billBox = $('qr-running-bill');
        if (billBox) {
            if (currentSession.orderId) {
                const isBookingDeal = currentSession.servingMode === 'BOOKING' && currentSession.appliedVoucherCode;
                const subAmt = Number(currentSession.subtotalAmount || 0);
                const minReq = Number(currentSession.voucherMinOrderValue || 0);
                const showMinHint = isBookingDeal && minReq > 0 && subAmt < minReq;
                const missingAmt = Math.max(0, minReq - subAmt);
                const voucherDiscAmt = Number(currentSession.voucherDiscountAmount ?? (isBookingDeal ? currentSession.discountAmount : 0) ?? 0);
                const eventPct = Number(currentSession.eventDiscountPercent || 0);
                const eventAmt = Number(currentSession.eventDiscountAmount || 0);

                billBox.innerHTML = `
                    <div class="qr-bill-row"><span>Subtotal:</span><strong>${SavoraApp.formatCurrency(currentSession.subtotalAmount)}</strong></div>
                    ${isBookingDeal ? `
                        <div class="qr-bill-row"><span>Booking Deal (${esc(currentSession.appliedVoucherCode)} -${Number(currentSession.appliedDiscountPercent || 0)}%):</span><strong style="color:#2e7d32;">-${SavoraApp.formatCurrency(voucherDiscAmt)}</strong></div>
                        ${showMinHint ? `<div style="font-size:0.74rem;color:#b45309;font-weight:700;margin:-2px 0 4px;">Order ${SavoraApp.formatCurrency(missingAmt)} more to meet the ${SavoraApp.formatCurrency(minReq)} minimum for ${esc(currentSession.appliedVoucherCode)}.</div>` : ''}
                    ` : ''}
                    ${eventPct > 0 ? `
                        <div class="qr-bill-row"><span>Event Discount (${esc(currentSession.eventDiscountLabel || currentSession.eventOccasion || '')}):</span><strong style="color:#059669;">-${SavoraApp.formatCurrency(eventAmt)}</strong></div>
                    ` : ''}
                    <div class="qr-bill-row qr-bill-row--total"><span>Total Table Bill:</span><span>${SavoraApp.formatCurrency(currentSession.totalAmount)}</span></div>`;
            } else {
                billBox.innerHTML = '';
            }
        }
    };

    const getActiveBookingVoucherMeta = () => {
        if (!currentSession || currentSession.servingMode !== 'BOOKING') return null;
        const code = currentSession.appliedVoucherCode || currentSession.reservedVoucherCode;
        if (!code) return null;
        return {
            code,
            pct: Number(currentSession.appliedDiscountPercent ?? currentSession.reservedDiscountPercent ?? 0),
            minOrder: Number(currentSession.voucherMinOrderValue || 0),
            maxDiscount: Number(currentSession.voucherMaxDiscountAmount || 0)
        };
    };

    const renderBookingDealBox = (bookingVoucher, combinedSubtotal) => {
        const box = $('qr-booking-deal-box');
        if (box) {
            if (!bookingVoucher) {
                box.style.display = 'none';
                box.innerHTML = '';
            } else {
                const minOrder = bookingVoucher.minOrder || 0;
                const needsMore = minOrder > 0 && combinedSubtotal < minOrder;
                const missing = Math.max(0, minOrder - combinedSubtotal);

                box.style.display = 'block';
                box.className = `qr-booking-deal-box ${needsMore ? 'is-warning' : 'is-eligible'}`;
                if (needsMore) {
                    box.innerHTML = `
                        <div class="qr-booking-deal-box__title">🎁 Booking Deal: ${bookingVoucher.code} (-${bookingVoucher.pct}%)</div>
                        <div>Order <strong>${SavoraApp.formatCurrency(missing)}</strong> more to reach the <strong>${SavoraApp.formatCurrency(minOrder)}</strong> minimum bill (current: ${SavoraApp.formatCurrency(combinedSubtotal)}).</div>
                    `;
                } else {
                    box.innerHTML = `
                        <div class="qr-booking-deal-box__title">✓ Booking Deal Active: ${bookingVoucher.code} (-${bookingVoucher.pct}%)</div>
                        <div>Eligible! ${minOrder > 0 ? `Your ${SavoraApp.formatCurrency(minOrder)} minimum is met — ` : ''}discount applies automatically to your bill.</div>
                    `;
                }
            }
        }

        const eventBox = $('qr-event-deal-box');
        if (eventBox) {
            const eventPct = Number(currentSession?.eventDiscountPercent || 0);
            if (eventPct > 0) {
                eventBox.style.display = 'block';
                eventBox.innerHTML = `🎉 <strong>${esc(currentSession.eventDiscountLabel || currentSession.eventOccasion || '')}</strong> — automatically applied at checkout!`;
            } else {
                eventBox.style.display = 'none';
                eventBox.innerHTML = '';
            }
        }
    };

    const renderCart = () => {
        const totalQty = cart.reduce((sum, i) => sum + i.quantity, 0);
        if ($('qr-cart-count')) $('qr-cart-count').textContent = String(totalQty);

        const box = $('qr-cart-items');
        if (!box) return;

        const cartSubtotal = cart.reduce((sum, i) => sum + i.price * i.quantity, 0);
        const placedSubtotal = Number(currentSession?.subtotalAmount || 0);
        const combinedSubtotal = placedSubtotal + cartSubtotal;
        const bookingVoucher = getActiveBookingVoucherMeta();

        renderBookingDealBox(bookingVoucher, combinedSubtotal);

        let discountAmt = 0;
        if (bookingVoucher && bookingVoucher.pct > 0 && combinedSubtotal > 0
                && (bookingVoucher.minOrder <= 0 || combinedSubtotal >= bookingVoucher.minOrder)) {
            discountAmt = Math.round((combinedSubtotal * bookingVoucher.pct) / 100);
            if (bookingVoucher.maxDiscount > 0 && discountAmt > bookingVoucher.maxDiscount) {
                discountAmt = bookingVoucher.maxDiscount;
            }
            if (discountAmt > combinedSubtotal) {
                discountAmt = combinedSubtotal;
            }
        }
        const eventPct = Number(currentSession?.eventDiscountPercent || 0);
        const remainingAfterVoucher = Math.max(0, combinedSubtotal - discountAmt);
        const eventDiscountAmt = eventPct > 0 && remainingAfterVoucher > 0
            ? Math.round((remainingAfterVoucher * eventPct) / 100)
            : 0;

        if ($('qr-cart-subtotal')) $('qr-cart-subtotal').textContent = SavoraApp.formatCurrency(cartSubtotal);
        const discRow = $('qr-cart-discount-row');
        const eventRow = $('qr-cart-event-row');
        const finalLabel = $('qr-cart-final-total-label');
        const finalVal = $('qr-cart-final-total');

        if (bookingVoucher) {
            if (discRow) {
                discRow.style.display = 'flex';
                if (bookingVoucher.minOrder > 0 && combinedSubtotal < bookingVoucher.minOrder) {
                    if ($('qr-cart-discount-label')) $('qr-cart-discount-label').textContent = `Booking Deal (${bookingVoucher.code} • Min ${SavoraApp.formatCurrency(bookingVoucher.minOrder)}):`;
                    if ($('qr-cart-discount-amount')) $('qr-cart-discount-amount').textContent = `-0 VND`;
                } else {
                    if ($('qr-cart-discount-label')) $('qr-cart-discount-label').textContent = `Booking Deal (${bookingVoucher.code} -${bookingVoucher.pct}%):`;
                    if ($('qr-cart-discount-amount')) $('qr-cart-discount-amount').textContent = `-${SavoraApp.formatCurrency(discountAmt)}`;
                }
            }
        } else if (discRow) {
            discRow.style.display = 'none';
        }

        if (eventRow) {
            if (eventPct > 0) {
                eventRow.style.display = 'flex';
                if ($('qr-cart-event-label')) $('qr-cart-event-label').textContent = `${currentSession.eventDiscountLabel || currentSession.eventOccasion || 'Event Discount'}:`;
                if ($('qr-cart-event-amount')) $('qr-cart-event-amount').textContent = `-${SavoraApp.formatCurrency(eventDiscountAmt)}`;
            } else {
                eventRow.style.display = 'none';
            }
        }

        if (bookingVoucher || eventPct > 0) {
            if (finalLabel) finalLabel.textContent = placedSubtotal > 0 ? 'Projected Table Total:' : 'Total After Discount:';
            if (finalVal) finalVal.textContent = SavoraApp.formatCurrency(Math.max(0, combinedSubtotal - discountAmt - eventDiscountAmt));
        } else {
            if (finalLabel) finalLabel.textContent = 'New Round Total:';
            if (finalVal) finalVal.textContent = SavoraApp.formatCurrency(cartSubtotal);
        }

        if (!cart.length) {
            box.innerHTML = `<p style="text-align:center;color:var(--text-muted);font-size:0.85rem;padding:22px 0;">Your selection is empty. Pick dishes from the menu on the left.</p>`;
            return;
        }

        box.innerHTML = cart.map((item, idx) => `
            <div class="qr-cart-item">
                <div class="qr-cart-item__top">
                    <span class="qr-cart-item__name">${esc(item.dishName)}</span>
                    <div class="qr-qty-stepper">
                        <button type="button" class="qr-qty-btn" data-idx="${idx}" data-delta="-1">−</button>
                        <strong style="font-size:0.85rem;min-width:18px;text-align:center;">${Number(item.quantity)}</strong>
                        <button type="button" class="qr-qty-btn" data-idx="${idx}" data-delta="1">+</button>
                    </div>
                </div>
                <div style="display:flex;justify-content:space-between;align-items:center;font-size:0.78rem;color:var(--text-muted);">
                    <span>${item.note ? `📝 ${esc(item.note)}` : 'No special note'}</span>
                    <strong style="color:var(--primary-color);">${SavoraApp.formatCurrency(item.price * item.quantity)}</strong>
                </div>
            </div>`).join('');

        box.querySelectorAll('.qr-qty-btn').forEach((btn) => {
            btn.onclick = () => {
                const idx = parseInt(btn.dataset.idx, 10);
                const delta = parseInt(btn.dataset.delta, 10);
                if (!cart[idx]) return;
                cart[idx].quantity += delta;
                if (cart[idx].quantity <= 0) cart.splice(idx, 1);
                renderCart();
            };
        });
    };

    const renderMenu = () => {
        const grid = $('qr-dish-grid');
        if (!grid) return;

        const filtered = allDishes.filter((d) =>
            (activeCategory === 'ALL' || d.categoryName === activeCategory) &&
            (!searchKeyword || `${d.dishName} ${d.description || ''}`.toLowerCase().includes(searchKeyword))
        );

        grid.innerHTML = filtered.length ? filtered.map((d) => {
            const unitPrice = d.discountPrice || d.price;
            const dishIdNum = Number(d.dishId);
            const isSoldOut = d.status === 'OUT_OF_STOCK';
            const disabledAttr = (isSoldOut || !hasValidQrSession) ? 'disabled aria-disabled="true"' : '';
            const btnLabel = isSoldOut ? 'Sold Out' : (hasValidQrSession ? '+ Add' : '🔒 Scan QR');
            return `
                <article class="qr-dish-card ${isSoldOut ? 'qr-dish-card--sold-out' : ''}">
                    <div class="qr-dish-card__media">
                        <img src="${safeImg(d.thumbnailUrl)}" alt="${esc(d.dishName)}" loading="lazy">
                        ${isSoldOut ? '<span class="qr-soldout-pill">SOLD OUT</span>' : ''}
                        ${!isSoldOut && d.isSignature ? '<span class="menu-card__badge">★ SIGNATURE</span>' : ''}
                    </div>
                    <div class="qr-dish-card__body">
                        <span class="menu-card__cat">${esc(d.categoryName)}</span>
                        <h3 class="menu-card__title">${esc(d.dishName)}</h3>
                        ${SavoraApp.renderDishRatingBadge(d, dishIdNum === flashedDishId)}
                        <p class="menu-card__desc">${esc(d.description || '')}</p>
                        <input type="text" class="qr-dish-note-input" id="dish-note-${dishIdNum}"
                               placeholder="${isSoldOut ? 'Sold out — currently unavailable' : 'Note for Chef (e.g. less spicy)...'}"
                               ${isSoldOut ? 'disabled' : ''}>
                        <div class="qr-dish-actions">
                            <div>
                                <span class="menu-card__price">${SavoraApp.formatCurrency(unitPrice)}</span>
                                ${d.discountPrice && !isSoldOut ? `<span class="menu-card__old-price">${SavoraApp.formatCurrency(d.price)}</span>` : ''}
                            </div>
                            <button type="button" class="btn btn-primary btn-add-qr-dish"
                                    data-id="${dishIdNum}" data-name="${esc(d.dishName)}" data-price="${Number(unitPrice)}"
                                    data-sold-out="${isSoldOut}"
                                    style="padding: 7px 12px; font-size: 0.78rem;"
                                    ${disabledAttr}>
                                ${btnLabel}
                            </button>
                        </div>
                    </div>
                </article>`;
        }).join('') : `<p style="color:var(--text-muted);grid-column:1/-1;text-align:center;padding:24px 0;">No dishes match your filter.</p>`;

        grid.querySelectorAll('[data-dish-reviews]').forEach((btn) => {
            btn.onclick = () => SavoraApp.openDishReviewModal(Number(btn.dataset.dishReviews));
        });

        grid.querySelectorAll('.btn-add-qr-dish').forEach((btn) => {
            btn.onclick = () => {
                if (btn.dataset.soldOut === 'true') {
                    showToast('This dish is sold out and cannot be selected.');
                    return;
                }
                if (!hasValidQrSession) {
                    showToast('Valid table QR token is required before adding dishes.');
                    return;
                }
                const dishId = parseInt(btn.dataset.id, 10);
                const dishName = btn.dataset.name;
                const price = parseFloat(btn.dataset.price);
                const noteInput = $(`dish-note-${dishId}`);
                const note = noteInput ? noteInput.value.trim() : '';

                const existing = cart.find((i) => i.dishId === dishId && i.note === note);
                if (existing) {
                    existing.quantity += 1;
                } else {
                    cart.push({ dishId, dishName, price, quantity: 1, note });
                }
                if (noteInput) noteInput.value = '';
                renderCart();
                switchPanelTab('cart');
                showToast(`Added ${dishName} to Table ${currentTableCode} order!`);
            };
        });
    };

    const loadMenu = async () => {
        const res = await SavoraApp.fetchApi(`/api/public/pasgo/menu?includeSoldOut=true&_t=${Date.now()}`);
        allDishes = res.data || [];
        const tabsBox = $('qr-category-tabs');
        if (tabsBox && allDishes.length) {
            const cats = [...new Set(allDishes.map((d) => d.categoryName).filter(Boolean))];
            if (activeCategory !== 'ALL' && !cats.includes(activeCategory)) {
                activeCategory = 'ALL';
            }
            tabsBox.innerHTML = [`<button type="button" class="category-tab ${activeCategory === 'ALL' ? 'active' : ''}" data-category="ALL">All Dishes</button>`,
                ...cats.map((c) => `<button type="button" class="category-tab ${activeCategory === c ? 'active' : ''}" data-category="${esc(c)}">${esc(c)}</button>`)].join('');
            tabsBox.querySelectorAll('.category-tab').forEach((tab) => {
                tab.onclick = () => {
                    tabsBox.querySelectorAll('.category-tab').forEach((t) => t.classList.remove('active'));
                    tab.classList.add('active');
                    activeCategory = tab.dataset.category || 'ALL';
                    renderMenu();
                };
            });
        }
        renderMenu();
    };

    $('qr-menu-search')?.addEventListener('input', (e) => {
        searchKeyword = e.target.value.trim().toLowerCase();
        renderMenu();
    });

    $('btn-submit-qr-order')?.addEventListener('click', async () => {
        const alertBox = $('qr-order-alert');
        if (alertBox) {
            alertBox.style.display = 'none';
            delete alertBox.dataset.fromServerError;
        }

        if (!cart.length) {
            if (alertBox) {
                alertBox.textContent = 'Please add at least 1 dish before sending to the kitchen.';
                alertBox.style.display = 'block';
                alertBox.dataset.fromServerError = 'true';
            }
            return;
        }

        const btn = $('btn-submit-qr-order');
        btn.disabled = true;
        btn.textContent = 'Sending to Kitchen...';

        try {
            const res = await SavoraApp.fetchApi('/api/public/qr/order', {
                method: 'POST',
                body: JSON.stringify({
                    tableCode: currentTableCode,
                    qrToken: currentQrToken,
                    orderNote: $('qr-general-note')?.value.trim() || null,
                    items: cart.map((i) => ({ dishId: i.dishId, quantity: i.quantity, note: i.note }))
                })
            });
            cart = [];
            if ($('qr-general-note')) $('qr-general-note').value = '';
            currentSession = res.data;
            renderSessionBanner();
            renderKitchenTracker();
            switchPanelTab('kitchen');
            showToast(`Order sent to Chef for Table ${currentTableCode}!`);
        } catch (err) {
            if (alertBox) {
                alertBox.textContent = err.message;
                alertBox.style.display = 'block';
                alertBox.dataset.fromServerError = 'true';
            }
        } finally {
            btn.disabled = false;
            btn.textContent = '🔥 Send Order to Kitchen';
            if (currentSession) renderSessionBanner();
        }
    });

    $('btn-refresh-kitchen')?.addEventListener('click', () => {
        loadTableSession();
        showToast('Refreshed live kitchen status!');
    });

    $('btn-show-qr-modal')?.addEventListener('click', () => {
        const tokenQuery = currentQrToken ? `?token=${encodeURIComponent(currentQrToken)}` : '';
        const qrUrl = `${window.location.origin}/qr/table/${encodeURIComponent(currentTableCode)}${tokenQuery}`;
        if ($('qr-modal-title')) $('qr-modal-title').textContent = `QR Code — Table ${currentTableCode}`;
        if ($('qr-modal-url')) $('qr-modal-url').textContent = qrUrl;
        if ($('qr-modal-img')) {
            $('qr-modal-img').src = `https://api.qrserver.com/v1/create-qr-code/?size=220x220&data=${encodeURIComponent(qrUrl)}`;
        }
        if ($('qr-preview-modal')) $('qr-preview-modal').style.display = 'flex';
    });

    $('btn-close-qr-modal')?.addEventListener('click', () => {
        if ($('qr-preview-modal')) $('qr-preview-modal').style.display = 'none';
    });

    renderCart();
    loadTableSession(false);
    loadMenu();
    SavoraApp.onRealtimeSync(() => {
        loadTableSession(true);
        loadMenu();
    });
    document.addEventListener('visibilitychange', () => {
        if (!document.hidden) {
            loadTableSession(true);
            loadMenu();
        }
    });
    window.addEventListener('focus', () => {
        loadTableSession(true);
        loadMenu();
    });
    let qrPollTickCount = 0;
    setInterval(() => {
        if (document.hidden) return;
        loadTableSession(true);
        qrPollTickCount += 1;
        if (qrPollTickCount % 3 === 0) {
            loadMenu();
        }
    }, 1500);
});
