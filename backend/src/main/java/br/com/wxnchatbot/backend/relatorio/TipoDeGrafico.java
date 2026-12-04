package br.com.wxnchatbot.backend.relatorio;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Ponto;

/**
 * O desenho do gráfico. Cada pedido fica melhor num deles, e a Lily escolhe pelo formato dos dados (veja
 * {@link #automatico}); o cliente também pode pedir um ("em pizza", "em linha") e trocar no painel da web.
 */
public enum TipoDeGrafico {

	/** Um valor só, bem grande ("as vendas de novembro"). */
	NUMERO("número"),
	/** Dois valores frente a frente, com a diferença ("novembro com fevereiro"). */
	COMPARACAO("comparação"),
	/** A evolução em muitos meses, ou uma porcentagem contra a meta. */
	LINHA("linha"),
	/** Poucos períodos lado a lado. */
	BARRAS("barras"),
	/** Nomes em ordem, do maior para o menor (produtos, regiões, clientes). */
	RANKING("ranking"),
	/** Quanto cada parte é do total. */
	PIZZA("pizza");

	/** Até tantos meses (ou semanas), barras: dá para ler o valor de cada uma. Com mais, a linha mostra melhor o caminho. */
	static final int MESES_EM_BARRAS = 6;

	/** Depois do automático, a ordem em que os outros desenhos combinam com dados no tempo (meses, semanas). */
	private static final List<TipoDeGrafico> PREFERIDOS_NO_TEMPO = List.of(LINHA, BARRAS, COMPARACAO, PIZZA, RANKING, NUMERO);
	/** Depois do automático, a ordem em que os outros desenhos combinam com nomes (produtos, regiões). */
	private static final List<TipoDeGrafico> PREFERIDOS_COM_NOMES = List.of(RANKING, BARRAS, PIZZA, COMPARACAO, LINHA, NUMERO);

	private final String rotulo;

	TipoDeGrafico(String rotulo) {
		this.rotulo = rotulo;
	}

	/** O nome do desenho ("pizza", "barras"). */
	public String rotulo() {
		return rotulo;
	}

	/** Como o desenho entra numa frase da Lily: "mandei em pizza", "mandei como comparação". */
	public String naFrase() {
		return switch (this) {
			case NUMERO -> "com o número em destaque";
			case COMPARACAO -> "como comparação";
			default -> "em " + rotulo;
		};
	}

	/** Dá para mostrar estes dados neste desenho sem distorcer? */
	public boolean serve(ConteudoDoRelatorio conteudo) {
		if (!conteudo.temGrafico()) {
			return false;
		}
		List<Ponto> pontos = conteudo.series().get(0).pontos();
		boolean umaSerie = conteudo.series().size() == 1;
		return switch (this) {
			case NUMERO -> pontos.size() == 1;
			case COMPARACAO -> umaSerie && pontos.size() == 2;
			case LINHA -> pontos.size() >= 3;
			case BARRAS -> pontos.size() >= 2;
			case RANKING -> umaSerie && pontos.size() >= 2 && semNegativos(pontos);
			case PIZZA -> umaSerie && pontos.size() >= 2 && semNegativos(pontos) && formaUmTotal(conteudo.unidade(), pontos);
		};
	}

	/**
	 * Por que estes dados não ficam bem neste desenho, numa frase para o cliente ("a pizza mostra as partes de um total, e
	 * estas porcentagens não somam 100%"). Só faz sentido quando o desenho não está nos {@link #possiveis}.
	 */
	public String porQueNaoServe(ConteudoDoRelatorio conteudo) {
		List<Ponto> pontos = conteudo.temGrafico() ? conteudo.series().get(0).pontos() : List.of();
		int series = conteudo.series().size();
		boolean negativos = !semNegativos(pontos);
		return switch (this) {
			case NUMERO -> "o número em destaque mostra um valor só, e aqui são " + pontos.size() + " valores";
			case COMPARACAO -> series > 1 ? "a comparação põe frente a frente dois valores de uma série só, e aqui são " + series + " séries"
					: "a comparação põe frente a frente dois valores, e aqui são " + pontos.size();
			case LINHA -> pontos.size() < 3 ? "a linha precisa de pelo menos três pontos para mostrar um caminho"
					: "a linha mostra a evolução no tempo, e estes dados são nomes, não uma sequência de meses ou semanas";
			case BARRAS -> "as barras precisam de pelo menos dois valores para comparar";
			case RANKING -> series > 1 ? "o ranking ordena uma série só, e aqui são " + series + " séries"
					: negativos ? "o ranking não mostra valores negativos" : "o ranking precisa de pelo menos dois valores";
			case PIZZA -> series > 1 ? "a pizza divide um total só, e aqui são " + series + " séries"
					: pontos.size() < 2 ? "a pizza precisa de pelo menos duas partes"
					: negativos ? "a pizza não mostra valores negativos"
					: "PERCENTUAL".equals(conteudo.unidade()) ? "a pizza mostra as partes de um total, e estas porcentagens não somam 100%"
					: "a pizza mostra as partes de um total, e estes valores não formam um total";
		};
	}

