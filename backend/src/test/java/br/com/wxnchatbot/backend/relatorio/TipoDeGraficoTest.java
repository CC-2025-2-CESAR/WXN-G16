package br.com.wxnchatbot.backend.relatorio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Ponto;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Serie;
import tools.jackson.databind.json.JsonMapper;

class TipoDeGraficoTest {

	/** Um valor por mês, a partir de janeiro de 2026. */
	private static ConteudoDoRelatorio meses(String unidade, double... valores) {
		List<Ponto> pontos = new ArrayList<>();
		for (int i = 0; i < valores.length; i++) {
			pontos.add(new Ponto(String.format("2026-%02d", i + 1), "m" + (i + 1), valores[i]));
		}
		return new ConteudoDoRelatorio("Por mês", null, unidade, null, List.of(new Serie("Valor", pontos)), null, null);
	}

	/** Um valor por rótulo ("Nordeste", "Semana 1"): os pontos não são meses AAAA-MM. */
	private static ConteudoDoRelatorio rotulos(String unidade, List<String> nomes, double... valores) {
		List<Ponto> pontos = new ArrayList<>();
		for (int i = 0; i < valores.length; i++) {
			pontos.add(new Ponto("c" + (i + 1), nomes.get(i), valores[i]));
		}
		return new ConteudoDoRelatorio("Por nome", null, unidade, null, List.of(new Serie("Valor", pontos)), null, null);
	}

	private static final List<String> REGIOES = List.of("Nordeste", "Sudeste", "Sul", "Norte");

	@Test
	void escolheODesenhoPeloFormatoDosDados() {
		assertEquals(TipoDeGrafico.NUMERO, meses("MOEDA", 300).tipoDoGrafico());
		assertEquals(TipoDeGrafico.COMPARACAO, meses("MOEDA", 300, 350).tipoDoGrafico());
		assertEquals(TipoDeGrafico.BARRAS, meses("MOEDA", 1, 2, 3, 4, 5, 6).tipoDoGrafico());
		assertEquals(TipoDeGrafico.LINHA, meses("MOEDA", 1, 2, 3, 4, 5, 6, 7).tipoDoGrafico());
		assertEquals(TipoDeGrafico.LINHA, meses("PERCENTUAL", 99.9, 99.3, 99.97).tipoDoGrafico());
		assertEquals(TipoDeGrafico.RANKING, rotulos("MOEDA", REGIOES, 120, 150, 76).tipoDoGrafico());
		assertEquals(TipoDeGrafico.BARRAS,
				rotulos("QUANTIDADE", List.of("Semana 1", "Semana 2", "Semana 3", "Semana 4"), 9, 12, 7, 10).tipoDoGrafico());
		ConteudoDoRelatorio duasSeries = new ConteudoDoRelatorio("Chamados", null, "QUANTIDADE", null, List.of(
				new Serie("Abertos", List.of(new Ponto("c1", "Portal", 12), new Ponto("c2", "ERP", 18))),
				new Serie("Resolvidos", List.of(new Ponto("c1", "Portal", 11), new Ponto("c2", "ERP", 17)))), null, null);
		assertEquals(TipoDeGrafico.BARRAS, duasSeries.tipoDoGrafico());
	}

	@Test
	void soOfereceOsDesenhosQueNaoDistorcemOsDados() {
		assertEquals(List.of(TipoDeGrafico.BARRAS, TipoDeGrafico.RANKING, TipoDeGrafico.PIZZA),
				TipoDeGrafico.possiveis(rotulos("MOEDA", REGIOES, 120, 150, 76, 40)));
		assertFalse(TipoDeGrafico.possiveis(meses("PERCENTUAL", 99.9, 99.3, 99.97)).contains(TipoDeGrafico.PIZZA));
		assertTrue(TipoDeGrafico.possiveis(rotulos("PERCENTUAL", REGIOES, 40, 35, 25)).contains(TipoDeGrafico.PIZZA));
		List<TipoDeGrafico> comNegativo = TipoDeGrafico.possiveis(meses("MOEDA", 120, -30, 50));
		assertFalse(comNegativo.contains(TipoDeGrafico.PIZZA));
		assertFalse(comNegativo.contains(TipoDeGrafico.RANKING));
	}

	@Test
	void desenhoPedidoQueNaoServeViraOAutomatico() {
		ConteudoDoRelatorio regioes = rotulos("MOEDA", REGIOES, 120, 150, 76);

		assertEquals(TipoDeGrafico.RANKING, TipoDeGrafico.escolher(regioes, TipoDeGrafico.LINHA));
		assertEquals(TipoDeGrafico.PIZZA, TipoDeGrafico.escolher(regioes, TipoDeGrafico.PIZZA));
		assertEquals(TipoDeGrafico.RANKING, TipoDeGrafico.escolher(regioes, null));
		assertEquals(TipoDeGrafico.RANKING, regioes.comTipo(TipoDeGrafico.LINHA).tipoDoGrafico());
	}

