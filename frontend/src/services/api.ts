import type { Atendente, ConversaNaFila, DetalheConversaFila, EmAtendimento, MensagemResumo, RespostaDoAtendente } from '../types/fila';
import type { HealthResponse } from '../types/health';
import type { FiltrosHistorico, HistoricoDetalhe, PaginaHistorico } from '../types/historico';
import {
  abrirDemoConversa,
  assumirDemoConversa,
  detalharDemoHistorico,
  eConversaSimuladaDemo,
  encerrarDemoConversa,
  enviarDemoMensagem,
  listarDemoAtendimentosAtivos,
  listarDemoAtendentes,
  listarDemoFila,
  listarDemoHistorico,
  listarDemoMensagensDoAtendimento,
} from './demo';

export const API_URL = import.meta.env.VITE_API_URL ?? 'http://localhost:8080';
export const DEMO_ATIVO = import.meta.env.DEV && new URLSearchParams(window.location.search).get('demo') === '1';

export class ErroApi extends Error {
  status: number;

  constructor(mensagem: string, status: number) {
    super(mensagem);
    this.status = status;
  }
}

const TEMPO_LIMITE_MS = 10_000;
/**
 * O login e a checagem da sessão esperam o backend acordar: no plano grátis do Azure ele dorme depois de uns 20 minutos
 * parado e leva perto de um minuto para voltar. Com os 10 segundos de sempre, quem chegava com ele dormindo só via
 * "demorou demais", com a senha certa ou errada.
 */
const TEMPO_PARA_ACORDAR_MS = 90_000;
const MENSAGEM_TEMPO_ESGOTADO = 'O servidor demorou demais para responder.';
let tokenCsrf: string | null = null;
let buscaToken: Promise<string> | null = null;

// A sessão do atendente vai no cabeçalho X-Auth-Token, não em cookie: o painel e a API ficam em sites diferentes, e o
// Safari (inclusive no iPhone) não manda cookie de um para o outro. Fica no sessionStorage: sobrevive ao recarregar a
// aba e some quando ela é fechada.
const CABECALHO_SESSAO = 'X-Auth-Token';
const CHAVE_SESSAO = 'wxn-sessao';
let sessao: string | null = lerSessaoGuardada();

function lerSessaoGuardada(): string | null {
  try {
    return sessionStorage.getItem(CHAVE_SESSAO);
  } catch {
    return null;
  }
}

function guardarSessao(valor: string | null) {
  sessao = valor;
  try {
    if (valor) sessionStorage.setItem(CHAVE_SESSAO, valor);
    else sessionStorage.removeItem(CHAVE_SESSAO);
  } catch {
    // Sem armazenamento (navegação privada restrita): a sessão fica só na memória desta página.
  }
}

function encerrarSessaoLocal() {
  guardarSessao(null);
  tokenCsrf = null;
}

/** O servidor manda o cabeçalho quando cria a sessão ou troca o identificador (no login), e vazio quando ela acaba. */
function atualizarSessao(resposta: Response) {
  const valor = resposta.headers.get(CABECALHO_SESSAO);
  if (valor === null) return;
  // O token CSRF é de uma sessão: se ela mudou, o guardado não serve mais.
  if (valor !== sessao) tokenCsrf = null;
  guardarSessao(valor || null);
}

export function mensagemDoErro(erro: unknown) {
  if (erro instanceof ErroApi) return erro.message;
  if (erro instanceof DOMException && erro.name === 'TimeoutError') return MENSAGEM_TEMPO_ESGOTADO;
  return 'Ocorreu um erro inesperado.';
}

async function detalheDoProblema(resposta: Response) {
  const problema: { detail?: unknown } | null = await resposta.json().catch(() => null);
  return typeof problema?.detail === 'string' && problema.detail
    ? problema.detail
    : `O servidor respondeu com o erro ${resposta.status}.`;
}

