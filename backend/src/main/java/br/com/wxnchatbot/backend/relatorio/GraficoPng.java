package br.com.wxnchatbot.backend.relatorio;

import java.awt.AWTError;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import javax.imageio.ImageIO;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Destaque;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Ponto;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Serie;

/**
 * Desenha a imagem do relatório (PNG de 1080 x 1080, bom para ler no chat do celular) com as cores da WXN. O desenho muda
 * com o {@link TipoDeGrafico}: linha, barras, ranking, pizza, comparação ou um número só.
 *
 * <p>O desenho usa o Java2D do próprio JDK. Se o servidor não deixar desenhar (o Azure restringe a parte gráfica do
 * Windows, por exemplo), {@link #desenhar} devolve vazio e a Lily manda só o link do painel, que também tem o gráfico.
 */
@Component
public class GraficoPng {

	private static final Logger log = LoggerFactory.getLogger(GraficoPng.class);

	static final int LARGURA = Folha.LADO;
	static final int ALTURA = Folha.LADO;

	private static final String RODAPE = "Dados de exemplo · Lily, assistente virtual da WXN Tecnologia";
	private static final double FIM_DO_DESENHO = Folha.LADO - 92;
	/** Quantos números em destaque cabem lado a lado com letra que se lê no celular. */
	private static final int DESTAQUES = 3;

	private volatile Boolean disponivel;
	private volatile BufferedImage simbolo;

	/** Diz se este servidor consegue desenhar (testa uma vez, com um gráfico pequeno). */
	public boolean disponivel() {
		Boolean resultado = disponivel;
		if (resultado == null) {
			ConteudoDoRelatorio teste = new ConteudoDoRelatorio("Teste", null, "QUANTIDADE", null,
					List.of(new Serie("Teste", List.of(new Ponto("2026-01", "jan/26", 1)))), null, null);
			resultado = tentar(teste, TipoDeGrafico.NUMERO).isPresent();
			disponivel = resultado;
		}
		return resultado;
	}

	/** O PNG do gráfico, ou vazio se o relatório não tem série ou se o servidor não consegue desenhar. */
	public Optional<byte[]> desenhar(ConteudoDoRelatorio conteudo) {
		if (!conteudo.temGrafico() || Boolean.FALSE.equals(disponivel)) {
			return Optional.empty();
		}
		TipoDeGrafico tipo = conteudo.tipoDoGrafico();
		Optional<byte[]> png = tentar(conteudo, tipo);
		// Um desenho que tropeça num dado esquisito não deixa o cliente sem imagem: barras servem a quase tudo.
		return png.isEmpty() && tipo != TipoDeGrafico.BARRAS ? tentar(conteudo, TipoDeGrafico.BARRAS) : png;
	}

	private Optional<byte[]> tentar(ConteudoDoRelatorio conteudo, TipoDeGrafico tipo) {
		try {
			return Optional.of(png(conteudo, tipo));
		} catch (LinkageError | AWTError e) {
			// Error de propósito: é como a falta de suporte gráfico do servidor costuma aparecer. Não adianta insistir.
			log.warn("Este servidor não consegue desenhar gráficos: {}", e.toString());
			disponivel = false;
			return Optional.empty();
		} catch (RuntimeException | IOException e) {
			log.warn("Não foi possível desenhar o gráfico do relatório em {}: {}", tipo, e.toString());
			return Optional.empty();
		}
	}

