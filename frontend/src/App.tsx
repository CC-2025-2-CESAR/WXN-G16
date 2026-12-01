import { useCallback, useEffect, useRef, useState } from 'react'
import DashboardApp from './dashboard/App'
import { LoginScreen } from './auth/LoginScreen'
import { LoginLoadingScreen } from './auth/LoginLoadingScreen'
import { emailDaContaDeTeste } from './auth/demoAccess'
import { DEMO_ATIVO, ErroApi, acordarServidor, entrar, listarAtendentes, mensagemDoErro, sair, sessaoAtual } from './services/api'
import type { Atendente } from './types/fila'
import RelatorioPublico from './relatorio/RelatorioPublico'
import './dashboard/styles.css'
import './dashboard/painel.css'

const CHAVE_DEMO = 'wxn-demo-atendente'
/** Depois de quanto tempo esperando o servidor a tela explica a demora. */
const AVISO_DE_DEMORA_MS = 4000
const SERVIDOR_ACORDANDO = 'O servidor estava em repouso e está acordando. Na primeira vez isso pode levar até um minuto.'

/** O token do link público de um relatório (#/r/<token>), ou null se o endereço é o da central. */
function tokenDoRelatorio(): string | null {
  if (!window.location.hash.startsWith('#/r/')) return null
  try {
    return decodeURIComponent(window.location.hash.slice(4)) || null
  } catch {
    return null
  }
}

/**
 * O link do painel que a Lily manda no chat (#/r/<token>) abre direto, sem login; qualquer outro endereço é a central
 * de atendimento, que pede login.
 */
export default function App() {
  const [token, setToken] = useState(tokenDoRelatorio)
  useEffect(() => {
    const aoMudar = () => setToken(tokenDoRelatorio())
    window.addEventListener('hashchange', aoMudar)
    return () => window.removeEventListener('hashchange', aoMudar)
  }, [])
  return token ? <RelatorioPublico key={token} token={token} /> : <Central />
}

function Central() {
  const [atendente, setAtendente] = useState<Atendente | null>(null)
  const [demoAtendentes, setDemoAtendentes] = useState<Atendente[]>([])
  const [iniciando, setIniciando] = useState(true)
  const [ocupado, setOcupado] = useState(false)
  const [erro, setErro] = useState<string | null>(null)
  const [emTransicao, setEmTransicao] = useState(false)
  const [demorando, setDemorando] = useState(false)
  const painelPronto = useRef(false)
  const tempoMinimo = useRef(false)
  const esperandoServidor = iniciando || ocupado

  // O backend do plano grátis dorme quando fica parado: se a resposta demora, a tela explica em vez de parecer travada.
  useEffect(() => {
    if (!esperandoServidor) return
    const timer = window.setTimeout(() => setDemorando(true), AVISO_DE_DEMORA_MS)
    return () => {
      window.clearTimeout(timer)
      setDemorando(false)
    }
  }, [esperandoServidor])

  useEffect(() => {
    if (!emTransicao) return
    const timer = window.setTimeout(() => {
      tempoMinimo.current = true
      if (painelPronto.current) setEmTransicao(false)
    }, 900)
    return () => window.clearTimeout(timer)
  }, [emTransicao])

  const painelCarregado = useCallback(() => {
    painelPronto.current = true
    if (tempoMinimo.current) setEmTransicao(false)
  }, [])
  const iniciarEntrada = (perfil: Atendente) => {
    window.history.replaceState(window.history.state, '', '#/')
    painelPronto.current = false
    tempoMinimo.current = false
    setEmTransicao(true)
    setAtendente(perfil)
  }

  useEffect(() => {
    let ativo = true
    const iniciar = async () => {
      try {
        if (DEMO_ATIVO) {
          const lista = await listarAtendentes()
          if (!ativo) return
          setDemoAtendentes(lista)
          const id = sessionStorage.getItem(CHAVE_DEMO)
          setAtendente(lista.find((item) => item.id === id) ?? null)
        } else {
          const perfil = await sessaoAtual()
          if (ativo) setAtendente(perfil)
        }
      } catch (falha) {
        if (!ativo) return
        // Sem sessão, a tela de login aparece: o servidor já vai acordando enquanto a pessoa digita.
        if (falha instanceof ErroApi && falha.status === 401) acordarServidor()
        else setErro('Não foi possível conectar à central. Verifique a conexão e tente novamente.')
      } finally {
        if (ativo) setIniciando(false)
      }
    }
    void iniciar()
    return () => { ativo = false }
  }, [])

  useEffect(() => {
    if (DEMO_ATIVO) return
    const expirada = () => {
      setEmTransicao(false)
      setAtendente(null)
      setErro('Sua sessão terminou. Entre novamente para continuar.')
    }
    window.addEventListener('wxn:session-expired', expirada)
    return () => window.removeEventListener('wxn:session-expired', expirada)
  }, [])

  const entrarComSenha = async (email: string, senha: string) => {
    if (ocupado) return
    setOcupado(true)
    setErro(null)
    try {
      iniciarEntrada(await entrar(email.trim(), senha))
    } catch (falha) {
      const status = falha instanceof ErroApi ? falha.status : null
      setErro(status === 401
        ? 'E-mail ou senha incorretos.'
        : status === 403
          ? 'Não foi possível abrir a sessão segura. Recarregue a página e tente de novo.'
          : mensagemDoErro(falha))
    } finally {
      setOcupado(false)
    }
  }

  const entrarNaDemo = (email: string, senha: string) => {
    const emailDaConta = emailDaContaDeTeste(email, senha)
    if (!emailDaConta) {
      setErro('E-mail ou senha incorretos.')
      return
    }
    const escolhido = demoAtendentes.find((item) => item.email.toLowerCase() === emailDaConta)
    if (!escolhido || !escolhido.disponivel) {
      setErro('Esta conta está indisponível no momento.')
      return
    }
    sessionStorage.setItem(CHAVE_DEMO, escolhido.id)
    iniciarEntrada(escolhido)
    setErro(null)
  }

  const sairDoPainel = async () => {
    if (ocupado) return
    setOcupado(true)
    setErro(null)
    try {
      if (DEMO_ATIVO) sessionStorage.removeItem(CHAVE_DEMO)
      else await sair()
      setEmTransicao(false)
      setAtendente(null)
      window.location.hash = '#/'
    } catch (falha) {
      setErro(mensagemDoErro(falha))
    } finally {
      setOcupado(false)
    }
  }

  if (iniciando) return (
    <div className="auth-loading" role="status">
      Preparando a central WXN…
      {demorando && <small>{SERVIDOR_ACORDANDO}</small>}
    </div>
  )
  if (!atendente) return (
    <LoginScreen
      loading={ocupado}
      error={erro}
      aviso={demorando ? SERVIDOR_ACORDANDO : null}
      onLogin={DEMO_ATIVO ? entrarNaDemo : entrarComSenha}
    />
  )

  return (
    <>
      {erro && <div className="session-error" role="alert">{erro}</div>}
      <div hidden={emTransicao}>
        <DashboardApp atendente={atendente} onLogout={sairDoPainel} onReady={painelCarregado} />
      </div>
      {emTransicao && <LoginLoadingScreen />}
    </>
  )
}