export async function obterTokenCsrf(): Promise<string> {
  if (tokenCsrf) return tokenCsrf;
  if (!buscaToken) {
    const headers = new Headers();
    if (sessao) headers.set(CABECALHO_SESSAO, sessao);
    buscaToken = fetch(`${API_URL}/api/auth/csrf`, { headers })
      .then(async (resposta) => {
        atualizarSessao(resposta);
        if (!resposta.ok) throw new ErroApi(await detalheDoProblema(resposta), resposta.status);
        const dados: { token?: unknown } = await resposta.json();
        if (typeof dados.token !== 'string' || !dados.token) throw new ErroApi('Não foi possível iniciar a sessão segura.', 0);
        tokenCsrf = dados.token;
        return tokenCsrf;
      })
      .finally(() => { buscaToken = null; });
  }
  return buscaToken;
}

/**
 * Acorda o backend (e já deixa o token CSRF pronto) enquanto a pessoa digita a senha na tela de login. Erro aqui não
 * importa: o login tenta de novo e mostra o que houver.
 */
export function acordarServidor(): void {
  obterTokenCsrf().catch(() => undefined);
}

/** Espera a promessa, mas desiste junto com o sinal: a busca do token é compartilhada e não pode ser cancelada por um só. */
function ateOSinal<T>(promessa: Promise<T>, signal?: AbortSignal | null): Promise<T> {
  if (!signal) return promessa;
  if (signal.aborted) return Promise.reject(signal.reason);
  return new Promise<T>((resolver, rejeitar) => {
    const desistir = () => rejeitar(signal.reason);
    signal.addEventListener('abort', desistir, { once: true });
    promessa.then(resolver, rejeitar).finally(() => signal.removeEventListener('abort', desistir));
  });
}

const METODOS_SEM_CSRF = ['GET', 'HEAD', 'OPTIONS'];

/**
 * fetch com a sessão (cabeçalho X-Auth-Token) e, nos pedidos que mudam dados, o token CSRF. O token guardado pode ser de
 * uma sessão que não existe mais (o backend reiniciou ou a sessão venceu): num 403, pega um novo e tenta uma vez. É
 * seguro repetir, porque um 403 quer dizer que o servidor não executou o pedido.
 */
export async function buscarComSessao(url: string, init: RequestInit = {}): Promise<Response> {
  const protegido = !METODOS_SEM_CSRF.includes((init.method ?? 'GET').toUpperCase());
  const enviar = async () => {
    const headers = new Headers(init.headers);
    // Pegar o token pode abrir uma sessão nova, então a sessão entra no cabeçalho só depois.
    if (protegido) headers.set('X-XSRF-TOKEN', await ateOSinal(obterTokenCsrf(), init.signal));
    if (sessao) headers.set(CABECALHO_SESSAO, sessao);
    const resposta = await fetch(url, { ...init, headers });
    atualizarSessao(resposta);
    return resposta;
  };
  const resposta = await enviar();
  if (resposta.status !== 403 || !protegido) return resposta;
  tokenCsrf = null;
  return enviar();
}

async function requisitar(caminho: string, init?: RequestInit, tempoLimiteMs = TEMPO_LIMITE_MS) {
  const limite = AbortSignal.timeout(tempoLimiteMs);
  const signal = init?.signal ? AbortSignal.any([init.signal, limite]) : limite;
  const resposta = await buscarComSessao(`${API_URL}${caminho}`, { ...init, signal }).catch((erro: unknown) => {
    if (erro instanceof ErroApi) throw erro;
    throw new ErroApi(limite.aborted ? MENSAGEM_TEMPO_ESGOTADO : 'Não foi possível falar com o servidor.', 0);
  });

  if (!resposta.ok) {
    // 401 fora do login = a sessão guardada não vale mais (venceu, saiu ou o backend reiniciou).
    if (resposta.status === 401 && caminho !== '/api/auth/login') {
      encerrarSessaoLocal();
      if (caminho !== '/api/auth/me') window.dispatchEvent(new Event('wxn:session-expired'));
    }
    throw new ErroApi(await detalheDoProblema(resposta), resposta.status);
  }

  return resposta;
}

