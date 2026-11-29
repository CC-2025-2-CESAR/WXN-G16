package br.com.wxnchatbot.backend.relatorio;

import java.awt.AWTError;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Optional;

import javax.imageio.ImageIO;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Ponto;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Serie;

/**
 * Desenha o gráfico de barras do relatório em PNG (1200 x 675, bom para o Telegram e o WhatsApp), com as cores da WXN.
 * O mês mais recente vem destacado; a meta, quando há, é uma linha tracejada.
 *
 * <p>O desenho usa o Java2D do próprio JDK. Se o servidor não deixar desenhar (o Azure restringe a parte gráfica do
 * Windows, por exemplo), {@link #desenhar} devolve vazio e a Lily manda só o link do painel, que também tem o gráfico.
 */
@Component
public class GraficoPng {

	private static final Logger log = LoggerFactory.getLogger(GraficoPng.class);

	static final int LARGURA = 1200;
	static final int ALTURA = 675;

	private static final Color FUNDO = Color.WHITE;
	private static final Color TEXTO = new Color(0x14, 0x23, 0x37);
	private static final Color SUAVE = new Color(0x5b, 0x6b, 0x7d);
	private static final Color GRADE = new Color(0xe8, 0xee, 0xf5);
	private static final Color AZUL = new Color(0x00, 0x49, 0xff);
	private static final Color AZUL_CLARO = new Color(0xa8, 0xc0, 0xff);
	private static final Color SEGUNDA = new Color(0x1f, 0xc1, 0x9a);
	private static final Color SEGUNDA_CLARA = new Color(0xa6, 0xe8, 0xd5);
	private static final Color META = new Color(0xe5, 0x48, 0x4d);

	private static final int ESQUERDA = 110;
	private static final int DIREITA = 48;
	private static final int TOPO = 168;
	private static final int BASE = 96;

	private volatile Boolean disponivel;
	private volatile BufferedImage simbolo;

	/** Diz se este servidor consegue desenhar (testa uma vez, com um gráfico pequeno). */
	public boolean disponivel() {
		Boolean resultado = disponivel;
		if (resultado == null) {
			ConteudoDoRelatorio teste = new ConteudoDoRelatorio("Teste", null, "QUANTIDADE", null,
					List.of(new Serie("Teste", List.of(new Ponto("2026-01", "jan/26", 1)))), null, null);
			resultado = tentar(teste).isPresent();
			disponivel = resultado;
		}
		return resultado;
	}

	/** O PNG do gráfico, ou vazio se o relatório não tem série ou se o servidor não consegue desenhar. */
	public Optional<byte[]> desenhar(ConteudoDoRelatorio conteudo) {
		if (!conteudo.temGrafico() || Boolean.FALSE.equals(disponivel)) {
			return Optional.empty();
		}
		return tentar(conteudo);
	}

	private Optional<byte[]> tentar(ConteudoDoRelatorio conteudo) {
		try {
			return Optional.of(png(conteudo));
		} catch (RuntimeException | LinkageError | AWTError | IOException e) {
			// Error de propósito (LinkageError, AWTError): é como a falta de suporte gráfico costuma aparecer.
			log.warn("Não foi possível desenhar o gráfico do relatório: {}", e.toString());
			disponivel = false;
			return Optional.empty();
		}
	}

