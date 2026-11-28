import { useEffect, useId, useRef, useState } from 'react';
import type { BackendStatus } from '../../hooks/useBackendHealth';
import { Icon, type IconName } from '../icons';
import type { Pagina } from './AbasDaFila';

type Props = {
  pagina: Pagina;
  aguardando: number | undefined;
  emAtendimento: number;
  backend: BackendStatus;
  demo: boolean;
  onIr: (pagina: Pagina) => void;
  onAtalhos: () => void;
  onConta: () => void;
  onSair: () => void;
};

const STATUS: Record<BackendStatus, string> = {
  loading: 'Verificando a central…',
  online: 'Central no ar',
  offline: 'Central fora do ar',
};

/**
 * O bloco "WXN · Central de atendimento" do menu lateral: abre um menu com o status da central, os atalhos para as
 * abas da fila, os atalhos de teclado, a conta e a saída. Fecha com Esc, com um clique fora ou ao escolher um item.
 */
export function MenuDoWorkspace({ pagina, aguardando, emAtendimento, backend, demo, onIr, onAtalhos, onConta, onSair }: Props) {
  const [aberto, setAberto] = useState(false);
  const raiz = useRef<HTMLDivElement>(null);
  const botao = useRef<HTMLButtonElement>(null);
  const menu = useRef<HTMLDivElement>(null);
  const id = useId();

  useEffect(() => {
    if (!aberto) return;
    const foraDoMenu = (evento: PointerEvent) => {
      if (raiz.current && !raiz.current.contains(evento.target as Node)) setAberto(false);
    };
    const tecla = (evento: KeyboardEvent) => {
      if (evento.key === 'Escape') {
        setAberto(false);
        botao.current?.focus();
      }
      if (evento.key === 'ArrowDown' || evento.key === 'ArrowUp') {
        const itens = [...(menu.current?.querySelectorAll<HTMLButtonElement>('[role="menuitem"]') ?? [])];
        if (!itens.length) return;
        evento.preventDefault();
        const atual = itens.indexOf(document.activeElement as HTMLButtonElement);
        const proximo = evento.key === 'ArrowDown' ? (atual + 1) % itens.length : (atual - 1 + itens.length) % itens.length;
        itens[proximo].focus();
      }
    };
    document.addEventListener('pointerdown', foraDoMenu);
    document.addEventListener('keydown', tecla);
    menu.current?.querySelector<HTMLButtonElement>('[role="menuitem"]')?.focus();
    return () => {
      document.removeEventListener('pointerdown', foraDoMenu);
      document.removeEventListener('keydown', tecla);
    };
  }, [aberto]);

  const escolher = (acao: () => void) => () => {
    setAberto(false);
    acao();
  };

  const item = (icone: IconName, rotulo: string, acao: () => void, extra?: { contador?: number; atalho?: string; ativo?: boolean; perigo?: boolean }) => (
    <button
      type="button"
      role="menuitem"
      className={`ws-item ${extra?.ativo ? 'ativo' : ''} ${extra?.perigo ? 'perigo' : ''}`}
      onClick={escolher(acao)}
    >
      <Icon name={icone} />
      <span>{rotulo}</span>
      {extra?.contador !== undefined && <b>{extra.contador}</b>}
      {extra?.atalho && <kbd>{extra.atalho}</kbd>}
    </button>
  );

  return (
    <div className="ws" ref={raiz}>
      <button
        ref={botao}
        type="button"
        className={`ws-botao ${aberto ? 'aberto' : ''}`}
        aria-haspopup="menu"
        aria-expanded={aberto}
        aria-controls={id}
        onClick={() => setAberto((valor) => !valor)}
        title="Abrir o menu da central"
      >
        <img className="ws-simbolo" src="/marca/wxn-simbolo.png" alt="" width="28" height="28" />
        <span className="ws-nome">
          WXN Tecnologia
          <small>Central de atendimento</small>
        </span>
        <span className={`ws-ponto ws-ponto--${demo ? 'online' : backend}`} aria-hidden="true" />
        <Icon name="chevron-down" />
      </button>
      {aberto && (
        <div className="ws-menu" id={id} role="menu" ref={menu} aria-label="Menu da central">
          <div className="ws-cabecalho">
            <img src="/marca/wxn-simbolo.png" alt="" width="34" height="34" />
            <div>
              <strong>Central de atendimento</strong>
              <small className={`ws-status ws-status--${demo ? 'online' : backend}`}>
                <i aria-hidden="true" />
                {demo ? 'Modo demonstração' : STATUS[backend]}
              </small>
            </div>
          </div>
          <div className="ws-grupo" role="group" aria-label="Fila de conversas">
            {item('inbox', 'Aguardando', () => onIr('fila'), { contador: aguardando, ativo: pagina === 'fila', atalho: '1' })}
            {item('users', 'Em atendimento', () => onIr('atendimento'), { contador: emAtendimento, ativo: pagina === 'atendimento', atalho: '2' })}
            {item('history', 'Histórico', () => onIr('historico'), { ativo: pagina === 'historico', atalho: '3' })}
          </div>
          <div className="ws-grupo" role="group" aria-label="Preferências">
            {item('keyboard', 'Atalhos de teclado', onAtalhos, { atalho: '?' })}
            {item('user', 'Minha conta', onConta)}
          </div>
          <div className="ws-grupo" role="group" aria-label="Sessão">
            {item('sign-out', 'Sair da central', onSair, { perigo: true })}
          </div>
        </div>
      )}
    </div>
  );
}
