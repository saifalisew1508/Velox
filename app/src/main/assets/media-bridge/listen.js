// Read visible article paragraphs only when the native player requests them.
(() => {
  function article(doc) {
    const root = doc.querySelector("article") || doc.querySelector("main") || doc;
    const parts = [];
    let remaining = 30000;
    const paragraphs = root.querySelectorAll("h1,h2,h3,p,li,blockquote");
    for (let index = 0; index < Math.min(paragraphs.length, 500) && remaining > 0; index++) {
      const p = paragraphs[index];
      if (p.closest("form,nav,footer,aside,header,[hidden],[aria-hidden='true'],[contenteditable]") ||
          !p.getClientRects().length || p.querySelector("p,li,blockquote") ||
          doc.defaultView.getComputedStyle(p).visibility !== "visible") continue;
      const text = p.innerText.trim().slice(0, remaining);
      if (text) {
        parts.push(text);
        remaining -= text.length + 2;
      }
    }
    return parts.join("\n\n");
  }
  if (typeof window === "undefined") { module.exports = article; return; }
  let port;
  function connect() {
    if (port || window !== window.top) return;
    try {
      const active = browser.runtime.connectNative("downloader");
      port = active;
      active.onDisconnect.addListener(() => { if (port === active) port = null; });
      active.onMessage.addListener(msg => {
        if (port !== active || !msg || msg.page !== location.href || document.hidden ||
            typeof msg.read !== "string" || msg.read.length !== 36) return;
        active.postMessage({read: msg.read, page: location.href,
          lang: (document.documentElement.lang || "").slice(0,32), text: article(document)});
      });
    } catch { port = null; }
  }
  connect();
  addEventListener("pageshow", connect);
  addEventListener("pagehide", () => {
    const old = port;
    port = null;
    if (old) old.disconnect();
  });
})();
