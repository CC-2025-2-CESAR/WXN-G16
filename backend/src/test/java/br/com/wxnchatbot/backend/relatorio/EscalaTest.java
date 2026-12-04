package br.com.wxnchatbot.backend.relatorio;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Ponto;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Serie;

class EscalaTest {

	private static List<Serie> serie(double... valores) {
		List<Ponto> pontos = new ArrayList<>();
		for (int i = 0; i < valores.length; i++) {
			pontos.add(new Ponto("2026-0" + (i + 1), "m" + (i + 1), valores[i]));
		}
		return List.of(new Serie("Valor", pontos));
	}

	@Test
	void linhaDePorcentagemAltaCortaOEixoPertoDosValoresEDaMeta() {
		Escala escala = Escala.de(serie(99.91, 99.31, 99.97), "PERCENTUAL", 99.5, false);

		assertEquals(new Escala(99, 100, 0.25), escala);
		assertEquals(List.of(99.0, 99.25, 99.5, 99.75, 100.0), escala.marcas());
	}

	@Test
	void barrasComecamSempreNoZero() {
		assertEquals(new Escala(0, 100, 25), Escala.de(serie(99.91, 99.31, 99.97), "PERCENTUAL", 99.5, true));
		assertEquals(new Escala(0, 300_000, 75_000), Escala.de(serie(210_000, 268_000), "MOEDA", null, true));
		assertEquals(new Escala(0, 4, 1), Escala.de(serie(0, 0), "QUANTIDADE", null, true));
	}

	@Test
	void comNegativosOZeroCaiNumaLinhaDaGrade() {
		Escala escala = Escala.de(serie(120, -30, 50), "MOEDA", null, true);

		assertEquals(new Escala(-50, 150, 50), escala);
		assertEquals(List.of(-50.0, 0.0, 50.0, 100.0, 150.0), escala.marcas());
		assertEquals(0, escala.base());
	}

	@Test
	void posicaoNaTelaVaiDaBaseAoTopo() {
		Escala escala = new Escala(0, 300, 75);

		assertEquals(500, escala.y(0, 100, 500));
		assertEquals(100, escala.y(300, 100, 500));
		assertEquals(300, escala.y(150, 100, 500));
	}
}
