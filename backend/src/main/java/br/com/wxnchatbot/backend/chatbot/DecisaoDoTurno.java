package br.com.wxnchatbot.backend.chatbot;

import br.com.wxnchatbot.backend.relatorio.RelatorioPreparado;

/** O que a Lily faz com a mensagem do cliente: responder, passar a conversa para um atendente ou encerrá-la. */
public sealed interface DecisaoDoTurno {

	/** Responde ao cliente; com {@code relatorio}, manda junto o painel, o gráfico ou a planilha dele. */
	record Responder(String texto, RelatorioPreparado relatorio) implements DecisaoDoTurno {

		public Responder(String texto) {
			this(texto, null);
		}
	}

	/** Responde ao cliente e coloca a conversa na fila de atendimento, com o motivo para o atendente ler. */
	record Encaminhar(String motivo, String texto) implements DecisaoDoTurno {
	}

	/**
	 * Responde (a despedida) e encerra a conversa: o cliente terminou. O resumo fica no histórico do painel; a próxima
	 * mensagem do cliente abre uma conversa nova.
	 */
	record Encerrar(String resumo, String texto) implements DecisaoDoTurno {
	}
}
