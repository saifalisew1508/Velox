// Only inspect player metadata supplied to this top-level document. No player
// JavaScript execution, external resolver, cookie access or signature handling.
(() => {
  function playerData(text) {
    const head = /(?:^|[;\s])(?:var\s+)?(?:window\[['"]ytInitialPlayerResponse['"]\]|(?:window\.)?ytInitialPlayerResponse)\s*=\s*(?=\{)/.exec(text);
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
        add({url:f.url, mime, adaptive, width:f.width, height:f.height, fps:f.fps,
          codec:(/codecs="([^"]+)"/.exec(f.mimeType)?.[1] || '').slice(0,60),
          bitrate:f.bitrate, bytes:f.contentLength, quality:String(f.qualityLabel || '').slice(0,24),
          language:String(f.audioTrack?.displayName || '').slice(0,48),
          primary:!f.audioTrack || !!f.audioTrack.audioIsDefault});
      }
    }
    add({url:streams.hlsManifestUrl, mime:'application/vnd.apple.mpegurl'});
    add({url:streams.dashManifestUrl, mime:'application/dash+xml'});
    return rows;
  }

  if (typeof document === 'undefined') { module.exports = {playerData, catalog}; return; }
  if (window !== window.top) return;
  let sent = '', timers = [], revision = 0;
  function refresh() {
    timers.forEach(clearTimeout);
    const scanRevision = ++revision;
    const current = new URL(location.href);
    const id = current.pathname === '/watch' ? current.searchParams.get('v')
      : current.pathname.match(/^\/(?:shorts|embed|live)\/([\w-]{11})/)?.[1];
    if (!id || !/^[\w-]{11}$/.test(id)) { sent = ''; return; }
    if (sent === current.href) return;
    const scan = async () => {
      if (revision !== scanRevision || location.href !== current.href || sent === current.href) return;
      let budget = 5000000;
      for (const script of document.querySelectorAll('script:not([src])')) {
        const text = script.textContent;
        if (!text || text.length > budget || !text.includes(id) ||
            !(text.includes('ytInitialPlayerResponse') || text.includes('streamingData'))) continue;
        budget -= text.length;
        const player = playerData(text);
        if (player?.videoDetails?.videoId !== id) continue;
        const formats = catalog(player, id);
        if (!formats.length) continue;
        try {
          const accepted = await browser.runtime.sendNativeMessage('downloader', {
            videoId:id, formats, title:String(player.videoDetails.title || '').slice(0,160),
            agent:navigator.userAgent.slice(0,500)
          });
          if (accepted && revision === scanRevision && location.href === current.href) sent = current.href;
        } catch {}
        break;
      }
    };
    timers = [0, 650, 2200, 5000].map(ms => setTimeout(scan, ms));
  }
  document.addEventListener('yt-navigate-finish', refresh);
  window.addEventListener('pagehide', () => { timers.forEach(clearTimeout); revision++; sent = ''; });
  window.addEventListener('pageshow', refresh);
  window.addEventListener('popstate', refresh);
  refresh();
})();
