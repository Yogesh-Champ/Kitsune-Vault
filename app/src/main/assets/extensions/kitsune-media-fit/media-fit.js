(function () {
  if (window.__kitsuneMediaFitApplied) return;
  window.__kitsuneMediaFitApplied = true;

  function ensureViewportMeta() {
    if (document.querySelector('meta[name="viewport"]')) return;
    const meta = document.createElement('meta');
    meta.name = 'viewport';
    meta.content = 'width=device-width, initial-scale=1.0, maximum-scale=6.0, user-scalable=yes';
    (document.head || document.documentElement).appendChild(meta);
  }

  function isStandaloneMedia(tagName) {
    if (!document.body) return false;
    const children = document.body.children;
    return children.length === 1 && children[0].tagName === tagName;
  }

  const ctype = (document.contentType || '').toLowerCase();

  if (ctype.startsWith('video/') || isStandaloneMedia('VIDEO')) {
    ensureViewportMeta();
    const style = document.createElement('style');
    style.textContent = `
      html, body {
        margin: 0 !important;
        padding: 0 !important;
        width: 100% !important;
        height: 100% !important;
        background: #000 !important;
        display: flex !important;
        align-items: center !important;
        justify-content: center !important;
        overflow: hidden !important;
      }
      body > video {
        width: 100vw !important;
        max-width: 100vw !important;
        max-height: 100vh !important;
        height: auto !important;
        object-fit: contain !important;
      }
    `;
    (document.head || document.documentElement).appendChild(style);
    const v = document.querySelector('body > video');
    if (v) {
      v.controls = true;
      v.removeAttribute('controlslist');
    }
    return;
  }

  if (ctype.startsWith('image/') || isStandaloneMedia('IMG')) {
    ensureViewportMeta();
    const style = document.createElement('style');
    style.textContent = `
      html, body {
        margin: 0 !important;
        padding: 0 !important;
        width: 100% !important;
        height: 100% !important;
        background: #0B0D14 !important;
        display: flex !important;
        align-items: center !important;
        justify-content: center !important;
      }
      body > img {
        max-width: 100vw !important;
        max-height: 100vh !important;
        width: auto !important;
        height: auto !important;
        object-fit: contain !important;
      }
    `;
    (document.head || document.documentElement).appendChild(style);
    return;
  }

  // On web & chat pages, expand cramped native <video controls> previews so Firefox displays
  // the full control bar (Play/Pause, progress bar, mute, and fullscreen) instead of compact Play/Pause only.
  function expandVideoPreview(v) {
    if (!v.controls) return;
    if (v.closest('.video-js, .jwplayer, .plyr, .shaka-video-container, .html5-video-player, [data-testid="videoPlayer"]')) return;

    const hasViewport = Boolean(document.querySelector('meta[name="viewport"]'));
    const minVisibleWidth = hasViewport ? 330 : 720;
    const rect = v.getBoundingClientRect();
    if (rect.width <= 0 || rect.width >= minVisibleWidth) return;

    const targetWidth = hasViewport ? 'min(92vw, 440px)' : '90vw';
    const minWidth = hasViewport ? 'min(86vw, 350px)' : '82vw';

    // Relax immediate small wrapper clamps (common in chat bubbles) without breaking page layout
    let ancestor = v.parentElement;
    for (let depth = 0; depth < 2 && ancestor && ancestor !== document.body && ancestor !== document.documentElement; depth++) {
      const aRect = ancestor.getBoundingClientRect();
      if (aRect.width > 0 && aRect.width < minVisibleWidth && ancestor.children.length <= 3) {
        ancestor.style.setProperty('max-width', '94vw', 'important');
        ancestor.style.setProperty('width', 'auto', 'important');
      }
      ancestor = ancestor.parentElement;
    }

    v.style.setProperty('width', targetWidth, 'important');
    v.style.setProperty('min-width', minWidth, 'important');
    v.style.setProperty('max-width', '94vw', 'important');
    v.style.setProperty('height', 'auto', 'important');
    v.style.setProperty('max-height', '74vh', 'important');
    v.removeAttribute('controlslist');

    requestAnimationFrame(() => {
      window.dispatchEvent(new Event('resize'));
    });
  }

  function scanVideos(root) {
    const scope = root && root.querySelectorAll ? root : document;
    const videos = scope.querySelectorAll('video');
    videos.forEach((v) => {
      if (!v.dataset.kitsuneBound) {
        v.dataset.kitsuneBound = '1';
        v.addEventListener('loadedmetadata', () => expandVideoPreview(v), { once: true });
        v.addEventListener('play', () => expandVideoPreview(v));
        v.addEventListener('dblclick', () => {
          if (document.fullscreenElement) {
            document.exitFullscreen().catch(() => {});
          } else if (v.requestFullscreen) {
            v.requestFullscreen().catch(() => {});
          }
        });
      }
      expandVideoPreview(v);
    });
    if (root && root.tagName === 'VIDEO') {
      expandVideoPreview(root);
    }
  }

  scanVideos(document);
  const observer = new MutationObserver((mutations) => {
    for (const m of mutations) {
      for (const node of m.addedNodes) {
        if (node.nodeType === 1) scanVideos(node);
      }
      if (m.type === 'attributes' && m.target && m.target.tagName === 'VIDEO') {
        expandVideoPreview(m.target);
      }
    }
  });
  if (document.body) {
    observer.observe(document.body, {
      childList: true,
      subtree: true,
      attributes: true,
      attributeFilter: ['controls', 'src'],
    });
  }
})();