export async function sessaoAtual(): Promise<Atendente> {
  if (!sessao) throw new ErroApi('Faça login como atendente para continuar.', 401);
  const resposta = await requisitar('/api/auth/me', undefined, TEMPO_PARA_ACORDAR_MS);
  return resposta.json();
}

export async function entrar(email: string, senha: string): Promise<Atendente> {
  const resposta = await requisitar('/api/auth/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email, senha }),
  }, TEMPO_PARA_ACORDAR_MS);
  tokenCsrf = null;
  return resposta.json();
}

export async function sair(): Promise<void> {
  try {
    await requisitar('/api/auth/logout', { method: 'POST' });
  } finally {
    encerrarSessaoLocal();
  }
}

export async function listarAtendimentosAtivos(atendenteId: string, signal?: AbortSignal): Promise<EmAtendimento[]> {
  if (DEMO_ATIVO) {
    signal?.throwIfAborted();
    return listarDemoAtendimentosAtivos(atendenteId);
  }
  const resposta = await requisitar('/api/atendimentos/ativos', { signal });
  const dados: Array<Omit<EmAtendimento, 'assumidaEm'> & { assumidaEm: string | null }> = await resposta.json();
  return dados.map((item) => ({ ...item, assumidaEm: item.assumidaEm ? Date.parse(item.assumidaEm) : null }));
}

export async function getHealth(signal?: AbortSignal): Promise<HealthResponse> {
  if (DEMO_ATIVO) {
    signal?.throwIfAborted();
    return { status: 'UP' };
  }
  const resposta = await requisitar('/api/health', { signal });
  return resposta.json();
}

export async function listarFila(signal?: AbortSignal): Promise<ConversaNaFila[]> {
  if (DEMO_ATIVO) {
    signal?.throwIfAborted();
    return listarDemoFila();
  }
  const resposta = await requisitar('/api/fila', { signal });
  return resposta.json();
}

export async function abrirConversa(conversaId: string, signal?: AbortSignal): Promise<DetalheConversaFila> {
  if (DEMO_ATIVO) {
    signal?.throwIfAborted();
    const conversa = abrirDemoConversa(conversaId);
    if (!conversa) throw new ErroApi('Esta conversa não está mais na fila.', 404);
    return conversa;
  }
  const resposta = await requisitar(`/api/fila/${conversaId}`, { signal });
  return resposta.json();
}

export async function assumirConversa(conversaId: string, atendenteId: string) {
  if (DEMO_ATIVO) {
    const resultado = assumirDemoConversa(conversaId, atendenteId);
    if (resultado === 'conversa-ausente') throw new ErroApi('Esta conversa não está mais na fila.', 409);
    if (resultado === 'atendente-ausente') throw new ErroApi('Atendente não encontrado.', 404);
    if (resultado === 'atendente-indisponivel') throw new ErroApi('Atendente indisponível.', 409);
    return;
  }
  await requisitar(`/api/fila/${conversaId}/assumir`, {
    method: 'POST',
  });
}

export async function encerrarConversa(conversaId: string, resumoEncerramento?: string) {
  if (DEMO_ATIVO) {
    if (!encerrarDemoConversa(conversaId, resumoEncerramento)) throw new ErroApi('Conversa não encontrada em atendimento.', 404);
    return;
  }
  await requisitar(`/api/conversas/${conversaId}/encerrar`, {
    method: 'POST',
    ...(resumoEncerramento ? {
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ resumoEncerramento }),
    } : {}),
  });
}

