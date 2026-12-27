(function () {
  'use strict';

  // Always points to the newest GitHub release, so the site never needs editing after a new build.
  var APK_URL = 'https://github.com/FaizanHashmi3/BlinkCatch/releases/latest/download/LanvAI.apk';
  var APP_PACKAGE = 'com.blinkcatch.app';
  // Free, open-source web downloader that accepts a prefilled link (#<url>) and starts the download itself.
  var WEB_DOWNLOADER = 'https://cobalt.tools/';

  var ua = navigator.userAgent || '';
  var IS_ANDROID = /Android/i.test(ua);
  var IS_IOS = /iPhone|iPad|iPod/i.test(ua) || (/Macintosh/i.test(ua) && navigator.maxTouchPoints > 1);

  var heroEl = document.getElementById('heroState');
  var chatArea = document.getElementById('chatArea');
  var messagesEl = document.getElementById('messages');
  var inputEl = document.getElementById('promptInput');
  var sendBtn = document.getElementById('sendBtn');
  var plusBtn = document.getElementById('plusBtn');
  var plusMenu = document.getElementById('plusMenu');
  var clearChatBtn = document.getElementById('clearChatBtn');
  var menuBtn = document.getElementById('menuBtn');
  var brandBtn = document.getElementById('brandBtn');
  var drawer = document.getElementById('drawer');
  var drawerBackdrop = document.getElementById('drawerBackdrop');
  var toastEl = document.getElementById('appToast');

  var busy = false;
  var toastTimer = null;
  var drawerOpen = false;
  var lastFocused = null;

  var VIDEO_OPTIONS = [
    { id: '1080p', label: '1080p Full HD', desc: 'High quality video', icon: 'video' },
    { id: '720p', label: '720p HD', desc: 'Fast download, great quality', icon: 'video' },
    { id: '480p', label: '480p SD', desc: 'Saves mobile data', icon: 'video' },
    { id: 'audio', label: 'Audio Only (MP3)', desc: 'Extract audio only', icon: 'audio' }
  ];

  var PHOTO_OPTION = { id: 'photo', label: 'Original Photo', desc: 'Full-resolution image', icon: 'photo' };

  var ICONS = {
    video: '<svg viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="2" y="5" width="20" height="14" rx="2"/><path d="M10 9l5 3-5 3z"/></svg>',
    audio: '<svg viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M9 18V5l12-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="18" cy="16" r="3"/></svg>',
    photo: '<svg viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="3" y="3" width="18" height="18" rx="2"/><circle cx="8.5" cy="8.5" r="1.5"/><path d="M21 15l-5-5L5 21"/></svg>',
    check: '<svg class="option-check" viewBox="0 0 24 24" width="17" height="17" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="9" fill="currentColor" stroke="none" opacity=".16"/><polyline points="8 12 11 15 16 9"/></svg>',
    info: '<svg viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="10"/><line x1="12" y1="16" x2="12" y2="12"/><line x1="12" y1="8" x2="12.01" y2="8"/></svg>',
    error: '<svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z"/><line x1="12" y1="9" x2="12" y2="13"/><line x1="12" y1="17" x2="12.01" y2="17"/></svg>',
    download: '<svg class="btn-icon" viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="7 10 12 15 17 10"/><line x1="12" y1="15" x2="12" y2="3"/></svg>',
    phone: '<svg class="btn-icon" viewBox="0 0 24 24" width="17" height="17" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="6" y="2" width="12" height="20" rx="2.5"/><line x1="11" y1="18" x2="13" y2="18"/></svg>',
    external: '<svg viewBox="0 0 24 24" width="15" height="15" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6"/><polyline points="15 3 21 3 21 9"/><line x1="10" y1="14" x2="21" y2="3"/></svg>',
    success: '<svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M22 11.08V12a10 10 0 1 1-5.93-9.14"/><polyline points="22 4 12 14.01 9 11.01"/></svg>'
  };

  function escapeHtml(value) {
    return String(value == null ? '' : value)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  function showToast(message) {
    if (!toastEl) return;
    toastEl.textContent = message;
    toastEl.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () {
      toastEl.classList.remove('show');
    }, 3200);
  }

  var infoEl = document.getElementById('infoState');

  function showConversation() {
    if (heroEl) heroEl.hidden = true;
    if (infoEl) infoEl.hidden = true;
    if (messagesEl) messagesEl.classList.add('has-messages');
    updateSendState();
  }

  function resetConversation() {
    if (messagesEl) {
      messagesEl.innerHTML = '';
      messagesEl.classList.remove('has-messages');
    }
    if (heroEl) heroEl.hidden = false;
    if (infoEl) infoEl.hidden = false;
    if (inputEl) {
      inputEl.value = '';
      resizeInput();
    }
    busy = false;
    if (sendBtn) sendBtn.classList.remove('loading');
    updateSendState();
    closePlusMenu();
    if (chatArea) chatArea.scrollTop = 0;
  }

  function scrollToBottom() {
    if (!chatArea) return;
    requestAnimationFrame(function () {
      chatArea.scrollTop = chatArea.scrollHeight;
    });
  }

  function addUserMessage(text) {
    showConversation();
    var row = document.createElement('div');
    row.className = 'msg-row user';
    row.innerHTML = '<div class="bubble-user">' + escapeHtml(text) + '</div>';
    messagesEl.appendChild(row);
    scrollToBottom();
  }

  function assistantRow(innerHtml) {
    showConversation();
    var row = document.createElement('div');
    row.className = 'msg-row';
    row.innerHTML =
      '<div class="avatar"><img src="logo-96.png" alt="" width="22" height="22"></div>' +
      '<div class="assistant-content">' + innerHtml + '</div>';
    messagesEl.appendChild(row);
    updateSendState();
    scrollToBottom();
    return row;
  }

  function addThinking(status) {
    var row = assistantRow(
      '<span class="thinking-title">Thinking…</span>' +
      '<div class="thinking-status">' + escapeHtml(status) + '</div>' +
      '<div class="thinking-dots" aria-hidden="true"><span></span><span></span><span></span></div>'
    );
    return function stop() {
      if (row.parentNode) row.parentNode.removeChild(row);
    };
  }

  function addErrorCard(title, message) {
    assistantRow(
      '<div class="error-card">' +
        '<div class="card-title">' + ICONS.error + '<span>' + escapeHtml(title) + '</span></div>' +
        '<div class="card-body">' + escapeHtml(message) + '</div>' +
      '</div>'
    );
  }

  function addInfoCard(title, body, actionsHtml) {
    return assistantRow(
      '<div class="info-card">' +
        '<div class="card-title">' + ICONS.info + '<span>' + escapeHtml(title) + '</span></div>' +
        '<div class="card-body">' + escapeHtml(body) + '</div>' +
        (actionsHtml ? '<div class="notice-actions">' + actionsHtml + '</div>' : '') +
      '</div>'
    );
  }

  // ---------- Link inspection ----------

  function hostMatches(host, domain) {
    return host === domain || host.slice(-(domain.length + 1)) === '.' + domain;
  }

  function blockedPlatform(host, path) {
    if (hostMatches(host, 'netflix.com')) return 'Netflix';
    if (hostMatches(host, 'primevideo.com')) return 'Prime Video';
    if ((host === 'amazon.com' || host.indexOf('amazon.') === 0) &&
        (path.indexOf('/gp/video') !== -1 || path.indexOf('/prime-video') !== -1)) return 'Prime Video';
    if (hostMatches(host, 'disneyplus.com') || hostMatches(host, 'disney.go.com')) return 'Disney+';
    if (hostMatches(host, 'hotstar.com') || hostMatches(host, 'jiohotstar.com')) return 'Disney+ Hotstar';
    if (hostMatches(host, 'hulu.com')) return 'Hulu';
    if (hostMatches(host, 'max.com') || hostMatches(host, 'hbomax.com')) return 'Max';
    if (hostMatches(host, 'peacocktv.com')) return 'Peacock';
    if (hostMatches(host, 'paramountplus.com')) return 'Paramount+';
    if (host === 'tv.apple.com') return 'Apple TV+';
    if (hostMatches(host, 'spotify.com') || host === 'spotify.link') return 'Spotify';
    if (host === 'music.apple.com') return 'Apple Music';
    if (hostMatches(host, 'audible.com') || hostMatches(host, 'audible.in')) return 'Audible';
    if (hostMatches(host, 'crunchyroll.com')) return 'Crunchyroll';
    if (hostMatches(host, 'sonyliv.com')) return 'SonyLIV';
    if (hostMatches(host, 'zee5.com')) return 'ZEE5';
    if (hostMatches(host, 'jiocinema.com')) return 'JioCinema';
    if (host === 'aha.video') return 'Aha';
    if (hostMatches(host, 'onlyfans.com')) return 'OnlyFans';
    if (hostMatches(host, 'patreon.com')) return 'Patreon';
    if (hostMatches(host, 'udemy.com')) return 'Udemy';
    if (hostMatches(host, 'coursera.org')) return 'Coursera';
    if (hostMatches(host, 'skillshare.com')) return 'Skillshare';
    if (hostMatches(host, 'masterclass.com')) return 'MasterClass';
    return null;
  }

  function platformName(host) {
    if (hostMatches(host, 'youtube.com') || hostMatches(host, 'youtu.be')) return 'YouTube';
    if (hostMatches(host, 'instagram.com') || hostMatches(host, 'instagr.am')) return 'Instagram';
    if (hostMatches(host, 'twitter.com') || hostMatches(host, 'x.com')) return 'X (Twitter)';
    if (hostMatches(host, 'tiktok.com')) return 'TikTok';
    if (hostMatches(host, 'facebook.com') || hostMatches(host, 'fb.watch') || hostMatches(host, 'fb.com')) return 'Facebook';
    if (hostMatches(host, 'reddit.com') || host === 'redd.it' || host === 'v.redd.it') return 'Reddit';
    if (hostMatches(host, 'threads.net') || hostMatches(host, 'threads.com')) return 'Threads';
    if (hostMatches(host, 'linkedin.com') || host === 'lnkd.in') return 'LinkedIn';
    if (host === 'pin.it' || /^(?:[a-z]{1,4}\.)?pinterest\.[a-z]{2,3}(?:\.[a-z]{2,3})?$/i.test(host)) return 'Pinterest';
    if (hostMatches(host, 'vimeo.com')) return 'Vimeo';
    if (hostMatches(host, 'soundcloud.com')) return 'SoundCloud';
    if (hostMatches(host, 'dailymotion.com') || host === 'dai.ly') return 'Dailymotion';
    return 'Web Video';
  }

  // Sites the free web downloader can handle. Others (Threads, LinkedIn, generic sites) need the app.
  var WEB_SUPPORTED = [
    'youtube.com', 'youtu.be', 'instagram.com', 'instagr.am', 'tiktok.com', 'twitter.com', 'x.com',
    'reddit.com', 'redd.it', 'pinterest.com', 'pin.it', 'facebook.com', 'fb.watch', 'vimeo.com',
    'soundcloud.com', 'dailymotion.com', 'dai.ly', 'twitch.tv', 'tumblr.com', 'bsky.app', 'snapchat.com',
    'streamable.com', 'bilibili.com', 'b23.tv', 'loom.com', 'ok.ru', 'vk.com', 'rutube.ru', 'newgrounds.com',
    'xiaohongshu.com', 'xhslink.com'
  ];

  function webSupported(host) {
    if (/^(?:[a-z]{1,4}\.)?pinterest\.[a-z]{2,3}(?:\.[a-z]{2,3})?$/i.test(host)) return true;
    for (var i = 0; i < WEB_SUPPORTED.length; i++) {
      if (hostMatches(host, WEB_SUPPORTED[i])) return true;
    }
    return false;
  }

  function isDirectImagePath(pathname) {
    return /\.(jpg|jpeg|png|webp|gif)$/i.test(pathname || '');
  }

  function extractFirstUrl(text) {
    var match = /https?:\/\/[^\s<>"']+/i.exec(text);
    return match ? match[0].replace(/[.,;!?)\]>'"]+$/, '') : null;
  }

  function inspectLink(raw) {
    var text = String(raw || '').trim();
    if (!text) {
      return { kind: 'invalid', title: 'Nothing to send', message: 'Paste a public video, pin, reel, or post link and I\'ll get it ready.' };
    }
    if (text.length > 2048) {
      return { kind: 'invalid', title: 'That link is too long', message: 'Please send a shorter public link (under 2,000 characters).' };
    }
    if (/^(javascript|data|file|content|intent|mailto|tel|blob|ftp):/i.test(text)) {
      return { kind: 'invalid', title: 'Unsupported link', message: 'Lanv AI only works with public http:// or https:// links.' };
    }

    // People often paste a whole share message ("Check this out https://..."). Pull the link out of it.
    var candidate = extractFirstUrl(text) || text;
    if (!/^https?:\/\//i.test(candidate)) {
      if (candidate.indexOf('//') === 0) {
        candidate = 'https:' + candidate;
      } else if (/^[a-z0-9](?:[a-z0-9-]*[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]*[a-z0-9])?)+(?:[/:?#]\S*)?$/i.test(candidate)) {
        candidate = 'https://' + candidate;
      }
    }

    var url;
    try {
      url = new URL(candidate);
    } catch (err) {
      return { kind: 'invalid', title: 'That doesn\'t look like a link', message: 'Paste a full link like https://youtube.com/watch?v=... or https://pin.it/...' };
    }

    if (url.protocol !== 'http:' && url.protocol !== 'https:') {
      return { kind: 'invalid', title: 'Unsupported link', message: 'Lanv AI only works with public http:// or https:// links.' };
    }
    if (url.username || url.password) {
      return { kind: 'invalid', title: 'That link isn\'t safe', message: 'Links with embedded usernames or passwords aren\'t supported.' };
    }

    var host = url.hostname.toLowerCase().replace(/^www\./, '').replace(/\.$/, '');
    if (!host || host.indexOf('.') === -1) {
      return { kind: 'invalid', title: 'That link isn\'t valid', message: 'Check the link for typos and send it again.' };
    }
    if (/^(localhost|127\.\d{1,3}\.\d{1,3}\.\d{1,3}|0\.0\.0\.0|10\.\d{1,3}\.\d{1,3}\.\d{1,3}|192\.168\.\d{1,3}\.\d{1,3}|172\.(1[6-9]|2\d|3[01])\.\d{1,3}\.\d{1,3}|169\.254\.\d{1,3}\.\d{1,3}|\[?::1\]?)$/i.test(host) ||
        /(?:^|\.)(local|internal|localhost|lan|home|corp)$/i.test(host)) {
      return { kind: 'invalid', title: 'Local links aren\'t supported', message: 'Lanv AI only downloads from public websites. Use a public link instead.' };
    }

    var blocked = blockedPlatform(host, url.pathname || '');
    if (blocked) {
      return {
        kind: 'blocked',
        title: 'Unauthorized platform',
        message: blocked + ' protects its content with DRM or a paid login, so Lanv AI can\'t download from it. Try a public link from YouTube, Instagram, Pinterest, TikTok, Reddit, X, Facebook, Threads, or LinkedIn.'
      };
    }

    var platform = platformName(host);
    return {
      kind: 'valid',
      url: url.toString(),
      host: host,
      platform: platform,
      isPinterest: platform === 'Pinterest',
      isDirectImage: isDirectImagePath(url.pathname),
      webSupported: webSupported(host)
    };
  }

  function optionsFor(check) {
    if (check.isDirectImage) return [PHOTO_OPTION];
    if (check.isPinterest) return VIDEO_OPTIONS.concat([PHOTO_OPTION]);
    return VIDEO_OPTIONS.slice();
  }

  // ---------- Download routes ----------

  function appIntentUrl(link, optionId) {
    var query = 'url=' + encodeURIComponent(link) + '&quality=' + encodeURIComponent(optionId);
    return 'intent://download?' + query +
      '#Intent;scheme=lanvai;package=' + APP_PACKAGE +
      ';S.browser_fallback_url=' + encodeURIComponent(APK_URL) + ';end';
  }

  function webDownloaderUrl(link) {
    return WEB_DOWNLOADER + '#' + encodeURIComponent(link);
  }

  function fileNameFromUrl(link) {
    try {
      var last = new URL(link).pathname.split('/').pop() || '';
      return decodeURIComponent(last).replace(/[^\w.\-]+/g, '_') || 'LanvAI_photo.jpg';
    } catch (err) {
      return 'LanvAI_photo.jpg';
    }
  }

  function downloadImageInBrowser(link) {
    // Saving a cross-site image only works when the host allows CORS; otherwise open it so the user can save it.
    return fetch(link, { mode: 'cors', credentials: 'omit', referrerPolicy: 'no-referrer' })
      .then(function (res) {
        if (!res.ok) throw new Error('HTTP ' + res.status);
        return res.blob();
      })
      .then(function (blob) {
        if (blob.type && blob.type.indexOf('image/') !== 0) throw new Error('not an image');
        var objectUrl = URL.createObjectURL(blob);
        var a = document.createElement('a');
        a.href = objectUrl;
        a.download = fileNameFromUrl(link);
        document.body.appendChild(a);
        a.click();
        a.remove();
        setTimeout(function () { URL.revokeObjectURL(objectUrl); }, 4000);
        return true;
      });
  }

  function primaryLabel(option) {
    if (option.id === 'photo') return 'Download Photo';
    if (option.id === 'audio') return 'Download MP3';
    return 'Download ' + option.label.split(' ')[0];
  }

  function routeNote(check, option) {
    if (check.isDirectImage) return 'The photo is saved straight to your device.';
    if (IS_ANDROID) {
      return 'Opens the Lanv AI app with this link and quality ready. No app yet? The installer downloads instead.';
    }
    if (!check.webSupported) {
      return check.platform + ' downloads need the Lanv AI Android app.';
    }
    if (option.id === 'audio') {
      return 'Opens our free web downloader. Choose “audio” there, then tap paste — your link is already copied.';
    }
    if (option.id === 'photo') {
      return 'Opens our free web downloader in a new tab. Photo pins save as the original image.';
    }
    return 'Opens our free web downloader in a new tab and starts the download (best quality up to 1080p).';
  }

  function addOptionsMessage(check) {
    var options = optionsFor(check);
    var selected = options[0];

    var optionsHtml = options.map(function (option, index) {
      return '<button type="button" class="option' + (index === 0 ? ' selected' : '') + '" data-option-id="' + escapeHtml(option.id) + '" aria-pressed="' + (index === 0) + '">' +
        '<span class="option-icon">' + ICONS[option.icon] + '</span>' +
        '<span class="option-meta">' +
          '<span class="option-label">' + escapeHtml(option.label) + '</span>' +
          '<span class="option-desc">' + escapeHtml(option.desc) + '</span>' +
        '</span>' +
        '<span class="option-radio">' + ICONS.check + '</span>' +
      '</button>';
    }).join('');

    var title = check.isDirectImage ? 'Image link ready' : check.platform + ' link ready';

    var row = assistantRow(
      '<div class="preview-card">' +
        '<div class="preview-thumb">' + (check.isDirectImage ? ICONS.photo : ICONS.video) + '</div>' +
        '<div class="preview-meta">' +
          '<p class="preview-title">' + escapeHtml(title) + '</p>' +
          '<p class="preview-sub">' + escapeHtml(check.host) + '</p>' +
          '<span class="platform-chip">' + escapeHtml(check.platform) + '</span>' +
        '</div>' +
      '</div>' +
      '<p class="quality-label">CHOOSE QUALITY</p>' +
      '<div class="option-list" role="group" aria-label="Quality">' + optionsHtml + '</div>' +
      '<div class="note-row">' + ICONS.info + '<span data-route-note></span></div>' +
      '<div class="action-stack" data-actions></div>'
    );

    if (check.isDirectImage) {
      var thumb = row.querySelector('.preview-thumb');
      var img = new Image();
      img.alt = '';
      img.referrerPolicy = 'no-referrer';
      img.onload = function () { thumb.innerHTML = ''; thumb.appendChild(img); };
      img.src = check.url;
    }

    var optionEls = Array.prototype.slice.call(row.querySelectorAll('.option'));
    var noteEl = row.querySelector('[data-route-note]');
    var actionsEl = row.querySelector('[data-actions]');

    function renderActions() {
      noteEl.textContent = routeNote(check, selected);
      var html = '';

      if (check.isDirectImage) {
        html += '<button type="button" class="download-btn" data-action="image">' + ICONS.download +
          '<span class="btn-text">Download Photo</span><span class="btn-spinner" aria-hidden="true"></span></button>';
      } else if (IS_ANDROID) {
        html += '<a class="download-btn" data-action="app" href="' + escapeHtml(appIntentUrl(check.url, selected.id)) + '">' +
          ICONS.phone + '<span class="btn-text">' + escapeHtml(primaryLabel(selected)) + ' in app</span></a>';
        if (check.webSupported) {
          html += '<a class="secondary-btn" data-action="web" target="_blank" rel="noopener noreferrer" href="' + escapeHtml(webDownloaderUrl(check.url)) + '">' +
            ICONS.external + '<span>Download in browser instead</span></a>';
        }
      } else if (check.webSupported) {
        html += '<a class="download-btn" data-action="web" target="_blank" rel="noopener noreferrer" href="' +
          escapeHtml(selected.id === 'audio' ? WEB_DOWNLOADER : webDownloaderUrl(check.url)) + '">' +
          ICONS.download + '<span class="btn-text">' + escapeHtml(primaryLabel(selected)) + '</span></a>';
        html += '<a class="secondary-btn" href="' + APK_URL + '" data-action="apk">' + ICONS.phone + '<span>Get the Android app</span></a>';
      } else {
        html += '<a class="download-btn" href="' + APK_URL + '" data-action="apk">' + ICONS.phone +
          '<span class="btn-text">Get the Android app</span></a>';
        html += '<button type="button" class="secondary-btn" data-action="copy">Copy link</button>';
      }

      actionsEl.innerHTML = html;
    }

    optionEls.forEach(function (el) {
      el.addEventListener('click', function () {
        var id = el.getAttribute('data-option-id');
        selected = options.filter(function (o) { return o.id === id; })[0] || options[0];
        optionEls.forEach(function (other) {
          var on = other === el;
          other.classList.toggle('selected', on);
          other.setAttribute('aria-pressed', String(on));
        });
        renderActions();
      });
    });

    actionsEl.addEventListener('click', function (event) {
      var target = event.target.closest('[data-action]');
      if (!target) return;
      var action = target.getAttribute('data-action');

      if (action === 'app') {
        appendHandoffNotice();
      } else if (action === 'web') {
        if (selected.id === 'audio') {
          copyText(check.url).then(function () {
            showToast('Link copied — choose “audio”, then paste');
          }).catch(function () {
            showToast('Choose “audio”, then paste your link');
          });
        } else {
          showToast('Download opened in a new tab');
        }
      } else if (action === 'apk') {
        showToast('Downloading the Lanv AI installer…');
      } else if (action === 'copy') {
        copyText(check.url).then(function () {
          showToast('Link copied — paste it in the Lanv AI app');
        }).catch(function () {
          showToast('Could not copy the link');
        });
      } else if (action === 'image') {
        if (target.disabled) return;
        target.disabled = true;
        target.classList.add('starting');
        downloadImageInBrowser(check.url).then(function () {
          showToast('Photo saved to your downloads');
        }).catch(function () {
          window.open(check.url, '_blank', 'noopener');
          showToast(IS_ANDROID || IS_IOS ? 'Long-press the photo and choose Save' : 'Right-click the photo and choose Save image');
        }).then(function () {
          target.disabled = false;
          target.classList.remove('starting');
        });
      }
    });

    renderActions();
  }

  var handoffShown = false;
  function appendHandoffNotice() {
    if (handoffShown) return;
    handoffShown = true;
    addInfoCard(
      'Opening Lanv AI…',
      'If the app opened, tap Download there. If the installer started downloading instead, open it, allow installs from your browser when Android asks, then tap Download here again.'
    );
  }

  function copyText(text) {
    if (navigator.clipboard && navigator.clipboard.writeText && window.isSecureContext) {
      return navigator.clipboard.writeText(text);
    }
    return new Promise(function (resolve, reject) {
      try {
        var area = document.createElement('textarea');
        area.value = text;
        area.setAttribute('readonly', 'readonly');
        area.style.position = 'fixed';
        area.style.left = '-9999px';
        document.body.appendChild(area);
        area.select();
        var ok = document.execCommand('copy');
        document.body.removeChild(area);
        if (ok) resolve();
        else reject(new Error('copy failed'));
      } catch (err) {
        reject(err);
      }
    });
  }

  // ---------- Composer ----------

  function setBusy(value) {
    busy = value;
    if (sendBtn) sendBtn.classList.toggle('loading', value);
    updateSendState();
  }

  function updateSendState() {
    if (sendBtn) {
      var hasText = !!(inputEl && inputEl.value.trim());
      sendBtn.disabled = busy || !hasText;
    }
    if (clearChatBtn) {
      clearChatBtn.hidden = !messagesEl || messagesEl.children.length === 0;
    }
  }

  function sendMessage() {
    if (busy) return;
    var raw = inputEl ? inputEl.value.trim() : '';
    if (!raw) return;

    inputEl.value = '';
    resizeInput();
    closePlusMenu();

    var check = inspectLink(raw);
    if (check.kind !== 'valid') {
      addUserMessage(raw);
      addErrorCard(check.title, check.message);
      return;
    }

    addUserMessage(check.url);
    setBusy(true);
    var stop = addThinking(check.isDirectImage ? 'Checking the image…' : 'Detecting the platform…');

    setTimeout(function () {
      stop();
      addOptionsMessage(check);
      setBusy(false);
      scrollToBottom();
    }, 550);
  }

  function resizeInput() {
    if (!inputEl) return;
    inputEl.style.height = 'auto';
    inputEl.style.height = Math.min(inputEl.scrollHeight, 132) + 'px';
  }

  function openPlusMenu() {
    if (!plusMenu) return;
    plusMenu.hidden = false;
    if (plusBtn) plusBtn.setAttribute('aria-expanded', 'true');
  }

  function closePlusMenu() {
    if (!plusMenu) return;
    plusMenu.hidden = true;
    if (plusBtn) plusBtn.setAttribute('aria-expanded', 'false');
  }

  function openDrawer() {
    if (!drawer) return;
    lastFocused = document.activeElement;
    drawerOpen = true;
    drawer.classList.add('open');
    drawer.setAttribute('aria-hidden', 'false');
    drawer.removeAttribute('inert');
    if (drawerBackdrop) drawerBackdrop.hidden = false;
    var first = drawer.querySelector('.drawer-item');
    if (first) first.focus();
  }

  function closeDrawer() {
    if (!drawer || !drawerOpen) return;
    drawerOpen = false;
    drawer.classList.remove('open');
    drawer.setAttribute('aria-hidden', 'true');
    drawer.setAttribute('inert', '');
    if (drawerBackdrop) drawerBackdrop.hidden = true;
    if (lastFocused && typeof lastFocused.focus === 'function') lastFocused.focus();
    lastFocused = null;
  }

  var HOW_IT_WORKS =
    '1. Paste a public link (or a whole share message) here.\n' +
    '2. Pick a quality and tap Download.\n' +
    (IS_ANDROID
      ? '3. The Lanv AI app opens and saves the file to Downloads/Lanv AI.\n\nTip: in any app, tap Share → Lanv AI to download without copying links.'
      : '3. The download starts in a new tab and the file lands in your browser\'s downloads.\n\nOn Android, the Lanv AI app downloads in 1 tap from the Share menu.');

  var PLATFORMS =
    'YouTube, Instagram, TikTok, X (Twitter), Facebook, Reddit, Pinterest (video & photo), Vimeo, SoundCloud, Dailymotion and more.\n\n' +
    'Threads and LinkedIn videos work in the Android app.\n\n' +
    'DRM or paid platforms like Netflix, Prime Video, Disney+, Hotstar, Spotify and Apple TV are not supported.';

  var ABOUT =
    'Lanv AI doesn\'t store your links or files — link checks run in your browser.\n\n' +
    'Browser downloads are handled by cobalt.tools, a free open-source downloader. App downloads run on your phone.\n\n' +
    'Only download content you own or have permission to save. Respect creators and each platform\'s terms.';

  function handleMenuAction(action) {
    if (action === 'new') {
      closeDrawer();
      resetConversation();
      if (inputEl) inputEl.focus();
    } else if (action === 'how') {
      closeDrawer();
      addInfoCard('How Lanv AI works', HOW_IT_WORKS);
    } else if (action === 'platforms') {
      closeDrawer();
      addInfoCard('Supported platforms', PLATFORMS);
    } else if (action === 'about') {
      closeDrawer();
      addInfoCard('Privacy & fair use', ABOUT);
    } else if (action === 'paste') {
      pasteFromClipboard();
    } else if (action === 'clear') {
      resetConversation();
    }
  }

  function pasteFromClipboard() {
    closePlusMenu();
    var hint = IS_ANDROID || IS_IOS ? 'Long-press the box and tap Paste' : 'Press Ctrl+V to paste your link';
    if (!navigator.clipboard || !navigator.clipboard.readText) {
      showToast(hint);
      if (inputEl) inputEl.focus();
      return;
    }
    navigator.clipboard.readText().then(function (text) {
      var value = (text || '').trim();
      if (!value) {
        showToast('Clipboard is empty');
        return;
      }
      inputEl.value = value;
      resizeInput();
      updateSendState();
      inputEl.focus();
    }).catch(function () {
      showToast(hint);
      if (inputEl) inputEl.focus();
    });
  }

  // ---------- Events ----------
  if (sendBtn) sendBtn.addEventListener('click', sendMessage);

  if (inputEl) {
    inputEl.addEventListener('input', function () {
      resizeInput();
      updateSendState();
    });
    inputEl.addEventListener('keydown', function (event) {
      if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
        event.preventDefault();
        sendMessage();
      }
    });
  }

  if (plusBtn) {
    plusBtn.addEventListener('click', function (event) {
      event.stopPropagation();
      if (plusMenu.hidden) openPlusMenu();
      else closePlusMenu();
    });
  }

  if (plusMenu) {
    plusMenu.addEventListener('click', function (event) {
      event.stopPropagation();
      var target = event.target.closest('[data-action]');
      if (!target) return;
      closePlusMenu();
      handleMenuAction(target.getAttribute('data-action'));
    });
  }

  document.addEventListener('click', closePlusMenu);

  [menuBtn, brandBtn].forEach(function (btn) {
    if (!btn) return;
    btn.addEventListener('click', function (event) {
      event.stopPropagation();
      if (drawerOpen) closeDrawer();
      else openDrawer();
    });
  });

  if (drawerBackdrop) drawerBackdrop.addEventListener('click', closeDrawer);

  if (drawer) {
    drawer.addEventListener('click', function (event) {
      var item = event.target.closest('[data-drawer]');
      if (item) handleMenuAction(item.getAttribute('data-drawer'));
    });
  }

  document.addEventListener('keydown', function (event) {
    if (event.key === 'Escape') {
      closePlusMenu();
      closeDrawer();
    }
  });

  window.addEventListener('resize', resizeInput);

  // Netlify's free plan pins a "Powered by Netlify" badge to the bottom-right corner. When it
  // overlaps the composer (phones, tablets), lift the composer above it so Send stays tappable.
  var composerEl = document.getElementById('composer');
  var badgeSpace = 0;

  function fitAroundBadge() {
    var frame = document.getElementById('nl-badge-frame');
    var space = 0;
    if (frame && composerEl) {
      var badge = frame.getBoundingClientRect();
      var box = composerEl.getBoundingClientRect();
      var overlapsX = badge.width > 0 && badge.left < box.right && badge.right > box.left;
      var resting = badge.height > 0 && badge.height <= 160; // ignore the badge's expanded popover
      if (overlapsX && resting) {
        space = Math.ceil(window.innerHeight - badge.top);
      } else if (overlapsX) {
        space = badgeSpace;
      }
    }
    if (space !== badgeSpace) {
      badgeSpace = space;
      document.documentElement.style.setProperty('--badge-space', space + 'px');
    }
  }

  if (window.MutationObserver) {
    new MutationObserver(function () {
      var frame = document.getElementById('nl-badge-frame');
      if (frame && !frame.__lanvObserved) {
        frame.__lanvObserved = true;
        if (window.ResizeObserver) new ResizeObserver(fitAroundBadge).observe(frame);
        frame.addEventListener('load', fitAroundBadge);
      }
      fitAroundBadge();
    }).observe(document.body, { childList: true });
  }
  window.addEventListener('resize', fitAroundBadge);
  fitAroundBadge();

  // Allow sharing a ready-made link: https://site/?url=https://youtu.be/...
  var params = new URLSearchParams(window.location.search);
  var preset = params.get('url') || params.get('u');

  resetConversation();
  if (preset && inputEl) {
    inputEl.value = preset;
    updateSendState();
    sendMessage();
    if (window.history && window.history.replaceState) {
      window.history.replaceState(null, '', window.location.pathname);
    }
  } else {
    setTimeout(function () {
      if (inputEl && window.matchMedia('(min-width: 760px)').matches) inputEl.focus();
    }, 250);
  }

  // Lets automated tests drive link checks without touching the DOM.
  window.__lanv = { inspectLink: inspectLink, appIntentUrl: appIntentUrl, webDownloaderUrl: webDownloaderUrl };
})();
