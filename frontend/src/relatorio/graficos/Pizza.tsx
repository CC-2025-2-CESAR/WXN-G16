import { useState } from 'react';
import { curto, percentualCurto, valor } from '../formatos';
import { cortar } from '../medidas';
import { fatias, type DadosDoGrafico } from '../tipos';

const LADO = 220;
const RAIO = 104;
const FURO = 64;

/** O pedaço da rosca entre dois ângulos (em radianos, a partir do meio-dia, no sentido do relógio). */
function pedaco(de: number, ate: number): string {
  const ponto = (raio: number, angulo: number) =>
    `${LADO / 2 + raio * Math.sin(angulo)},${LADO / 2 - raio * Math.cos(angulo)}`;
  const grande = ate - de > Math.PI ? 1 : 0;
  return [
    `M${ponto(RAIO, de)}`,
    `A${RAIO},${RAIO} 0 ${grande} 1 ${ponto(RAIO, ate)}`,
    `L${ponto(FURO, ate)}`,
    `A${FURO},${FURO} 0 ${grande} 0 ${ponto(FURO, de)}`,
    'Z',
  ].join(' ');
}

/**
 * Quanto cada parte é do total: uma rosca com o total no meio e, ao lado, cada parte com a porcentagem e o valor escritos
 * (ninguém precisa comparar fatias no olho). No máximo 6 fatias; o que passa disso vira "Outros", e a tabela tem todos.
 */
export function GraficoDePizza({ series, unidade }: DadosDoGrafico) {
  const [ativa, setAtiva] = useState<number | null>(null);
  const lista = fatias(series[0].pontos);
  const total = lista.reduce((soma, fatia) => soma + fatia.valor, 0);
  const porcentagem = unidade === 'PERCENTUAL';
  const parte = (numero: number) => percentualCurto((numero / total) * 100);
  let inicio = 0;
  const angulos = lista.map((fatia) => {
    const de = inicio;
    inicio += (fatia.valor / total) * 2 * Math.PI;
    return [de, inicio] as const;
  });
  const destaque = ativa === null ? null : lista[ativa];
  return (
    <div className="pizza" onMouseLeave={() => setAtiva(null)}>
      <svg className="pizza-rosca" viewBox={`0 0 ${LADO} ${LADO}`} role="img"
        aria-label={`Pizza: ${lista.map((fatia) => `${fatia.nome} ${parte(fatia.valor)}`).join(', ')}`}>
        {lista.length === 1 ? (
          <circle cx={LADO / 2} cy={LADO / 2} r={(RAIO + FURO) / 2} fill="none" stroke={lista[0].cor} strokeWidth={RAIO - FURO} />
        ) : (
          lista.map((fatia, i) => (
            <path
              key={fatia.nome}
              d={pedaco(angulos[i][0], angulos[i][1])}
              fill={fatia.cor}
              className={`pizza-fatia ${ativa !== null && ativa !== i ? 'apagada' : ''}`}
              onMouseEnter={() => setAtiva(i)}
              onClick={() => setAtiva(i)}
            />
          ))
        )}
        <text className="pizza-centro-rotulo" x={LADO / 2} y={LADO / 2 - 10} textAnchor="middle">
          {destaque ? cortar(destaque.nome, FURO * 2 - 22, 13) : 'Total'}
        </text>
        <text className="pizza-centro-valor" x={LADO / 2} y={LADO / 2 + 18} textAnchor="middle">
          {destaque ? parte(destaque.valor) : porcentagem ? '100%' : curto(total, unidade)}
        </text>
      </svg>
      <ul className="pizza-legenda">
        {lista.map((fatia, i) => (
          <li
            key={fatia.nome}
            className={ativa === i ? 'ativa' : undefined}
            tabIndex={0}
            onMouseEnter={() => setAtiva(i)}
            onFocus={() => setAtiva(i)}
            onBlur={() => setAtiva(null)}
          >
            <i style={{ background: fatia.cor }} aria-hidden="true" />
            <span className="pizza-nome">{fatia.nome}</span>
            <b>{parte(fatia.valor)}</b>
            {!porcentagem && <span className="pizza-valor">{valor(fatia.valor, unidade)}</span>}
          </li>
        ))}
      </ul>
    </div>
  );
}
