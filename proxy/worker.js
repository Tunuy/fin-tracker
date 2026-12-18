// Мінімальний проксі для Cloudflare Workers: пересилає запити на api.monobank.ua і додає CORS.
// Нічого не зберігає й не логує. Потрібен лише якщо браузер не може звертатися до Monobank напряму.
export default {
  async fetch(request) {
    const cors = {
      'access-control-allow-origin': '*',
      'access-control-allow-headers': 'x-token, content-type',
      'access-control-allow-methods': 'GET, POST, OPTIONS'
    };
    if (request.method === 'OPTIONS') return new Response(null, { headers: cors });
    const url = new URL(request.url);
    if (!url.pathname.startsWith('/personal/') && !url.pathname.startsWith('/bank/')) {
      return new Response('Not found', { status: 404, headers: cors });
    }
    const r = await fetch('https://api.monobank.ua' + url.pathname + url.search, {
      method: request.method,
      headers: { 'X-Token': request.headers.get('x-token') || '' },
      body: request.method === 'POST' ? await request.text() : undefined
    });
    const h = new Headers(cors);
    h.set('content-type', r.headers.get('content-type') || 'application/json');
    return new Response(r.body, { status: r.status, headers: h });
  }
};
