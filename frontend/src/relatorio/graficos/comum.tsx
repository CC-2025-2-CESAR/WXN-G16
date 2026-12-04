import type { ReactNode } from 'react';
import { baseDaEscala, marcas } from '../escala';
import { curto, valor, type Unidade } from '../formatos';
import { larguraDoTexto, quebrar } from '../medidas';
import { COR_DA_MIUDA, type Ponto, type Serie } from '../tipos';
import { caminhoDaColuna, centro, faixa, LETRA, naTela, type Quadro } from './quadro';

/** As linhas da grade com os valores ao lado; a do zero (ou do começo do eixo) mais forte. */
export function Grade({ quadro, unidade }: { quadro: Quadro; unidade: Unidade }) {
  const base = baseDaEscala(quadro.escala);
  return (
    <g className="grafico-grade" aria-hidden="true">
      {marcas(quadro.escala).map((marca) => {
        const altura = naTela(quadro, marca);
        const zero = Math.abs(marca - base) < quadro.escala.passo / 100;
        return (
          <g key={marca}>
            <line x1={quadro.esquerda} x2={quadro.direita} y1={altura} y2={altura} className={zero ? 'zero' : undefined} />
            <text x={quadro.esquerda - 10} y={altura + 4} textAnchor="end">{curto(marca, unidade)}</text>
          </g>
        );
      })}
    </g>
  );
}

/** A linha da meta: tracejada, para não parecer dado. */
export function LinhaDaMeta({ quadro, meta }: { quadro: Quadro; meta: number | null }) {
  if (meta === null) return null;
  const altura = naTela(quadro, meta);
  return <line className="grafico-meta" x1={quadro.esquerda} x2={quadro.direita} y1={altura} y2={altura} />;
}

type Nome = { ponto: number; linhas: string[] };

/** Quais pontos têm nome quando nem todos cabem: de tantos em tantos, contando do último para trás. */
function pulando(quantos: number, larguraDoNome: number, larguraDaFaixa: number): number[] {
  const pulo = Math.max(1, Math.ceil((larguraDoNome + 10) / larguraDaFaixa));
  const indices: number[] = [];
  for (let i = quantos - 1; i >= 0; i -= pulo) indices.unshift(i);
  return indices;
}

/**
 * Os nomes embaixo dos pontos, como na imagem do chat. Meses que não cabem como "jan/26" viram "jan", com o ano só onde
 * ele muda; nomes de produto quebram em duas linhas; e, do que é sequência e ainda não coube, aparece um a cada tantos.
 */
export function Nomes({ quadro, pontos, emSequencia }: { quadro: Quadro; pontos: Ponto[]; emSequencia: boolean }) {
  const largura = faixa(quadro);
  const meses = pontos.every((ponto) => /^\d{4}-\d{2}$/.test(ponto.mes));
  const maior = Math.max(...pontos.map((ponto) => larguraDoTexto(ponto.rotulo, LETRA)));
  const emUmaLinha = (): Nome[] =>
    pulando(pontos.length, maior, largura).map((i) => ({ ponto: i, linhas: [pontos[i].rotulo] }));
  let nomes: Nome[];
  let letra = LETRA;
  if (maior + 10 <= largura) {
    nomes = emUmaLinha();
  } else if (meses) {
    let anoEscrito = '';
    nomes = pulando(pontos.length, larguraDoTexto('mai', LETRA), largura).map((i) => {
      const ano = pontos[i].mes.slice(0, 4);
      const linhas = ano === anoEscrito ? [pontos[i].rotulo.slice(0, 3)] : [pontos[i].rotulo.slice(0, 3), ano];
      anoEscrito = ano;
      return { ponto: i, linhas };
    });
  } else {
    // Nome de produto ou região quebra em duas linhas; se nem assim couber, a letra diminui um pouco antes de cortar.
    const cortou = (lista: Nome[]) => lista.some((nome) => nome.linhas[nome.linhas.length - 1].endsWith('…'));
    for (letra = LETRA; ; letra--) {
      const tamanho = letra;
      nomes = pontos.map((ponto, i) => ({ ponto: i, linhas: quebrar(ponto.rotulo, largura - 6, 2, tamanho) }));
      if (!cortou(nomes) || letra <= 10) break;
    }
    if (emSequencia && cortou(nomes)) {
      letra = LETRA;
      nomes = emUmaLinha();
    }
  }
  return (
    <g className="grafico-nomes" aria-hidden="true">
      {nomes.map((nome) => {
        const x = centro(quadro, nome.ponto);
        const destaque = emSequencia && nome.ponto === pontos.length - 1;
        return (
          <text
            key={nome.ponto}
            x={x}
            y={quadro.base + 20}
            textAnchor="middle"
            className={destaque ? 'destaque' : undefined}
            style={letra === LETRA ? undefined : { fontSize: letra }}
          >
            {nome.linhas.map((linha, j) => (
              <tspan key={j} x={x} dy={j === 0 ? 0 : letra + 3}>{linha}</tspan>
            ))}
          </text>
        );
      })}
    </g>
  );
}

