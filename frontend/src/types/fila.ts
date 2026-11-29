export type TipoRemetente = 'CLIENTE' | 'CHATBOT' | 'ATENDENTE';

/** De onde a conversa veio: dado fictício, teste feito pelo grupo no simulador ou cliente real (WhatsApp ou Telegram). */
export type OrigemConversa = 'DEMONSTRACAO' | 'SIMULADOR' | 'WHATSAPP' | 'TELEGRAM';

/** Urgência do ticket: a fila vem ordenada por ela (ALTA primeiro) e, entre iguais, por data. */
export type NivelUrgencia = 'BAIXA' | 'MEDIA' | 'ALTA';

export interface ConversaNaFila {
  posicao: number;
  conversaId: string;
  clienteNome: string;
  clienteTelefone: string;
  motivo: string;
  abertoEm: string;
  origem: OrigemConversa;
  urgencia: NivelUrgencia;
}

/**
 * Um anexo que a Lily mandou junto com a mensagem: a imagem do gráfico, a planilha (.xlsx) ou o link do painel na web.
 * `caminho` é um arquivo da API (/api/publico/...) ou, no PAINEL, a rota do painel (#/r/...).
 */
export interface Anexo {
  tipo: 'GRAFICO' | 'PLANILHA' | 'PAINEL';
  titulo: string;
  caminho: string;
  token: string;
}

export interface MensagemResumo {
  tipoRemetente: TipoRemetente;
  conteudo: string;
  enviadaEm: string;
  anexos?: Anexo[];
}

/**
 * Resposta do envio de uma mensagem do atendente ao cliente.
 * `entregue = false` quer dizer que a mensagem foi salva, mas não chegou ao cliente; `aviso` explica o motivo.
 */
export interface RespostaDoAtendente {
  mensagem: MensagemResumo;
  entregue: boolean;
  aviso: string | null;
}

export interface DetalheConversaFila {
  conversaId: string;
  clienteNome: string;
  clienteTelefone: string;
  motivo: string;
  abertoEm: string;
  origem: OrigemConversa;
  mensagens: MensagemResumo[];
}

export interface Atendente {
  id: string;
  nome: string;
  email: string;
  disponivel: boolean;
}

export interface EmAtendimento {
  detalhe: DetalheConversaFila;
  atendente: Atendente;
  assumidaEm: number | null;
}
