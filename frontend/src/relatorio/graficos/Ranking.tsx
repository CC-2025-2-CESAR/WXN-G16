import { percentualCurto, valor } from '../formatos';
import { COR, emOrdem, type DadosDoGrafico } from '../tipos';

/**
 * Barras deitadas, do maior para o menor, com a posição, o nome, o valor e quanto cada um é do total. No painel aparecem
 * todos (a imagem do chat mostra os 8 primeiros).
 */
export function GraficoDeRanking({ series, unidade, formamUmTotal }: DadosDoGrafico) {
  const pontos = emOrdem(series[0].pontos);
  const total = pontos.reduce((soma, ponto) => soma + ponto.valor, 0);
  const maior = Math.max(1e-9, pontos[0]?.valor ?? 0);
  const comParte = formamUmTotal && unidade !== 'PERCENTUAL' && total > 0;
  return (
    <ol className="ranking" aria-label={`Ranking: ${series[0].nome}, do maior para o menor`}>
      {pontos.map((ponto, i) => (
        <li key={ponto.mes} className="ranking-item" style={{ ['--i' as string]: i }}>
          <span className="ranking-posicao">{i + 1}º</span>
          <span className="ranking-nome">{ponto.rotulo}</span>
          <b className="ranking-valor">{valor(ponto.valor, unidade)}</b>
          {comParte && <span className="ranking-parte">{percentualCurto((ponto.valor / total) * 100)}</span>}
          <span className="ranking-trilho" aria-hidden="true">
            <span
              style={{
                width: `${Math.max(1.5, (Math.max(0, ponto.valor) / maior) * 100)}%`,
                background: i === 0 ? COR.azul : COR.azulClaro,
              }}
            />
          </span>
        </li>
      ))}
    </ol>
  );
}
