import type { OrigemConversa } from '../types/fila';
import './SeloDeOrigem.css';

const SELOS: Record<OrigemConversa, { rotulo: string; dica: string }> = {
  DEMONSTRACAO: {
    rotulo: 'Demonstração',
    dica: 'Dados fictícios de demonstração: não é uma pessoa de verdade.',
  },
  // O valor continua SIMULADOR no banco; na tela é "Teste": conversas criadas pela API de chat, sem canal de verdade.
  SIMULADOR: {
    rotulo: 'Teste',
    dica: 'Conversa de teste, criada pela API de chat por alguém do grupo: não é um cliente de verdade.',
  },
  WHATSAPP: {
    rotulo: 'WhatsApp',
    dica: 'Cliente de verdade, pelo WhatsApp.',
  },
  TELEGRAM: {
    rotulo: 'Telegram',
    dica: 'Cliente de verdade, pelo Telegram.',
  },
};

/** Um selo pequeno que diz de onde a conversa veio, para ninguém confundir um teste com um cliente real. */
export function SeloDeOrigem({ origem }: { origem: OrigemConversa }) {
  // Um servidor mais antigo pode não mandar a origem: sem ela, a tela só não mostra o selo.
  const selo = SELOS[origem];
  if (!selo) return null;
  return (
    <span className={`selo-origem selo-origem--${origem.toLowerCase()}`} title={selo.dica}>
      {selo.rotulo}
    </span>
  );
}
