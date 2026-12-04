import { curto, nomeNoComeco, percentualCurto, pontosPercentuais, valor, type Unidade } from '../formatos';
import { COR, type DadosDoGrafico, type Ponto } from '../tipos';

/** "36,7%"; entre duas porcentagens, a distância em pontos percentuais ("0,64 p.p."); sem base, o valor. */
function diferenca(antes: number, depois: number, unidade: Unidade): string {
  const distancia = Math.abs(depois - antes);
  if (distancia === 0) return 'Igual';
  if (unidade === 'PERCENTUAL') return pontosPercentuais(distancia);
  return antes === 0 ? curto(distancia, unidade) : percentualCurto((distancia / Math.abs(antes)) * 100);
}

/** O nome no meio da frase: mês com minúscula ("fevereiro"), produto como é ("Loja física"). */
function noMeio(nome: string, ponto: Ponto): string {
  return nome === ponto.rotulo ? nome : nome.charAt(0).toLowerCase() + nome.slice(1);
}

/** "Novembro ficou R$ 92.988,00 acima de fevereiro" (com o ano só quando são anos diferentes: o subtítulo já o diz). */
function explicacao(antes: Ponto, depois: Ponto, unidade: Unidade): string {
  const distancia = depois.valor - antes.valor;
  let primeiro = nomeNoComeco(antes);
  let segundo = nomeNoComeco(depois);
  const ano = ` de ${antes.mes.split('-')[0]}`;
  if (primeiro.endsWith(ano) && segundo.endsWith(ano)) {
    primeiro = primeiro.slice(0, -ano.length);
    segundo = segundo.slice(0, -ano.length);
  }
  if (distancia === 0) return `${primeiro} e ${noMeio(segundo, depois)} tiveram o mesmo resultado`;
  const quanto = unidade === 'PERCENTUAL'
    ? pontosPercentuais(Math.abs(distancia)).replace('p.p.', 'pontos percentuais')
    : valor(Math.abs(distancia), unidade);
  return `${segundo} ficou ${quanto} ${distancia > 0 ? 'acima' : 'abaixo'} de ${noMeio(primeiro, antes)}`;
}

/** Dois valores frente a frente: a diferença em letra grande e, embaixo, cada um com a sua barra, na mesma medida. */
export function GraficoDeComparacao({ series, unidade, meta }: DadosDoGrafico) {
  const [antes, depois] = series[0].pontos;
  const distancia = depois.valor - antes.valor;
  const maior = Math.max(1e-9, antes.valor, depois.valor);
  return (
    <div className="comparacao">
      <div className="comparacao-diferenca">
        {distancia !== 0 && (
          <svg className={`comparacao-seta ${distancia > 0 ? 'sobe' : 'desce'}`} viewBox="0 0 20 17" aria-hidden="true">
            <path d="M10 0 L20 17 L0 17 Z" fill={COR.azul} />
          </svg>
        )}
        <strong>{diferenca(antes.valor, depois.valor, unidade)}</strong>
      </div>
      <p className="comparacao-explicacao">{explicacao(antes, depois, unidade)}</p>
      <div className="comparacao-barras">
        {[antes, depois].map((ponto, i) => {
          // Duas porcentagens altas (99,31% e 99,78%) dão barras quase iguais: quem passou da meta vai escrito.
          const situacao = meta === null ? null
            : ponto.valor > meta ? 'acima da meta' : ponto.valor < meta ? 'abaixo da meta' : 'na meta';
          return (
            <div key={ponto.mes} className="comparacao-item" style={{ ['--i' as string]: i }}>
              <span className="comparacao-nome">{nomeNoComeco(ponto)}</span>
              <b className="comparacao-valor">{valor(ponto.valor, unidade)}</b>
              {situacao && <em className={meta !== null && ponto.valor < meta ? 'abaixo' : undefined}>{situacao}</em>}
              <span className="comparacao-trilho" aria-hidden="true">
                {ponto.valor > 0 && (
                  <span style={{ width: `${Math.max(3, (ponto.valor / maior) * 100)}%`, background: i === 1 ? COR.azul : COR.azulClaro }} />
                )}
              </span>
            </div>
          );
        })}
      </div>
      {meta !== null && (
        <p className="comparacao-meta">
          <span>
            <i className="tracejado" aria-hidden="true" /> Meta: {valor(meta, unidade)}
          </span>
        </p>
      )}
    </div>
  );
}
