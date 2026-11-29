import { useEffect, useRef, useState } from 'react';

const DURACAO_MS = 480;

function semMovimento() {
  return typeof window !== 'undefined' && window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
}

/**
 * O número sobe (ou desce) até o valor novo em menos de meio segundo, em vez de trocar de repente. Quem pediu menos
 * movimento no sistema vê o valor final na hora.
 */
export function useNumeroAnimado(alvo: number): number {
  const [valor, setValor] = useState(alvo);
  const atual = useRef(alvo);

  useEffect(() => {
    const inicio = atual.current;
    if (inicio === alvo || semMovimento()) {
      atual.current = alvo;
      setValor(alvo);
      return;
    }
    const comeco = performance.now();
    let quadro = 0;
    const passo = (agora: number) => {
      const t = Math.min(1, (agora - comeco) / DURACAO_MS);
      const suave = 1 - Math.pow(1 - t, 3);
      const proximo = Math.round(inicio + (alvo - inicio) * suave);
      atual.current = proximo;
      setValor(proximo);
      if (t < 1) quadro = requestAnimationFrame(passo);
    };
    quadro = requestAnimationFrame(passo);
    return () => cancelAnimationFrame(quadro);
  }, [alvo]);

  return valor;
}
