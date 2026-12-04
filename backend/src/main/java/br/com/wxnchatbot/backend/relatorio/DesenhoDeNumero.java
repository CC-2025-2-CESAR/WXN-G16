package br.com.wxnchatbot.backend.relatorio;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.geom.Ellipse2D;
import java.util.ArrayList;
import java.util.List;

import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Destaque;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Ponto;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Serie;

/**
 * Um valor só: um cartão azul com o número enorme. Porcentagem ganha uma régua até 100%, e os números que completam a
 * história (a meta, as notas rejeitadas, a taxa do mês) vão em cartões menores embaixo.
 */
final class DesenhoDeNumero {

	private static final Color CLARO = Folha.transparente(Color.WHITE, 215);
	private static final Color VIDRO = Folha.transparente(Color.WHITE, 32);
	private static final int EXTRAS = 3;
	/** Acima disso a régua fica cheia e não diz nada: a distância da meta, escrita, diz. */
	private static final double REGUA_ATE = 95;

	private DesenhoDeNumero() {
	}

	static void desenhar(Folha folha, ConteudoDoRelatorio conteudo) {
		Ponto ponto = conteudo.series().get(0).pontos().get(0);
		String unidade = conteudo.unidade();
		List<Destaque> extras = extras(conteudo);
		boolean comRegua = "PERCENTUAL".equals(unidade) && ponto.valor() >= 0 && ponto.valor() <= REGUA_ATE;

		folha.g.setColor(Folha.AZUL);
		folha.g.fillRect(0, 0, Folha.LADO, Folha.LADO);
		folha.g.setColor(Folha.transparente(Color.WHITE, 20));
		folha.g.setStroke(new BasicStroke(90f));
		folha.g.draw(new Ellipse2D.Double(690, -250, 640, 640));

		// Sem nada embaixo do número, o conjunto desce para o meio do cartão.
		double y = 250 + (extras.isEmpty() && !comRegua ? 130 : 0);
		Font titulo = folha.queCaibaEm(2, conteudo.titulo(), Folha.forte(50), 38, 860);
		for (String linha : folha.quebrar(conteudo.titulo(), titulo, 860, 2)) {
			folha.texto(linha, titulo, Color.WHITE, Folha.MARGEM, y);
			y += titulo.getSize() + 10;
		}
		folha.texto(folha.cortar(DesenhoDeComparacao.nome(ponto), Folha.normal(38), 900), Folha.normal(38), CLARO, Folha.MARGEM, y + 4);

		String valor = FormatoBr.valor(ponto.valor(), unidade);
		Font enorme = folha.queCaiba(valor, Folha.forte(210), 80, Folha.DIREITA - Folha.MARGEM);
		y += 62 + enorme.getSize() * 0.95;
		folha.texto(valor, enorme, Color.WHITE, Folha.MARGEM - enorme.getSize() * 0.04, y);
		// A vírgula desce abaixo da linha: quanto maior o número, mais o nome da série se afasta.
		y += 46 + enorme.getSize() * 0.16;
		folha.texto(folha.cortar(conteudo.series().get(0).nome(), Folha.normal(34), 900), Folha.normal(34), CLARO, Folha.MARGEM, y);

		if (comRegua) {
			regua(folha, ponto.valor(), conteudo.meta(), y + 46);
			y += 140;
		}
		if (!extras.isEmpty()) {
			cartoes(folha, extras, Math.min(y + 56, Folha.LADO - 92 - 168));
		}
	}

	/**
	 * Os números dos cartões de baixo: as outras séries do mesmo mês; com meta, ela e a distância até ela; sem meta, os
	 * destaques do relatório que não repetem o que já está escrito.
	 */
	static List<Destaque> extras(ConteudoDoRelatorio conteudo) {
		String unidade = conteudo.unidade();
		double valor = conteudo.series().get(0).pontos().get(0).valor();
		List<Destaque> extras = new ArrayList<>();
		for (Serie serie : conteudo.series().subList(1, conteudo.series().size())) {
			extras.add(new Destaque(serie.nome(), FormatoBr.valor(serie.pontos().get(0).valor(), unidade), null));
		}
		if (conteudo.meta() != null) {
			extras.add(new Destaque("Meta", FormatoBr.valor(conteudo.meta(), unidade), null));
			if (valor != conteudo.meta()) {
				double distancia = Math.abs(valor - conteudo.meta());
				extras.add(new Destaque(valor > conteudo.meta() ? "Acima da meta" : "Abaixo da meta",
						"PERCENTUAL".equals(unidade) ? FormatoBr.pontosPercentuais(distancia) : FormatoBr.valor(distancia, unidade), null));
			}
		} else {
			String principal = FormatoBr.valor(valor, unidade);
			for (Destaque destaque : conteudo.destaques()) {
				boolean repetido = destaque.valor().equals(principal)
						|| extras.stream().anyMatch(e -> e.valor().equals(destaque.valor()) || e.rotulo().equals(destaque.rotulo()));
				if (!repetido) {
					extras.add(destaque);
				}
			}
		}
		return extras.subList(0, Math.min(EXTRAS, extras.size()));
	}

	private static void regua(Folha folha, double valor, Double meta, double y) {
		double largura = Folha.DIREITA - Folha.MARGEM;
		folha.cartao(Folha.MARGEM, y, largura, 40, 20, Folha.transparente(Color.WHITE, 60));
		folha.cartao(Folha.MARGEM, y, Math.max(40, largura * valor / 100), 40, 20, Color.WHITE);
		folha.texto("0%", Folha.normal(28), CLARO, Folha.MARGEM, y + 78);
		folha.aDireita("100%", Folha.normal(28), CLARO, Folha.DIREITA, y + 78);
		if (meta != null && meta > 0 && meta < 100) {
			double x = Folha.MARGEM + largura * meta / 100;
			folha.cartao(x - 4, y - 10, 8, 60, 4, Folha.TEXTO);
			if (meta > 14 && meta < 84) {
				folha.centrado("meta", Folha.normal(28), CLARO, x, y + 78);
			}
		}
	}

	private static void cartoes(Folha folha, List<Destaque> extras, double y) {
		double espaco = 20;
		double largura = (Folha.DIREITA - Folha.MARGEM - espaco * (extras.size() - 1)) / extras.size();
		double interno = largura - 56;
		Font rotulo = folha.queCaiba(extras.stream().map(Destaque::rotulo).toList(), Folha.normal(30), 22, interno);
		Font valor = folha.queCaiba(extras.stream().map(Destaque::valor).toList(), Folha.forte(56), 28, interno);
		for (int i = 0; i < extras.size(); i++) {
			double x = Folha.MARGEM + i * (largura + espaco);
			folha.cartao(x, y, largura, 168, 28, VIDRO);
			folha.texto(folha.cortar(extras.get(i).rotulo(), rotulo, interno), rotulo, CLARO, x + 28, y + 58);
			folha.texto(folha.cortar(extras.get(i).valor(), valor, interno), valor, Color.WHITE, x + 28, y + 124);
		}
	}
}
