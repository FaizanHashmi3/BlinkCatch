(function () {
  'use strict';

  var APK_URL = 'https://github.com/FaizanHashmi3/BlinkCatch/releases/download/v1.0.0/app-debug.apk';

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
  var avatarBtn = document.getElementById('avatarBtn');
  var drawer = document.getElementById('drawer');
  var drawerBackdrop = document.getElementById('drawerBackdrop');
  var downloadsPane = document.getElementById('downloadsPane');
  var paneBackBtn = document.getElementById('paneBackBtn');
  var paneRefreshBtn = document.getElementById('paneRefreshBtn');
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

  var PHOTO_OPTION = {
    id: 'photo',
    label: 'Original Photo',
    desc: 'Full-resolution image',
    icon: 'photo'
  };

  var STATUS_STEPS = [
    'Analyzing the link…',
    'Checking the platform…',
    'Preparing download options…'
  ];

  var ICONS = {
    video: '<svg viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="2" y="5" width="20" height="14" rx="2"/><path d="M10 9l5 3-5 3z"/></svg>',
    audio: '<svg viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M9 18V5l12-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="18" cy="16" r="3"/></svg>',
    photo: '<svg viewBox="0 0 24 24" width="16" height="16" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="3" y="3" width="18" height="18" rx="2"/><circle cx="8.5" cy="8.5" r="1.5"/><path d="M21 15l-5-5L5 21"/></svg>',
    check: '<svg class="option-check" viewBox="0 0 24 24" width="17" height="17" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="9" fill="currentColor" stroke="none" opacity=".16"/><polyline points="8 12 11 15 16 9"/></svg>',
    info: '<svg viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="10"/><line x1="12" y1="16" x2="12" y2="12"/><line x1="12" y1="8" x2="12.01" y2="8"/></svg>',
    error: '<svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z"/><line x1="12" y1="9" x2="12" y2="13"/><line x1="12" y1="17" x2="12.01" y2="17"/></svg>',
    download: '<svg class="btn-icon" viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="7 10 12 15 17 10"/><line x1="12" y1="15" x2="12" y2="3"/></svg>',
    success: '<svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M22 11.08V12a10 10 0 1 1-5.93-9.14"/><polyline points="22 4 12 14.01 9 11.01"/></svg>'
  };

  function uid() {
    return 'm' + Date.now().toString(36) + Math.random().toString(36).slice(2, 7);
  }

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
    }, 2800);
  }

  function showConversation() {
    if (heroEl) heroEl.hidden = true;
    if (messagesEl) messagesEl.classList.add('has-messages');
  }

  function resetConversation() {
    if (messagesEl) {
      messagesEl.innerHTML = '';
      messagesEl.classList.remove('has-messages');
    }
    if (heroEl) heroEl.hidden = false;
    if (inputEl) {
      inputEl.value = '';
      resizeInput();
    }
    busy = false;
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
      '<div class="avatar"><img src="logo.png" alt=""></div>' +
      '<div class="assistant-content">' + innerHtml + '</div>';
    messagesEl.appendChild(row);
    scrollToBottom();
    return row;
  }

  function addThinking() {
    var row = assistantRow(
      '<span class="thinking-title">Thinking…</span>' +
      '<div class="thinking-status" data-thinking-status>Analyzing the link…</div>' +
      '<div class="thinking-dots" aria-hidden="true"><span></span><span></span><span></span></div>'
    );
    var statusEl = row.querySelector('[data-thinking-status]');
    var index = 0;
    var timer = setInterval(function () {
      index = (index + 1) % STATUS_STEPS.length;
      if (statusEl) statusEl.textContent = STATUS_STEPS[index];
    }, 1100);
    return {
      row: row,
      stop: function () {
        clearInterval(timer);
        if (row && row.parentNode) row.parentNode.removeChild(row);
      }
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

  function addInfoCard(title, body) {
    assistantRow(
      '<div class="info-card">' +
        '<div class="card-title">' + ICONS.info + '<span>' + escapeHtml(title) + '</span></div>' +
        '<div class="card-body">' + escapeHtml(body) + '</div>' +
      '</div>'
    );
  }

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
    return 'Web Video';
  }

  function isDirectImagePath(pathname) {
    var path = (pathname || '').toLowerCase();
    return /\.(jpg|jpeg|png|webp|gif)$/.test(path);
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

    var candidate = text;
    if (!/^https?:\/\//i.test(candidate)) {
      if (candidate.indexOf('//') === 0) {
        candidate = 'https:' + candidate;
      } else if (/^[a-z0-9](?:[a-z0-9-]*[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]*[a-z0-9])?)+(?:[/:?#].*)?$/i.test(candidate)) {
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

    var host = url.hostname.toLowerCase().replace(/^www\./, '');
    if (!host || host.indexOf('.') === -1) {
      return { kind: 'invalid', title: 'That link isn\'t valid', message: 'Check the link for typos and send it again.' };
    }
    if (/^(localhost|127\.\d{1,3}\.\d{1,3}\.\d{1,3}|0\.0\.0\.0|10\.\d{1,3}\.\d{1,3}\.\d{1,3}|192\.168\.\d{1,3}\.\d{1,3}|172\.(1[6-9]|2\d|3[01])\.\d{1,3}\.\d{1,3}|\[?::1\]?)$/i.test(host) ||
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

    return {
      kind: 'valid',
      url: url.toString(),
      host: host,
      platform: platformName(host),
      isPinterest: platformName(host) === 'Pinterest',
      isDirectImage: isDirectImagePath(url.pathname)
    };
  }

  function optionsFor(check) {
    if (check.isDirectImage) {
      return [PHOTO_OPTION];
    }
    if (check.isPinterest) {
      return VIDEO_OPTIONS.concat([PHOTO_OPTION]);
    }
    return VIDEO_OPTIONS.slice();
  }

  function defaultTitle(check) {
    if (check.isDirectImage) return 'Image';
    if (check.isPinterest) return 'Pinterest link ready';
    return check.platform + ' link ready';
  }

  function noteFor(check) {
    if (check.isPinterest) {
      return 'Choose Video for video pins or Photo for image pins.';
    }
    if (check.isDirectImage) {
      return 'The original image will be downloaded at full resolution in the Android app.';
    }
    return 'Web preview only — the download runs in the Lanv AI Android app.';
  }

  function buttonLabel(option) {
    if (!option) return 'Download Now';
    if (option.id === 'photo') return 'Download Photo';
    if (option.id === 'audio') return 'Download MP3';
    return 'Download ' + option.label.split(' ')[0];
  }

  function addOptionsMessage(check) {
    var options = optionsFor(check);
    var selectedId = options[0].id;

    var optionsHtml = options.map(function (option, index) {
      return '<button type="button" class="option' + (index === 0 ? ' selected' : '') + '" data-option-id="' + escapeHtml(option.id) + '">' +
        '<span class="option-icon">' + ICONS[option.icon] + '</span>' +
        '<span class="option-meta">' +
          '<span class="option-label">' + escapeHtml(option.label) + '</span>' +
          '<span class="option-desc">' + escapeHtml(option.desc) + '</span>' +
        '</span>' +
        '<span class="option-radio">' + ICONS.check + '</span>' +
      '</button>';
    }).join('');

    var previewIcon = check.isDirectImage ? ICONS.photo : ICONS.video;
    var title = defaultTitle(check);

    var row = assistantRow(
      '<div class="preview-card">' +
        '<div class="preview-thumb">' + previewIcon + '</div>' +
        '<div class="preview-meta">' +
          '<p class="preview-title">' + escapeHtml(title) + '</p>' +
          '<p class="preview-sub">' + escapeHtml(check.host) + '</p>' +
          '<span class="platform-chip">' + escapeHtml(check.platform) + '</span>' +
        '</div>' +
      '</div>' +
      '<p class="quality-label">CHOOSE QUALITY</p>' +
      '<div class="option-list">' + optionsHtml + '</div>' +
      '<div class="note-row">' + ICONS.info + '<span>' + escapeHtml(noteFor(check)) + '</span></div>' +
      '<button type="button" class="download-btn">' + ICONS.download + '<span class="btn-text">' + escapeHtml(buttonLabel(options[0])) + '</span><span class="btn-spinner" aria-hidden="true"></span></button>'
    );

    var optionEls = Array.prototype.slice.call(row.querySelectorAll('.option'));
    var downloadBtn = row.querySelector('.download-btn');
    var btnText = row.querySelector('.btn-text');
    var downloading = false;

    function selectOption(option) {
      if (downloading) return;
      selectedId = option.id;
      optionEls.forEach(function (el) {
        el.classList.toggle('selected', el.getAttribute('data-option-id') === option.id);
      });
      if (btnText) btnText.textContent = buttonLabel(option);
    }

    optionEls.forEach(function (el) {
      el.addEventListener('click', function () {
        var option = options.filter(function (item) {
          return item.id === el.getAttribute('data-option-id');
        })[0];
        if (option) selectOption(option);
      });
    });

    if (downloadBtn) {
      downloadBtn.addEventListener('click', function () {
        if (downloading) return;
        downloading = true;
        downloadBtn.disabled = true;
        downloadBtn.classList.add('starting');
        optionEls.forEach(function (el) {
          el.disabled = true;
        });

        setTimeout(function () {
          var option = options.filter(function (item) {
            return item.id === selectedId;
          })[0] || options[0];

          downloadBtn.classList.remove('starting');
          var parent = downloadBtn.parentNode;
          if (parent) {
            var started = document.createElement('div');
            started.className = 'started-row';
            started.innerHTML = ICONS.success + '<span>Download started — check your notifications.</span>';
            parent.replaceChild(started, downloadBtn);
          }

          var copied = false;
          copyText(check.url).then(function () {
            copied = true;
          }).catch(function () {
            copied = false;
          }).then(function () {
            appendWebNotice(check, option, copied);
          });
        }, 420);
      });
    }
  }

  function appendWebNotice(check, option, copied) {
    var quality = option.id === 'photo' ? 'original photo' :
      option.id === 'audio' ? 'MP3' : option.label;
    var text = copied
      ? 'Your ' + quality + ' link is copied. Downloads run in the Lanv AI Android app — install it, then paste the link to save this file.'
      : 'Downloads run in the Lanv AI Android app. Install it, then paste this link to save your ' + quality + '.';

    var row = assistantRow(
      '<div class="notice-card">' +
        '<div class="card-title">' + ICONS.success + '<span>Link ready</span></div>' +
        '<div class="card-body">' + escapeHtml(text) + '</div>' +
        '<div class="notice-actions">' +
          '<a class="gold-btn" style="margin-top:0;padding:9px 14px;font-size:12.5px" href="' + APK_URL + '" download="LanvAI.apk">Get the Android app</a>' +
          '<button type="button" class="link-btn" data-copy-link>Copy link</button>' +
        '</div>' +
      '</div>'
    );

    var copyBtn = row.querySelector('[data-copy-link]');
    if (copyBtn) {
      copyBtn.addEventListener('click', function () {
        copyText(check.url).then(function () {
          showToast('Link copied — paste it in the Lanv AI app');
        }).catch(function () {
          showToast('Could not copy the link');
        });
      });
    }
  }

  function copyText(text) {
    if (navigator.clipboard && navigator.clipboard.writeText) {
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

  function setBusy(value) {
    busy = value;
    if (sendBtn) {
      sendBtn.classList.toggle('loading', value);
    }
    updateSendState();
  }

  function updateSendState() {
    if (!sendBtn) return;
    var hasText = !!(inputEl && inputEl.value.trim());
    sendBtn.disabled = busy || !hasText;
    if (clearChatBtn) {
      clearChatBtn.hidden = !messagesEl || messagesEl.children.length === 0;
    }
  }

  function sendMessage() {
    if (busy) return;
    var raw = inputEl ? inputEl.value.trim() : '';
    if (!raw) {
      showConversation();
      addErrorCard('Nothing to send', 'Paste a public video, pin, reel, or post link and I\'ll get it ready.');
      return;
    }

    if (inputEl) inputEl.value = '';
    resizeInput();
    closePlusMenu();

    var check = inspectLink(raw);
    if (check.kind === 'invalid' || check.kind === 'blocked') {
      addUserMessage(raw);
      addErrorCard(check.title, check.message);
      updateSendState();
      return;
    }

    addUserMessage(check.url);
    setBusy(true);
    var thinking = addThinking();

    var delay = check.isDirectImage ? 750 : check.isPinterest ? 1450 : 1150;
    setTimeout(function () {
      thinking.stop();
      addOptionsMessage(check);
      setBusy(false);
      scrollToBottom();
    }, delay);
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

  function togglePlusMenu() {
    if (!plusMenu) return;
    if (plusMenu.hidden) openPlusMenu();
    else closePlusMenu();
  }

  function openDrawer() {
    if (!drawer) return;
    lastFocused = document.activeElement;
    drawerOpen = true;
    drawer.classList.add('open');
    drawer.setAttribute('aria-hidden', 'false');
    if (drawerBackdrop) drawerBackdrop.hidden = false;
    var first = drawer.querySelector('.drawer-item');
    if (first) first.focus();
  }

  function closeDrawer() {
    if (!drawer) return;
    drawerOpen = false;
    drawer.classList.remove('open');
    drawer.setAttribute('aria-hidden', 'true');
    if (drawerBackdrop) drawerBackdrop.hidden = true;
    if (lastFocused && typeof lastFocused.focus === 'function') {
      lastFocused.focus();
    }
    lastFocused = null;
  }

  function openDownloads() {
    closeDrawer();
    if (downloadsPane) downloadsPane.hidden = false;
    if (paneBackBtn) paneBackBtn.focus();
  }

  function closeDownloads() {
    if (downloadsPane) downloadsPane.hidden = true;
  }

  function handleDrawerAction(action) {
    if (action === 'new') {
      closeDrawer();
      resetConversation();
      if (inputEl) inputEl.focus();
      return;
    }
    if (action === 'downloads') {
      openDownloads();
      return;
    }
    if (action === 'how') {
      closeDrawer();
      addInfoCard(
        'How Lanv AI works',
        '1. Paste a public link in the chat.\n2. I detect the platform and show the available qualities.\n3. Pick a quality and tap Download.\n4. The file is saved in the Android app to Downloads/Lanv AI.\n\nTip: You can also share a link to Lanv AI from any app.'
      );
      return;
    }
    if (action === 'platforms') {
      closeDrawer();
      addInfoCard(
        'Supported platforms',
        'YouTube, Instagram, Pinterest (video & photo), TikTok, Reddit, Threads, LinkedIn, X (Twitter), Facebook, Vimeo, Dailymotion, SoundCloud and most public sites.\n\nDRM or paid platforms like Netflix, Prime Video, Disney+, Hotstar, Spotify and Apple TV are not supported.'
      );
    }
  }

  function pasteFromClipboard() {
    closePlusMenu();
    if (!navigator.clipboard || !navigator.clipboard.readText) {
      showToast('Press Ctrl+V to paste your link');
      if (inputEl) inputEl.focus();
      return;
    }
    navigator.clipboard.readText().then(function (text) {
      var value = (text || '').trim();
      if (!value) {
        showToast('Clipboard is empty');
        return;
      }
      if (inputEl) {
        inputEl.value = value;
        resizeInput();
        updateSendState();
        inputEl.focus();
      }
    }).catch(function () {
      showToast('Press Ctrl+V to paste your link');
      if (inputEl) inputEl.focus();
    });
  }

  // ---------- Events ----------
  if (sendBtn) {
    sendBtn.addEventListener('click', sendMessage);
  }

  if (inputEl) {
    inputEl.addEventListener('input', function () {
      resizeInput();
      updateSendState();
    });
    inputEl.addEventListener('keydown', function (event) {
      if (event.key === 'Enter' && !event.shiftKey) {
        event.preventDefault();
        if (!busy && inputEl.value.trim()) sendMessage();
      }
    });
  }

  if (plusBtn) {
    plusBtn.addEventListener('click', function (event) {
      event.stopPropagation();
      togglePlusMenu();
    });
  }

  if (plusMenu) {
    plusMenu.addEventListener('click', function (event) {
      event.stopPropagation();
      var target = event.target.closest('[data-action]');
      if (!target) return;
      var action = target.getAttribute('data-action');
      if (action === 'paste') pasteFromClipboard();
      else if (action === 'how') {
        closePlusMenu();
        addInfoCard('How Lanv AI works', '1. Paste a public link.\n2. Pick a quality.\n3. Tap Download.\n\nThe file is saved by the Android app to Downloads/Lanv AI.');
      } else if (action === 'platforms') {
        closePlusMenu();
        addInfoCard('Supported platforms', 'YouTube, Instagram, Pinterest, TikTok, Reddit, Threads, LinkedIn, X, Facebook, Vimeo, Dailymotion, SoundCloud and most public sites.\n\nDRM platforms like Netflix and Disney+ are not supported.');
      } else if (action === 'clear') {
        closePlusMenu();
        resetConversation();
      }
    });
  }

  document.addEventListener('click', function () {
    closePlusMenu();
  });

  [menuBtn, brandBtn, avatarBtn].forEach(function (btn) {
    if (btn) {
      btn.addEventListener('click', function (event) {
        event.stopPropagation();
        if (drawerOpen) closeDrawer();
        else openDrawer();
      });
    }
  });

  if (drawerBackdrop) {
    drawerBackdrop.addEventListener('click', closeDrawer);
  }

  if (drawer) {
    drawer.addEventListener('click', function (event) {
      var item = event.target.closest('[data-drawer]');
      if (item) handleDrawerAction(item.getAttribute('data-drawer'));
    });
  }

  if (paneBackBtn) paneBackBtn.addEventListener('click', closeDownloads);
  if (paneRefreshBtn) {
    paneRefreshBtn.addEventListener('click', function () {
      showToast('Downloads are saved by the Android app');
    });
  }

  document.addEventListener('keydown', function (event) {
    if (event.key === 'Escape') {
      closePlusMenu();
      if (drawerOpen) closeDrawer();
      if (downloadsPane && !downloadsPane.hidden) closeDownloads();
    }
  });

  window.addEventListener('resize', function () {
    resizeInput();
  });

  // Initial state
  resetConversation();
  setTimeout(function () {
    if (inputEl && window.innerWidth >= 760) inputEl.focus();
  }, 250);
})();
