package br.com.wxnchatbot.backend.relatorio;

import java.text.Normalizer;
import java.util.List;
import java.util.regex.Pattern;

/**
 * O que um relatório da Lily mostra, já pronto para as três saídas: o gráfico (PNG), a planilha (XLSX) e o painel na
 * web. Fica guardado como JSON no banco, então o link mostra sempre o que foi mandado ao cliente, mesmo que os dados
 * mudem depois.
 *
 * @param unidade MOEDA, PERCENTUAL ou QUANTIDADE das séries; null num relatório só de tabela (faturas, serviços)
 * @param meta    a linha de meta do gráfico (por exemplo, 99,5% de disponibilidade); null quando não há
 * @param tipo    o desenho do gráfico; null nos relatórios antigos, que usam o automático (veja {@link #tipoDoGrafico})
 */
public record ConteudoDoRelatorio(
		String titulo,
		String subtitulo,
		String unidade,
		Double meta,
		List<Serie> series,
		List<Destaque> destaques,
		Tabela tabela,
		TipoDeGrafico tipo) {

	private static final Pattern MES = Pattern.compile("\\d{4}-\\d{2}");
	/** Rótulos (sem acento) que seguem a ordem do tempo: "Semana 2", "1º trimestre", "T3", "05/11", "2025", "segunda". */
	private static final Pattern PASSO_DO_TEMPO = Pattern.compile("\\d+([ºª°/.:h-].*|\\s+(semana|quinzena|bi|tri|quadri|se)\\w*.*)?"
			+ "|(semana|quinzena|bimestre|trimestre|quadrimestre|semestre)(\\W.*)?|(sem|dia|bim|tri|ano|q|t)\\W*\\d.*"
			+ "|(segunda|terca|quarta|quinta|sexta|sabado|domingo|seg|ter|qua|qui|sex|sab|dom)(\\W.*)?"
			+ "|(janeiro|fevereiro|marco|abril|maio|junho|julho|agosto|setembro|outubro|novembro|dezembro"
			+ "|jan|fev|mar|abr|mai|jun|jul|ago|set|out|nov|dez)(\\W.*)?");

	public ConteudoDoRelatorio {
		series = series == null ? List.of() : List.copyOf(series);
		destaques = destaques == null ? List.of() : List.copyOf(destaques);
	}

	/** Sem dizer o desenho: vale o automático. */
	public ConteudoDoRelatorio(String titulo, String subtitulo, String unidade, Double meta, List<Serie> series,
			List<Destaque> destaques, Tabela tabela) {
		this(titulo, subtitulo, unidade, meta, series, destaques, tabela, null);
	}

	public ConteudoDoRelatorio comTipo(TipoDeGrafico outro) {
		return new ConteudoDoRelatorio(titulo, subtitulo, unidade, meta, series, destaques, tabela, outro);
	}

	public boolean temGrafico() {
		return !series.isEmpty() && !series.get(0).pontos().isEmpty();
	}

	/** Os pontos são meses ("2026-11"), e não produtos ou regiões? */
	public boolean mesAMes() {
		return temGrafico() && series.get(0).pontos().stream().allMatch(ponto -> MES.matcher(ponto.mes()).matches());
	}

	/**
	 * Os pontos seguem a ordem do tempo (meses, semanas, trimestres)? Aí a ordem deles é parte do dado, e um ranking por
	 * valor a perderia.
	 */
	public boolean emSequencia() {
		return mesAMes() || temGrafico() && series.get(0).pontos().stream().map(ponto -> Normalizer
				.normalize(ponto.rotulo().strip().toLowerCase(), Normalizer.Form.NFD).replaceAll("\\p{M}", ""))
				.allMatch(rotulo -> PASSO_DO_TEMPO.matcher(rotulo).matches());
	}

	/** O desenho que vale: o escolhido, se serve a estes dados, ou o automático. Só quando {@link #temGrafico()}. */
	public TipoDeGrafico tipoDoGrafico() {
		return TipoDeGrafico.escolher(this, tipo);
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
