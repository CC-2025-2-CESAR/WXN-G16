import { useState } from 'react';
import { curto, mesPorExtenso, valor, type Unidade } from './formatos';

export type Ponto = { mes: string; rotulo: string; valor: number };
export type Serie = { nome: string; pontos: Ponto[] };

type Props = { series: Serie[]; unidade: Unidade; meta: number | null };

const LARGURA = 720;
const ALTURA = 300;
const ESQUERDA = 64;
const DIREITA = 16;
const TOPO = 18;
const BASE = 34;

/** Um teto redondo para o eixo, como o do gráfico em PNG: divide bem em 4 linhas de grade. */
function teto(maximo: number) {
  const alcance = Math.max(maximo, 1e-9) * 1.08;
  const potencia = 10 ** Math.floor(Math.log10(alcance));
  for (const passo of [1, 1.2, 1.6, 2, 2.4, 3, 4, 5, 6, 8, 10]) {
    if (passo * potencia >= alcance) return passo * potencia;
  }
  return 10 * potencia;
}

/** O eixo de porcentagem vai até 100%, em 4 passos que caibam o menor valor (disponibilidade fica entre 98 e 100). */
function eixoPercentual(menor: number): [number, number] {
  for (const passo of [0.25, 0.5, 1, 2.5, 5, 10, 25]) {
    if (100 - 4 * passo <= menor - 0.2) return [100 - 4 * passo, 100];
  }
  return [0, 100];
}

/**
 * O gráfico de barras do painel: passe o mouse (ou o dedo, ou o Tab) num mês para ver os valores. Uma segunda série
 * comparável (abertos x resolvidos) aparece lado a lado; uma bem menor (falhas, rejeições) aparece só no balão.
 */
export function GraficoInterativo({ series, unidade, meta }: Props) {
  const [ativo, setAtivo] = useState<number | null>(null);
  const principal = series[0];
  if (!principal?.pontos.length) return null;
  const segunda = series[1];
  const maximoPrincipal = Math.max(...principal.pontos.map((p) => p.valor));
  const lado = !!segunda && Math.max(...segunda.pontos.map((p) => p.valor)) >= 0.2 * maximoPrincipal;

  let minimo = 0;
  let maximo = Math.max(maximoPrincipal, lado ? Math.max(...segunda.pontos.map((p) => p.valor)) : 0, meta ?? 0);
  if (unidade === 'PERCENTUAL' && maximo <= 100) {
    [minimo, maximo] = eixoPercentual(Math.min(...principal.pontos.map((p) => p.valor), meta ?? 100));
  } else {
    maximo = teto(maximo);
  }
  const alturaUtil = ALTURA - TOPO - BASE;
  const y = (v: number) => TOPO + alturaUtil * (1 - (v - minimo) / (maximo - minimo));
  const quantidade = principal.pontos.length;
  const faixa = (LARGURA - ESQUERDA - DIREITA) / quantidade;
  const largura = Math.min(lado ? 26 : 46, faixa * (lado ? 0.34 : 0.56));
  const grade = [0, 1, 2, 3, 4].map((i) => minimo + ((maximo - minimo) * i) / 4);

  return (
    <div className="grafico" onMouseLeave={() => setAtivo(null)}>
      <svg viewBox={`0 0 ${LARGURA} ${ALTURA}`} role="img" aria-label={`Gráfico de ${principal.nome}`}>
        {grade.map((v) => (
          <g key={v} className="grafico-grade">
            <line x1={ESQUERDA} x2={LARGURA - DIREITA} y1={y(v)} y2={y(v)} />
            <text x={ESQUERDA - 10} y={y(v) + 4} textAnchor="end">{curto(v, unidade)}</text>
          </g>
        ))}
        {principal.pontos.map((ponto, i) => {
          const centro = ESQUERDA + faixa * i + faixa / 2;
          const ultimo = i === quantidade - 1;
          const barras = lado
            ? [
                { v: ponto.valor, x: centro - largura - 2, classe: 'barra-1' },
                { v: segunda.pontos[i]?.valor ?? 0, x: centro + 2, classe: 'barra-2' },
              ]
            : [{ v: ponto.valor, x: centro - largura / 2, classe: 'barra-1' }];
          return (
            <g
              key={ponto.mes}
              className={`grafico-mes ${ultimo ? 'ultimo' : ''} ${ativo === i ? 'ativo' : ''}`}
              tabIndex={0}
              role="button"
              aria-label={`${mesPorExtenso(ponto.mes)}: ${valor(ponto.valor, unidade)}`}
              onMouseEnter={() => setAtivo(i)}
              onFocus={() => setAtivo(i)}
              onClick={() => setAtivo(i)}
              style={{ ['--i' as string]: i }}
            >
              <rect className="grafico-alvo" x={centro - faixa / 2} y={TOPO} width={faixa} height={alturaUtil} />
              {barras.map((barra) => {
                const topo = y(Math.max(barra.v, minimo));
                return (
                  <rect
                    key={barra.classe}
                    className={`grafico-barra ${barra.classe}`}
                    x={barra.x}
                    y={topo}
                    width={largura}
                    height={Math.max(2, ALTURA - BASE - topo)}
                    rx={6}
                  />
                );
              })}
              <text className="grafico-rotulo" x={centro} y={ALTURA - 12} textAnchor="middle">{ponto.rotulo}</text>
            </g>
          );
        })}
        {meta !== null && (
          <g className="grafico-meta">
            <line x1={ESQUERDA} x2={LARGURA - DIREITA} y1={y(meta)} y2={y(meta)} />
            <text x={LARGURA - DIREITA} y={y(meta) - 6} textAnchor="end">Meta {valor(meta, unidade)}</text>
          </g>
        )}
      </svg>
      {ativo !== null && (
        <div
          className="grafico-balao"
          style={{ left: `${((ESQUERDA + faixa * ativo + faixa / 2) / LARGURA) * 100}%` }}
          role="status"
        >
          <strong>{mesPorExtenso(principal.pontos[ativo].mes)}</strong>
          {series.map((serie) => (
            <span key={serie.nome}>
              {serie.nome}: <b>{valor(serie.pontos[ativo]?.valor ?? 0, unidade)}</b>
            </span>
          ))}
        </div>
      )}
      {lado && (
        <div className="grafico-legenda">
          <span><i className="barra-1" /> {principal.nome}</span>
          <span><i className="barra-2" /> {segunda.nome}</span>
        </div>
      )}
    </div>
  );
}
