package br.com.wxnchatbot.backend.relatorio;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A folha em que os gráficos são desenhados: um quadrado de 1080 pixels, que enche a conversa do celular, com as cores e
 * as letras da WXN. As medidas estão em 3x: uma letra de 30 aqui aparece com uns 10 no chat, sem precisar ampliar.
 */
final class Folha {

	static final int LADO = 1080;
	static final int MARGEM = 60;
	static final int DIREITA = LADO - MARGEM;

	static final Color FUNDO = Color.WHITE;
	static final Color TEXTO = new Color(0x142337);
	static final Color SUAVE = new Color(0x5b6b7d);
	static final Color GRADE = new Color(0xe2e9f2);
	static final Color CARTAO = new Color(0xf3f6fc);
	static final Color AZUL = new Color(0x0049ff);
	static final Color AZUL_CLARO = new Color(0xa8c0ff);
	static final Color TRILHO = new Color(0xe6edff);
	static final Color META = new Color(0xd92d3a);
	/** A fatia "Outros": cinza de propósito, porque não é mais uma categoria. */
	static final Color OUTROS = new Color(0x8795a6);

	/**
	 * As cores das séries e das fatias, sempre nesta ordem. Ela foi conferida para daltonismo (cada cor contra a vizinha,
	 * e a última contra a primeira, que se encostam na pizza): não troque nem embaralhe sem conferir de novo. As mesmas
	 * cores estão no painel da web (frontend/src/relatorio/relatorio.css).
	 */
	static final List<Color> PALETA = List.of(AZUL, new Color(0x00b894), new Color(0xf47230), new Color(0xb5179e),
			new Color(0xf2a600), new Color(0xee7fac));

	final Graphics2D g;

	Folha(Graphics2D g) {
		this.g = g;
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
	}

	static Font normal(int tamanho) {
		return new Font(Font.SANS_SERIF, Font.PLAIN, tamanho);
	}

	static Font forte(int tamanho) {
		return new Font(Font.SANS_SERIF, Font.BOLD, tamanho);
	}

	// Texto ----------------------------------------------------------------------------------------------------------

	double largura(String texto, Font fonte) {
		return g.getFontMetrics(fonte).stringWidth(texto);
	}

	void texto(String texto, Font fonte, Color cor, double x, double y) {
		g.setFont(fonte);
		g.setColor(cor);
		g.drawString(texto, (float) x, (float) y);
	}

	void centrado(String texto, Font fonte, Color cor, double centro, double y) {
		texto(texto, fonte, cor, centro - largura(texto, fonte) / 2, y);
	}

	void aDireita(String texto, Font fonte, Color cor, double direita, double y) {
		texto(texto, fonte, cor, direita - largura(texto, fonte), y);
	}

	/** Centrado, mas sem passar das margens da folha. */
	void centradoNaFolha(String texto, Font fonte, Color cor, double centro, double y) {
		double largura = largura(texto, fonte);
		texto(texto, fonte, cor, Math.max(MARGEM, Math.min(DIREITA - largura, centro - largura / 2)), y);
	}

	/** A maior letra, entre o mínimo e a dada, em que todos os textos cabem; vazio se nem a mínima resolve. */
	Optional<Font> seCouber(List<String> textos, Font fonte, int minimo, double larguraMaxima) {
		Font achada = queCaiba(textos, fonte, minimo, larguraMaxima);
		return textos.stream().allMatch(t -> largura(t, achada) <= larguraMaxima) ? Optional.of(achada) : Optional.empty();
	}

	/** A maior letra, entre o mínimo e a dada, em que o texto cabe inteiro em tantas linhas. */
	Font queCaibaEm(int linhas, String texto, Font fonte, int minimo, double larguraMaxima) {
		Font atual = fonte;
		while (atual.getSize() > minimo && quebrar(texto, atual, larguraMaxima, linhas).getLast().endsWith("…")) {
			atual = atual.deriveFont((float) atual.getSize() - 2);
		}
		return atual;
	}

	/** A maior letra, entre o mínimo e a dada, em que todos os textos cabem na largura. */
	Font queCaiba(List<String> textos, Font fonte, int minimo, double larguraMaxima) {
		Font atual = fonte;
		while (atual.getSize() > minimo) {
			Font daVez = atual;
			if (textos.stream().allMatch(t -> largura(t, daVez) <= larguraMaxima)) {
				break;
			}
			atual = atual.deriveFont((float) atual.getSize() - 1);
		}
		return atual;
	}

	Font queCaiba(String texto, Font fonte, int minimo, double larguraMaxima) {
		return queCaiba(List.of(texto), fonte, minimo, larguraMaxima);
	}

	/** O texto inteiro, ou cortado com "…" para caber. */
	String cortar(String texto, Font fonte, double larguraMaxima) {
		if (largura(texto, fonte) <= larguraMaxima) {
			return texto;
		}
		String cortado = texto;
		while (!cortado.isEmpty() && largura(cortado.stripTrailing() + "…", fonte) > larguraMaxima) {
			cortado = cortado.substring(0, cortado.length() - 1);
		}
		return cortado.stripTrailing() + "…";
	}