	@Test
	void alternativasComecamPeloAutomaticoEOutroGraficoDaAVolta() {
		ConteudoDoRelatorio seisMeses = meses("MOEDA", 1, 2, 3, 4, 5, 6);

		assertEquals(List.of(TipoDeGrafico.BARRAS, TipoDeGrafico.LINHA, TipoDeGrafico.PIZZA, TipoDeGrafico.RANKING),
				TipoDeGrafico.alternativas(seisMeses));
		assertEquals(Optional.of(TipoDeGrafico.LINHA), TipoDeGrafico.seguinte(seisMeses));
		assertEquals(Optional.of(TipoDeGrafico.PIZZA), TipoDeGrafico.seguinte(seisMeses.comTipo(TipoDeGrafico.LINHA)));
		assertEquals(Optional.of(TipoDeGrafico.BARRAS), TipoDeGrafico.seguinte(seisMeses.comTipo(TipoDeGrafico.RANKING)));
		assertEquals(List.of(TipoDeGrafico.RANKING, TipoDeGrafico.BARRAS, TipoDeGrafico.PIZZA),
				TipoDeGrafico.alternativas(rotulos("MOEDA", REGIOES, 120, 150, 76)));
		assertEquals(Optional.empty(), TipoDeGrafico.seguinte(meses("MOEDA", 300)));
	}

	@Test
	void explicaPorQueODesenhoNaoServe() {
		assertEquals("a pizza mostra as partes de um total, e estas porcentagens não somam 100%",
				TipoDeGrafico.PIZZA.porQueNaoServe(meses("PERCENTUAL", 99.9, 99.3, 99.97)));
		assertEquals("a linha mostra a evolução no tempo, e estes dados são nomes, não uma sequência de meses ou semanas",
				TipoDeGrafico.LINHA.porQueNaoServe(rotulos("MOEDA", REGIOES, 120, 150, 76)));
		assertEquals("o número em destaque mostra um valor só, e aqui são 3 valores",
				TipoDeGrafico.NUMERO.porQueNaoServe(meses("MOEDA", 1, 2, 3)));
	}

	@ParameterizedTest
	@ValueSource(strings = { "Semana 2", "1º trimestre", "T3", "05/11", "2025", "segunda", "Sábado", "jan/26", "Março" })
	void rotulosDoTempoSaoUmaSequencia(String rotulo) {
		assertTrue(rotulos("QUANTIDADE", List.of(rotulo, rotulo), 1, 2).emSequencia(), rotulo);
	}

	@ParameterizedTest
	@ValueSource(strings = { "Nordeste", "Produto A", "ERP Gestão", "Filial Recife" })
	void nomesNaoSaoUmaSequencia(String rotulo) {
		assertFalse(rotulos("QUANTIDADE", List.of(rotulo, rotulo), 1, 2).emSequencia(), rotulo);
	}

	@Test
	void leONomeDoTipoEMontaAListaNumaFrase() {
		assertEquals(Optional.of(TipoDeGrafico.PIZZA), TipoDeGrafico.ler(" pizza "));
		assertEquals(Optional.empty(), TipoDeGrafico.ler("torta"));
		assertEquals(Optional.empty(), TipoDeGrafico.ler(null));
		assertEquals("barras, ranking ou pizza",
				TipoDeGrafico.lista(List.of(TipoDeGrafico.BARRAS, TipoDeGrafico.RANKING, TipoDeGrafico.PIZZA)));
		assertEquals("em pizza", TipoDeGrafico.PIZZA.naFrase());
		assertEquals("como comparação", TipoDeGrafico.COMPARACAO.naFrase());
	}

	@Test
	void oDesenhoEscolhidoFicaGuardadoNoJsonEORelatorioAntigoUsaOAutomatico() {
		JsonMapper json = JsonMapper.builder().build();
		ConteudoDoRelatorio emPizza = rotulos("MOEDA", REGIOES, 120, 150, 76).comTipo(TipoDeGrafico.PIZZA);

		String guardado = json.writeValueAsString(emPizza);
		assertTrue(guardado.contains("\"tipo\":\"PIZZA\""), guardado);
		assertEquals(emPizza, json.readValue(guardado, ConteudoDoRelatorio.class));

		ConteudoDoRelatorio antigo = json.readValue(guardado.replace(",\"tipo\":\"PIZZA\"", ""), ConteudoDoRelatorio.class);
		assertNull(antigo.tipo());
		assertEquals(TipoDeGrafico.RANKING, antigo.tipoDoGrafico());
	}
}
