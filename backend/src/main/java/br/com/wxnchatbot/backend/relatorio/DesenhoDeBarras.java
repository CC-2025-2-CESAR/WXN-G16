package br.com.wxnchatbot.backend.relatorio;

import java.awt.Color;
import java.awt.Font;
import java.util.List;
import java.util.Optional;
import java.util.function.DoubleFunction;

import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Ponto;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Serie;

/** Colunas lado a lado, com o valor escrito em cima de cada uma. Mês a mês, o mais recente vem destacado. */
final class DesenhoDeBarras {

	private static final double GROSSURA_MAXIMA = 88;
	private static final double GROSSURA_MAXIMA_EM_GRUPO = 116;
	private static final double ESPACO_NO_GRUPO = 6;

	/** O jeito de escrever os valores em cima das colunas, e a nota que diz a medida quando ela não vai em cada um. */
	private record Escrita(DoubleFunction<String> texto, Font fonte, String nota) {
	}

	private DesenhoDeBarras() {
	}

	static void desenhar(Folha folha, ConteudoDoRelatorio conteudo, double topo, double base) {
		Optional<Serie> miuda = Quadro.miuda(conteudo.series());
		List<Serie> series = conteudo.series().stream().filter(s -> miuda.isEmpty() || s != miuda.get()).toList();
		String unidade = conteudo.unidade();
		List<Ponto> primeira = series.get(0).pontos();
		boolean sequencia = conteudo.emSequencia();
		Escala escala = Escala.de(series, unidade, conteudo.meta(), true);
		double alto = topo + Quadro.cabecalho(folha, series, miuda, Quadro.meta(conteudo), topo);

		double faixaCheia = (double) (Folha.DIREITA - Folha.MARGEM) / primeira.size();
		double grossuraCheia = grossura(faixaCheia, series.size());
		Optional<Escrita> escrita = escrita(folha, series, unidade,
				series.size() > 1 ? grossuraCheia + ESPACO_NO_GRUPO - 2 : faixaCheia - 14);
		if (escrita.isPresent() && escrita.get().nota() != null) {
			folha.texto(escrita.get().nota(), Folha.normal(26), Folha.SUAVE, Folha.MARGEM, alto + 24);
			alto += 34;
		}
		// Com o valor em todas as colunas, o eixo com números fica dispensado.
		double esquerda = Folha.MARGEM + (escrita.isPresent() ? 0 : Quadro.larguraDoEixo(folha, escala, unidade));
		Quadro quadro = new Quadro(folha, esquerda, Folha.DIREITA, alto + 52, base - Quadro.NOMES - Quadro.alturaDaMiuda(miuda), escala,
				primeira.size());
		quadro.grade(unidade, escrita.isEmpty());

		double grossura = grossura(quadro.faixa(), series.size());
		double larguraDoGrupo = series.size() * grossura + (series.size() - 1) * ESPACO_NO_GRUPO;
		for (int i = 0; i < primeira.size(); i++) {
			for (int s = 0; s < series.size(); s++) {
				double valor = series.get(s).pontos().get(i).valor();
				double x = quadro.centro(i) - larguraDoGrupo / 2 + s * (grossura + ESPACO_NO_GRUPO);
				folha.coluna(x, quadro.y(escala.base()), quadro.y(valor), grossura,
						cor(series.size(), s, sequencia && i < primeira.size() - 1));
			}
		}
		quadro.meta(conteudo.meta());
		// Os valores por último: a linha da meta passa atrás deles.
		escrita.ifPresent(e -> {
			for (int i = 0; i < primeira.size(); i++) {
				for (int s = 0; s < series.size(); s++) {
					double valor = series.get(s).pontos().get(i).valor();
					double centro = quadro.centro(i) - larguraDoGrupo / 2 + s * (grossura + ESPACO_NO_GRUPO) + grossura / 2;
					valor(quadro, e, valor, centro);
				}
			}
		});
		quadro.nomes(conteudo);
		miuda.ifPresent(serie -> quadro.desenharMiuda(serie, unidade, base));
	}

	private static double grossura(double faixa, int series) {
		return series == 1 ? Math.min(GROSSURA_MAXIMA, faixa * 0.66)
				: Math.min(GROSSURA_MAXIMA_EM_GRUPO, (faixa * 0.82 - ESPACO_NO_GRUPO * (series - 1)) / series);
	}

	private static Color cor(int series, int serie, boolean passado) {
		return series > 1 ? Folha.PALETA.get(serie) : passado ? Folha.AZUL_CLARO : Folha.AZUL;
	}

	private static void valor(Quadro quadro, Escrita escrita, double valor, double centro) {
		Folha folha = quadro.folha();
		String texto = escrita.texto().apply(valor);
		int letra = escrita.fonte().getSize();
		double ponta = quadro.y(valor);
		double y = valor < 0 ? ponta + letra + 4 : Math.min(ponta, quadro.base() - 4) - 14;
		double largura = folha.largura(texto, escrita.fonte());
		// Um fundo branco atrás: a linha da meta pode passar bem ali.
		folha.cartao(centro - largura / 2 - 4, y - letra * 0.8, largura + 8, letra * 0.92, 4, Folha.transparente(Folha.FUNDO, 220));
		folha.texto(texto, escrita.fonte(), Folha.TEXTO, centro - largura / 2, y);
	}

	/**
	 * Do mais completo ao mais curto, até caber em cima das colunas: "R$ 268.310,00", "R$ 268 mil" e, com muitas delas,
	 * "268" com a nota "Valores em R$ mil". Vazio quando nem assim cabe: aí o eixo ganha os números.
	 */
	private static Optional<Escrita> escrita(Folha folha, List<Serie> series, String unidade, double largura) {
		List<Double> valores = series.stream().flatMap(s -> s.pontos().stream()).map(Ponto::valor).toList();
		double maior = valores.stream().mapToDouble(Math::abs).max().orElse(0);
		boolean moeda = "MOEDA".equals(unidade);
		boolean porcentagem = "PERCENTUAL".equals(unidade);
		double divisor = porcentagem ? 1 : maior >= 999_500 ? 1_000_000 : maior >= 9_950 ? 1_000 : 1;
		String grandeza = divisor == 1 ? "" : divisor == 1_000 ? "mil" : "milhões";
		String nota = porcentagem ? "Valores em %" : ("Valores em " + (moeda ? "R$ " : "") + grandeza).strip();
		int casas = porcentagem ? 2 : maior / divisor >= 100 ? 0 : divisor == 1 ? 2 : 1;
		return tentar(folha, valores, v -> FormatoBr.valor(v, unidade), 28, null, largura)
				.or(() -> moeda && divisor == 1 ? tentar(folha, valores, FormatoBr::moedaSemCentavos, 26, null, largura) : Optional.empty())
				.or(() -> tentar(folha, valores, v -> FormatoBr.curto(v, unidade), 26, null, largura))
				.or(() -> tentar(folha, valores, v -> FormatoBr.numero(v / divisor, casas), 22,
						moeda || porcentagem || divisor > 1 ? nota : null, largura));
	}

	private static Optional<Escrita> tentar(Folha folha, List<Double> valores, DoubleFunction<String> texto, int minimo, String nota,
			double largura) {
		return folha.seCouber(valores.stream().map(texto::apply).toList(), Folha.forte(34), minimo, largura)
				.map(fonte -> new Escrita(texto, fonte, nota));
	}
}