	/** Quebra em até {@code linhas} linhas, nos espaços; o que sobrar vira "…" no fim da última. */
	List<String> quebrar(String texto, Font fonte, double larguraMaxima, int linhas) {
		List<String> prontas = new ArrayList<>();
		String atual = "";
		String[] palavras = texto.strip().split("\\s+");
		for (int i = 0; i < palavras.length; i++) {
			String candidata = atual.isEmpty() ? palavras[i] : atual + " " + palavras[i];
			if (atual.isEmpty() || largura(candidata, fonte) <= larguraMaxima) {
				atual = candidata;
				continue;
			}
			if (prontas.size() == linhas - 1) {
				String resto = atual + " " + String.join(" ", List.of(palavras).subList(i, palavras.length));
				prontas.add(cortar(resto, fonte, larguraMaxima));
				return prontas;
			}
			prontas.add(cortar(atual, fonte, larguraMaxima));
			atual = palavras[i];
		}
		prontas.add(cortar(atual, fonte, larguraMaxima));
		return prontas;
	}

	// Formas ---------------------------------------------------------------------------------------------------------

	void cartao(double x, double y, double larguraDoCartao, double altura, double raio, Color cor) {
		g.setColor(cor);
		g.fill(new RoundRectangle2D.Double(x, y, larguraDoCartao, altura, raio * 2, raio * 2));
	}

	void bolinha(double centroX, double centroY, double raio, Color cor) {
		g.setColor(cor);
		g.fill(new Ellipse2D.Double(centroX - raio, centroY - raio, raio * 2, raio * 2));
	}

	void linha(double x1, double y1, double x2, double y2, Color cor, float grossura) {
		g.setColor(cor);
		g.setStroke(new BasicStroke(grossura, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(new Line2D.Double(x1, y1, x2, y2));
	}

	/** A linha da meta: tracejada, para não parecer dado. */
	void tracejada(double x1, double y, double x2, Color cor) {
		g.setColor(cor);
		g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1, new float[] { 16, 14 }, 0));
		g.draw(new Line2D.Double(x1, y, x2, y));
	}

	/** Uma coluna com a ponta arredondada e a base reta, encostada na linha do zero (para cima ou para baixo dela). */
	void coluna(double x, double yZero, double yPonta, double grossura, Color cor) {
		double altura = Math.abs(yZero - yPonta);
		if (altura < 4) {
			g.setColor(cor);
			g.fill(new RoundRectangle2D.Double(x, yPonta <= yZero ? yZero - 4 : yZero, grossura, 4, 4, 4));
			return;
		}
		double raio = Math.min(14, Math.min(altura, grossura / 2));
		double sentido = yPonta < yZero ? 1 : -1;
		Path2D forma = new Path2D.Double();
		forma.moveTo(x, yZero);
		forma.lineTo(x, yPonta + sentido * raio);
		forma.quadTo(x, yPonta, x + raio, yPonta);
		forma.lineTo(x + grossura - raio, yPonta);
		forma.quadTo(x + grossura, yPonta, x + grossura, yPonta + sentido * raio);
		forma.lineTo(x + grossura, yZero);
		forma.closePath();
		g.setColor(cor);
		g.fill(forma);
	}

	/**
	 * A legenda numa linha só: um quadradinho da cor de cada série e, se houver meta, o tracejado dela. Fora do desenho,
	 * nenhum texto dela fica em cima dos dados. Devolve a altura usada.
	 */
	double legenda(List<String> nomes, String meta, double y) {
		List<String> todos = new ArrayList<>(nomes);
		if (meta != null) {
			todos.add(meta);
		}
		if (todos.isEmpty()) {
			return 0;
		}
		double enfeites = nomes.size() * 36.0 + (meta == null ? 0 : 68) + (todos.size() - 1) * 40;
		double paraOsTextos = DIREITA - MARGEM - enfeites;
		Font fonte = normal(28);
		while (fonte.getSize() > 21 && somaDasLarguras(todos, fonte) > paraOsTextos) {
			fonte = fonte.deriveFont((float) fonte.getSize() - 1);
		}
		boolean cabe = somaDasLarguras(todos, fonte) <= paraOsTextos;
		double atual = MARGEM;
		for (int i = 0; i < todos.size(); i++) {
			boolean ehMeta = i == nomes.size();
			if (ehMeta) {
				tracejada(atual + 3, y + 18, atual + 54, META);
			} else {
				cartao(atual, y + 6, 24, 24, 6, PALETA.get(i % PALETA.size()));
			}
			atual += ehMeta ? 68 : 36;
			String texto = cabe ? todos.get(i) : cortar(todos.get(i), fonte, paraOsTextos / todos.size());
			texto(texto, fonte, TEXTO, atual, y + 28);
			atual += largura(texto, fonte) + 40;
		}
		return 52;
	}

	private double somaDasLarguras(List<String> textos, Font fonte) {
		return textos.stream().mapToDouble(t -> largura(t, fonte)).sum();
	}

	static Color transparente(Color cor, int alfa) {
		return new Color(cor.getRed(), cor.getGreen(), cor.getBlue(), alfa);
	}
}
