document.addEventListener('DOMContentLoaded', () => {
  const chips = document.querySelectorAll('.filter-chip');
  const actionBtn = document.getElementById('actionDownloadBtn');
  const actionText = document.getElementById('actionDownloadText');
  const urlInput = document.getElementById('urlInput');
  const navItems = document.querySelectorAll('.nav-item');
  const tabDownloader = document.getElementById('tabDownloader');
  const tabDownloads = document.getElementById('tabDownloads');
  const toastEl = document.getElementById('appToast');

  let isAudioOnly = false;
  let toastTimer = null;

  function showToast(message) {
    if (!toastEl) return;
    toastEl.textContent = message;
    toastEl.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => {
      toastEl.classList.remove('show');
    }, 3000);
  }

  chips.forEach((chip) => {
    chip.addEventListener('click', () => {
      chips.forEach((c) => {
        c.classList.remove('selected');
        const check = c.querySelector('.chip-check');
        if (check) check.textContent = '';
      });
      chip.classList.add('selected');
      const check = chip.querySelector('.chip-check');
      if (check) check.textContent = '✓';

      isAudioOnly = chip.getAttribute('data-mode') === 'audio';
      if (actionText) {
        actionText.textContent = isAudioOnly ? 'Download MP3 Audio' : 'Download Video';
      }
    });
  });

  if (actionBtn) {
    actionBtn.addEventListener('click', () => {
      const value = (urlInput?.value || '').trim();
      if (!value || !/^https?:\/\//i.test(value)) {
        showToast('Please paste a valid video URL');
        urlInput?.focus();
        return;
      }
      showToast('Install the FYEZ AI Android App (top right) to download directly!');
    });
  }

  navItems.forEach((item) => {
    item.addEventListener('click', () => {
      const target = item.getAttribute('data-tab');
      navItems.forEach((n) => n.classList.remove('active'));
      item.classList.add('active');

      if (target === 'downloads') {
        tabDownloader?.classList.remove('active');
        tabDownloads?.classList.add('active');
      } else {
        tabDownloads?.classList.remove('active');
        tabDownloader?.classList.add('active');
      }
    });
  });
});
