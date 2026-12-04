import type { Unidade } from './formatos';
import type { Serie } from './tipos';

/**
 * O eixo dos valores: de onde até onde ele vai, sempre em números redondos. É a mesma conta do backend
 * (relatorio/Escala.java), para a imagem do chat e o painel mostrarem o mesmo eixo.
 */
export type Escala = { minimo: number; teto: number; passo: number };

const PASSOS = 4;

/**
 * @param doZero para barras: o tamanho delas é o dado, então o eixo não pode ser cortado; a linha mostra a variação, e
 *               uma porcentagem alta (98% a 100%) só aparece num eixo que comece mais perto dela
 */
export function escalaDe(series: Serie[], unidade: Unidade, meta: number | null, doZero: boolean): Escala {
  const valores = series.flatMap((serie) => serie.pontos.map((ponto) => ponto.valor));
  let maior = valores.length ? Math.max(...valores) : 0;
  let menor = valores.length ? Math.min(...valores) : 0;
  if (meta !== null) {
    maior = Math.max(maior, meta);
    menor = Math.min(menor, meta);
  }
  const porcentagemDoTodo = unidade === 'PERCENTUAL' && maior <= 100 && menor >= 0;
  if (porcentagemDoTodo && menor >= 50 && !doZero) {
    // O eixo vai até 100, em 4 passos redondos que caibam o menor valor (e a meta) com uma folga.
    for (const passo of [0.25, 0.5, 1, 2.5, 5, 10]) {
      if (100 - PASSOS * passo <= menor - 0.2) return { minimo: 100 - PASSOS * passo, teto: 100, passo };
    }
    return { minimo: 0, teto: 100, passo: 25 };
  }
  if (menor >= 0) {
    let teto = maior > 0 ? redondo(maior) : PASSOS;
    if (porcentagemDoTodo) teto = Math.min(teto, 100);
    return { minimo: 0, teto, passo: teto / PASSOS };
  }
  // Com negativos, o zero precisa cair numa linha da grade: o mesmo passo, contado para os dois lados.
  const passo = redondo(Math.max(maior, 0) - menor) / PASSOS;
  return { minimo: -Math.ceil(-menor / passo) * passo, teto: Math.ceil(Math.max(maior, 0) / passo) * passo, passo };
}

/** Os valores em que a grade tem uma linha. */
export function marcas(escala: Escala): number[] {
  const quantas = Math.round((escala.teto - escala.minimo) / escala.passo);
  return Array.from({ length: quantas + 1 }, (_, i) => escala.minimo + i * escala.passo);
}

/** Onde as barras começam: no zero, ou no começo do eixo quando ele não passa pelo zero. */
export function baseDaEscala(escala: Escala): number {
  return Math.max(escala.minimo, Math.min(0, escala.teto));
}

/** A altura (na tela) de um valor, entre o topo e a base da área do gráfico. */
export function alturaNaTela(escala: Escala, valor: number, topo: number, base: number): number {
  return base - ((base - topo) * (valor - escala.minimo)) / (escala.teto - escala.minimo);
}

/**
 * Um teto "redondo" para o eixo, com uma folga para o rótulo da barra. Os passos dividem bem em 4 linhas de grade
 * (300 mil vira 75, 150, 225 e 300 mil).
 */
export function redondo(maximo: number): number {
  const alcance = Math.max(maximo, 1e-9) * 1.08;
  const potencia = 10 ** Math.floor(Math.log10(alcance));
  for (const passo of [1, 1.2, 1.6, 2, 2.4, 3, 4, 5, 6, 8, 10]) {
    if (passo * potencia >= alcance) return passo * potencia;
  }
  return 10 * potencia;
}