/** O balão com os valores do ponto em que o mouse (ou o dedo, ou o Tab) está. */
export function Balao({ x, y, largura, linhas, titulo, children }: {
  x: number;
  y: number;
  largura: number;
  /** Quantas séries o balão mostra: diz a altura dele. */
  linhas: number;
  titulo: string;
  children: ReactNode;
}) {
  // Perto das bordas o balão encosta do lado de dentro, em vez de sair da tela; sem espaço em cima do ponto, vai embaixo.
  const lado = x < 110 ? 'esquerda' : x > largura - 110 ? 'direita' : 'meio';
  const altura = 36 + 18 * linhas;
  return (
    <div className={`grafico-balao ${lado} ${y < altura + 14 ? 'embaixo' : 'em-cima'}`} style={{ left: x, top: y }} role="status">
      <strong>{titulo}</strong>
      {children}
    </div>
  );
}

/** Uma linha do balão: a cor da série (que diz qual é), o nome e o valor (na cor do texto). */
export function LinhaDoBalao({ cor, nome, numero, unidade }: { cor: string; nome: string; numero: number; unidade: Unidade }) {
  return (
    <span className="grafico-balao-linha">
      <i style={{ background: cor }} aria-hidden="true" />
      {nome}: <b>{valor(numero, unidade)}</b>
    </span>
  );
}

/** A legenda embaixo do gráfico: a cor de cada série e, se houver meta, o tracejado dela. Uma série só não precisa. */
export function Legenda({ series, cores, meta, unidade }: {
  series: Serie[];
  cores: string[];
  meta: number | null;
  unidade: Unidade;
}) {
  if (series.length < 2 && meta === null) return null;
  return (
    <div className="grafico-legenda">
      {series.length >= 2 &&
        series.map((serie, i) => (
          <span key={serie.nome}>
            <i style={{ background: cores[i] }} aria-hidden="true" /> {serie.nome}
          </span>
        ))}
      {meta !== null && (
        <span>
          <i className="tracejado" aria-hidden="true" /> Meta: {valor(meta, unidade)}
        </span>
      )}
    </div>
  );
}

const ALTURA_DA_MIUDA = 104;

/**
 * O gráfico da série miúda, com a escala dela e os mesmos pontos do de cima: desenhada junto da grande, ela sumiria
 * (falhas perto das sincronizações).
 */
export function Miuda({ serie, unidade, quadro, ativo, aoApontar }: {
  serie: Serie;
  unidade: Unidade;
  quadro: Quadro;
  ativo: number | null;
  aoApontar: (i: number) => void;
}) {
  const topo = 40;
  const chao = ALTURA_DA_MIUDA - 6;
  const maior = Math.max(1e-9, ...serie.pontos.map((ponto) => ponto.valor));
  const largura = faixa(quadro);
  const grossura = Math.min(26, largura * 0.5);
  const textos = serie.pontos.map((ponto) => curto(ponto.valor, unidade));
  const cabem = textos.every((texto) => larguraDoTexto(texto, 11) <= largura - 6);
  return (
    <svg className="grafico-miuda" width={quadro.largura} height={ALTURA_DA_MIUDA} role="img" aria-label={`Gráfico de ${serie.nome}`}>
      <text className="grafico-miuda-titulo" x={0} y={16}>{serie.nome}</text>
      <line className="grafico-miuda-chao" x1={quadro.esquerda} x2={quadro.direita} y1={chao} y2={chao} />
      {serie.pontos.map((ponto, i) => {
        const ponta = chao - ((chao - topo) * Math.max(0, ponto.valor)) / maior;
        return (
          <g key={ponto.mes} onMouseEnter={() => aoApontar(i)}>
            <rect
              className={`grafico-alvo ${ativo === i ? 'ativo' : ''}`}
              x={quadro.esquerda + largura * i}
              y={topo - 18}
              width={largura}
              height={chao - topo + 18}
            />
            <path d={caminhoDaColuna(centro(quadro, i) - grossura / 2, chao, ponta, grossura)} fill={COR_DA_MIUDA} />
            {cabem && (
              <text className="grafico-miuda-valor" x={centro(quadro, i)} y={Math.min(ponta, chao - 2) - 6} textAnchor="middle">
                {textos[i]}
              </text>
            )}
          </g>
        );
      })}
    </svg>
  );
}
