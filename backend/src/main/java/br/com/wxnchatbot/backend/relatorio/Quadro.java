package br.com.wxnchatbot.backend.relatorio;

import java.awt.Color;
import java.awt.Font;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Ponto;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Serie;

/** A área do gráfico de barras e do de linha: a grade, o eixo dos valores e os nomes embaixo de cada ponto. */
record Quadro(Folha folha, double esquerda, double direita, double topo, double base, Escala escala, int pontos) {

	/** O espaço dos nomes, embaixo. */
	static final int NOMES = 64;
	private static final int ALTURA_DA_MIUDA = 210;
	private static final Color COR_DA_MIUDA = Folha.PALETA.get(2);
	private static final Font LETRA_DO_EIXO = Folha.normal(26);

	double faixa() {
		return (direita - esquerda) / pontos;
	}

	double centro(int i) {
		return esquerda + faixa() * (i + 0.5);
	}

	double y(double valor) {
		return escala.y(valor, topo, base);
	}

	/** O que vem entre os destaques e o desenho: o nome da série (com a miúda embaixo) ou a legenda. Devolve a altura. */
	static double cabecalho(Folha folha, List<Serie> series, Optional<Serie> miuda, String meta, double y) {
		if (miuda.isPresent()) {
			folha.texto(series.get(0).nome(), Folha.forte(28), Folha.TEXTO, Folha.MARGEM, y + 28);
			return 40;
		}
		return folha.legenda(series.size() > 1 ? series.stream().map(Serie::nome).toList() : List.of(), meta, y);
	}

	static String meta(ConteudoDoRelatorio conteudo) {
		return conteudo.meta() == null ? null : "Meta: " + FormatoBr.valor(conteudo.meta(), conteudo.unidade());
	}

	/** O espaço dos números do eixo, à esquerda: o do mais comprido deles, e mais um respiro. */
	static double larguraDoEixo(Folha folha, Escala escala, String unidade) {
		return escala.marcas().stream().mapToDouble(marca -> folha.largura(FormatoBr.curto(marca, unidade), LETRA_DO_EIXO)).max()
				.orElse(0) + 18;
	}

	/** As linhas da grade, com os valores ao lado quando as barras não os têm escritos. */
	void grade(String unidade, boolean comValores) {
		for (double marca : escala.marcas()) {
			boolean zero = Math.abs(marca - escala.base()) < escala.passo() / 100;
			if (!comValores && !zero) {
				continue;
			}
			folha.linha(esquerda, y(marca), direita, y(marca), zero ? Folha.SUAVE : Folha.GRADE, zero && !comValores ? 3f : 2.5f);
			if (comValores) {
				folha.aDireita(FormatoBr.curto(marca, unidade), LETRA_DO_EIXO, Folha.SUAVE, esquerda - 18, y(marca) + 9);
			}
		}
	}

	void meta(Double meta) {
		if (meta != null) {
			folha.tracejada(esquerda, y(meta), direita, Folha.META);
		}
	}

	/** Um nome embaixo de um ponto, em uma ou duas linhas. */
	private record Nome(int ponto, List<String> linhas) {
	}

	/**
	 * Os nomes embaixo dos pontos. Meses que não cabem como "jan/26" viram "jan", com o ano só onde ele muda; nomes de
	 * produto e "Semana 1" quebram em duas linhas; e, do que é sequência e ainda não coube, aparece um a cada tantos (o
	 * último, sempre).
	 */
	void nomes(ConteudoDoRelatorio conteudo) {
		List<Ponto> lista = conteudo.series().get(0).pontos();
		boolean sequencia = conteudo.emSequencia();
		boolean meses = conteudo.mesAMes();
		Font fonte = Folha.normal(meses ? 28 : 25);
		boolean cabeNumaLinha = lista.stream().allMatch(p -> folha.largura(p.rotulo(), fonte) + 12 <= faixa());
		List<Nome> nomes = cabeNumaLinha ? emUmaLinha(lista, fonte) : meses ? mesesCurtos(lista, fonte) : emDuasLinhas(lista, fonte, sequencia);
		for (Nome nome : nomes) {
			boolean destaque = sequencia && nome.ponto() == lista.size() - 1;
			for (int linha = 0; linha < nome.linhas().size(); linha++) {
				folha.centradoNaFolha(nome.linhas().get(linha), destaque ? fonte.deriveFont(Font.BOLD) : fonte,
						destaque ? Folha.TEXTO : Folha.SUAVE, centro(nome.ponto()), base + 38 + linha * 28);
			}
		}
	}

