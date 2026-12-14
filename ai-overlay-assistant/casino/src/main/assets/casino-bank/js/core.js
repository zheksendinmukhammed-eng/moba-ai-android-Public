/* KASSA demo bank — core state & transaction engine.
 * Валюта виртуальная: 1 игровой кредит = 1 ₸. Реальных платежей нет.
 */
(function () {
  'use strict';

  var STORE_KEY = 'kassa_demo_state_v1';
  var MIN_WITHDRAW = 1000;
  var DAILY_LIMIT = 2000000;

  var defaultState = {
    balance: 1000,                       // стартовый баланс совпадает с casino Bank (1000)
    userName: 'Игрок',
    phone: '+7 (7••) •••-••-81',
    cardLast4: '8881',
    transactions: [],                    // {id, type, title, sub, amount(+/-), ts, status, source}
    notifications: [],                   // {id, title, body, ts, read}
    withdrawnToday: 0,
    dayKey: dayKey()
  };

  function dayKey() {
    var d = new Date();
    return d.getFullYear() + '-' + (d.getMonth() + 1) + '-' + d.getDate();
  }

  function load() {
    try {
      var raw = localStorage.getItem(STORE_KEY);
      if (!raw) return clone(defaultState);
      var st = JSON.parse(raw);
      if (st.dayKey !== dayKey()) { st.withdrawnToday = 0; st.dayKey = dayKey(); }
      return st;
    } catch (e) {
      return clone(defaultState);
    }
  }

  function clone(o) { return JSON.parse(JSON.stringify(o)); }

  function save() {
    try { localStorage.setItem(STORE_KEY, JSON.stringify(state)); } catch (e) { /* private mode */ }
    listeners.forEach(function (fn) { try { fn(state); } catch (e) { /* listener error */ } });
  }

  var state = load();
  var listeners = [];

  function fmt(n) {
    return Math.round(n).toString().replace(/\B(?=(\d{3})+(?!\d))/g, '\u2009') + ' ₸';
  }

  function uid() {
    return 'tx' + Date.now().toString(36) + Math.floor(Math.random() * 1e4).toString(36);
  }

  function now() { return Date.now(); }

  function addTx(tx) {
    tx.id = uid();
    tx.ts = now();
    state.transactions.unshift(tx);
    state.transactions = state.transactions.slice(0, 200);
    save();
    return tx;
  }

  function notify(title, body) {
    state.notifications.unshift({ id: uid(), title: title, body: body, ts: now(), read: false });
    state.notifications = state.notifications.slice(0, 50);
    save();
  }

  /* --- операции --- */

  function deposit(amount, opts) {
    opts = opts || {};
    amount = Math.floor(Number(amount));
    if (!amount || amount <= 0) return { ok: false, error: 'Введите сумму' };
    state.balance += amount;
    var tx = addTx({
      type: 'deposit',
      title: opts.source === 'casino' ? 'Пополнение из Casino AI 3D' : 'Пополнение',
      sub: 'Карта •••• ' + state.cardLast4,
      amount: amount,
      status: 'done',
      source: opts.source || 'manual'
    });
    notify('Пополнение на ' + fmt(amount), 'Счёт казино зачислен на карту KASSA');
    return { ok: true, tx: tx, balance: state.balance };
  }

  function withdraw(amount, opts) {
    opts = opts || {};
    amount = Math.floor(Number(amount));
    if (!amount || amount <= 0) return { ok: false, error: 'Введите сумму' };
    if (amount < MIN_WITHDRAW) return { ok: false, error: 'Минимум ' + fmt(MIN_WITHDRAW) };
    if (amount > state.balance) return { ok: false, error: 'Недостаточно средств' };
    if (state.withdrawnToday + amount > DAILY_LIMIT) {
      return { ok: false, error: 'Превышен суточный лимит ' + fmt(DAILY_LIMIT) };
    }
    state.balance -= amount;
    state.withdrawnToday += amount;
    var tx = addTx({
      type: 'withdraw',
      title: opts.dest === 'casino' ? 'Вывод в Casino AI 3D' : 'Вывод на карту',
      sub: 'Карта •••• ' + state.cardLast4,
      amount: -amount,
      status: 'pending',
      source: opts.source || 'manual'
    });
    save();

    // эмуляция обработки: 4–9 секунд
    setTimeout(function () {
      tx.status = 'done';
      tx.sub = 'Исполнено · ' + new Date().toLocaleTimeString('ru-RU', { hour: '2-digit', minute: '2-digit' });
      save();
      notify('Вывод ' + fmt(amount) + ' исполнен', opts.dest === 'casino'
        ? 'Средства зачислены на баланс казино'
        : 'Средства зачислены на карту KASSA');
      if (opts.onDone) opts.onDone(tx);
    }, 4000 + Math.floor(Math.random() * 5000));

    return { ok: true, tx: tx, balance: state.balance };
  }

  function transfer(phone, amount) {
    amount = Math.floor(Number(amount));
    if (!phone || phone.replace(/\D/g, '').length < 10) return { ok: false, error: 'Введите номер телефона' };
    if (!amount || amount <= 0) return { ok: false, error: 'Введите сумму' };
    if (amount > state.balance) return { ok: false, error: 'Недостаточно средств' };
    state.balance -= amount;
    var tx = addTx({
      type: 'transfer',
      title: 'Перевод · ' + phone,
      sub: 'KASSA перевод',
      amount: -amount,
      status: 'done',
      source: 'transfer'
    });
    notify('Перевод ' + fmt(amount), 'Отправлено на ' + phone);
    return { ok: true, tx: tx, balance: state.balance };
  }

  function pay(service, amount) {
    amount = Math.floor(Number(amount));
    if (!amount || amount <= 0) return { ok: false, error: 'Введите сумму' };
    if (amount > state.balance) return { ok: false, error: 'Недостаточно средств' };
    state.balance -= amount;
    var tx = addTx({
      type: 'pay',
      title: service || 'Оплата услуг',
      sub: 'Демо-платёж',
      amount: -amount,
      status: 'done',
      source: 'pay'
    });
    notify(service || 'Оплата', 'Платёж ' + fmt(amount) + ' исполнен');
    return { ok: true, tx: tx, balance: state.balance };
  }

  function transferToCasino(amount) {
    amount = Math.floor(Number(amount));
    if (!amount || amount <= 0) return { ok: false, error: 'Введите сумму' };
    if (amount > state.balance) return { ok: false, error: 'Недостаточно средств' };
    state.balance -= amount;
    var tx = addTx({
      type: 'withdraw',
      title: 'Вывод в Casino AI 3D',
      sub: 'Исполнено · мгновенно',
      amount: -amount,
      status: 'done',
      source: 'casino'
    });
    notify('Вывод ' + fmt(amount) + ' в казино', 'Фишки зачислены на баланс Casino AI 3D');
    return { ok: true, tx: tx, balance: state.balance };
  }

  /* --- публичный API --- */

  var KassaBank = {
    MIN_WITHDRAW: MIN_WITHDRAW,
    DAILY_LIMIT: DAILY_LIMIT,

    getBalance: function () { return state.balance; },
    getState: function () { return clone(state); },
    fmt: fmt,
    onChange: function (fn) { listeners.push(fn); },
    markNotificationsRead: function () {
      state.notifications.forEach(function (n) { n.read = true; });
      save();
    },

    deposit: deposit,
    withdraw: withdraw,
    transfer: transfer,
    pay: pay,
    transferToCasino: transferToCasino,

    /* Мост для Android WebView / 3D-казино:
       window.KassaBank.requestFromCasino('withdraw', 15000) */
    requestFromCasino: function (action, amount) {
      if (action === 'deposit') return deposit(amount, { source: 'casino', dest: 'bank' });
      if (action === 'withdraw') return withdraw(amount, { source: 'casino', dest: 'casino' });
      return { ok: false, error: 'Неизвестное действие' };
    }
  };

  window.KassaBank = KassaBank;
})();
