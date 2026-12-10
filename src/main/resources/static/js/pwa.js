(() => {
  let registration;
  let updateReady = false;
  let disconnected = false;
  let needsRefresh = false;
  const banner = document.createElement('div');
  banner.id = 'connection-notice';
  banner.setAttribute('role', 'status');
  banner.setAttribute('aria-live', 'polite');
  banner.hidden = true;
  const message = document.createElement('span');
  const action = document.createElement('button');
  action.type = 'button';
  action.textContent = '最新の内容を開く';
  action.addEventListener('click', () => {
    if (updateReady && registration?.waiting) registration.waiting.postMessage('ACTIVATE_UPDATE');
    else location.reload();
  });
  banner.append(message, action);
  document.body.prepend(banner);

  function show() {
    banner.hidden = !disconnected && !updateReady && !needsRefresh;
    message.textContent = disconnected
      ? 'サーバーに接続できません。表示中の内容は最新とは限りません。保存操作は通信が戻ってから確認してください。'
      : '接続が戻りました。最新の内容を開き直してください。';
    if (updateReady && !disconnected) message.textContent = 'つくも帖の更新があります。入力中の内容を確認してから開き直してください。';
    action.hidden = disconnected;
  }
  async function checkConnection() {
    const wasDisconnected = disconnected;
    try {
      const response = await fetch('/manifest.json?ping=' + Date.now(), {
        cache: 'no-store', signal: AbortSignal.timeout(5000)
      });
      disconnected = !response.ok;
    } catch (_) { disconnected = true; }
    if (wasDisconnected && !disconnected) needsRefresh = true;
    show();
  }
  window.addEventListener('offline', () => { disconnected = true; show(); });
  window.addEventListener('online', checkConnection);
  document.addEventListener('visibilitychange', () => { if (!document.hidden) checkConnection(); });
  setInterval(() => { if (!document.hidden) checkConnection(); }, 30000);
  if ('serviceWorker' in navigator && window.isSecureContext) {
    navigator.serviceWorker.addEventListener('controllerchange', () => {
      updateReady = false;
      if (!disconnected) { message.textContent = 'アプリが更新されました。入力中の内容を確認してから開き直してください。'; banner.hidden = false; }
    });
    navigator.serviceWorker.register('/sw.js').then(value => {
      registration = value;
      if (value.waiting && navigator.serviceWorker.controller) { updateReady = true; show(); }
      value.addEventListener('updatefound', () => {
        value.installing?.addEventListener('statechange', event => {
          if (event.target.state === 'installed' && navigator.serviceWorker.controller) {
            updateReady = true;
            show();
          }
        });
      });
    }).catch(() => {});
  }
  checkConnection();
})();
