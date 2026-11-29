package br.com.wxnchatbot.backend.relatorio;

import java.util.List;

/**
 * O que um relatório da Lily mostra, já pronto para as três saídas: o gráfico (PNG), a planilha (XLSX) e o painel na
 * web. Fica guardado como JSON no banco, então o link mostra sempre o que foi mandado ao cliente, mesmo que os dados
 * mudem depois.
 *
 * @param unidade MOEDA, PERCENTUAL ou QUANTIDADE das séries; null num relatório só de tabela (faturas, serviços)
 * @param meta    a linha de meta do gráfico (por exemplo, 99,5% de disponibilidade); null quando não há
 */
public record ConteudoDoRelatorio(
		String titulo,
		String subtitulo,
		String unidade,
		Double meta,
		List<Serie> series,
		List<Destaque> destaques,
		Tabela tabela) {

	public ConteudoDoRelatorio {
		series = series == null ? List.of() : List.copyOf(series);
		destaques = destaques == null ? List.of() : List.copyOf(destaques);
	}

	public boolean temGrafico() {
		return !series.isEmpty() && !series.get(0).pontos().isEmpty();
	}

	/** {@code mes} no formato AAAA-MM; {@code rotulo} como aparece no eixo ("jun/26"). */
	public record Ponto(String mes, String rotulo, double valor) {
	}

	public record Serie(String nome, List<Ponto> pontos) {
	}

	/** Um número em destaque no topo do painel ("Total no período", "R$ 1.386.420,00"). */
	public record Destaque(String rotulo, String valor, String detalhe) {
	}

	public record Tabela(List<String> colunas, List<List<Celula>> linhas) {
	}

	/**
	 * Uma célula da tabela: o texto como aparece na tela e, quando é número, o valor para a planilha (que guarda o
	 * número de verdade, para dar para somar).
	 *
	 * @param formato TEXTO, MOEDA, PERCENTUAL (valor em pontos percentuais) ou QUANTIDADE
	 */
	public record Celula(String texto, Double numero, String formato) {

		public static Celula texto(String texto) {
			return new Celula(texto, null, "TEXTO");
		}

		public static Celula numero(double numero, String formato) {
			return new Celula(FormatoBr.valor(numero, formato), numero, formato);
		}
	}
}
