package br.com.wxnchatbot.backend.relatorio;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Ponto;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Serie;

/** A evolução em linha: o caminho dos meses, com o último valor e o maior escritos, e a meta tracejada. */
final class DesenhoDeLinha {

	private static final float GROSSURA = 7f;
	/** Até tantos pontos, cada um ganha uma bolinha; com mais, elas virariam um cordão. */
	private static final int PONTOS_COM_BOLINHA = 13;
	/** A distância mínima entre os valores escritos no fim de cada linha. */
	private static final double ENTRE_VALORES = 36;

	private DesenhoDeLinha() {
	}

	static void desenhar(Folha folha, ConteudoDoRelatorio conteudo, double topo, double base) {
		Optional<Serie> miuda = Quadro.miuda(conteudo.series());
		List<Serie> series = conteudo.series().stream().filter(s -> miuda.isEmpty() || s != miuda.get()).toList();
		String unidade = conteudo.unidade();
		List<Ponto> primeira = series.get(0).pontos();
		Escala escala = Escala.de(series, unidade, conteudo.meta(), false);
		double alto = topo + Quadro.cabecalho(folha, series, miuda, Quadro.meta(conteudo), topo);

		double esquerda = Folha.MARGEM + Quadro.larguraDoEixo(folha, escala, unidade);
		Font doFim = Folha.forte(28);
		List<String> ultimos = series.stream().map(s -> FormatoBr.curto(s.pontos().getLast().valor(), unidade)).toList();
		double larguraDosUltimos = ultimos.stream().mapToDouble(t -> folha.largura(t, doFim)).max().orElse(0);
		Quadro quadro = new Quadro(folha, esquerda,
				series.size() == 1 ? Folha.DIREITA : direitaComValores(esquerda, primeira.size(), larguraDosUltimos), alto + 46,
				base - Quadro.NOMES - Quadro.alturaDaMiuda(miuda), escala, primeira.size());
		quadro.grade(unidade, true);
		quadro.meta(conteudo.meta());

		// O fundo azulado só com uma série e o eixo começando no zero: num eixo cortado ele exageraria a diferença.
		if (series.size() == 1 && escala.minimo() == 0) {
			area(quadro, primeira);
		}
		for (int s = series.size() - 1; s >= 0; s--) {
			linha(quadro, series.get(s).pontos(), Folha.PALETA.get(s));
		}
		if (series.size() == 1) {
			valores(quadro, primeira, unidade);
		} else {
			valoresNoFim(quadro, series, ultimos, doFim);
		}
		quadro.nomes(conteudo);
		miuda.ifPresent(serie -> quadro.desenharMiuda(serie, unidade, base));
	}

	private static Path2D caminho(Quadro quadro, List<Ponto> pontos) {
		Path2D caminho = new Path2D.Double();
		for (int i = 0; i < pontos.size(); i++) {
			double x = quadro.centro(i);
			double y = quadro.y(pontos.get(i).valor());
			if (i == 0) {
				caminho.moveTo(x, y);
			} else {
				caminho.lineTo(x, y);
			}
		}
		return caminho;
	}

	private static void area(Quadro quadro, List<Ponto> pontos) {
		Path2D area = caminho(quadro, pontos);
		area.lineTo(quadro.centro(pontos.size() - 1), quadro.base());
		area.lineTo(quadro.centro(0), quadro.base());
		area.closePath();
		quadro.folha().g.setPaint(new GradientPaint(0, (float) quadro.topo(), Folha.transparente(Folha.AZUL, 56), 0,
				(float) quadro.base(), Folha.transparente(Folha.AZUL, 8)));
		quadro.folha().g.fill(area);
	}