export async function listarHistorico(filtros: FiltrosHistorico, signal?: AbortSignal): Promise<PaginaHistorico> {
  const pagina = filtros.pagina ?? 0;
  const tamanho = filtros.tamanho ?? 20;
  if (DEMO_ATIVO) {
    signal?.throwIfAborted();
    const normalizar = (valor: string) => valor.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();
    const busca = normalizar(filtros.busca?.trim() ?? '');
    const formatoData = new Intl.DateTimeFormat('en-CA', {
      timeZone: 'America/Sao_Paulo', year: 'numeric', month: '2-digit', day: '2-digit',
    });
    const dataLocal = (instante: string) => {
      const partes = Object.fromEntries(formatoData.formatToParts(new Date(instante)).map(({ type, value }) => [type, value]));
      return `${partes.year}-${partes.month}-${partes.day}`;
    };
    const itens = listarDemoHistorico().filter((item) => {
      const mensagens = detalharDemoHistorico(item.conversaId)?.mensagens.map((mensagem) => mensagem.conteudo).join(' ') ?? '';
      const texto = normalizar(`${item.clienteNome} ${item.clienteTelefone} ${item.clienteTelefone.replace(/\D/g, '')} ${item.motivo} ${item.resumoEncerramento ?? ''} ${mensagens}`);
      const data = dataLocal(item.encerradaEm);
      return (!busca || texto.includes(busca)) &&
        (!filtros.dataInicial || data >= filtros.dataInicial) &&
        (!filtros.dataFinal || data <= filtros.dataFinal) &&
        (!filtros.atendenteId || item.atendenteId === filtros.atendenteId) &&
        (!filtros.origem || item.origem === filtros.origem);
    });
    return { itens: itens.slice(pagina * tamanho, (pagina + 1) * tamanho), total: itens.length, pagina, tamanho };
  }
  const parametros = new URLSearchParams();
  for (const chave of ['busca', 'dataInicial', 'dataFinal', 'atendenteId', 'origem'] as const) {
    const valor = filtros[chave];
    if (valor) parametros.set(chave, valor);
  }
  parametros.set('pagina', String(pagina));
  parametros.set('tamanho', String(tamanho));
  const resposta = await requisitar(`/api/historico?${parametros}`, { signal });
  return resposta.json();
}

export async function detalharHistorico(conversaId: string, signal?: AbortSignal): Promise<HistoricoDetalhe> {
  if (DEMO_ATIVO) {
    signal?.throwIfAborted();
    const detalhe = detalharDemoHistorico(conversaId);
    if (!detalhe) throw new ErroApi('Conversa encerrada não encontrada.', 404);
    return detalhe;
  }
  const resposta = await requisitar(`/api/historico/${encodeURIComponent(conversaId)}`, { signal });
  return resposta.json();
}

/** Histórico completo de uma conversa em atendimento, da mais antiga para a mais nova. */
export async function listarMensagensDoAtendimento(conversaId: string, signal?: AbortSignal): Promise<MensagemResumo[]> {
  if (DEMO_ATIVO) {
    signal?.throwIfAborted();
    const mensagens = listarDemoMensagensDoAtendimento(conversaId);
    if (!mensagens) throw new ErroApi('Conversa não encontrada em atendimento.', 404);
    return mensagens;
  }
  const resposta = await requisitar(`/api/conversas/${conversaId}/atendimento/mensagens`, { signal });
  return resposta.json();
}

/** Envia ao cliente uma mensagem escrita pelo atendente (1 a 4000 caracteres). */
export async function enviarMensagemDoAtendente(conversaId: string, texto: string): Promise<RespostaDoAtendente> {
  if (DEMO_ATIVO) {
    const resultado = enviarDemoMensagem(conversaId, texto);
    if (resultado === 'conversa-ausente') throw new ErroApi('Esta conversa não está em atendimento.', 409);
    if (resultado === 'texto-invalido') throw new ErroApi('Escreva uma mensagem de 1 a 4000 caracteres.', 400);
    return {
      mensagem: resultado,
      entregue: eConversaSimuladaDemo(conversaId),
      aviso: null,
    };
  }
  const resposta = await requisitar(`/api/conversas/${conversaId}/atendimento/mensagens`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ texto }),
  });
  return resposta.json();
}

export async function listarAtendentes(signal?: AbortSignal): Promise<Atendente[]> {
  if (DEMO_ATIVO) {
    signal?.throwIfAborted();
    return listarDemoAtendentes();
  }
  const resposta = await requisitar('/api/atendentes', { signal });
  return resposta.json();
}
