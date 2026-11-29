package br.com.wxnchatbot.backend.chatbot;

import br.com.wxnchatbot.backend.relatorio.RelatorioPreparado;

/** O que a Lily faz com a mensagem do cliente: responder por conta própria ou passar a conversa para um atendente. */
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
}
