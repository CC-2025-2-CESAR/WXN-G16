import { alturaNaTela, marcas, type Escala } from '../escala';
import { curto, type Unidade } from '../formatos';
import { larguraDoTexto } from '../medidas';
import { PALETA, type Serie } from '../tipos';

/** A letra dos eixos e dos nomes embaixo dos pontos, em pixels de verdade (o desenho é feito na largura da tela). */
export const LETRA = 12;

/** O espaço dos nomes, embaixo dos pontos: duas linhas. */
export const ESPACO_DOS_NOMES = 44;

/** A área do gráfico de barras e do de linha: até onde vão o desenho, a grade e o eixo dos valores. */
export type Quadro = {
  largura: number;
  esquerda: number;
  direita: number;
  topo: number;
  base: number;
  escala: Escala;
  pontos: number;
};

export const faixa = (quadro: Quadro) => (quadro.direita - quadro.esquerda) / quadro.pontos;
export const centro = (quadro: Quadro, i: number) => quadro.esquerda + faixa(quadro) * (i + 0.5);
export const naTela = (quadro: Quadro, numero: number) => alturaNaTela(quadro.escala, numero, quadro.topo, quadro.base);

/** O espaço dos números do eixo, à esquerda: o do mais comprido deles, e mais um respiro. */
export function larguraDoEixo(escala: Escala, unidade: Unidade): number {
  return Math.max(...marcas(escala).map((marca) => larguraDoTexto(curto(marca, unidade), LETRA))) + 14;
}

/** Uma coluna com a ponta arredondada e a base reta, encostada na linha do zero (para cima ou para baixo dela). */
export function caminhoDaColuna(x: number, yZero: number, yPonta: number, grossura: number): string {
  const altura = Math.max(2, Math.abs(yZero - yPonta));
  const paraCima = yPonta <= yZero;
  const ponta = paraCima ? yZero - altura : yZero + altura;
  const raio = Math.min(4, altura, grossura / 2);
  const sentido = paraCima ? 1 : -1;
  return [
    `M${x},${yZero}`,
    `L${x},${ponta + sentido * raio}`,
    `Q${x},${ponta} ${x + raio},${ponta}`,
    `L${x + grossura - raio},${ponta}`,
    `Q${x + grossura},${ponta} ${x + grossura},${ponta + sentido * raio}`,
    `L${x + grossura},${yZero}`,
    'Z',
  ].join(' ');
}

/** A cor de cada série, na ordem da paleta (nunca embaralhada). */
export function coresDasSeries(series: Serie[]): string[] {
  return series.map((_, i) => PALETA[i % PALETA.length]);
}