	private static void linha(Quadro quadro, List<Ponto> pontos, Color cor) {
		Folha folha = quadro.folha();
		folha.g.setColor(cor);
		folha.g.setStroke(new BasicStroke(GROSSURA, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		folha.g.draw(caminho(quadro, pontos));
		for (int i = 0; i < pontos.size(); i++) {
			boolean ultimo = i == pontos.size() - 1;
			if (ultimo || pontos.size() <= PONTOS_COM_BOLINHA) {
				double y = quadro.y(pontos.get(i).valor());
				folha.bolinha(quadro.centro(i), y, ultimo ? 19 : 12, Folha.FUNDO);
				folha.bolinha(quadro.centro(i), y, ultimo ? 14 : 8, cor);
			}
		}
	}

	/**
	 * Uma linha só: o último valor, em destaque, e o maior. Um número em cada ponto viraria ruído, e a tabela do painel tem
	 * todos. O último fica em cima do ponto ou, quando a linha vem descendo e passaria pelo texto, embaixo dele.
	 */
	private static void valores(Quadro quadro, List<Ponto> pontos, String unidade) {
		Folha folha = quadro.folha();
		int ultimo = pontos.size() - 1;
		Font fonte = Folha.forte(36);
		String texto = escrever(pontos.get(ultimo).valor(), unidade);
		double largura = folha.largura(texto, fonte);
		double direita = Math.min(quadro.centro(ultimo) + 20, Folha.DIREITA);
		double y = quadro.y(pontos.get(ultimo).valor());
		double[] trecho = alturasDaLinha(quadro, pontos, direita - largura - 10);
		boolean livreEmCima = trecho[0] >= y - 10;
		boolean livreEmbaixo = trecho[1] <= y + 10 && y + 70 < quadro.base();
		double linhaDoTexto = livreEmCima ? y - 32 : livreEmbaixo ? y + 60 : trecho[0] - 30;
		folha.texto(texto, fonte, Folha.TEXTO, direita - largura, linhaDoTexto);
		Rectangle2D doUltimo = new Rectangle2D.Double(direita - largura - 14, linhaDoTexto - 38, largura + 28, 52);

		int maior = Quadro.indiceDoMaior(pontos);
		Font menor = Folha.normal(28);
		String doMaior = escrever(pontos.get(maior).valor(), unidade);
		double larguraDoMaior = folha.largura(doMaior, menor);
		double xDoMaior = Math.max(quadro.esquerda(), Math.min(Folha.DIREITA - larguraDoMaior, quadro.centro(maior) - larguraDoMaior / 2));
		double yDoMaior = quadro.y(pontos.get(maior).valor()) - 24;
		if (maior != ultimo && !doUltimo.intersects(xDoMaior, yDoMaior - 26, larguraDoMaior, 32)) {
			folha.texto(doMaior, menor, Folha.SUAVE, xDoMaior, yDoMaior);
		}
	}

	/** Quantidade cabe inteira ("8.950"); dinheiro vai curto ("R$ 312 mil"), e o valor completo está nos destaques. */
	private static String escrever(double valor, String unidade) {
		return "MOEDA".equals(unidade) ? FormatoBr.curto(valor, unidade) : FormatoBr.valor(valor, unidade);
	}

	/** O ponto mais alto e o mais baixo (na tela) por onde a linha passa de {@code x} até o fim dela. */
	private static double[] alturasDaLinha(Quadro quadro, List<Ponto> pontos, double x) {
		double alto = quadro.y(pontos.getLast().valor());
		double baixo = alto;
		for (int i = pontos.size() - 1; i > 0 && quadro.centro(i) > x; i--) {
			double yDireita = quadro.y(pontos.get(i).valor());
			double yEsquerda = quadro.y(pontos.get(i - 1).valor());
			double parte = Math.min(1, (quadro.centro(i) - x) / quadro.faixa());
			double yNoTrecho = yDireita + (yEsquerda - yDireita) * parte;
			alto = Math.min(alto, Math.min(yDireita, yNoTrecho));
			baixo = Math.max(baixo, Math.max(yDireita, yNoTrecho));
		}
		return new double[] { alto, baixo };
	}

	/** Até onde a área do gráfico pode ir para o último valor de cada linha caber à direita do último ponto. */
	private static double direitaComValores(double esquerda, int pontos, double larguraDosValores) {
		double ultimoCentro = Folha.DIREITA - larguraDosValores - 28;
		double direita = esquerda + (ultimoCentro - esquerda) / (1 - 0.5 / pontos);
		return Math.min(Folha.DIREITA, direita);
	}

	/** Com mais de uma linha, o último valor de cada uma fica à direita dela; os que ficariam encavalados se afastam. */
	private static void valoresNoFim(Quadro quadro, List<Serie> series, List<String> textos, Font fonte) {
		int ultimo = series.get(0).pontos().size() - 1;
		List<Integer> ordem = new ArrayList<>();
		for (int s = 0; s < series.size(); s++) {
			ordem.add(s);
		}
		ordem.sort(Comparator.comparingDouble(s -> quadro.y(series.get(s).pontos().get(ultimo).valor())));
		double[] alturas = ordem.stream().mapToDouble(s -> quadro.y(series.get(s).pontos().get(ultimo).valor()) + 10).toArray();
		for (int i = 1; i < alturas.length; i++) {
			alturas[i] = Math.max(alturas[i], alturas[i - 1] + ENTRE_VALORES);
		}
		double limite = quadro.base();
		for (int i = alturas.length - 1; i >= 0; i--) {
			alturas[i] = Math.min(alturas[i], limite);
			limite = alturas[i] - ENTRE_VALORES;
		}
		for (int i = 0; i < alturas.length; i++) {
			quadro.folha().texto(textos.get(ordem.get(i)), fonte, Folha.TEXTO, quadro.centro(ultimo) + 26, alturas[i]);
		}
	}
}
