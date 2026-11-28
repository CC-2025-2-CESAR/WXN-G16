import type { ReactNode } from "react";
import { useNumeroAnimado } from "../../hooks/useNumeroAnimado";
import type { ConversaNaFila } from "../../types/fila";
import { duracao } from "../formato";
import { Icon, type IconName } from "../icons";

type Props = {
  fila: ConversaNaFila[] | null;
  minhas: number;
  agora: number;
  ordenarPorEspera: boolean;
  onAguardando: () => void;
  onMaisAntiga: (conversaId: string) => void;
  onOrdenarPorEspera: () => void;
  onMinhas: () => void;
};

function Numero({ valor }: { valor: number }) {
  return <>{useNumeroAnimado(valor)}</>;
}

type Card = {
  titulo: string;
  valor: ReactNode;
  nota: ReactNode;
  dica: string;
  icone: IconName;
  acao: () => void;
  desligado?: boolean;
  pressionado?: boolean;
};

/**
 * Os quatro números do topo da fila. Cada um leva a algum lugar: a fila, a conversa que espera há mais tempo, a fila
 * ordenada por espera e as suas conversas em atendimento.
 */
export function Metrics({ fila, minhas, agora, ordenarPorEspera, onAguardando, onMaisAntiga, onOrdenarPorEspera, onMinhas }: Props) {
  const itens = fila ?? [];
  const esperas = itens.map((c) => agora - Date.parse(c.abertoEm));
  const maisAntiga = itens.length
    ? itens.reduce((a, b) => (Date.parse(b.abertoEm) < Date.parse(a.abertoEm) ? b : a))
    : undefined;
  const media = esperas.length ? duracao(esperas.reduce((soma, e) => soma + e, 0) / esperas.length) : "—";
  const porUrgencia = {
    ALTA: itens.filter((c) => c.urgencia === "ALTA").length,
    MEDIA: itens.filter((c) => c.urgencia === "MEDIA").length,
    BAIXA: itens.filter((c) => c.urgencia === "BAIXA").length,
  };

  const cards: Card[] = [
    {
      titulo: "Aguardando agora",
      valor: fila ? <Numero valor={itens.length} /> : "—",
      nota: itens.length ? (
        <span className="metric-urgencias">
          <i className="u-alta" />{porUrgencia.ALTA} alta
          <i className="u-media" />{porUrgencia.MEDIA} média
          <i className="u-baixa" />{porUrgencia.BAIXA} baixa
        </span>
      ) : "ninguém na fila",
      dica: "Ver as conversas aguardando",
      icone: "inbox",
      acao: onAguardando,
    },
    {
      titulo: "Maior espera",
      valor: maisAntiga ? duracao(agora - Date.parse(maisAntiga.abertoEm)) : "—",
      nota: maisAntiga ? <>Abrir <strong>{maisAntiga.clienteNome.split(" ")[0]}</strong></> : "nenhuma conversa esperando",
      dica: maisAntiga ? `Abrir a conversa de ${maisAntiga.clienteNome}, que espera há mais tempo` : "Nenhuma conversa esperando",
      icone: "clock",
      acao: () => maisAntiga && onMaisAntiga(maisAntiga.conversaId),
      desligado: !maisAntiga,
    },
    {
      titulo: "Espera média",
      valor: media,
      nota: ordenarPorEspera ? <><Icon name="check" /> fila ordenada por espera</> : "ordenar a fila por espera",
      dica: ordenarPorEspera ? "Voltar a ordenar por urgência" : "Ordenar a fila pelo tempo de espera",
      icone: "sort",
      acao: onOrdenarPorEspera,
      desligado: !itens.length,
      pressionado: ordenarPorEspera,
    },
    {
      titulo: "Em atendimento por você",
      valor: <Numero valor={minhas} />,
      nota: minhas ? "continuar as conversas" : "nenhuma conversa com você",
      dica: "Ver as suas conversas em atendimento",
      icone: "users",
      acao: onMinhas,
    },
  ];

  return (
    <section className="metrics" aria-label="Indicadores da fila">
      {cards.map((c, i) => (
        <button
          type="button"
          className={`metric metric-botao ${c.pressionado ? "pressionado" : ""}`}
          key={c.titulo}
          onClick={c.acao}
          disabled={c.desligado}
          title={c.dica}
          aria-label={`${c.titulo}: ${c.dica}`}
          aria-pressed={c.pressionado}
          style={{ ["--i" as string]: i }}
        >
          <div className="metric-top">
            <span>{c.titulo}</span>
            <span className="metric-icon">
              <Icon name={c.icone} />
            </span>
          </div>
          <div className="metric-value">{c.valor}</div>
          <div className="metric-bottom">
            <span>{c.nota}</span>
            <span className="metric-seta" aria-hidden="true">
              <Icon name="arrow-up-right" />
            </span>
          </div>
        </button>
      ))}
    </section>
  );
}
