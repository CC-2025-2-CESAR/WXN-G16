import { useEffect, useRef, useState } from "react";
import type {
  ConversaNaFila,
  EmAtendimento,
  NivelUrgencia,
  OrigemConversa,
} from "../../types/fila";
import { SeloDeOrigem } from "../../components/SeloDeOrigem";
import { esperaDesde, formatarTelefone, hora, iniciais } from "../formato";
import { Icon, type IconName } from "../icons";

export type Aba = "fila" | "atendimento";
type Props = {
  fila: ConversaNaFila[] | null;
  atendimento: EmAtendimento[];
  aba: Aba;
  selectedId: string | null;
  onSelect: (id: string) => void;
  erro: string | null;
  carregando: boolean;
  agora: number;
  onRefresh: () => void;
  urgencia: NivelUrgencia | null;
  onUrgencia: (urgencia: NivelUrgencia | null) => void;
  ordenarPorEspera: boolean;
  onOrdenarPorEspera: () => void;
};
type Linha = {
  id: string;
  nome: string;
  telefone: string;
  origem: OrigemConversa;
  motivo: string;
  status: "waiting" | "active";
  urgencia: NivelUrgencia | null;
  rotulo: string;
  tempo: string;
  atendente: string | null;
};
const PAGE_SIZE = 6;
const URGENCIAS: Array<{ valor: NivelUrgencia; rotulo: string }> = [
  { valor: "ALTA", rotulo: "Alta" },
  { valor: "MEDIA", rotulo: "Média" },
  { valor: "BAIXA", rotulo: "Baixa" },
];
const ROTULO_DA_URGENCIA: Record<NivelUrgencia, string> = {
  ALTA: "Urgência alta",
  MEDIA: "Urgência média",
  BAIXA: "Urgência baixa",
};
const normalize = (value: string) =>
  value.normalize("NFD").replace(/\p{M}/gu, "").toLowerCase();
