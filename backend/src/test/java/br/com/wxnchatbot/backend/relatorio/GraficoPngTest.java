package br.com.wxnchatbot.backend.relatorio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Optional;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Ponto;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Serie;

class GraficoPngTest {

	private final GraficoPng grafico = new GraficoPng();

	private static Serie serie(String nome, double... valores) {
		List<Ponto> pontos = new java.util.ArrayList<>();
		for (int i = 0; i < valores.length; i++) {
			pontos.add(new Ponto("2026-0" + (i + 1), "m" + (i + 1), valores[i]));
		}
		return new Serie(nome, pontos);
	}

	@Test
	void desenhaUmPngDe1200Por675() throws Exception {
		ConteudoDoRelatorio vendas = new ConteudoDoRelatorio("Vendas faturadas", "Janeiro a junho de 2026", "MOEDA", null,
				List.of(serie("Vendas", 210_000, 198_000, 236_000, 228_000, 251_000, 268_000)), null, null);

		byte[] png = grafico.desenhar(vendas).orElseThrow();

		BufferedImage imagem = ImageIO.read(new ByteArrayInputStream(png));
		assertEquals(GraficoPng.LARGURA, imagem.getWidth());
		assertEquals(GraficoPng.ALTURA, imagem.getHeight());
		assertTrue(grafico.disponivel());
	}

	@Test
	void desenhaPorcentagemComMetaEDuasSeries() {
		ConteudoDoRelatorio disponibilidade = new ConteudoDoRelatorio("Disponibilidade", null, "PERCENTUAL", 99.5,
				List.of(serie("Disponibilidade", 99.91, 99.31, 99.97)), null, null);
		ConteudoDoRelatorio chamados = new ConteudoDoRelatorio("Chamados", null, "QUANTIDADE", null,
				List.of(serie("Abertos", 12, 18, 9), serie("Resolvidos", 11, 17, 10)), null, null);
		ConteudoDoRelatorio notas = new ConteudoDoRelatorio("Notas", null, "QUANTIDADE", null,
				List.of(serie("Autorizadas", 1500, 1620), serie("Rejeitadas", 12, 31)), null, null);

		assertTrue(grafico.desenhar(disponibilidade).isPresent());
		assertTrue(grafico.desenhar(chamados).isPresent());
		assertTrue(grafico.desenhar(notas).isPresent());
	}

	@Test
	void relatorioSemSerieNaoTemGrafico() {
		ConteudoDoRelatorio servicos = new ConteudoDoRelatorio("Serviços", null, null, null, List.of(), null, null);

		assertEquals(Optional.empty(), grafico.desenhar(servicos));
	}

	@Test
	void tetoDoEixoEhRedondoEComFolga() {
		assertEquals(300_000, GraficoPng.redondo(268_000, 0));
		assertEquals(20, GraficoPng.redondo(18, 0));
		assertEquals(2_000, GraficoPng.redondo(1_620, 0));
		assertEquals(60, GraficoPng.redondo(47, 0));
	}
}
