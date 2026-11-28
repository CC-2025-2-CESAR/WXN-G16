package br.com.wxnchatbot.backend.relatorio;

import java.util.Objects;
import java.util.Set;

/**
 * Um relatório que a Lily decidiu mandar, ainda sem link: o orquestrador o guarda junto com a mensagem dela.
 *
 * @param assunto o código do assunto (VENDAS, FATURAS...), para o nome do arquivo e para consultas
 */
public record RelatorioPreparado(String assunto, ConteudoDoRelatorio conteudo, Set<FormatoDaResposta> formatos) {

	public RelatorioPreparado {
		Objects.requireNonNull(assunto, "assunto é obrigatório");
		Objects.requireNonNull(conteudo, "conteúdo é obrigatório");
		formatos = formatos == null || formatos.isEmpty() ? Set.of(FormatoDaResposta.PAINEL) : Set.copyOf(formatos);
	}
}
