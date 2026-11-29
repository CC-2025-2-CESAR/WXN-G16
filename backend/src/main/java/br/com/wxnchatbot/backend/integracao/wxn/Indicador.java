package br.com.wxnchatbot.backend.integracao.wxn;

import java.util.List;

/**
 * Um indicador mensal de um serviço da empresa (vendas faturadas, disponibilidade, notas emitidas...), como a API da
 * WXN devolve. A primeira série é a principal; as outras complementam (por exemplo, as notas rejeitadas).
 *
 * @param unidade MOEDA (reais), PERCENTUAL (0 a 100) ou QUANTIDADE
 * @param meta    o valor combinado em contrato, quando há (por exemplo, 99,5% de disponibilidade); null quando não há
 */
public record Indicador(
		String codigo,
		String titulo,
		String unidade,
		Double meta,
		List<Serie> series) {

	/** {@code mes} no formato AAAA-MM. */
	public record Ponto(String mes, double valor) {
	}

	public record Serie(String nome, List<Ponto> pontos) {
	}
}