	private List<Nome> emUmaLinha(List<Ponto> lista, Font fonte) {
		double maior = lista.stream().mapToDouble(p -> folha.largura(p.rotulo(), fonte)).max().orElse(0);
		return pulando(lista.size(), maior).stream().map(i -> new Nome(i, List.of(lista.get(i).rotulo()))).toList();
	}

	private List<Nome> mesesCurtos(List<Ponto> lista, Font fonte) {
		List<Nome> nomes = new ArrayList<>();
		String anoEscrito = "";
		for (int i : pulando(lista.size(), folha.largura("mai", fonte))) {
			String ano = lista.get(i).mes().substring(0, 4);
			String mes = lista.get(i).rotulo().substring(0, Math.min(3, lista.get(i).rotulo().length()));
			nomes.add(new Nome(i, ano.equals(anoEscrito) ? List.of(mes) : List.of(mes, ano)));
			anoEscrito = ano;
		}
		return nomes;
	}

	private List<Nome> emDuasLinhas(List<Ponto> lista, Font fonte, boolean sequencia) {
		List<Nome> nomes = new ArrayList<>();
		for (int i = 0; i < lista.size(); i++) {
			nomes.add(new Nome(i, folha.quebrar(lista.get(i).rotulo(), fonte, faixa() - 10, 2)));
		}
		boolean cortou = nomes.stream().anyMatch(nome -> nome.linhas().getLast().endsWith("…"));
		return cortou && sequencia ? emUmaLinha(lista, fonte) : nomes;
	}

	/** Quais pontos têm nome quando nem todos cabem: de tantos em tantos, contando do último para trás. */
	private List<Integer> pulando(int quantos, double larguraDoNome) {
		int pulo = (int) Math.max(1, Math.ceil((larguraDoNome + 12) / faixa()));
		List<Integer> indices = new ArrayList<>();
		for (int i = quantos - 1; i >= 0; i -= pulo) {
			indices.addFirst(i);
		}
		return indices;
	}

	/**
	 * De duas séries, a que é pequena demais para a escala da outra (falhas perto das sincronizações, notas rejeitadas
	 * perto das autorizadas): desenhada junto ela sumiria, então vai num gráfico próprio, embaixo.
	 */
	static Optional<Serie> miuda(List<Serie> series) {
		if (series.size() != 2) {
			return Optional.empty();
		}
		double primeira = maximo(series.get(0));
		double segunda = maximo(series.get(1));
		if (segunda < 0.2 * primeira) {
			return Optional.of(series.get(1));
		}
		return primeira < 0.2 * segunda ? Optional.of(series.get(0)) : Optional.empty();
	}

	/** Quanto da altura fica para o gráfico da série miúda. */
	static double alturaDaMiuda(Optional<Serie> miuda) {
		return miuda.isPresent() ? ALTURA_DA_MIUDA : 0;
	}

	/** O gráfico da série miúda, com a escala dela e os mesmos meses do de cima. */
	void desenharMiuda(Serie serie, String unidade, double ate) {
		double titulo = ate - ALTURA_DA_MIUDA + 62;
		folha.texto(serie.nome(), Folha.forte(28), Folha.TEXTO, Folha.MARGEM, titulo);
		double chao = ate - 4;
		double teto = titulo + 56;
		double maior = Math.max(1e-9, maximo(serie));
		List<String> valores = serie.pontos().stream().map(p -> FormatoBr.curto(p.valor(), unidade)).toList();
		Optional<Font> fonte = folha.seCouber(valores, Folha.normal(26), 18, faixa() - 8);
		folha.linha(esquerda, chao, direita, chao, Folha.GRADE, 2.5f);
		double grossura = Math.min(64, faixa() * 0.56);
		for (int i = 0; i < serie.pontos().size(); i++) {
			double valor = Math.max(0, serie.pontos().get(i).valor());
			double ponta = chao - (chao - teto) * valor / maior;
			folha.coluna(centro(i) - grossura / 2, chao, ponta, grossura, COR_DA_MIUDA);
			if (fonte.isPresent()) {
				folha.centrado(valores.get(i), fonte.get(), Folha.TEXTO, centro(i), Math.min(ponta, chao - 4) - 9);
			}
		}
	}

	static double maximo(Serie serie) {
		return serie.pontos().stream().mapToDouble(Ponto::valor).max().orElse(0);
	}

	static int indiceDoMaior(List<Ponto> pontos) {
		int maior = 0;
		for (int i = 1; i < pontos.size(); i++) {
			maior = pontos.get(i).valor() > pontos.get(maior).valor() ? i : maior;
		}
		return maior;
	}
}
