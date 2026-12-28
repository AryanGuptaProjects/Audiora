const repo = 'AryanGuptaProjects/Audiora';
const baseline = 13;

async function latestRelease() {
  const request = new Request(`https://api.github.com/repos/${repo}/releases/latest`, {
    headers: { Accept: 'application/vnd.github+json', 'User-Agent': 'Audiora-Update-Service' }
  });
  const response = await fetch(request, { cf: { cacheTtl: 300, cacheEverything: true } });
  if (!response.ok) throw new Error(`GitHub returned ${response.status}`);
  const release = await response.json();
  const match = String(release.body || '').match(/^Android versionCode:\s*([1-9]\d*)\s*$/m);
  if (!match) throw new Error('Release has no Android versionCode');
  const code = Number(match[1]);
  const asset = release.assets?.find(a =>
    a.name === `Audiora-${code}.apk` || a.name === `Audiora-${String(release.tag_name).replace(/^v/, '')}.apk`
  );
  if (!asset) throw new Error('Release has no matching APK');
  return { code, asset: asset.browser_download_url };
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (!['GET', 'HEAD'].includes(request.method)) return new Response(null, { status: 405 });
    if (url.pathname === '/release.json') {
      try {
        const { code } = await latestRelease();
        return Response.json({ versionCode: Math.max(baseline, code) }, { headers: { 'Cache-Control': 'no-store', 'X-Audiora-Update-Source': 'github' } });
      } catch {
        const fallback = await env.ASSETS.fetch(request);
        const headers = new Headers(fallback.headers);
        headers.set('X-Audiora-Update-Source', 'fallback');
        return new Response(fallback.body, { status: fallback.status, headers });
      }
    }
    const match = url.pathname.match(/^\/releases\/Audiora-([1-9]\d*)\.apk$/);
    if (match && Number(match[1]) > baseline) {
      try {
        const { code, asset } = await latestRelease();
        if (code === Number(match[1])) return Response.redirect(asset, 302);
      } catch {
        return new Response('Update temporarily unavailable', { status: 503 });
      }
      return new Response('Release not found', { status: 404 });
    }
    return env.ASSETS.fetch(request);
  }
};
