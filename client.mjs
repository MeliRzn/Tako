// Uma instância por dispositivo. O app escolhe onde guardar a sessão atualizada.
export function takoClient(initialSession, onSession = () => {}) {
  let session = initialSession;
  let pending;
  async function renew() {
    const response = await fetch('/v1/refresh', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ refresh_token: session.refresh_token }),
    });
    if (!response.ok) throw new Error((await response.json()).error);
    session = await response.json();
    await onSession(session);
  }
  function refresh() {
    return (pending ??= renew().finally(() => { pending = undefined; }));
  }
  return async function request(path, method = 'GET', body) {
    if (!path.startsWith('/v1/')) throw new Error('Caminho inválido');
    if (Date.parse(session.expires_at) <= Date.now() + 30000) await refresh();
    const send = () => fetch(path, {
      method,
      headers: { Authorization: 'Bearer ' + session.token, 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    });
    const original = session;
    const response = await send();
    if (response.status !== 401) return response;
    if (session === original) await refresh();
    return send();
  };
}