	private byte[] png(ConteudoDoRelatorio conteudo, TipoDeGrafico tipo) throws IOException {
		BufferedImage imagem = new BufferedImage(LARGURA, ALTURA, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = imagem.createGraphics();
		try {
			Folha folha = new Folha(g);
			if (tipo == TipoDeGrafico.NUMERO) {
				DesenhoDeNumero.desenhar(folha, conteudo);
				marca(folha, true);
				rodape(folha, Folha.transparente(Color.WHITE, 190));
			} else {
				g.setColor(Folha.FUNDO);
				g.fillRect(0, 0, LARGURA, ALTURA);
				double topo = cabecalho(folha, conteudo);
				desenho(folha, conteudo, tipo, topo);
				marca(folha, false);
				rodape(folha, Folha.SUAVE);
			}
		} finally {
			g.dispose();
		}
		ByteArrayOutputStream saida = new ByteArrayOutputStream();
		ImageIO.write(imagem, "png", saida);
		return saida.toByteArray();
	}

	private static void desenho(Folha folha, ConteudoDoRelatorio conteudo, TipoDeGrafico tipo, double topo) {
		switch (tipo) {
			case LINHA -> DesenhoDeLinha.desenhar(folha, conteudo, destaques(folha, conteudo, topo), FIM_DO_DESENHO);
			case RANKING -> DesenhoDeRanking.desenhar(folha, conteudo, topo, FIM_DO_DESENHO);
			case PIZZA -> DesenhoDePizza.desenhar(folha, conteudo, topo, FIM_DO_DESENHO);
			case COMPARACAO -> DesenhoDeComparacao.desenhar(folha, conteudo, topo, FIM_DO_DESENHO);
			default -> DesenhoDeBarras.desenhar(folha, conteudo, destaques(folha, conteudo, topo), FIM_DO_DESENHO);
		}
	}

	/** O título (até duas linhas) e o período; devolve onde o desenho pode começar. */
	private static double cabecalho(Folha folha, ConteudoDoRelatorio conteudo) {
		double larguraDoTitulo = Folha.DIREITA - Folha.MARGEM - 110;
		Font titulo = folha.queCaibaEm(2, conteudo.titulo(), Folha.forte(50), 36, larguraDoTitulo);
		double y = 104;
		for (String linha : folha.quebrar(conteudo.titulo(), titulo, larguraDoTitulo, 2)) {
			folha.texto(linha, titulo, Folha.TEXTO, Folha.MARGEM, y);
			y += titulo.getSize() + 8;
		}
		if (conteudo.subtitulo() != null) {
			Font subtitulo = Folha.normal(32);
			folha.texto(folha.cortar(conteudo.subtitulo(), subtitulo, larguraDoTitulo), subtitulo, Folha.SUAVE, Folha.MARGEM, y - 8);
			y += 42;
		}
		return y;
	}

	/**
	 * Os números em destaque, em cartões acima do gráfico; devolve onde o gráfico começa. Ficam de fora quando só repetem
	 * as barras ("Novembro de 2026", "Outubro de 2026"), que já têm o valor escrito.
	 */
	private static double destaques(Folha folha, ConteudoDoRelatorio conteudo, double topo) {
		List<Destaque> todos = conteudo.destaques();
		if (todos.isEmpty() || repetemOsPontos(conteudo)) {
			return topo + 16;
		}
		List<Destaque> escolhidos = new ArrayList<>(todos);
		if (escolhidos.size() > DESTAQUES) {
			// Com quatro, sai o segundo (a média): o total, o melhor e o último mês contam mais da história.
			escolhidos.remove(1);
		}
		escolhidos = escolhidos.subList(0, Math.min(DESTAQUES, escolhidos.size()));
		double espaco = 18;
		double largura = (Folha.DIREITA - Folha.MARGEM - espaco * (escolhidos.size() - 1)) / escolhidos.size();
		double interno = largura - 44;
		Font rotulo = folha.queCaiba(escolhidos.stream().map(Destaque::rotulo).toList(), Folha.normal(25), 20, interno);
		Font valor = folha.queCaiba(escolhidos.stream().map(Destaque::valor).toList(), Folha.forte(40), 24, interno);
		Font detalhe = Folha.normal(23);
		// O período já está no subtítulo: repetir no cartão só ocuparia duas linhas.
		List<List<String>> detalhes = escolhidos.stream()
				.map(d -> d.detalhe() == null || d.detalhe().equalsIgnoreCase(conteudo.subtitulo()) ? List.<String>of()
						: folha.quebrar(d.detalhe(), detalhe, interno, 2)).toList();
		double altura = 116 + detalhes.stream().mapToInt(List::size).max().orElse(0) * 28;
		for (int i = 0; i < escolhidos.size(); i++) {
			double x = Folha.MARGEM + i * (largura + espaco);
			folha.cartao(x, topo, largura, altura, 24, Folha.CARTAO);
			folha.texto(folha.cortar(escolhidos.get(i).rotulo(), rotulo, interno), rotulo, Folha.SUAVE, x + 22, topo + 42);
			folha.texto(escolhidos.get(i).valor(), valor, Folha.TEXTO, x + 22, topo + 90);
			for (int linha = 0; linha < detalhes.get(i).size(); linha++) {
				folha.texto(detalhes.get(i).get(linha), detalhe, Folha.SUAVE, x + 22, topo + 124 + linha * 28);
			}
		}
		return topo + altura + 34;
	}

	private static boolean repetemOsPontos(ConteudoDoRelatorio conteudo) {
		List<Ponto> pontos = conteudo.series().get(0).pontos();
		String primeiro = DesenhoDeComparacao.nome(pontos.get(0));
		return conteudo.destaques().stream().anyMatch(d -> d.rotulo().equalsIgnoreCase(primeiro));
	}

	private static void rodape(Folha folha, Color cor) {
		folha.texto(RODAPE, Folha.normal(23), cor, Folha.MARGEM, Folha.LADO - 38);
	}

	/** O símbolo da WXN, no canto de cima; no cartão azul ele vai sobre um fundo branco. */
	private void marca(Folha folha, boolean sobreAzul) {
		BufferedImage imagem = simbolo();
		if (imagem == null) {
			return;
		}
		if (sobreAzul) {
			folha.cartao(Folha.MARGEM, 64, 96, 96, 24, Color.WHITE);
			folha.g.drawImage(imagem, Folha.MARGEM + 14, 78, 68, 68, null);
		} else {
			folha.g.drawImage(imagem, Folha.DIREITA - 76, 52, 76, 76, null);
		}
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
