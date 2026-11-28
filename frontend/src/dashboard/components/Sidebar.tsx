import type { BackendStatus } from "../../hooks/useBackendHealth";
import type { Atendente } from "../../types/fila";
import { iniciais } from "../formato";
import { Icon } from "../icons";
import type { Pagina } from "./AbasDaFila";
import { MenuDoWorkspace } from "./MenuDoWorkspace";

type Props = {
  aguardando: number | undefined;
  emAtendimento: number;
  pagina: Pagina;
  atendente: Atendente;
  backend: BackendStatus;
  demo: boolean;
  onIr: (pagina: Pagina) => void;
  onAtalhos: () => void;
  onSettings: () => void;
  onLogout: () => void;
};

/** O menu lateral, enxuto: a marca, o menu da central, a fila (que reúne aguardando, em atendimento e histórico) e a conta. */
export function Sidebar({
  aguardando,
  emAtendimento,
  pagina,
  atendente,
  backend,
  demo,
  onIr,
  onAtalhos,
  onSettings,
  onLogout,
}: Props) {
  return (
    <aside className="sidebar" aria-label="Navegação principal">
      <a
        href="#/"
        className="brand"
        aria-label="WXN Tecnologia, voltar à fila"
        onClick={(e) => {
          e.preventDefault();
          onIr("fila");
        }}
      >
        <img className="brand-logo" src="/marca/wxn-branca.png" alt="WXN Tecnologia" width="597" height="279" />
      </a>
      <MenuDoWorkspace
        pagina={pagina}
        aguardando={aguardando}
        emAtendimento={emAtendimento}
        backend={backend}
        demo={demo}
        onIr={onIr}
        onAtalhos={onAtalhos}
        onConta={onSettings}
        onSair={onLogout}
      />
      <nav className="sidebar-nav">
        <button
          title="Fila de conversas"
          className="nav-item active"
          aria-current="page"
          onClick={() => onIr("fila")}
        >
          <Icon name="inbox" />
          <span>Fila de conversas</span>
          <b>{aguardando ?? "—"}</b>
        </button>
      </nav>
      <div className="sidebar-bottom">
        <div className="lily-status">
          <span className="lily-pulso" aria-hidden="true" />
          <div>
            <strong>Lily atendendo</strong>
            <small>Telegram e WhatsApp, 24 horas</small>
          </div>
        </div>
        <button
          className="sidebar-profile"
          onClick={onSettings}
          aria-label={`Conta de ${atendente.nome}`}
        >
          <span className="avatar profile-avatar">
            {iniciais(atendente.nome)}
          </span>
          <span>
            {atendente.nome}
            <small>
              {atendente.disponivel ? "Disponível" : "Indisponível"}
            </small>
          </span>
          <Icon name="chevron-right" />
        </button>
      </div>
    </aside>
  );
}
