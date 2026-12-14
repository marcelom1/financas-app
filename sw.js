// Cache do app para abrir mesmo sem internet. Os dados (api.github.com) nunca são cacheados aqui.
const CACHE = 'financas-v6';
const SHELL = ['./', './index.html', './manifest.json', './icon.svg', './icon-192.png', './icon-512.png', './vendor/firebase.js'];
self.addEventListener('install', e => { e.waitUntil(caches.open(CACHE).then(c => c.addAll(SHELL)).catch(() => {})); self.skipWaiting(); });
self.addEventListener('activate', e => { e.waitUntil(caches.keys().then(ks => Promise.all(ks.filter(k => k !== CACHE && k !== 'share').map(k => caches.delete(k))))); self.clients.claim(); });
self.addEventListener('fetch', e => {
  const url = new URL(e.request.url);
  // "Compartilhar" do Android: recebe texto ou print e abre o app com o lançamento preenchido
  if (e.request.method === 'POST' && url.origin === location.origin && url.pathname.endsWith('/share')){
    e.respondWith((async () => {
      const f = await e.request.formData(), params = new URLSearchParams();
      for (const k of ['titulo', 'texto', 'link']) if (f.get(k)) params.set(k, f.get(k));
      const img = f.get('imagem');
      if (img && img.size){ const c = await caches.open('share'); await c.put('shared-image', new Response(img)); params.set('shared', 'img'); }
      return Response.redirect(new URL('./?' + params, self.registration.scope).href, 303);
    })());
    return;
  }
  if (url.origin !== location.origin || e.request.method !== 'GET') return;
  // Rede primeiro para pegar atualizações, MAS se a internet demorar mais de 3s abre com a cópia guardada
  // (a atualização continua chegando por trás e vale na próxima abertura). Nunca fica em tela branca esperando.
  e.respondWith((async () => {
    const cached = await caches.match(e.request, {ignoreSearch: true}) || await caches.match('./index.html');
    const net = fetch(e.request, {cache: 'no-cache'}).then(r => {
      if (r && r.ok){ const copy = r.clone(); caches.open(CACHE).then(c => c.put(e.request, copy)); }
      return r;
    });
    if (!cached) return net;
    const timeout = new Promise(res => setTimeout(() => res(cached), 3000));
    return Promise.race([net.catch(() => cached), timeout]);
  })());
});
