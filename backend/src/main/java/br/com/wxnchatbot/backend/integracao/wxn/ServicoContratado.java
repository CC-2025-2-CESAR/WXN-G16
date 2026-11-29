package br.com.wxnchatbot.backend.integracao.wxn;

import java.time.LocalDate;

/** Um serviço da WXN que a empresa do cliente contratou, como a API da WXN devolve. */
public record ServicoContratado(
		String codigo,
		String nome,
		String categoria,
		String descricao,
		String plano,
		LocalDate desde) {
}
