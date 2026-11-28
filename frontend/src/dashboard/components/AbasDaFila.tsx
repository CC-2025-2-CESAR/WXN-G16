import { useLayoutEffect, useRef } from 'react';
import { Icon, type IconName } from '../icons';

export type Pagina = 'fila' | 'atendimento' | 'historico';

type Props = {
  pagina: Pagina;
  aguardando: number | undefined;
  emAtendimento: number;
  onIr: (pagina: Pagina) => void;
};

const ABAS: Array<{ pagina: Pagina; rotulo: string; icone: IconName }> = [
  { pagina: 'fila', rotulo: 'Aguardando', icone: 'inbox' },
  { pagina: 'atendimento', rotulo: 'Em atendimento', icone: 'users' },
  { pagina: 'historico', rotulo: 'Histórico', icone: 'history' },
];

/** As três partes da fila numa linha só, com um traço que desliza até a aba escolhida. */
export function AbasDaFila({ pagina, aguardando, emAtendimento, onIr }: Props) {
  const botoes = useRef<Partial<Record<Pagina, HTMLButtonElement | null>>>({});
  const indicador = useRef<HTMLSpanElement>(null);

  useLayoutEffect(() => {
    const posicionar = () => {
      const ativo = botoes.current[pagina];
      if (!ativo || !indicador.current) return;
      indicador.current.style.width = `${ativo.offsetWidth}px`;
      indicador.current.style.transform = `translateX(${ativo.offsetLeft}px)`;
    };
    posicionar();
    window.addEventListener('resize', posicionar);
    return () => window.removeEventListener('resize', posicionar);
  }, [pagina, aguardando, emAtendimento]);

  const contador = (destino: Pagina) => (destino === 'fila' ? aguardando : destino === 'atendimento' ? emAtendimento : undefined);

  return (
    <div className="abas-da-fila" role="tablist" aria-label="Conversas">
      {ABAS.map((aba) => {
        const total = contador(aba.pagina);
        return (
          <button
            key={aba.pagina}
            ref={(elemento) => { botoes.current[aba.pagina] = elemento; }}
            type="button"
            role="tab"
            aria-selected={pagina === aba.pagina}
            className={`aba ${pagina === aba.pagina ? 'ativa' : ''}`}
            onClick={() => onIr(aba.pagina)}
          >
            <Icon name={aba.icone} />
            {aba.rotulo}
            {total !== undefined && <span className="aba-contador">{total}</span>}
          </button>
        );
      })}
      <span className="aba-indicador" ref={indicador} aria-hidden="true" />
    </div>
  );
}
