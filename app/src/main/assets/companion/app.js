'use strict';
// Phone page for the TV assistant. Talks only to the TV that served it (same origin).
(function () {
  var SECRET_KEY = 'tvassistant.secret';
  var lastEventId = 0;
  var pollTimer = null;
  var $ = function (id) { return document.getElementById(id); };

  function setStatus(text) { $('status').textContent = text; }

  function show(paired) {
    $('paired').hidden = !paired;
    $('unpaired').hidden = paired;
  }

  function api(method, path, body) {
    var headers = { 'Content-Type': 'application/json; charset=utf-8' };
    var secret = localStorage.getItem(SECRET_KEY);
    if (secret) headers.Authorization = 'Bearer ' + secret;
    return fetch(path, { method: method, headers: headers, body: body ? JSON.stringify(body) : undefined })
      .then(function (res) {
        if (res.status === 401) {
          localStorage.removeItem(SECRET_KEY);
          show(false);
          setStatus('Энэ утас ТВ-ээс салгагдсан байна.');
          throw new Error('not_paired');
        }
        return res.json().then(function (data) { return { status: res.status, data: data }; });
      });
  }

  function deviceName() {
    var ua = navigator.userAgent || '';
    var m = ua.match(/;\s*([^;)]+)\s+Build\//);
    if (m) return m[1].trim().slice(0, 40);
    if (/iPhone/.test(ua)) return 'iPhone';
    if (/iPad/.test(ua)) return 'iPad';
    return 'Утас';
  }

  function addLog(fromUser, text) {
    var li = document.createElement('li');
    li.className = fromUser ? 'user' : 'tv';
    li.textContent = text; // never innerHTML: text comes from the TV and the AI
    $('log').appendChild(li);
    while ($('log').children.length > 30) $('log').removeChild($('log').firstChild);
    li.scrollIntoView({ block: 'end' });
  }

  function poll() {
    api('GET', '/api/events?since=' + lastEventId).then(function (r) {
      (r.data.events || []).forEach(function (e) {
        lastEventId = Math.max(lastEventId, e.id);
        addLog(e.fromUser, e.text);
      });
      setStatus('ТВ-тэй холбогдсон');
    }).catch(function (err) {
      if (err.message !== 'not_paired') setStatus('ТВ олдсонгүй. ТВ дээр туслах нээлттэй, нэг Wi-Fi-д байгаа эсэхийг шалгана уу.');
    });
  }

  function startPolling() {
    if (pollTimer) return;
    poll();
    pollTimer = setInterval(poll, 1500);
  }

  function send(body) {
    return api('POST', '/api/command', body).then(function (r) {
      if (!r.data.ok && r.data.message) setStatus(r.data.message);
      return r.data;
    }).catch(function (err) {
      if (err.message !== 'not_paired') setStatus('Илгээж чадсангүй.');
    });
  }

  function pairFromHash() {
    var m = location.hash.match(/pair=([0-9a-f]{16,64})/);
    if (!m) return Promise.resolve(false);
    history.replaceState(null, '', location.pathname); // keep the one-time code out of history
    setStatus('Холбож байна...');
    return fetch('/api/pair', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json; charset=utf-8' },
      body: JSON.stringify({ token: m[1], name: deviceName() })
    }).then(function (res) {
      return res.json().then(function (data) {
        if (res.ok && data.secret) {
          localStorage.setItem(SECRET_KEY, data.secret);
          return true;
        }
        setStatus(res.status === 429 ? 'Хэт олон оролдлого. Түр хүлээгээд дахин уншуулна уу.'
          : 'QR код хүчингүй эсвэл хугацаа нь дууссан. ТВ дээр шинэ код гаргаж уншуулна уу.');
        return false;
      });
    });
  }

  document.querySelectorAll('[data-key]').forEach(function (btn) {
    btn.addEventListener('click', function () { send({ type: 'key', key: btn.getAttribute('data-key') }); });
  });

  $('textForm').addEventListener('submit', function (e) {
    e.preventDefault();
    var text = $('text').value.trim();
    if (!text) return;
    $('text').value = '';
    send({ type: 'text', text: text });
  });

  $('linkForm').addEventListener('submit', function (e) {
    e.preventDefault();
    var url = $('link').value.trim();
    if (!url) return;
    send({ type: 'link', url: url }).then(function (d) { if (d && d.ok) $('link').value = ''; });
  });

  $('forget').addEventListener('click', function () {
    if (!confirm('Энэ утсыг ТВ-ээс салгах уу? Дахин холбоход QR уншуулна.')) return;
    api('DELETE', '/api/device').finally(function () {
      localStorage.removeItem(SECRET_KEY);
      if (pollTimer) clearInterval(pollTimer);
      pollTimer = null;
      show(false);
      setStatus('Салгагдлаа.');
    });
  });

  pairFromHash().then(function () {
    if (localStorage.getItem(SECRET_KEY)) {
      show(true);
      startPolling();
    } else {
      show(false);
      if ($('status').textContent === 'Холбогдож байна...') setStatus('Холбогдоогүй');
    }
  });
})();
