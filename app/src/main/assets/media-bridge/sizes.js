// Only observe media responses. No request bodies, credentials or disk storage.
const sizes = new Map(), redirects = new Map();
const filter = {urls:["http://*/*","https://*/*"],types:["media","xmlhttprequest"]};
const observed=new Map();
// Bind redirects, observations and lookups to one tab and frame.
const scope = d => d.tabId + " " + (d.frameId ?? 0) + " ";
const redirectKey = d => scope(d) + d.requestId;
function trim(map) { while(map.size>256)map.delete(map.keys().next().value); }
browser.webRequest.onBeforeRedirect.addListener(d=>{
  if(!redirects.has(redirectKey(d))) redirects.set(redirectKey(d),d.url);
  trim(redirects);
},filter);
browser.webRequest.onErrorOccurred.addListener(d=>redirects.delete(redirectKey(d)),filter);
browser.webRequest.onHeadersReceived.addListener(d=>{
  if(d.statusCode!==200 && d.statusCode!==206)return;
  const original=redirects.get(redirectKey(d));
  redirects.delete(redirectKey(d));
  const get=k=>d.responseHeaders?.find(h=>h.name.toLowerCase()===k)?.value||"";
  const mime=get("content-type").toLowerCase().split(";")[0].trim();
  const kind=mime==="application/dash+xml"?"DASH":mime.includes("mpegurl")?"HLS":/^video\/(mp4|webm|quicktime)$/.test(mime)?"Video":"";
  if(kind&&d.tabId>=0&&d.method==="GET"&&!/(?:^|\/)(?:init|segment|chunk|frag)[-_]?\d*\.|[?&](range|bytestart|byteend)=|\.(m4s|ts|cmfv)(?:[?#]|$)|\.googlevideo\.com\/videoplayback/i.test(d.url)){
    for(const url of [d.url,original])if(url)observed.set(scope(d)+url,{type:kind,time:Date.now()});
    trim(observed);
  }
  if(d.type==="xmlhttprequest")return;
  if(!/^(identity)?$/i.test(get("content-encoding")))return;
  const bytes=Number(d.statusCode===206 ? /^bytes \d+-\d+\/(\d+)$/i.exec(get("content-range"))?.[1] : get("content-length"));
  if(!Number.isSafeInteger(bytes)||bytes<=0||d.tabId<0)return;
  for(const url of [d.url,original])if(url)sizes.set(scope(d)+url,{bytes,time:Date.now()});
  trim(sizes);
},filter,["responseHeaders"]);
browser.runtime.onMessage.addListener((msg,sender)=>{
  if (!browser.runtime.id || sender?.id !== browser.runtime.id ||
      !Number.isInteger(sender.tab?.id) || sender.tab.id < 0 ||
      !Number.isInteger(sender.frameId) || sender.frameId < 0) return;
  const prefix = scope({tabId:sender.tab.id, frameId:sender.frameId});
  if(Array.isArray(msg?.checkMedia)){
    const hits=[];
    for(const url of new Set(msg.checkMedia.slice(-96))){
      if(typeof url!=="string"||url.length>16384)continue;
      const row=observed.get(prefix+url);
      if(row&&Date.now()-row.time<120000)hits.push({url,type:row.type});
    }
    return Promise.resolve(hits.slice(-8));
  }
  if(!sender.tab || !Array.isArray(msg?.mediaLengths))return;
  return Promise.resolve(msg.mediaLengths.slice(0,8).map(url=>{
    if(typeof url!=="string"||url.length>16384)return null;
    const row=sizes.get(prefix+url);
    return row&&Date.now()-row.time<3600000?row.bytes:null;
  }));
});
browser.tabs.onRemoved.addListener(id=>{
  for(const key of redirects.keys())if(key.startsWith(id+" "))redirects.delete(key);
  for(const key of observed.keys())if(key.startsWith(id+" "))observed.delete(key);
  for(const key of sizes.keys())if(key.startsWith(id+" "))sizes.delete(key);
});
