import { nomeNoComeco, pontosPercentuais, valor } from '../formatos';
import type { DadosDoGrafico } from '../tipos';

/** Acima disso a régua fica cheia e não diz nada: a distância da meta, escrita, diz. */
const REGUA_ATE = 95;

/**
 * Um valor só, em destaque, num cartão azul. Porcentagem ganha uma régua até 100%; as outras séries do mesmo mês, a
 * meta e a distância até ela vão em cartões menores embaixo. (Os destaques do relatório já estão no alto do painel.)
 */
export function GraficoDeNumero({ series, unidade, meta }: DadosDoGrafico) {
  const ponto = series[0].pontos[0];
  const comRegua = unidade === 'PERCENTUAL' && ponto.valor >= 0 && ponto.valor <= REGUA_ATE;
  const extras = series.slice(1).map((serie) => ({ rotulo: serie.nome, valor: valor(serie.pontos[0]?.valor ?? 0, unidade) }));
  if (meta !== null) {
    extras.push({ rotulo: 'Meta', valor: valor(meta, unidade) });
    if (ponto.valor !== meta) {
      const distancia = Math.abs(ponto.valor - meta);
      extras.push({
        rotulo: ponto.valor > meta ? 'Acima da meta' : 'Abaixo da meta',
        valor: unidade === 'PERCENTUAL' ? pontosPercentuais(distancia) : valor(distancia, unidade),
      });
    }
  }
  return (
    <div className="numero">
      <span className="numero-quando">{nomeNoComeco(ponto)}</span>
      <strong className="numero-valor">{valor(ponto.valor, unidade)}</strong>
      <span className="numero-serie">{series[0].nome}</span>
      {comRegua && (
        <div className="numero-regua" role="img" aria-label={`${valor(ponto.valor, unidade)} de 100%`}>
          <span className="numero-regua-trilho">
            <span style={{ width: `${Math.max(2, ponto.valor)}%` }} />
            {meta !== null && meta > 0 && meta < 100 && <i style={{ left: `${meta}%` }} />}
          </span>
          <span className="numero-regua-marcas">
            <span>0%</span>
            {meta !== null && meta > 14 && meta < 84 && <span style={{ left: `${meta}%` }}>meta</span>}
            <span>100%</span>
          </span>
        </div>
      )}
      {extras.length > 0 && (
        <div className="numero-extras">
          {extras.slice(0, 3).map((extra) => (
            <div key={extra.rotulo}>
              <span>{extra.rotulo}</span>
              <b>{extra.valor}</b>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