	/** O melhor desenho para estes dados, quando o cliente não escolheu. */
	public static TipoDeGrafico automatico(ConteudoDoRelatorio conteudo) {
		int pontos = conteudo.series().get(0).pontos().size();
		if (pontos == 1) {
			return NUMERO;
		}
		if (COMPARACAO.serve(conteudo)) {
			return COMPARACAO;
		}
		if (conteudo.emSequencia()) {
			// Porcentagem (98% a 100%) pede um eixo que não começa no zero, e barra cortada engana o olho: vai em linha.
			boolean emLinha = "PERCENTUAL".equals(conteudo.unidade()) || pontos > MESES_EM_BARRAS;
			return emLinha && LINHA.serve(conteudo) ? LINHA : BARRAS;
		}
		return RANKING.serve(conteudo) ? RANKING : BARRAS;
	}

	/** O tipo que o cliente pediu, se ele serve a estes dados; senão, o automático. */
	public static TipoDeGrafico escolher(ConteudoDoRelatorio conteudo, TipoDeGrafico pedido) {
		return pedido != null && possiveis(conteudo).contains(pedido) ? pedido : automatico(conteudo);
	}

	/** Os desenhos que vale oferecer para estes dados: os que servem, menos a linha ligando nomes sem ordem (produtos). */
	public static List<TipoDeGrafico> possiveis(ConteudoDoRelatorio conteudo) {
		return Arrays.stream(values()).filter(tipo -> tipo.serve(conteudo) && (tipo != LINHA || conteudo.emSequencia())).toList();
	}

	/**
	 * Os desenhos possíveis na ordem em que a Lily oferece: o automático primeiro, depois os que mais combinam com estes
	 * dados (no tempo, linha e barras; com nomes, ranking e barras). "Outro gráfico" passa para o seguinte desta lista.
	 */
	public static List<TipoDeGrafico> alternativas(ConteudoDoRelatorio conteudo) {
		List<TipoDeGrafico> possiveis = possiveis(conteudo);
		if (possiveis.isEmpty()) {
			return List.of();
		}
		List<TipoDeGrafico> ordem = new ArrayList<>(List.of(automatico(conteudo)));
		(conteudo.emSequencia() ? PREFERIDOS_NO_TEMPO : PREFERIDOS_COM_NOMES).stream()
				.filter(tipo -> possiveis.contains(tipo) && !ordem.contains(tipo))
				.forEach(ordem::add);
		return List.copyOf(ordem);
	}

	/** O desenho que vem depois do atual nas {@link #alternativas} (dá a volta); vazio se só um serve a estes dados. */
	public static Optional<TipoDeGrafico> seguinte(ConteudoDoRelatorio conteudo) {
		List<TipoDeGrafico> opcoes = alternativas(conteudo);
		if (opcoes.size() < 2) {
			return Optional.empty();
		}
		int atual = opcoes.indexOf(conteudo.tipoDoGrafico());
		return Optional.of(opcoes.get((atual + 1) % opcoes.size()));
	}

	/** O tipo pelo nome ("PIZZA"), sem erro quando o nome não existe. */
	public static Optional<TipoDeGrafico> ler(String nome) {
		return nome == null ? Optional.empty()
				: Arrays.stream(values()).filter(tipo -> tipo.name().equalsIgnoreCase(nome.strip())).findFirst();
	}

	/** "barras, ranking ou pizza": os nomes dos desenhos numa frase. */
	public static String lista(List<TipoDeGrafico> tipos) {
		List<String> nomes = tipos.stream().map(TipoDeGrafico::rotulo).toList();
		return nomes.size() <= 1 ? String.join("", nomes)
				: String.join(", ", nomes.subList(0, nomes.size() - 1)) + " ou " + nomes.get(nomes.size() - 1);
	}

	private static boolean semNegativos(List<Ponto> pontos) {
		return pontos.stream().allMatch(ponto -> ponto.valor() >= 0);
	}

	/** Pizza só existe com partes de um total: valores que se somam, ou porcentagens que fecham 100%. */
	private static boolean formaUmTotal(String unidade, List<Ponto> pontos) {
		double soma = pontos.stream().mapToDouble(Ponto::valor).sum();
		return "PERCENTUAL".equals(unidade) ? Math.abs(soma - 100) <= 1.5 : soma > 0;
	}
}
