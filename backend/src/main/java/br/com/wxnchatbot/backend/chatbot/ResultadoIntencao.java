package br.com.wxnchatbot.backend.chatbot;

import java.util.Objects;

import br.com.wxnchatbot.backend.ferramenta.PedidoDeDados;

/**
 * A intenção escolhida e o quanto o classificador confia nela (de 0 a 1). Para ABRIR_CHAMADO, um classificador que
 * entende o texto também diz se o cliente já descreveu o problema com detalhe suficiente; null quer dizer que ele não
 * opinou (as regras, por exemplo). Para CONSULTAR_DADOS, {@code dados} diz o que o cliente quer ver (o assunto pode
 * vir vazio, se ele não disse qual).
 */
public record ResultadoIntencao(Intencao intencao, double confianca, Boolean descricaoSuficiente, PedidoDeDados dados) {

	public ResultadoIntencao {
		Objects.requireNonNull(intencao, "intenção é obrigatória");
		if (Double.isNaN(confianca) || confianca < 0 || confianca > 1) {
			throw new IllegalArgumentException("confiança deve estar entre 0 e 1");
		}
	}

	public ResultadoIntencao(Intencao intencao, double confianca, Boolean descricaoSuficiente) {
		this(intencao, confianca, descricaoSuficiente, null);
	}

	public ResultadoIntencao(Intencao intencao, double confianca) {
		this(intencao, confianca, null, null);
	}

	public static ResultadoIntencao certa(Intencao intencao) {
		return new ResultadoIntencao(intencao, 1.0);
	}

	public static ResultadoIntencao dados(PedidoDeDados pedido) {
		return new ResultadoIntencao(Intencao.CONSULTAR_DADOS, 1.0, null, pedido);
	}
}
