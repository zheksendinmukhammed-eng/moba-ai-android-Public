/* KASSA demo bank — UI layer */
(function () {
  'use strict';

  var $ = function (s, r) { return (r || document).querySelector(s); };
  var $$ = function (s, r) { return Array.prototype.slice.call((r || document).querySelectorAll(s)); };

  var KB = window.KassaBank;
  var bridge = window.CasinoBridge || null;

  /* ---------- tabs ---------- */
  function showTab(name) {
    $$('.screen').forEach(function (s) { s.classList.remove('active'); });
    var scr = $('#screen-' + name);
    if (scr) scr.classList.add('active');
    $$('.tab').forEach(function (t) { t.classList.toggle('active', t.dataset.tab === name); });
    renderAll();
  }

  document.addEventListener('click', function (e) {
    var tabBtn = e.target.closest('[data-tab]');
    if (tabBtn) { showTab(tabBtn.dataset.tab); return; }
    var openBtn = e.target.closest('[data-open]');
    if (openBtn) { openSheet(openBtn.dataset.open); }
  });

  /* ---------- sheets ---------- */
  var overlay = $('#overlay');
  var currentSheet = null;

  function openSheet(name) {
    closeSheet();
    var sheet = $('#sheet-' + name);
    if (!sheet) return;
    currentSheet = name;
    sheet.hidden = false;
    overlay.hidden = false;
    requestAnimationFrame(function () {
      overlay.classList.add('show');
      sheet.classList.add('show');
    });
  }

  function closeSheet() {
    if (!currentSheet) return;
    var sheet = $('#sheet-' + currentSheet);
    sheet.classList.remove('show');
    overlay.classList.remove('show');
    setTimeout(function () {
      sheet.hidden = true;
      overlay.hidden = true;
    }, 220);
    currentSheet = null;
  }

  overlay.addEventListener('click', closeSheet);
  document.addEventListener('keydown', function (e) {
    if (e.key === 'Escape') closeSheet();
  });

  /* ---------- chips (быстрые суммы) ---------- */
  $$('.chip').forEach(function (c) {
    c.addEventListener('click', function () {
      var input = $('#' + c.dataset.fill);
      if (!input) return;
      if (c.dataset.v === 'half') input.value = Math.max(0, Math.floor(KB.getBalance() / 2));
      else if (c.dataset.v === 'all') input.value = KB.getBalance();
      else if (c.dataset.v === 'all-casino') input.value = bridge ? bridge.getCasinoBalance() : 0;
      else if (c.dataset.v === 'all-bank') input.value = KB.getBalance();
      else input.value = c.dataset.v;
    });
  });

  /* ---------- toast & success ---------- */
  var toastEl = $('#toast');
  var toastTimer = null;
  function toast(msg) {
    toastEl.textContent = msg;
    toastEl.hidden = false;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () { toastEl.hidden = true; }, 2600);
  }

  function successBurst(text) {
    var layer = $('#success-layer');
    $('#success-text').textContent = text;
    layer.hidden = false;
    setTimeout(function () { layer.hidden = true; }, 1300);
  }

  /* ---------- actions ---------- */
  $('#btn-deposit').addEventListener('click', function () {
    var amount = Number($('#dep-amount').value);
    var r = KB.deposit(amount);
    if (!r.ok) return toast(r.error);
    $('#dep-amount').value = '';
    closeSheet();
    successBurst('Пополнено на ' + KB.fmt(amount));
    renderAll();
  });

  $('#btn-withdraw').addEventListener('click', function () {
    var amount = Number($('#wd-amount').value);
    var r = KB.withdraw(amount, { onDone: renderAll });
    var err = $('#wd-err');
    if (!r.ok) {
      err.textContent = r.error;
      err.hidden = false;
      return;
    }
    err.hidden = true;
    $('#wd-amount').value = '';
    closeSheet();
    toast('Заявка на вывод ' + KB.fmt(amount) + ' создана — в обработке');
    renderAll();
  });

  $('#btn-transfer').addEventListener('click', function () {
    var phone = $('#tr-phone').value;
    var amount = Number($('#tr-amount').value);
    var r = KB.transfer(phone, amount);
    var err = $('#tr-err');
    if (!r.ok) {
      err.textContent = r.error;
      err.hidden = false;
      return;
    }
    err.hidden = true;
    $('#tr-phone').value = '';
    $('#tr-amount').value = '';
    closeSheet();
    successBurst('Переведено ' + KB.fmt(amount));
    renderAll();
  });

  /* ---------- оплата услуг ---------- */
  var selectedService = null;
  $$('.svc').forEach(function (s) {
    s.addEventListener('click', function () {
      $$('.svc').forEach(function (x) { x.classList.remove('sel'); });
      s.classList.add('sel');
      selectedService = s.dataset.svc;
      var box = $('#pay-amount-box');
      var btn = $('#btn-pay');
      var input = $('#pay-amount');
      box.hidden = false;
      btn.hidden = false;
      var m = selectedService.match(/([\d\u00a0\u2009 ]+)\s?₸/);
      input.value = m ? m[1].replace(/[\s\u00a0\u2009]/g, '') : '';
    });
  });

  $('#btn-pay').addEventListener('click', function () {
    if (!selectedService) return;
    var amount = Number($('#pay-amount').value);
    var r = KB.pay(selectedService, amount);
    if (!r.ok) return toast(r.error);
    closeSheet();
    successBurst('Оплачено ' + KB.fmt(amount));
    renderAll();
  });

  /* ---------- мост казино ⇄ банк ---------- */
  function casinoBalance() {
    try { return Number(bridge && bridge.getCasinoBalance()) || 0; } catch (e) { return 0; }
  }

  function renderCasinoBar() {
    if (!bridge) return;
    $('#casino-bar').hidden = false;
    $('#cb-balance').textContent = casinoBalance().toLocaleString('ru-RU');
  }

  $('#btn-casino-sheet').addEventListener('click', function () {
    $('#cb-bal-2').textContent = KB.fmt(casinoBalance());
    $('#cb-bal-bank').textContent = KB.fmt(KB.getBalance());
    $('#cb-err').hidden = true;
    openSheet('casino');
  });

  $('#btn-casino-to-bank').addEventListener('click', function () {
    var amount = Math.floor(Number($('#cb-amount').value));
    if (!amount || amount <= 0) return showCbErr('Введите сумму');
    if (amount > casinoBalance()) return showCbErr('В казино недостаточно фишек');
    var moved = false;
    try { moved = bridge.casinoToBank(amount) === true; } catch (e) { moved = false; }
    if (!moved) return showCbErr('Казино не подтвердило перевод');
    KB.deposit(amount, { source: 'casino' });
    $('#cb-amount').value = '';
    closeSheet();
    successBurst('Зачислено ' + KB.fmt(amount));
    renderCasinoBar();
  });

  $('#btn-bank-to-casino').addEventListener('click', function () {
    var amount = Math.floor(Number($('#cb-amount').value));
    var r = KB.transferToCasino(amount);
    if (!r.ok) return showCbErr(r.error);
    try { bridge.bankToCasino(amount); } catch (e) { /* мост недоступен */ }
    $('#cb-amount').value = '';
    closeSheet();
    successBurst('Выведено ' + KB.fmt(amount));
    renderCasinoBar();
  });

  function showCbErr(msg) {
    var err = $('#cb-err');
    err.textContent = msg;
    err.hidden = false;
  }

  if (bridge) {
    $('#tile-casino').addEventListener('click', function () {
      try { bridge.openCasino(); } catch (e) { toast('Не удалось открыть казино'); }
    });
    KB.onChange(renderCasinoBar);
    renderCasinoBar();
  }

  /* ---------- QR (псевдо-QR из блоков) ---------- */
  (function drawQr() {
    var cv = $('#qr-canvas');
    var ctx = cv.getContext('2d');
    var n = 21, cell = cv.width / n;
    var seed = 8881;
    function rnd() {
      seed = (seed * 1103515245 + 12345) % 2147483648;
      return seed / 2147483648;
    }
    ctx.fillStyle = '#fff';
    ctx.fillRect(0, 0, cv.width, cv.height);
    ctx.fillStyle = '#1c1c1e';
    for (var y = 0; y < n; y++) {
      for (var x = 0; x < n; x++) {
        if (rnd() > 0.52) ctx.fillRect(x * cell, y * cell, cell, cell);
      }
    }
    // «глаза» как у QR
    function eye(cx, cy) {
      ctx.fillStyle = '#1c1c1e';
      ctx.fillRect(cx, cy, cell * 7, cell * 7);
      ctx.fillStyle = '#fff';
      ctx.fillRect(cx + cell, cy + cell, cell * 5, cell * 5);
      ctx.fillStyle = '#e8322a';
      ctx.fillRect(cx + cell * 2, cy + cell * 2, cell * 3, cell * 3);
    }
    ctx.fillStyle = '#fff';
    ctx.fillRect(0, 0, cell * 8, cell * 8);
    ctx.fillRect(cv.width - cell * 7, 0, cell * 8, cell * 8);
    ctx.fillRect(0, cv.height - cell * 7, cell * 8, cell * 8);
    eye(cell, cell);
    eye(cv.width - cell * 6, cell);
    eye(cell, cv.height - cell * 6);
  })();

  /* ---------- уведомления ---------- */
  $('#btn-bell').addEventListener('click', function () {
    openSheet('notify');
    KB.markNotificationsRead();
    renderBell();
  });

  function renderBell() {
    var st = KB.getState();
    var unread = st.notifications.some(function (n) { return !n.read; });
    $('#bell-dot').hidden = !unread;
  }

  /* ---------- рендер ---------- */
  function txRow(t, opts) {
    opts = opts || {};
    var li = document.createElement('li');
    li.className = 'tx';
    var icoCls = t.amount > 0 ? 'tx-ico in' : 'tx-ico';
    var icons = { deposit: '⬇️', withdraw: '⬆️', transfer: '💸', pay: '🧰' };
    var amt = (t.amount > 0 ? '+' : '−') + KB.fmt(Math.abs(t.amount));
    var status = t.status === 'pending'
      ? '<span class="tx-status pending">В обработке</span>'
      : (opts.showStatus ? '<span class="tx-status done">Исполнено</span>' : '');
    li.innerHTML =
      '<div class="' + icoCls + '">' + (icons[t.type] || '💠') + '</div>' +
      '<div class="tx-main"><div class="tx-title">' + esc(t.title) + '</div>' +
      '<div class="tx-sub">' + esc(t.sub || '') + '</div>' + status + '</div>' +
      '<div class="tx-amount ' + (t.amount > 0 ? 'plus' : '') + '">' + amt + '</div>';
    return li;
  }

  function esc(s) {
    return String(s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }

  function fillList(el, items, opts) {
    el.innerHTML = '';
    if (!items.length) {
      if (opts && opts.emptyEl) opts.emptyEl.hidden = !items.length;
      return;
    }
    items.forEach(function (t) { el.appendChild(txRow(t, opts)); });
  }

  function renderAll() {
    var st = KB.getState();
    var bal = KB.fmt(st.balance);
    $('#home-balance').textContent = bal;
    $('#profile-balance').textContent = bal;
    $('#user-name').textContent = st.userName;
    $('#profile-name').textContent = st.userName;
    $('#avatar').textContent = (st.userName[0] || 'И').toUpperCase();
    $('#card-holder').textContent = st.userName.toUpperCase();
    $('#profile-phone').textContent = st.phone;
    $('#limit-left').textContent = KB.fmt(Math.max(0, KB.DAILY_LIMIT - st.withdrawnToday));

    var all = st.transactions;
    fillList($('#home-tx'), all.slice(0, 4));
    fillList($('#all-tx'), all, { emptyEl: $('#history-empty'), showStatus: true });
    fillList($('#pending-tx'), all.filter(function (t) { return t.status === 'pending'; }),
      { emptyEl: $('#pending-empty') });
    fillList($('#notify-list'), st.notifications.map(function (n) {
      return { title: n.title, sub: n.body, amount: n.title.indexOf('Пополнение') === 0 ? 1 : -1, status: 'done', type: 'deposit' };
    }), { emptyEl: $('#notify-empty') });
    renderBell();
  }

  KB.onChange(renderAll);
  renderAll();

  /* ---------- deep links от казино ----------
     casino-bank/?action=withdraw&amount=15000
     casino-bank/?action=deposit&amount=5000&auto=1
  */
  (function handleDeepLink() {
    var q = new URLSearchParams(location.search);
    var action = q.get('action');
    var amount = Number(q.get('amount'));
    if (!action || !amount) return;
    if (action === 'withdraw') {
      openSheet('withdraw');
      $('#wd-amount').value = amount;
    } else if (action === 'deposit') {
      if (q.get('auto') === '1') {
        KB.deposit(amount, { source: 'casino' });
        successBurst('Зачислено ' + KB.fmt(amount));
      } else {
        openSheet('deposit');
        $('#dep-amount').value = amount;
      }
    }
  })();
})();
