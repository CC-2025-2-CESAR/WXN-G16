import { useCallback, useEffect, useRef, useState } from "react";
import { StatusBadge } from "../components/StatusBadge";
import { useAtendimentos } from "../hooks/useAtendimentos";
import { useBackendHealth } from "../hooks/useBackendHealth";
import { useFila } from "../hooks/useFila";
import {
  DEMO_ATIVO,
  ErroApi,
  assumirConversa,
  encerrarConversa,
  mensagemDoErro,
} from "../services/api";
import type { Atendente, DetalheConversaFila, NivelUrgencia } from "../types/fila";
import { Icon } from "./icons";
import { esperaDesde, horaExata, iniciais, plural } from "./formato";
import { Sidebar } from "./components/Sidebar";
import { Metrics } from "./components/Metrics";
import { ConversationTable } from "./components/ConversationTable";
import { ConversationDetail } from "./components/ConversationDetail";
import { Modal } from "./components/Modal";
import { ActiveConversation } from "./components/ActiveConversation";
import { HistoryPage } from "./components/HistoryPage";
import { AbasDaFila, type Pagina } from "./components/AbasDaFila";

type ModalType = "settings" | "notifications" | "resolve" | "atalhos" | null;

type Props = { atendente: Atendente; onLogout: () => void; onReady?: () => void };

const HASH_DA_PAGINA: Record<Pagina, string> = { fila: "#/", atendimento: "#/atendimento", historico: "#/historico" };
const SUBTITULO: Record<Pagina, string> = {
  fila: "Quem pediu um atendente, com os casos mais urgentes primeiro.",
  atendimento: "As conversas que você assumiu, para continuar de onde parou.",
  historico: "Tudo o que já foi atendido, fácil de encontrar.",
};
const ATALHOS: Array<[string, string]> = [
  ["1", "Ir para Aguardando"],
  ["2", "Ir para Em atendimento"],
  ["3", "Ir para o Histórico"],
  ["/", "Buscar na lista"],
  ["Esc", "Fechar o painel ou o menu"],
  ["Enter", "Enviar a resposta ao cliente"],
  ["Shift + Enter", "Quebrar a linha da resposta"],
  ["?", "Mostrar estes atalhos"],
];

const paginaDaRota = (): Pagina =>
  window.location.hash.startsWith("#/historico")
    ? "historico"
    : window.location.hash.startsWith("#/atendimento")
      ? "atendimento"
      : "fila";

const digitando = (alvo: EventTarget | null) =>
  alvo instanceof HTMLInputElement ||
  alvo instanceof HTMLTextAreaElement ||
  alvo instanceof HTMLSelectElement ||
  (alvo instanceof HTMLElement && alvo.isContentEditable);

