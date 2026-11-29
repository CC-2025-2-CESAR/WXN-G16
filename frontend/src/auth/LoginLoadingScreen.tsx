import './login-loading.css'

export function LoginLoadingScreen() {
  return (
    <main className="wxn-loading-screen" role="status" aria-live="polite">
      <img src="/marca/wxn-branca.png" alt="WXN Tecnologia" width="597" height="279" />
      <span className="wxn-loading-spinner" aria-hidden="true" />
      <p>Carregando painel...</p>
    </main>
  )
}
