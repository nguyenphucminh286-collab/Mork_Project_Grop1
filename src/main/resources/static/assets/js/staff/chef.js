/**
 * SAVORA — Chef Kitchen Display System (KDS)
 * Workflow: PENDING -> COOKING -> READY (then Waiter marks SERVED)
 */
document.addEventListener('DOMContentLoaded', () => {
  let allKitchenItems = [];
  let selectedTableFilter = 'ALL';
  let activeViewMode = 'kanban'; // 'kanban' | 'table'
  let activeKpiFilter = 'ALL';   // 'ALL' | 'PENDING' | 'COOKING' | 'READY' | 'SERVED'
  const btnChefFilterAll = document.getElementById('btnChefFilterAll');

  const colPendingList = document.getElementById('colPendingList');
  const colCookingList = document.getElementById('colCookingList');
  const colReadyList   = document.getElementById('colReadyList');

  const colWrapPending = document.getElementById('colWrapPending');
  const colWrapCooking = document.getElementById('colWrapCooking');
  const colWrapReady   = document.getElementById('colWrapReady');

  const chefBoardGrid      = document.getElementById('chefBoardGrid');
  const chefTableGroupGrid = document.getElementById('chefTableGroupGrid');
  const chefServedPanel    = document.getElementById('chefServedPanel');
  const chefServedTbody    = document.getElementById('chefServedTbody');

  const kpiChefPending = document.getElementById('kpiChefPending');
  const kpiChefCooking = document.getElementById('kpiChefCooking');
  const kpiChefReady   = document.getElementById('kpiChefReady');
  const kpiChefServed  = document.getElementById('kpiChefServed');

  const badgePendingCount = document.getElementById('badgePendingCount');
  const badgeCookingCount = document.getElementById('badgeCookingCount');
  const badgeReadyCount   = document.getElementById('badgeReadyCount');

  const chefTableFilterPills = document.getElementById('chefTableFilterPills');
  const chefSearchInput      = document.getElementById('chefSearchInput');
  const btnChefStartAll      = document.getElementById('btnChefStartAll');
  const chefActionAlert      = document.getElementById('chefActionAlert');

  const SVG = {
    clock: '<svg class="chef-svg" viewBox="0 0 24 24" width="12" height="12" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="10"/><polyline points="12 6 12 12 16 14"/></svg>',
    flame: '<svg class="chef-svg" viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 12c2-2.96 0-7-1-8 0 3.038-1.773 4.741-3 6-1.226 1.26-2 3.24-2 5a6 6 0 1 0 12 0c0-1.532-1.056-3.94-2-5-1.786 3-2.791 3-4 2Z"/></svg>',
    bell: '<svg class="chef-svg" viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9"/><path d="M10.3 21a1.94 1.94 0 0 0 3.4 0"/></svg>',
    checkCircle: '<svg class="chef-svg" viewBox="0 0 24 24" width="14" height="14" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M22 11.08V12a10 10 0 1 1-5.93-9.14"/><polyline points="22 4 12 14.01 9 11.01"/></svg>',
    note: '<svg class="chef-svg" viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><polyline points="14 2 14 8 20 8"/><line x1="16" y1="13" x2="8" y2="13"/><line x1="16" y1="17" x2="8" y2="17"/></svg>'
  };

  function escapeHtml(value) {
    return String(value ?? '')
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  function showAlert(msg, type = 'success') {
    if (!chefActionAlert) return;
    chefActionAlert.className = `alert alert-${type}`;
    chefActionAlert.textContent = msg;
    chefActionAlert.style.display = 'block';
    clearTimeout(window.__chefAlertTimer);
    window.__chefAlertTimer = setTimeout(() => {
      chefActionAlert.style.display = 'none';
    }, 3500);
  }

  async function loadKitchenQueue() {
    try {
      const res = await SavoraApp.fetchApi('/api/staff/kitchen/items');
      allKitchenItems = res?.data || [];
      updateKpisAndTablePills();
      renderKitchenView();
    } catch (err) {
      if (colPendingList) {
        colPendingList.innerHTML = `<div class="chef-empty-col">${escapeHtml(err.message || 'Unable to load kitchen queue.')}</div>`;
      }
    }
  }

  function updateKpisAndTablePills() {
    let pendingQty = 0;
    let cookingQty = 0;
    let readyQty   = 0;
    let servedQty  = 0;

    const tableCounts = new Map();

    allKitchenItems.forEach((item) => {
      const qty = Number(item.quantity || 1);
      if (item.itemStatus === 'PENDING') pendingQty += qty;
      else if (item.itemStatus === 'COOKING') cookingQty += qty;
      else if (item.itemStatus === 'READY') readyQty += qty;
      else if (item.itemStatus === 'SERVED') servedQty += qty;

      if (item.itemStatus !== 'SERVED' && item.tableCode) {
        tableCounts.set(item.tableCode, (tableCounts.get(item.tableCode) || 0) + 1);
      }
    });

    if (kpiChefPending) kpiChefPending.textContent = String(pendingQty);
    if (kpiChefCooking) kpiChefCooking.textContent = String(cookingQty);
    if (kpiChefReady)   kpiChefReady.textContent   = String(readyQty);
    if (kpiChefServed)  kpiChefServed.textContent  = String(servedQty);

    if (chefTableFilterPills) {
      const tables = Array.from(tableCounts.keys()).sort();
      if (selectedTableFilter !== 'ALL' && !tableCounts.has(selectedTableFilter)) {
        selectedTableFilter = 'ALL';
      }
      chefTableFilterPills.innerHTML = [
        `<button type="button" class="chef-pill ${selectedTableFilter === 'ALL' ? 'active' : ''}" data-table="ALL">All Active Tables (${tables.length})</button>`,
        ...tables.map((code) => `
          <button type="button" class="chef-pill ${selectedTableFilter === code ? 'active' : ''}" data-table="${escapeHtml(code)}">
            ${escapeHtml(code)} (${tableCounts.get(code)})
          </button>`)
      ].join('');

      chefTableFilterPills.querySelectorAll('.chef-pill').forEach((btn) => {
        btn.addEventListener('click', () => {
          selectedTableFilter = btn.dataset.table || 'ALL';
          updateKpisAndTablePills();
          renderKitchenView();
        });
      });
    }
  }

  function getFilteredItems() {
    const query = (chefSearchInput?.value || '').trim().toLowerCase();
    return allKitchenItems.filter((item) => {
      const matchTable = selectedTableFilter === 'ALL' || item.tableCode === selectedTableFilter;
      const matchSearch = !query || [item.dishName, item.orderCode, item.tableCode, item.categoryName, item.note]
        .filter(Boolean)
        .join(' ')
        .toLowerCase()
        .includes(query);
      return matchTable && matchSearch;
    });
  }

  function renderTicketCard(item) {
    const status = item.itemStatus;
    const noteText = item.note || item.orderNote || '';
    const noteHtml = noteText
      ? `<div class="chef-note-box">${SVG.note}<span>Note: ${escapeHtml(noteText)}</span></div>`
      : '';

    let actionHtml = '';
    if (status === 'PENDING') {
      actionHtml = `
        <div class="chef-ticket-actions">
          <button type="button" class="btn-chef-cook" data-id="${item.orderItemId}" data-next="COOKING">
            ${SVG.flame} <span>Start Cooking</span>
          </button>
        </div>`;
    } else if (status === 'COOKING') {
      actionHtml = `
        <div class="chef-ticket-actions">
          <button type="button" class="btn-chef-ready" data-id="${item.orderItemId}" data-next="READY">
            ${SVG.bell} <span>Mark Ready for Waiter</span>
          </button>
        </div>`;
    } else if (status === 'READY') {
      actionHtml = `
        <div class="chef-ticket-actions">
          <div class="chef-waiting-waiter">
            ${SVG.checkCircle} <span>Ready at Pass Window (${escapeHtml(item.tableCode)})</span>
          </div>
        </div>`;
    }

    return `
      <article class="chef-ticket-card ticket-${escapeHtml(status.toLowerCase())}">
        <div class="chef-ticket-top">
          <span class="chef-table-chip">${escapeHtml(item.tableCode)} • ${escapeHtml(item.area || 'Main Hall')}</span>
          <span class="chef-time-meta">${SVG.clock} <span>${escapeHtml(item.orderedAt || 'Just now')} • ~${Number(item.prepTimeMinutes || 15)}m</span></span>
        </div>
        <div class="chef-dish-row">
          <span class="chef-qty-badge">${Number(item.quantity || 1)}x</span>
          <div>
            <div class="chef-dish-title">${escapeHtml(item.dishName)}</div>
            <div class="chef-dish-cat">${escapeHtml(item.categoryName || 'Main Course')} • ${escapeHtml(item.orderCode)}</div>
          </div>
        </div>
        ${noteHtml}
        ${actionHtml}
      </article>
    `;
  }

  function bindTicketActions(rootEl) {
    if (!rootEl) return;
    rootEl.querySelectorAll('.btn-chef-cook, .btn-chef-ready').forEach((btn) => {
      btn.addEventListener('click', () => updateDishStatus(Number(btn.dataset.id), btn.dataset.next, btn));
    });
  }

  function syncModeAndKpiUi() {
    document.querySelectorAll('.chef-mode-btn').forEach((btn) => {
      const active = btn.dataset.kdsMode === activeViewMode;
      btn.classList.toggle('active', active);
      btn.setAttribute('aria-selected', String(active));
    });

    document.querySelectorAll('.chef-kpi-card').forEach((card) => {
      const active = card.dataset.kpiFilter === activeKpiFilter;
      card.classList.toggle('active', active);
      card.setAttribute('aria-pressed', String(active));
    });
    if (btnChefFilterAll) {
      const isAll = activeKpiFilter === 'ALL';
      btnChefFilterAll.classList.toggle('active', isAll);
      btnChefFilterAll.setAttribute('aria-pressed', String(isAll));
    }
  }

  function renderKitchenView() {
    syncModeAndKpiUi();
    const filtered = getFilteredItems();

    // Served Today panel vs active queue
    const showingServed = activeKpiFilter === 'SERVED';
    if (chefServedPanel) chefServedPanel.hidden = !showingServed;

    if (showingServed) {
      if (chefBoardGrid) chefBoardGrid.hidden = true;
      if (chefTableGroupGrid) chefTableGroupGrid.hidden = true;
      renderServedHistory(filtered.filter((i) => i.itemStatus === 'SERVED'));
      return;
    }

    const pendingItems = filtered.filter((i) => i.itemStatus === 'PENDING');
    const cookingItems = filtered.filter((i) => i.itemStatus === 'COOKING');
    const readyItems   = filtered.filter((i) => i.itemStatus === 'READY');

    if (badgePendingCount) badgePendingCount.textContent = String(pendingItems.length);
    if (badgeCookingCount) badgeCookingCount.textContent = String(cookingItems.length);
    if (badgeReadyCount)   badgeReadyCount.textContent   = String(readyItems.length);
    if (btnChefStartAll)   btnChefStartAll.disabled      = pendingItems.length === 0;

    if (activeViewMode === 'table') {
      if (chefBoardGrid) chefBoardGrid.hidden = true;
      if (chefTableGroupGrid) {
        chefTableGroupGrid.hidden = false;
        const tableActiveItems = filtered.filter((i) => {
          if (i.itemStatus === 'SERVED') return false;
          return activeKpiFilter === 'ALL' || i.itemStatus === activeKpiFilter;
        });
        renderTableGroupView(tableActiveItems);
      }
      return;
    }

    if (chefTableGroupGrid) chefTableGroupGrid.hidden = true;
    if (chefBoardGrid) {
      chefBoardGrid.hidden = false;
      chefBoardGrid.classList.toggle('is-single-col', activeKpiFilter !== 'ALL');
    }

    if (colWrapPending) colWrapPending.hidden = activeKpiFilter !== 'ALL' && activeKpiFilter !== 'PENDING';
    if (colWrapCooking) colWrapCooking.hidden = activeKpiFilter !== 'ALL' && activeKpiFilter !== 'COOKING';
    if (colWrapReady)   colWrapReady.hidden   = activeKpiFilter !== 'ALL' && activeKpiFilter !== 'READY';

    if (colPendingList) {
      colPendingList.innerHTML = pendingItems.length
        ? pendingItems.map(renderTicketCard).join('')
        : '<div class="chef-empty-col">No new dishes waiting to cook.</div>';
      bindTicketActions(colPendingList);
    }

    if (colCookingList) {
      colCookingList.innerHTML = cookingItems.length
        ? cookingItems.map(renderTicketCard).join('')
        : '<div class="chef-empty-col">No dishes currently on the stove.</div>';
      bindTicketActions(colCookingList);
    }

    if (colReadyList) {
      colReadyList.innerHTML = readyItems.length
        ? readyItems.map(renderTicketCard).join('')
        : '<div class="chef-empty-col">No dishes waiting for waiter pickup.</div>';
      bindTicketActions(colReadyList);
    }
  }

  function renderTableGroupView(activeItems) {
    if (!chefTableGroupGrid) return;
    if (!activeItems.length) {
      chefTableGroupGrid.innerHTML = '<div class="chef-served-panel"><div class="chef-empty-col">No active kitchen orders match the current filter.</div></div>';
      return;
    }

    const byTable = new Map();
    activeItems.forEach((item) => {
      const code = item.tableCode || 'TAKEAWAY';
      if (!byTable.has(code)) byTable.set(code, []);
      byTable.get(code).push(item);
    });

    chefTableGroupGrid.innerHTML = Array.from(byTable.entries()).sort(([a], [b]) => a.localeCompare(b)).map(([code, items]) => {
      const pendingIds = items.filter((i) => i.itemStatus === 'PENDING').map((i) => i.orderItemId);
      const area = items[0]?.area || 'Main Hall';
      return `
        <article class="chef-table-card">
          <header class="chef-table-card-head">
            <div>
              <div class="chef-table-card-title">${escapeHtml(code)}</div>
              <div class="chef-table-card-sub">${escapeHtml(area)} • ${items.length} dish ticket(s)</div>
            </div>
            ${pendingIds.length ? `
              <button type="button" class="btn-chef-batch btn-table-start-all" data-table="${escapeHtml(code)}">
                Start All (${pendingIds.length})
              </button>` : ''}
          </header>
          <div class="chef-table-card-body">
            ${items.map(renderTicketCard).join('')}
          </div>
        </article>
      `;
    }).join('');

    bindTicketActions(chefTableGroupGrid);
    chefTableGroupGrid.querySelectorAll('.btn-table-start-all').forEach((btn) => {
      btn.addEventListener('click', () => {
        const code = btn.dataset.table;
        const targets = getFilteredItems().filter((i) => i.tableCode === code && i.itemStatus === 'PENDING');
        batchStartCooking(targets, btn);
      });
    });
  }

  function renderServedHistory(servedItems) {
    if (!chefServedTbody) return;
    if (!servedItems.length) {
      chefServedTbody.innerHTML = '<tr><td colspan="7" class="chef-empty-col">No served dishes recorded in active orders yet.</td></tr>';
      return;
    }
    chefServedTbody.innerHTML = servedItems.map((i) => `
      <tr>
        <td><strong>${escapeHtml(i.tableCode)}</strong> <small style="color:var(--text-muted);">${escapeHtml(i.area || '')}</small></td>
        <td><strong>${escapeHtml(i.orderCode)}</strong></td>
        <td><strong>${escapeHtml(i.dishName)}</strong></td>
        <td><strong>${Number(i.quantity || 1)}x</strong></td>
        <td>${escapeHtml(i.categoryName || 'Main Course')}</td>
        <td>${escapeHtml(i.orderedAt || '—')}</td>
        <td><span class="chef-served-badge">${SVG.checkCircle} <span>SERVED</span></span></td>
      </tr>
    `).join('');
  }

  async function updateDishStatus(orderItemId, targetStatus, btnEl) {
    const originalHtml = btnEl.innerHTML;
    btnEl.disabled = true;
    btnEl.textContent = 'Updating...';
    try {
      const res = await SavoraApp.fetchApi(`/api/staff/kitchen/items/${orderItemId}/status`, {
        method: 'POST',
        body: JSON.stringify({ status: targetStatus })
      });
      showAlert(res.message || `Dish updated to ${targetStatus}.`, 'success');
      await loadKitchenQueue();
    } catch (err) {
      showAlert(err.message || 'Failed to update dish status.', 'error');
      btnEl.disabled = false;
      btnEl.innerHTML = originalHtml;
    }
  }

  async function batchStartCooking(items, btnEl) {
    if (!items.length || !btnEl) return;
    const origText = btnEl.textContent;
    btnEl.disabled = true;
    btnEl.textContent = 'Starting...';
    try {
      let okCount = 0;
      for (const it of items) {
        try {
          await SavoraApp.fetchApi(`/api/staff/kitchen/items/${it.orderItemId}/status`, {
            method: 'POST',
            body: JSON.stringify({ status: 'COOKING' })
          });
          okCount++;
        } catch (_) {
          // Continue updating remaining pending items cleanly
        }
      }
      if (okCount > 0) {
        showAlert(`Started cooking ${okCount} pending dish(es).`, 'success');
      } else {
        showAlert('Unable to start pending dishes.', 'error');
      }
      await loadKitchenQueue();
    } finally {
      btnEl.disabled = false;
      btnEl.textContent = origText;
    }
  }

  document.querySelectorAll('.chef-mode-btn').forEach((btn) => {
    btn.addEventListener('click', () => {
      activeViewMode = btn.dataset.kdsMode || 'kanban';
      if (activeKpiFilter === 'SERVED') activeKpiFilter = 'ALL';
      renderKitchenView();
    });
  });

  document.querySelectorAll('.chef-kpi-card').forEach((card) => {
    card.addEventListener('click', () => {
      const target = card.dataset.kpiFilter || 'ALL';
      activeKpiFilter = activeKpiFilter === target ? 'ALL' : target;
      renderKitchenView();
    });
  });

  document.getElementById('btnChefBackToQueue')?.addEventListener('click', () => {
    activeKpiFilter = 'ALL';
    renderKitchenView();
  });

  btnChefStartAll?.addEventListener('click', () => {
    const pendingTargets = getFilteredItems().filter((i) => i.itemStatus === 'PENDING');
    batchStartCooking(pendingTargets, btnChefStartAll);
  });

  chefSearchInput?.addEventListener('input', renderKitchenView);

  document.getElementById('btnRefreshKitchen')?.addEventListener('click', async (event) => {
    const btn = event.currentTarget;
    btn.disabled = true;
    btn.classList.add('is-refreshing');
    try {
      await loadKitchenQueue();
    } finally {
      btn.disabled = false;
      btn.classList.remove('is-refreshing');
    }
  });

  btnChefFilterAll?.addEventListener('click', () => {
    activeKpiFilter = 'ALL';
    renderKitchenView();
  });

  loadKitchenQueue();
  if (window.SavoraApp && SavoraApp.onRealtimeSync) {
    SavoraApp.onRealtimeSync(loadKitchenQueue);
  }
  setInterval(() => {
    if (!document.hidden) loadKitchenQueue();
  }, 2500);
  document.addEventListener('visibilitychange', () => {
    if (!document.hidden) loadKitchenQueue();
  });
});
