package br.com.wxnchatbot.backend.ferramenta;

import br.com.wxnchatbot.backend.relatorio.RelatorioPreparado;

/** O que a busca de dados da empresa devolveu. */
public sealed interface ResultadoConsultaDeDados {

	/** Os dados vieram: o relatório a mandar e o rascunho da mensagem, com os números certos. */
	record Encontrado(RelatorioPreparado relatorio, String rascunho) implements ResultadoConsultaDeDados {
	}

	/** A empresa não contratou o serviço que gera esse dado. */
	record SemServico(AssuntoDosDados assunto) implements ResultadoConsultaDeDados {
	}

	/** A API da WXN não respondeu. */
	record Indisponivel() implements ResultadoConsultaDeDados {
	}

	/** Nenhum dos meses pedidos tem dados (estão no futuro ou antes do que a API guarda); a explicação já diz quais há. */
	record ForaDoPeriodo(String explicacao) implements ResultadoConsultaDeDados {
	}
}
