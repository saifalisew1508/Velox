// Only inspect player metadata supplied to this top-level document. No player
// JavaScript execution, external resolver, cookie access or signature handling.
(() => {
  // Decode only a literal string. Never evaluate expressions from the page.
  function literal(text, start) {
    const quote = text[start];
    let out = '';
    for (let i = start + 1; i < text.length; i++) {
      const c = text[i];
      if (c === quote) return out;
      if (c !== '\\') { out += c; continue; }
      const escape = text[++i];
      if (escape === 'x' || escape === 'u') {
        const count = escape === 'x' ? 2 : 4;
        const hex = text.slice(i + 1, i + 1 + count);
        if (hex.length !== count || !/^[0-9a-f]+$/i.test(hex)) return null;
        out += String.fromCharCode(parseInt(hex,16));
        i += count;
      } else if (escape && "\\/'\"".includes(escape)) out += escape;
      else if (escape && 'bfnrt'.includes(escape)) out += JSON.parse('"\\' + escape + '"');
      else return null;
    }
    return null;
  }

  function playerData(text) {
    const head = /(?:^|[;\s])(?:var\s+)?(?:window\[['"]ytInitialPlayerResponse['"]\]|(?:window\.)?ytInitialPlayerResponse)\s*=\s*(?:JSON\.parse\(\s*)?(?=[{"'])/.exec(text);
    if (!head) {
      // Some page layouts provide player metadata in an inert JSON script.
      if (!text.trimStart().startsWith("{")) return null;
      try {
        const raw = JSON.parse(text);
        const player = raw.ytInitialPlayerResponse || raw.playerResponse || raw.player_response ||
          (raw.videoDetails && raw.playabilityStatus ? raw : null);
        return typeof player === 'string' ? JSON.parse(player) : player;
      } catch { return null; }
    }
    const start = head.index + head[0].length;
    if (text[start] !== '{') {
      try { return JSON.parse(literal(text,start)); } catch { return null; }
    }
    let quoted = false, depth = 0;
    for (let i = start; i < text.length; i++) {
      const c = text[i];
      if (quoted && c === '\\') { i++; continue; }
      if (c === '"') quoted = !quoted;
      if (quoted) continue;
      if (c === '{') depth++;
      if (c === '}' && --depth === 0) {
        try { return JSON.parse(text.slice(start, i + 1)); } catch { return null; }
      }
    }
    return null;
  }

  function direct(raw) {
    if (typeof raw !== 'string' || raw.length > 16384) return false;
    try {
      const u = new URL(raw);
      return u.protocol === 'https:' && u.hostname.endsWith('.googlevideo.com') &&
        !u.username && !u.password && !u.port && !u.hash &&
        !Array.from(u.searchParams.keys()).some(k => k.toLowerCase() === 'range');
    } catch { return false; }
  }

  function catalog(player, id) {
    const info = player?.videoDetails, streams = player?.streamingData;
    if (info?.videoId !== id || player?.playabilityStatus?.status !== 'OK' ||
        info.isLive || info.isLiveContent || !streams || streams.drmFamilies?.length ||
        streams.licenseInfos?.length || player?.playabilityStatus?.liveStreamability) return [];
    const rows = [], seen = new Set();
    let remaining = 384000;
    function add(row) {
      if (rows.length >= 96 || !direct(row.url) || seen.has(row.url) || row.url.length > remaining) return;
      remaining -= row.url.length;
      seen.add(row.url);
      rows.push(row);
    }
    for (const [key, adaptive] of [['formats', false], ['adaptiveFormats', true]]) {
      if (!Array.isArray(streams[key])) continue;
      for (const f of streams[key].slice(0, 120)) {
        if (!f || f.signatureCipher || f.cipher || f.drmFamilies?.length || f.licenseInfos?.length ||
            f.drmTrackType || f.targetDurationSec || f.type === 'FORMAT_STREAM_TYPE_OTF') continue;
        const mime = String(f.mimeType || '').split(';')[0];
        if (!/^(video|audio)\/(mp4|webm|3gpp)$/.test(mime)) continue;
        const seconds = Number(info.lengthSeconds);
        const rate = Number(f.averageBitrate || f.bitrate);
        const estimate = seconds > 0 && seconds <= 86400 && rate > 0 && rate <= 1e9
          ? Math.round(seconds * rate / 8) : 0;
        add({url:f.url, mime, adaptive, height:f.height || 0, fps:f.fps || 0, estimate,
          codec:(/codecs="([^"]+)"/.exec(f.mimeType)?.[1] || '').slice(0,60),
          bitrate:f.bitrate || 0, bytes:f.contentLength || 0, quality:String(f.qualityLabel || '').slice(0,24),
          language:String(f.audioTrack?.displayName || '').slice(0,48),
          primary:!f.audioTrack || !!f.audioTrack.audioIsDefault});
      }
    }
    add({url:streams.hlsManifestUrl, mime:'application/vnd.apple.mpegurl'});
    add({url:streams.dashManifestUrl, mime:'application/dash+xml'});
    return rows;
  }

  function unavailable(player) {
    if (player.videoDetails?.isLive || player.videoDetails?.isLiveContent ||
        player.playabilityStatus?.liveStreamability) return 'live';
    const status = player.playabilityStatus?.status;
    if (status === 'LOGIN_REQUIRED') return 'login';
    if (status && status !== 'OK') return 'unavailable';
    const streams = player.streamingData;
    if (streams?.drmFamilies?.length || streams?.licenseInfos?.length) return 'protected';
    if ([streams?.formats, streams?.adaptiveFormats].some(list =>
        Array.isArray(list) && list.some(f => f?.signatureCipher || f?.cipher || f?.drmFamilies?.length)))
      return 'restricted';
    return 'missing';
  }

  if (typeof document === 'undefined') { module.exports = {playerData, catalog, unavailable}; return; }
  if (window !== window.top) return;
  let sent = '', timers = [], revision = 0;
  let lastUrl = '', metadataRefreshes = 0;
  function refresh() {
    if (lastUrl !== location.href) { sent = ''; metadataRefreshes = 0; }
    lastUrl = location.href;
    timers.forEach(clearTimeout);
    const scanRevision = ++revision;
    const current = new URL(location.href);
    const id = current.pathname === '/watch' ? current.searchParams.get('v')
      : current.pathname.match(/^\/(?:shorts|embed|live)\/([\w-]{11})/)?.[1];
    if (!id || !/^[\w-]{11}$/.test(id)) { sent = ''; return; }
    if (sent === current.href) return;
    const parsed = new WeakMap();
    const scan = async () => {
      if (revision !== scanRevision || location.href !== current.href || sent === current.href) return;
      let budget = 5000000, reason = '';
      for (const script of document.querySelectorAll('script:not([src])')) {
        const text = script.textContent;
        if (!text || text.length > budget || !text.includes(id) ||
            !(text.includes('ytInitialPlayerResponse') || text.includes('streamingData'))) continue;
        budget -= text.length;
        const cached = parsed.get(script);
        const player = cached?.text === text ? cached.player : playerData(text);
        if (!cached || cached.text !== text) parsed.set(script, {text, player});
        if (player?.videoDetails?.videoId !== id) {
          if (!player?.videoDetails && player?.playabilityStatus?.status === 'LOGIN_REQUIRED') reason = 'login';
          continue;
        }
        const formats = catalog(player, id);
        if (!formats.length) {
          reason = unavailable(player);
          continue;
        }
        try {
          const accepted = await browser.runtime.sendNativeMessage('downloader', {
            videoId:id, formats, title:String(player.videoDetails.title || '').slice(0,160),
            agent:navigator.userAgent.slice(0,500)
          });
          if (accepted && revision === scanRevision && location.href === current.href) sent = current.href;
        } catch {}
        return;
      }
      if (reason && location.href === current.href && revision === scanRevision) {
        try {
          await browser.runtime.sendNativeMessage('downloader', {videoId:id, formatStatus:reason});
        } catch {}
      }
    };
    timers = [0, 650, 2200, 5000, 8500, 11500, 17000].map(ms => setTimeout(scan, ms));
  }
  document.addEventListener('loadedmetadata', e => {
    if (e.target?.tagName === 'VIDEO' && sent !== location.href && metadataRefreshes < 3) {
      metadataRefreshes++;
      refresh();
    }
  }, true);
  document.addEventListener('yt-navigate-finish', refresh);
  window.addEventListener('pagehide', () => { timers.forEach(clearTimeout); revision++; sent = ''; });
  window.addEventListener('pageshow', refresh);
  window.addEventListener('popstate', refresh);
  window.addEventListener('hashchange', refresh);
  refresh();
})();
