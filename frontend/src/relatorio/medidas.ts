import { useLayoutEffect, useRef, useState } from 'react';

let contexto: CanvasRenderingContext2D | null | undefined;

/** A largura de um texto na letra do painel, para saber se ele cabe embaixo de uma barra ou ao lado de um ponto. */
export function larguraDoTexto(texto: string, tamanho = 12, peso = 400): number {
  if (contexto === undefined) contexto = document.createElement('canvas').getContext('2d');
  if (!contexto) return texto.length * tamanho * 0.56;
  contexto.font = `${peso} ${tamanho}px "DM Sans", sans-serif`;
  return contexto.measureText(texto).width;
}

/** O texto inteiro, ou cortado com "…" para caber. */
export function cortar(texto: string, larguraMaxima: number, tamanho = 12, peso = 400): string {
  if (larguraDoTexto(texto, tamanho, peso) <= larguraMaxima) return texto;
  let cortado = texto;
  while (cortado && larguraDoTexto(`${cortado.trimEnd()}…`, tamanho, peso) > larguraMaxima) cortado = cortado.slice(0, -1);
  return `${cortado.trimEnd()}…`;
}

/** Quebra nos espaços em até {@code linhas} linhas; o que sobrar vira "…" no fim da última. */
export function quebrar(texto: string, larguraMaxima: number, linhas: number, tamanho = 12): string[] {
  const prontas: string[] = [];
  const palavras = texto.trim().split(/\s+/);
  let atual = '';
  for (let i = 0; i < palavras.length; i++) {
    const candidata = atual ? `${atual} ${palavras[i]}` : palavras[i];
    if (!atual || larguraDoTexto(candidata, tamanho) <= larguraMaxima) {
      atual = candidata;
      continue;
    }
    if (prontas.length === linhas - 1) {
      prontas.push(cortar(`${atual} ${palavras.slice(i).join(' ')}`, larguraMaxima, tamanho));
      return prontas;
    }
    prontas.push(cortar(atual, larguraMaxima, tamanho));
    atual = palavras[i];
  }
  prontas.push(cortar(atual, larguraMaxima, tamanho));
  return prontas;
}

/**
 * A largura, em pixels, do lugar onde o gráfico fica. O desenho é refeito nela (e não esticado): no celular a letra
 * continua do tamanho de ler, e os rótulos que não cabem se espaçam.
 */
export function useLargura<T extends HTMLElement>(inicial = 720) {
  const ref = useRef<T>(null);
  const [largura, setLargura] = useState(inicial);
  useLayoutEffect(() => {
    const elemento = ref.current;
    if (!elemento) return;
    const medir = () => setLargura(Math.max(260, Math.round(elemento.clientWidth)));
    medir();
    const observador = new ResizeObserver(medir);
    observador.observe(elemento);
    return () => observador.disconnect();
  }, []);
  return [ref, largura] as const;
}
