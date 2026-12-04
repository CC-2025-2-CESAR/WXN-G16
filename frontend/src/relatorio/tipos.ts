import type { Unidade } from './formatos';

export type Ponto = { mes: string; rotulo: string; valor: number };
export type Serie = { nome: string; pontos: Ponto[] };

/** Os desenhos de gráfico, os mesmos do backend (relatorio/TipoDeGrafico.java). */
export type TipoDeGrafico = 'NUMERO' | 'COMPARACAO' | 'LINHA' | 'BARRAS' | 'RANKING' | 'PIZZA';

/** O que todo desenho recebe. */
export type DadosDoGrafico = {
  series: Serie[];
  unidade: Unidade;
  meta: number | null;
  /** Os pontos seguem a ordem do tempo (meses, semanas): o mais recente vem destacado. */
  emSequencia: boolean;
  /** Os valores formam um total (dá para dizer quanto cada um é dele). */
  formamUmTotal: boolean;
};

/** O nome de cada desenho nos botões do painel e o que ele mostra, na dica do botão. */
export const DESENHOS: Record<TipoDeGrafico, { nome: string; dica: string }> = {
  NUMERO: { nome: 'Número', dica: 'Um valor só, em destaque' },
  COMPARACAO: { nome: 'Comparação', dica: 'Dois valores frente a frente, com a diferença' },
  LINHA: { nome: 'Linha', dica: 'A evolução ao longo do tempo' },
  BARRAS: { nome: 'Barras', dica: 'Os valores lado a lado' },
  RANKING: { nome: 'Ranking', dica: 'Do maior para o menor' },
  PIZZA: { nome: 'Pizza', dica: 'Quanto cada parte é do total' },
};

/**
 * As cores, iguais às da imagem do chat (backend: relatorio/Folha.java). A ordem da paleta foi conferida para daltonismo
 * (cada cor contra a vizinha): não troque nem embaralhe sem conferir de novo.
 */
export const COR = {
  texto: '#142337',
  suave: '#5b6b7d',
  grade: '#e2e9f2',
  azul: '#0049ff',
  azulClaro: '#a8c0ff',
  trilho: '#e6edff',
  meta: '#d92d3a',
  /** A fatia "Outros": cinza de propósito, porque não é mais uma categoria. */
  outros: '#8795a6',
};
export const PALETA = [COR.azul, '#00b894', '#f47230', '#b5179e', '#f2a600', '#ee7fac'];

/** A cor da série que vai num gráfico próprio, embaixo (a mesma da imagem do chat). */
export const COR_DA_MIUDA = PALETA[2];

function maximo(serie: Serie): number {
  return serie.pontos.length ? Math.max(...serie.pontos.map((ponto) => ponto.valor)) : 0;
}

/**
 * De duas séries, a que é pequena demais para a escala da outra (falhas perto das sincronizações, notas rejeitadas perto
 * das autorizadas): desenhada junto ela sumiria, então vai num gráfico próprio, embaixo.
 */
export function miuda(series: Serie[]): Serie | undefined {
  if (series.length !== 2) return undefined;
  const [primeira, segunda] = series.map(maximo);
  if (segunda < 0.2 * primeira) return series[1];
  return primeira < 0.2 * segunda ? series[0] : undefined;
}

/** Do maior para o menor. */
export function emOrdem(pontos: Ponto[]): Ponto[] {
  return [...pontos].sort((a, b) => b.valor - a.valor);
}

export type Fatia = { nome: string; valor: number; cor: string };

/** Até tantas fatias na pizza; passando disso, as menores se juntam em "Outros". */
const FATIAS = 6;

/** Da maior para a menor, cada uma com a sua cor; passando de 6, as menores se juntam em "Outros (n)". */
export function fatias(pontos: Ponto[]): Fatia[] {
  const ordenados = emOrdem(pontos).filter((ponto) => ponto.valor > 0);
  const juntar = ordenados.length > FATIAS;
  const comNome = juntar ? FATIAS - 1 : ordenados.length;
  const lista: Fatia[] = ordenados.slice(0, comNome).map((ponto, i) => ({ nome: ponto.rotulo, valor: ponto.valor, cor: PALETA[i] }));
  if (juntar) {
    const resto = ordenados.slice(comNome);
    lista.push({ nome: `Outros (${resto.length})`, valor: resto.reduce((soma, ponto) => soma + ponto.valor, 0), cor: COR.outros });
  }
  return lista;
}