function estadoVazio(
  aba: Aba,
  fila: ConversaNaFila[] | null,
  erro: string | null,
  total: number,
  search: string,
  urgencia: NivelUrgencia | null,
): { icon: IconName; title: string; text: string } | null {
  if (aba === "fila" && fila === null)
    return erro
      ? null
      : {
          icon: "refresh",
          title: "Carregando a fila…",
          text: "Buscando as conversas no servidor.",
        };
  if (total) return null;
  if (search)
    return {
      icon: "search",
      title: "Nenhuma conversa encontrada",
      text: "Tente outro nome, telefone ou motivo.",
    };
  if (aba === "fila" && urgencia)
    return {
      icon: "inbox",
      title: `Nenhuma conversa de ${ROTULO_DA_URGENCIA[urgencia].toLowerCase()}`,
      text: "Escolha outra urgência ou veja todas.",
    };
  if (aba === "fila")
    return {
      icon: "inbox",
      title: "Nenhuma conversa aguardando atendimento",
      text: "Quando a Lily encaminhar um cliente, ele aparece aqui.",
    };
  return {
    icon: "users",
    title: "Nenhuma conversa em atendimento",
    text: "As conversas que você assumir aparecerão aqui para continuar de onde parou.",
  };
}
export function ConversationTable({
  fila,
  atendimento,
  aba,
  selectedId,
  onSelect,
  erro,
  carregando,
  agora,
  onRefresh,
  urgencia,
  onUrgencia,
  ordenarPorEspera,
  onOrdenarPorEspera,
}: Props) {
  const [search, setSearch] = useState("");
  const [page, setPage] = useState(1);
  const searchRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    const shortcut = (e: KeyboardEvent) => {
      if (
        e.key === "/" &&
        !(
          e.target instanceof HTMLInputElement ||
          e.target instanceof HTMLTextAreaElement ||
          e.target instanceof HTMLSelectElement
        )
      ) {
        e.preventDefault();
        searchRef.current?.focus();
      }
    };
    window.addEventListener("keydown", shortcut);
    return () => window.removeEventListener("keydown", shortcut);
  }, []);

  const bate = (c: {
    clienteNome: string;
    clienteTelefone: string;
    motivo: string;
  }) =>
    normalize(
      `${c.clienteNome} ${c.clienteTelefone} ${formatarTelefone(c.clienteTelefone)} ${c.motivo}`,
    ).includes(normalize(search));
  const naBusca = (fila ?? []).filter(bate);
  const contagem = (valor: NivelUrgencia) => naBusca.filter((c) => c.urgencia === valor).length;
  const aguardando = naBusca
    .filter((c) => !urgencia || c.urgencia === urgencia)
    .sort((a, b) => (ordenarPorEspera ? Date.parse(a.abertoEm) - Date.parse(b.abertoEm) : 0));
  const ativas = atendimento.filter((a) => bate(a.detalhe));
  const linhas: Linha[] =
    aba === "fila"
      ? aguardando.map((c) => ({
          id: c.conversaId,
          nome: c.clienteNome,
          telefone: c.clienteTelefone,
          origem: c.origem,
          motivo: c.motivo,
          status: "waiting",
          urgencia: c.urgencia,
          rotulo: `${c.posicao}º na fila`,
          tempo: `Aguardando há ${esperaDesde(c.abertoEm, agora)}`,
          atendente: null,
        }))
      : ativas.map((a) => ({
          id: a.detalhe.conversaId,
          nome: a.detalhe.clienteNome,
          telefone: a.detalhe.clienteTelefone,
          origem: a.detalhe.origem,
          motivo: a.detalhe.motivo,
          status: "active",
          urgencia: null,
          rotulo: "Em atendimento",
          tempo: a.assumidaEm ? `Assumida às ${hora(a.assumidaEm)}` : "Em atendimento",
          atendente: a.atendente.nome,
        }));
  const maxPages = Math.max(1, Math.ceil(linhas.length / PAGE_SIZE));
  const currentPage = Math.min(page, maxPages);
  const visible = linhas.slice(
    (currentPage - 1) * PAGE_SIZE,
    currentPage * PAGE_SIZE,
  );
  const vazio = estadoVazio(aba, fila, erro, linhas.length, search, urgencia);

  return (
    <section className="queue-panel" aria-label={aba === "fila" ? "Conversas aguardando" : "Suas conversas em atendimento"}>
      <div className="queue-toolbar">
        <label className="search-field">
          <Icon name="search" />
          <input
            ref={searchRef}
            type="search"
            value={search}
            onChange={(e) => {
              setSearch(e.target.value);
              setPage(1);
            }}
            placeholder="Buscar nome, telefone ou motivo..."
            aria-label="Buscar conversas"
          />
          <kbd>/</kbd>
        </label>
        {aba === "fila" && (
          <div className="filtro-urgencia" role="group" aria-label="Filtrar por urgência">
            <button
              type="button"
              className={`chip ${urgencia === null ? "ativo" : ""}`}
              aria-pressed={urgencia === null}
              onClick={() => { onUrgencia(null); setPage(1); }}
            >
              Todas <span>{naBusca.length}</span>
            </button>
            {URGENCIAS.map((u) => (
              <button
                key={u.valor}
                type="button"
                className={`chip chip-${u.valor.toLowerCase()} ${urgencia === u.valor ? "ativo" : ""}`}
                aria-pressed={urgencia === u.valor}
                onClick={() => { onUrgencia(urgencia === u.valor ? null : u.valor); setPage(1); }}
                title={`Mostrar só as conversas de urgência ${u.rotulo.toLowerCase()}`}
              >
                <i aria-hidden="true" />
                {u.rotulo} <span>{contagem(u.valor)}</span>
              </button>
            ))}
          </div>
        )}
        <button
          className="icon-button atualizar"
          onClick={onRefresh}
          disabled={carregando}
          aria-label={aba === "fila" ? "Atualizar a fila" : "Atualizar as conversas"}
          title="Atualizar"
        >
          <Icon name="refresh" />
        </button>
      </div>
      <p className="queue-ordem">
        {aba === "fila" ? (
          ordenarPorEspera ? (
            <>
              Ordenada por tempo de espera: quem espera há mais tempo aparece primeiro.
              <button type="button" className="text-button" onClick={onOrdenarPorEspera}>Voltar à ordem por urgência</button>
            </>
          ) : (
            "Mais urgentes primeiro; entre iguais, quem pediu antes aparece primeiro."
          )
        ) : (
          "Continue as conversas assumidas por você, mesmo depois de atualizar a página."
        )}
      </p>
      {erro && (
        <div className="error-banner" role="alert">
          <span>
            {erro}
            {fila && " Exibindo a última atualização."}
          </span>
          <button
            className="text-button"
            onClick={onRefresh}
            disabled={carregando}
          >
            Tentar novamente
          </button>
        </div>
      )}
      <div className="table-scroll">
        <table>
          <thead>
            <tr>
              <th>CLIENTE</th>
              <th>STATUS</th>
              <th>MOTIVO</th>
              <th>ATENDENTE</th>
              <th>
                <span className="sr-only">Abrir conversa</span>
              </th>
            </tr>
          </thead>
          <tbody key={`${aba}-${urgencia}-${ordenarPorEspera}-${currentPage}`}>
            {visible.map((c, i) => (
              <tr
                key={c.id}
                className={`linha-animada ${selectedId === c.id ? "selected" : ""}`}
                style={{ ["--i" as string]: i }}
                onClick={() => onSelect(c.id)}
              >
                <td>
                  <div className="client-cell">
                    <span className="avatar">{iniciais(c.nome)}</span>
                    <div className="client-info">
                      <strong>{c.nome}</strong>
                      <small>{formatarTelefone(c.telefone)}</small>
                      <SeloDeOrigem origem={c.origem} />
                    </div>
                  </div>
                </td>
                <td>
                  <div className="status-cell">
                    <span className={`badge ${c.status}`}>{c.rotulo}</span>
                    {c.urgencia && (
                      <span className={`urgencia urgencia-${c.urgencia.toLowerCase()}`}>
                        {ROTULO_DA_URGENCIA[c.urgencia]}
                      </span>
                    )}
                  </div>
                </td>
                <td>
                  <span className="message-preview" title={c.motivo}>
                    {c.motivo}
                  </span>
                  <span className="message-time">{c.tempo}</span>
                </td>
                <td className="agent-cell">
                  {c.atendente && <span className="agent-dot" />}
                  {c.atendente ?? "Não atribuído"}
                </td>
                <td>
                  <button
                    className="row-open"
                    aria-label={`Abrir conversa de ${c.nome}`}
                    onClick={(e) => {
                      e.stopPropagation();
                      onSelect(c.id);
                    }}
                  >
                    <Icon name="chevron-right" />
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {vazio && (
        <div className="empty-state">
          <Icon name={vazio.icon} />
          <h3>{vazio.title}</h3>
          <p>{vazio.text}</p>
          {search && (
            <button className="button secondary" onClick={() => setSearch("")}>
              Limpar busca
            </button>
          )}
          {!search && aba === "fila" && urgencia && (
            <button className="button secondary" onClick={() => onUrgencia(null)}>
              Ver todas
            </button>
          )}
        </div>
      )}
      <footer className="table-footer">
        <span>
          {linhas.length
            ? `Mostrando ${(currentPage - 1) * PAGE_SIZE + 1}–${Math.min(currentPage * PAGE_SIZE, linhas.length)} de ${linhas.length} conversas`
            : "Nenhuma conversa"}
        </span>
        <div className="pagination">
          <button
            className="icon-button"
            disabled={currentPage === 1}
            onClick={() => setPage(currentPage - 1)}
            aria-label="Página anterior"
          >
            <Icon name="chevron-left" />
          </button>
          <span id="page-number">{currentPage}</span>
          <button
            className="icon-button"
            disabled={currentPage >= maxPages}
            onClick={() => setPage(currentPage + 1)}
            aria-label="Próxima página"
          >
            <Icon name="chevron-right" />
          </button>
        </div>
      </footer>
    </section>
  );
}