export default function App({ atendente, onLogout, onReady }: Props) {
  const fila = useFila();
  const meusAtendimentos = useAtendimentos(atendente.id);
  const backend = useBackendHealth();
  const [aba, setAba] = useState<Pagina>(paginaDaRota);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [urgencia, setUrgencia] = useState<NivelUrgencia | null>(null);
  const [ordenarPorEspera, setOrdenarPorEspera] = useState(false);
  const atendimento = meusAtendimentos.itens;
  const [modal, setModal] = useState<ModalType>(null);
  const [ocupado, setOcupado] = useState(false);
  const [resumoEncerramento, setResumoEncerramento] = useState("");
  const [toast, setToast] = useState<{ text: string; erro: boolean } | null>(
    null,
  );
  const toastTimer = useRef<ReturnType<typeof setTimeout> | undefined>(
    undefined,
  );
  const painel = useRef<HTMLElement>(null);
  const abridor = useRef<HTMLElement | null>(null);
  const recarregarFila = fila.recarregar;
  const aguardando = fila.itens?.length;
  const emAtendimento = atendimento.find(
    (a) => a.detalhe.conversaId === selectedId,
  );
  const naFila = fila.itens?.find((c) => c.conversaId === selectedId);
  const aberta = emAtendimento ?? naFila;
  // A fila vem ordenada por urgência, então o primeiro item não é necessariamente o mais antigo.
  const maisAntiga = fila.itens?.length
    ? fila.itens.reduce((a, b) => (Date.parse(b.abertoEm) < Date.parse(a.abertoEm) ? b : a))
    : undefined;
  const conversaAberta = aba === "atendimento" && emAtendimento;

  useEffect(() => () => clearTimeout(toastTimer.current), []);
  useEffect(() => {
    if (!fila.carregando && !meusAtendimentos.carregandoInicial) onReady?.();
  }, [fila.carregando, meusAtendimentos.carregandoInicial, onReady]);
  useEffect(() => {
    const sincronizarRota = () => setAba(paginaDaRota());
    window.addEventListener("hashchange", sincronizarRota);
    return () => window.removeEventListener("hashchange", sincronizarRota);
  }, []);
  const notify = useCallback((text: string, erro = false) => {
    clearTimeout(toastTimer.current);
    setToast({ text, erro });
    toastTimer.current = setTimeout(() => setToast(null), erro ? 8000 : 5000);
  }, []);
  const ir = useCallback((destino: Pagina) => {
    setAba(destino);
    setSelectedId(null);
    window.location.hash = HASH_DA_PAGINA[destino];
  }, []);
  const abrir = (id: string) => {
    const ativo = document.activeElement;
    abridor.current =
      ativo instanceof HTMLElement && ativo !== document.body ? ativo : null;
    if (id === selectedId && aba === "fila") painel.current?.focus();
    else setSelectedId(id);
  };
  const fecharPainel = useCallback(() => {
    setSelectedId(null);
    if (abridor.current?.isConnected) abridor.current.focus();
  }, []);
  const conversaSaiuDaFila = useCallback(() => {
    notify("Esta conversa não está mais na fila.");
    recarregarFila();
  }, [notify, recarregarFila]);

  if (selectedId && fila.itens && !aberta) setSelectedId(null);
  useEffect(() => {
    if (selectedId && aba === "fila") painel.current?.focus();
  }, [selectedId, aba]);
  useEffect(() => {
    if (!selectedId || aba !== "fila" || modal) return;
    const aoTeclar = (e: KeyboardEvent) => {
      // No campo de resposta, Esc não pode fechar o painel e jogar fora o texto digitado.
      if (e.key === "Escape" && !digitando(e.target)) fecharPainel();
    };
    window.addEventListener("keydown", aoTeclar);
    return () => window.removeEventListener("keydown", aoTeclar);
  }, [selectedId, aba, modal, fecharPainel]);
  useEffect(() => {
    // Atalhos: 1, 2 e 3 trocam de aba; ? mostra a lista. Nunca enquanto se digita.
    const aoTeclar = (e: KeyboardEvent) => {
      if (modal || digitando(e.target) || e.ctrlKey || e.metaKey || e.altKey) return;
      const destino = ({ "1": "fila", "2": "atendimento", "3": "historico" } as const)[e.key as "1" | "2" | "3"];
      if (destino) {
        e.preventDefault();
        ir(destino);
      } else if (e.key === "?") {
        e.preventDefault();
        setModal("atalhos");
      }
    };
    window.addEventListener("keydown", aoTeclar);
    return () => window.removeEventListener("keydown", aoTeclar);
  }, [modal, ir]);
  const openSettings = () => {
    setModal("settings");
  };
  const assume = async (detalhe: DetalheConversaFila) => {
    if (!atendente || ocupado) return;
    setOcupado(true);
    try {
      await assumirConversa(detalhe.conversaId, atendente.id);
      meusAtendimentos.incluir({ detalhe, atendente, assumidaEm: Date.now() });
      setAba("atendimento");
      window.location.hash = "#/atendimento";
      notify(`Você assumiu a conversa de ${detalhe.clienteNome}.`);
    } catch (erro) {
      notify(mensagemDoErro(erro), true);
    } finally {
      setOcupado(false);
      fila.recarregar();
    }
  };
  const resolveConversation = async () => {
    if (!emAtendimento || ocupado) return;
    const { conversaId, clienteNome } = emAtendimento.detalhe;
    const retirar = () => meusAtendimentos.retirar(conversaId);
    setOcupado(true);
    try {
      await encerrarConversa(conversaId, resumoEncerramento.trim() || undefined);
      retirar();
      setSelectedId(null);
      setResumoEncerramento("");
      setModal(null);
      notify(`Atendimento de ${clienteNome} encerrado.`);
    } catch (erro) {
      if (erro instanceof ErroApi && [404, 409].includes(erro.status)) {
        retirar();
        setSelectedId(null);
        setModal(null);
      }
      notify(mensagemDoErro(erro), true);
    } finally {
      setOcupado(false);
      fila.recarregar();
    }
  };
  const abrirEncerramento = () => {
    setResumoEncerramento("");
    setModal("resolve");
  };
  const abrirMaisAntiga = (conversaId: string) => {
    if (aba !== "fila") ir("fila");
    setUrgencia(null);
    abrir(conversaId);
  };
  const alternarOrdem = () => {
    if (aba !== "fila") ir("fila");
    setOrdenarPorEspera((valor) => !valor);
  };
  const dateLabel = new Intl.DateTimeFormat("pt-BR", {
    day: "2-digit",
    month: "short",
    timeZone: "America/Sao_Paulo",
  }).format(new Date(fila.atualizadoEm));

  return (
    <>
      <div className={`app-shell ${aba === "atendimento" ? "active-chat-open" : aba === "historico" ? "history-open" : ""}`}>
        <Sidebar
          aguardando={aguardando}
          emAtendimento={atendimento.length}
          pagina={aba}
          atendente={atendente}
          backend={backend}
          demo={DEMO_ATIVO}
          onIr={ir}
          onAtalhos={() => setModal("atalhos")}
          onSettings={openSettings}
          onLogout={onLogout}
        />
        <main className="main-content">
          <header className="page-header">
            <div>
              <h1>
                Fila de conversas
                <span className="heading-dot" />
              </h1>
              <p>{SUBTITULO[aba]}</p>
            </div>
            <div className="header-actions">
              <span className="today">{dateLabel}</span>
              <button
                className="icon-button atalhos"
                onClick={() => setModal("atalhos")}
                aria-label="Ver os atalhos de teclado"
                title="Atalhos de teclado (?)"
              >
                <Icon name="keyboard" />
              </button>
              <button
                className="icon-button notifications"
                onClick={() => setModal("notifications")}
                aria-label="Ver notificações"
              >
                <Icon name="bell" />
                {aguardando ? <i /> : null}
              </button>
              <button
                className="profile-button"
                onClick={openSettings}
                aria-label={`Perfil de ${atendente.nome}`}
              >
                <span className="avatar profile-avatar header-avatar">
                  {iniciais(atendente.nome)}
                </span>
              </button>
            </div>
          </header>
          {!conversaAberta && (
            <Metrics
              fila={fila.itens}
              minhas={atendimento.length}
              agora={fila.atualizadoEm}
              ordenarPorEspera={ordenarPorEspera}
              onAguardando={() => { setUrgencia(null); ir("fila"); }}
              onMaisAntiga={abrirMaisAntiga}
              onOrdenarPorEspera={alternarOrdem}
              onMinhas={() => ir("atendimento")}
            />
          )}
          <AbasDaFila pagina={aba} aguardando={aguardando} emAtendimento={atendimento.length} onIr={ir} />
          {aba === "atendimento" && meusAtendimentos.erro && (
            <div className="error-banner" role="alert">
              <span>Não foi possível atualizar seus atendimentos: {meusAtendimentos.erro}</span>
              <button className="text-button" onClick={meusAtendimentos.recarregar}>Tentar novamente</button>
            </div>
          )}
          <div className="painel-da-aba" key={conversaAberta ? `conversa-${selectedId}` : aba}>
            {aba === "historico" ? (
              <HistoryPage atendente={atendente} />
            ) : conversaAberta ? (
              <ActiveConversation
                atendimentos={atendimento}
                selectedId={emAtendimento.detalhe.conversaId}
                agora={fila.atualizadoEm}
                ocupado={ocupado}
                onSelect={abrir}
                onBack={fecharPainel}
                onResolve={abrirEncerramento}
                onMessageSent={meusAtendimentos.adicionarMensagem}
              />
            ) : (
              <ConversationTable
                fila={fila.itens}
                atendimento={atendimento}
                aba={aba}
                selectedId={selectedId}
                onSelect={abrir}
                erro={fila.erro}
                carregando={fila.carregando}
                agora={fila.atualizadoEm}
                onRefresh={() => { fila.recarregar(); meusAtendimentos.recarregar(); }}
                urgencia={urgencia}
                onUrgencia={setUrgencia}
                ordenarPorEspera={ordenarPorEspera}
                onOrdenarPorEspera={() => setOrdenarPorEspera((valor) => !valor)}
              />
            )}
          </div>
          {!conversaAberta && aba !== "historico" && (
            <footer className="main-footer">
              <span>
                <i />
                {aba === "atendimento"
                  ? `${plural(atendimento.length, "conversa em atendimento", "conversas em atendimento")} por você`
                  : fila.itens
                    ? `Fila atualizada às ${horaExata(fila.atualizadoEm)}`
                    : fila.erro
                      ? "Fila indisponível"
                      : "Carregando a fila…"}
              </span>
              <span>
                WXN Tecnologia <b>·</b> Atualização automática a cada 15 s <b>·</b>{" "}
                <button type="button" className="link-atalhos" onClick={() => setModal("atalhos")}>
                  Tecle <kbd>?</kbd> para ver os atalhos
                </button>
              </span>
            </footer>
          )}
        </main>
        {aba === "fila" && <aside
          ref={painel}
          tabIndex={-1}
          className={`conversation-panel ${aberta ? "" : "panel-closed"}`}
          aria-label="Detalhes da conversa"
        >
          <ConversationDetail
            key={selectedId}
            conversa={naFila}
            atendimento={emAtendimento}
            atendente={atendente}
            agora={fila.atualizadoEm}
            ocupado={ocupado}
            onClose={fecharPainel}
            onAssume={assume}
            onResolve={abrirEncerramento}
            onSettings={openSettings}
            onIndisponivel={conversaSaiuDaFila}
            onMessageSent={meusAtendimentos.adicionarMensagem}
          />
        </aside>}
      </div>
      <div className="toast-region">
        <div role="status" aria-live="polite">
          {toast && !toast.erro && <div className="toast">{toast.text}</div>}
        </div>
        <div role="alert">
          {toast?.erro && <div className="toast">{toast.text}</div>}
        </div>
      </div>
      {modal === "settings" && (
        <Modal title="Minha conta" onClose={() => setModal(null)}>
          <div className="settings-profile">
            <span className="avatar profile-avatar">
              {iniciais(atendente.nome)}
            </span>
            <div>
              <strong>{atendente.nome}</strong>
              <small>{atendente.email} · {atendente.disponivel ? "Disponível" : "Indisponível"}</small>
            </div>
          </div>
          <p>Sua conta identifica as conversas assumidas e as respostas enviadas por você.</p>
          {!DEMO_ATIVO && (
            <div className="setting-row">
              <span>
                Servidor
                <small>Central de atendimento WXN</small>
              </span>
              <StatusBadge status={backend} />
            </div>
          )}
          <div className="setting-row">
            <span>
              Fila de conversas
              <small>
                {fila.itens
                  ? `Atualizada às ${horaExata(fila.atualizadoEm)}`
                  : "Ainda não carregada"}
              </small>
            </span>
            {aguardando !== undefined && (
              <span className="badge waiting">{aguardando} aguardando</span>
            )}
          </div>
          <div className="modal-actions">
            <button className="button secondary" onClick={() => { setModal(null); onLogout(); }}>
              Sair da conta
            </button>
            <button className="button" onClick={() => setModal(null)}>
              Concluir
            </button>
          </div>
        </Modal>
      )}
      {modal === "atalhos" && (
        <Modal title="Atalhos de teclado" onClose={() => setModal(null)}>
          <ul className="lista-atalhos">
            {ATALHOS.map(([tecla, acao]) => (
              <li key={tecla}><kbd>{tecla}</kbd><span>{acao}</span></li>
            ))}
          </ul>
          <div className="modal-actions">
            <button className="button" onClick={() => setModal(null)}>Entendi</button>
          </div>
        </Modal>
      )}
      {modal === "notifications" && (
        <Modal title="Central de notificações" onClose={() => setModal(null)}>
          {fila.erro && (
            <div className="notification-item">
              <strong>Não foi possível atualizar a fila</strong>
              <small>{fila.erro}</small>
            </div>
          )}
          <div className="notification-item">
            {aguardando === undefined ? (
              <strong>Fila ainda não carregada</strong>
            ) : (
              <>
                <strong>
                  {plural(
                    aguardando,
                    "conversa aguardando",
                    "conversas aguardando",
                  )}{" "}
                  atendimento
                </strong>
                <small>
                  {maisAntiga
                    ? `A mais antiga espera há ${esperaDesde(maisAntiga.abertoEm, fila.atualizadoEm)}.`
                    : "Nenhuma conversa na fila agora."}
                </small>
              </>
            )}
          </div>
          <div className="notification-item">
            <strong>
              {plural(
                atendimento.length,
                "conversa em atendimento",
                "conversas em atendimento",
              )}{" "}
              por você
            </strong>
            <small>Atendendo como {atendente.nome}.</small>
          </div>
          <div className="modal-actions">
            <button
              className="button"
              onClick={() => {
                setModal(null);
                ir("fila");
              }}
            >
              Ver fila de conversas
            </button>
          </div>
        </Modal>
      )}
      {modal === "resolve" && emAtendimento && (
        <Modal title="Encerrar atendimento?" onClose={() => setModal(null)}>
          <p>
            A conversa de {emAtendimento.detalhe.clienteNome} será encerrada e
            sairá da sua lista de atendimentos.
          </p>
          <label className="history-close-note">
            <span>Resumo do atendimento <small>Opcional</small></span>
            <textarea
              value={resumoEncerramento}
              onChange={(evento) => setResumoEncerramento(evento.target.value)}
              maxLength={1000}
              rows={3}
              placeholder="O que foi resolvido ou encaminhado?"
            />
            <small>Essa observação aparecerá no histórico. {resumoEncerramento.length}/1000</small>
          </label>
          <div className="modal-actions">
            <button
              className="button secondary"
              disabled={ocupado}
              onClick={() => setModal(null)}
            >
              Continuar atendendo
            </button>
            <button
              className="button"
              disabled={ocupado}
              onClick={resolveConversation}
            >
              Encerrar atendimento
            </button>
          </div>
        </Modal>
      )}
    </>
  );
}