	private byte[] png(ConteudoDoRelatorio conteudo) throws IOException {
		BufferedImage imagem = new BufferedImage(LARGURA, ALTURA, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = imagem.createGraphics();
		try {
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
			g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
			g.setColor(FUNDO);
			g.fillRect(0, 0, LARGURA, ALTURA);
			cabecalho(g, conteudo);
			barras(g, conteudo);
			g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 17));
			g.setColor(SUAVE);
			g.drawString("Dados de exemplo · Lily, assistente virtual da WXN Tecnologia", 48, ALTURA - 28);
		} finally {
			g.dispose();
		}
		ByteArrayOutputStream saida = new ByteArrayOutputStream();
		ImageIO.write(imagem, "png", saida);
		return saida.toByteArray();
	}

	private void cabecalho(Graphics2D g, ConteudoDoRelatorio conteudo) {
		g.setColor(TEXTO);
		g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 36));
		g.drawString(conteudo.titulo(), 48, 70);
		if (conteudo.subtitulo() != null) {
			g.setColor(SUAVE);
			g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 22));
			g.drawString(conteudo.subtitulo(), 48, 106);
		}
		BufferedImage marca = simbolo();
		if (marca != null) {
			g.drawImage(marca, LARGURA - 48 - 56, 34, 56, 56, null);
		}
	}

	private void barras(Graphics2D g, ConteudoDoRelatorio conteudo) {
		List<Serie> series = conteudo.series();
		Serie principal = series.get(0);
		// Uma segunda série comparável (abertos x resolvidos) vira barras lado a lado; uma bem menor (falhas, rejeições)
		// iria sumir na mesma escala, então aparece escrita embaixo de cada mês.
		Serie segunda = series.size() > 1 ? series.get(1) : null;
		boolean lado = segunda != null && maximo(segunda) >= 0.2 * maximo(principal);
		String unidade = conteudo.unidade();

		double maximo = maximo(principal);
		if (lado) {
			maximo = Math.max(maximo, maximo(segunda));
		}
		if (conteudo.meta() != null) {
			maximo = Math.max(maximo, conteudo.meta());
		}
		double minimo = 0;
		double teto;
		if ("PERCENTUAL".equals(unidade) && maximo <= 100) {
			// Disponibilidade varia entre 98 e 100: começar do zero deixaria todas as barras iguais. O eixo vai até 100,
			// em 4 passos redondos que caibam o menor valor (e a meta) com uma folga.
			double menor = principal.pontos().stream().mapToDouble(Ponto::valor).min().orElse(0);
			if (conteudo.meta() != null) {
				menor = Math.min(menor, conteudo.meta());
			}
			double passo = 25;
			for (double candidato : new double[] { 0.25, 0.5, 1, 2.5, 5, 10, 25 }) {
				if (100 - 4 * candidato <= menor - 0.2) {
					passo = candidato;
					break;
				}
			}
			minimo = 100 - 4 * passo;
			teto = 100;
		} else {
			teto = redondo(maximo, minimo);
		}

		int x0 = ESQUERDA;
		int x1 = LARGURA - DIREITA;
		int yBase = ALTURA - BASE;
		int yTopo = TOPO;
		int altura = yBase - yTopo;

		// Grade e eixo
		g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 17));
		FontMetrics medidas = g.getFontMetrics();
		for (int i = 0; i <= 4; i++) {
			double valor = minimo + (teto - minimo) * i / 4;
			int y = yBase - (int) Math.round(altura * (valor - minimo) / (teto - minimo));
			g.setColor(GRADE);
			g.setStroke(new BasicStroke(1.5f));
			g.draw(new Line2D.Double(x0, y, x1, y));
			String rotulo = FormatoBr.curto(valor, unidade);
			g.setColor(SUAVE);
			g.drawString(rotulo, x0 - 14 - medidas.stringWidth(rotulo), y + 6);
		}

		List<Ponto> pontos = principal.pontos();
		int quantidade = pontos.size();
		double faixa = (double) (x1 - x0) / quantidade;
		double larguraDaBarra = Math.min(lado ? 46 : 84, faixa * (lado ? 0.36 : 0.56));
		for (int i = 0; i < quantidade; i++) {
			boolean ultimo = i == quantidade - 1;
			double centro = x0 + faixa * i + faixa / 2;
			Ponto ponto = pontos.get(i);
			if (lado) {
				Ponto outro = segunda.pontos().get(i);
				barra(g, centro - larguraDaBarra / 2 - 3, larguraDaBarra, ponto.valor(), minimo, teto, yBase, altura,
						ultimo ? AZUL : AZUL_CLARO, unidade, ultimo);
				barra(g, centro + larguraDaBarra / 2 + 3, larguraDaBarra, outro.valor(), minimo, teto, yBase, altura,
						ultimo ? SEGUNDA : SEGUNDA_CLARA, unidade, ultimo);
			} else {
				barra(g, centro, larguraDaBarra, ponto.valor(), minimo, teto, yBase, altura, ultimo ? AZUL : AZUL_CLARO,
						unidade, true);
			}
			g.setFont(new Font(Font.SANS_SERIF, ultimo ? Font.BOLD : Font.PLAIN, 18));
			g.setColor(ultimo ? TEXTO : SUAVE);
			FontMetrics m = g.getFontMetrics();
			g.drawString(ponto.rotulo(), (float) (centro - m.stringWidth(ponto.rotulo()) / 2.0), yBase + 30);
			if (segunda != null && !lado) {
				String extra = FormatoBr.curto(segunda.pontos().get(i).valor(), "QUANTIDADE") + " " + segunda.nome().toLowerCase();
				g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
				g.setColor(META);
				FontMetrics me = g.getFontMetrics();
				g.drawString(extra, (float) (centro - me.stringWidth(extra) / 2.0), yBase + 52);
			}
		}

		if (conteudo.meta() != null) {
			int y = yBase - (int) Math.round(altura * (conteudo.meta() - minimo) / (teto - minimo));
			g.setColor(META);
			g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1, new float[] { 10, 8 }, 0));
			g.draw(new Line2D.Double(x0, y, x1, y));
			g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 17));
			String rotulo = "Meta " + FormatoBr.valor(conteudo.meta(), unidade);
			g.drawString(rotulo, x1 - g.getFontMetrics().stringWidth(rotulo), y - 10);
		}

		if (lado) {
			legenda(g, List.of(principal.nome(), segunda.nome()), List.of(AZUL, SEGUNDA));
		}
	}

	private static void barra(Graphics2D g, double centro, double largura, double valor, double minimo, double teto, int yBase,
			int altura, Color cor, String unidade, boolean comValor) {
		double proporcao = Math.max(0, (valor - minimo) / (teto - minimo));
		double h = Math.max(3, altura * proporcao);
		double x = centro - largura / 2;
		double y = yBase - h;
		g.setColor(cor);
		g.fill(new RoundRectangle2D.Double(x, y, largura, h + 10, 14, 14));
		g.setColor(FUNDO);
		g.fillRect((int) Math.floor(x) - 1, yBase, (int) Math.ceil(largura) + 2, 12);
		if (comValor) {
			g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 17));
			g.setColor(TEXTO);
			String texto = FormatoBr.curto(valor, unidade);
			FontMetrics m = g.getFontMetrics();
			g.drawString(texto, (float) (centro - m.stringWidth(texto) / 2.0), (float) (y - 10));
		}
	}

	private static void legenda(Graphics2D g, List<String> nomes, List<Color> cores) {
		g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 18));
		FontMetrics m = g.getFontMetrics();
		int x = 48;
		int y = 138;
		for (int i = 0; i < nomes.size(); i++) {
			g.setColor(cores.get(i));
			g.fill(new RoundRectangle2D.Double(x, y - 13, 16, 16, 6, 6));
			g.setColor(TEXTO);
			g.drawString(nomes.get(i), x + 24, y);
			x += 24 + m.stringWidth(nomes.get(i)) + 32;
		}
	}

	private static double maximo(Serie serie) {
		return serie.pontos().stream().mapToDouble(Ponto::valor).max().orElse(0);
	}

	/**
	 * Um teto "redondo" para o eixo, com uma folga para o rótulo da barra. Os passos dividem bem em 4 linhas de grade
	 * (300 mil vira 75, 150, 225 e 300 mil).
	 */
	static double redondo(double maximo, double minimo) {
		double alcance = Math.max(maximo - minimo, 1e-9) * 1.08;
		double potencia = Math.pow(10, Math.floor(Math.log10(alcance)));
		for (double passo : new double[] { 1, 1.2, 1.6, 2, 2.4, 3, 4, 5, 6, 8, 10 }) {
			if (passo * potencia >= alcance) {
				return minimo + passo * potencia;
			}
		}
		return minimo + 10 * potencia;
	}

	private BufferedImage simbolo() {
		if (simbolo == null) {
			try (InputStream entrada = GraficoPng.class.getResourceAsStream("/marca/wxn-simbolo.png")) {
				simbolo = entrada == null ? null : ImageIO.read(entrada);
			} catch (IOException e) {
				log.debug("Sem o símbolo da WXN para o gráfico: {}", e.getMessage());
			}
		}
		return simbolo;
	}
}
