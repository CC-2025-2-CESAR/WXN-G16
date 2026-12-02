package br.com.wxnchatbot.backend.chatbot;

/** O que o cliente quer com a mensagem; define o caminho que a Lily segue no turno. */
public enum Intencao {
	CONSULTAR_DEMANDA("quer saber o andamento ou o status de uma demanda ou chamado que já existe (cita um protocolo ou descreve a demanda)"),
	CONSULTAR_DADOS("quer VER dados ou números da empresa dele: painel (dashboard), relatório, gráfico, planilha, indicador, comparação, detalhamento ou previsão (vendas, disponibilidade, integrações, notas fiscais, chamados, usuários, faturas e boletos, serviços contratados ou qualquer outro número do negócio, como clientes, produtos ou regiões)"),
	ABRIR_CHAMADO("relata um problema novo ou pede um serviço novo e quer que um chamado seja aberto"),
	DUVIDA("faz uma pergunta, pede ajuda para resolver um problema ou usar o sistema, ou cumprimenta"),
	FALAR_COM_HUMANO("pede para falar com um atendente, uma pessoa ou alguém da equipe"),
	ENCERRAR("terminou: se despede, agradece, diz que era só isso, que não precisa de mais nada, que o problema foi resolvido ou pede para encerrar a conversa"),
	FORA_DE_ESCOPO("fala de um assunto que nada tem a ver com a WXN, como receita, piada ou política"),
	INCERTO("a mensagem é ambígua, confusa ou não dá para saber o que o cliente quer");

	private final String descricao;

	Intencao(String descricao) {
		this.descricao = descricao;
	}

	public String descricao() {
		return descricao;
	}
}
