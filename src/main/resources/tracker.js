(function () {
  if (window.__blogAnalysis || navigator.webdriver) return;
  window.__blogAnalysis = true;
  var API = '/apis/api.blog-analysis.halo.run/v1alpha1/events';
  var page = null;

  function send(data) {
    try {
      fetch(API, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(data),
        keepalive: true,
        credentials: 'same-origin'
      }).catch(function () {});
    } catch (e) {}
  }

  function newId() {
    var bytes = crypto.getRandomValues(new Uint8Array(16));
    return Array.prototype.map.call(bytes, function (b) {
      return ('0' + b.toString(16)).slice(-2);
    }).join('');
  }

  // 只量文章本身，不把留言區與頁尾算進閱讀進度
  function article() {
    var selectors = ['article .content', '.post-content', '#post-content', '.article-content',
      '.entry-content', '.markdown-body', 'article', 'main'];
    for (var i = 0; i < selectors.length; i++) {
      var el = document.querySelector(selectors[i]);
      if (el && el.offsetHeight > 200) return el;
    }
    return document.body;
  }

  function measure() {
    if (!page || !document.body) return;
    var rect = article().getBoundingClientRect();
    if (rect.height <= 0) return;
    var depth = Math.round((window.innerHeight - rect.top) / rect.height * 100);
    page.depth = Math.max(page.depth, Math.min(100, Math.max(0, depth)));
  }

  function flush() {
    if (!page) return;
    measure();
    if (page.depth === page.sentDepth && page.seconds - page.sentSeconds < 5) return;
    page.sentDepth = page.depth;
    page.sentSeconds = page.seconds;
    send({ type: 'engage', id: page.id, depth: page.depth, seconds: page.seconds });
  }

  function open(referrer) {
    page = { id: newId(), path: location.pathname, depth: 0, seconds: 0, sentDepth: 0, sentSeconds: 0 };
    var query = new URLSearchParams(location.search);
    send({ type: 'view', id: page.id, path: location.pathname, referrer: referrer, utm: query.get('utm_source') });
  }

  function navigated() {
    if (!page || location.pathname === page.path) return;
    // 換頁當下文章可能已被替換，只送出先前量到的進度
    var last = page;
    if (last.depth !== last.sentDepth || last.seconds !== last.sentSeconds) {
      send({ type: 'engage', id: last.id, depth: last.depth, seconds: last.seconds });
    }
    open(location.origin + last.path);
  }

  var choice = new URLSearchParams(location.search).get('analysis');
  if (choice === 'off' || choice === 'on') {
    send({ type: choice });
    alert(choice === 'off' ? '這個瀏覽器之後不會列入瀏覽統計。' : '這個瀏覽器已恢復列入瀏覽統計。');
    return;
  }

  function start() {
    open(document.referrer);
    window.addEventListener('scroll', measure, { passive: true });
    window.addEventListener('pagehide', flush);
    document.addEventListener('visibilitychange', function () {
      if (document.visibilityState === 'hidden') flush();
    });
    // 支援不重新載入就換頁的佈景主題
    ['pushState', 'replaceState'].forEach(function (name) {
      var original = history[name];
      history[name] = function () {
        var result = original.apply(this, arguments);
        navigated();
        return result;
      };
    });
    window.addEventListener('popstate', navigated);
    setInterval(function () {
      if (document.visibilityState !== 'visible' || !page) return;
      page.seconds++;
      measure();
      if (page.seconds === 10 || page.seconds % 30 === 0) flush();
    }, 1000);
  }

  // 瀏覽器預先載入的頁面，等讀者真的打開才計入
  if (document.prerendering) document.addEventListener('prerenderingchange', start, { once: true });
  else start();
})();
