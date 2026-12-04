package br.com.wxnchatbot.backend.ferramenta;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import br.com.wxnchatbot.backend.integracao.wxn.Indicador;
import br.com.wxnchatbot.backend.integracao.wxn.PortalDoClienteGateway;
import br.com.wxnchatbot.backend.integracao.wxn.ServicoNaoContratadoException;
import br.com.wxnchatbot.backend.llm.LlmClient;
import br.com.wxnchatbot.backend.llm.LlmIndisponivelException;
import br.com.wxnchatbot.backend.llm.MensagemLlm;
import br.com.wxnchatbot.backend.llm.MensagemLlm.Papel;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Ponto;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Serie;
import br.com.wxnchatbot.backend.relatorio.FormatoDaResposta;
import br.com.wxnchatbot.backend.relatorio.GraficoPng;
import br.com.wxnchatbot.backend.relatorio.TipoDeGrafico;
import tools.jackson.databind.json.JsonMapper;

class GeradorDeRelatorioComLlmTest {

	private static final UUID EMPRESA = UUID.randomUUID();
	private static final List<MensagemLlm> HISTORICO = List.of(new MensagemLlm(Papel.USUARIO, "me mostra os dados"));

	private final LlmClient llm = mock(LlmClient.class);
	private final PortalDoClienteGateway portal = mock(PortalDoClienteGateway.class);
	private final GraficoPng grafico = mock(GraficoPng.class);
	private GeradorDeRelatorioComLlm gerador;

	@BeforeEach
	void preparar() {
		when(grafico.disponivel()).thenReturn(true);
		gerador = new GeradorDeRelatorioComLlm(llm, portal, grafico, JsonMapper.builder().build(),
				Clock.fixed(Instant.parse("2026-12-01T15:00:00Z"), ZoneId.of("America/Sao_Paulo")));
	}

	/** As vendas oficiais: fevereiro R$ 253.209,00 e novembro R$ 346.197,00 (os outros meses, R$ 300.000,00). */
	private void vendasOficiais() {
		List<Indicador.Ponto> pontos = new ArrayList<>();
		for (int mes = 1; mes <= 12; mes++) {
			pontos.add(new Indicador.Ponto(String.format("2026-%02d", mes), mes == 2 ? 253_209 : mes == 11 ? 346_197 : 300_000));
		}
		when(portal.indicador(eq(EMPRESA), eq("VENDAS"), anyInt())).thenReturn(
				new Indicador("VENDAS", "Vendas faturadas no ERP", "MOEDA", null, List.of(new Indicador.Serie("Vendas", pontos))));
	}

	private GeradorDeRelatorioComLlm.RelatorioGerado gerado(PedidoDeDados pedido, String jsonDaLlm) {
		when(llm.responderEmJson(any(), any(), any())).thenReturn(jsonDaLlm);
		return assertInstanceOf(GeradorDeRelatorioComLlm.RelatorioGerado.class, gerador.gerar(EMPRESA, pedido, HISTORICO).orElseThrow());
	}

	@Test
	void geraUmDadoQueNaoExisteNoSistemaEMontaORelatorioComEle() {
		vendasOficiais();

		GeradorDeRelatorioComLlm.RelatorioGerado gerado = gerado(new PedidoDeDados(AssuntoDosDados.VENDAS), """
				{"titulo":"Vendas por produto em novembro de 2026","unidade":"MOEDA",
				 "categorias":["ERP Gestão","Portal B2B","Integrações"],"meses":[],
				 "series":[{"nome":"Vendas","valores":[180000,96197,70000]}],
				 "resposta":"Em novembro, o ERP Gestão vendeu R$ 180.000,00, o Portal B2B R$ 96.197,00 e as Integrações R$ 70.000,00, somando R$ 346.197,00."}""");

		assertEquals("Em novembro, o ERP Gestão vendeu R$ 180.000,00, o Portal B2B R$ 96.197,00 e as Integrações R$ 70.000,00, "
				+ "somando R$ 346.197,00. Mandei o gráfico e o link do painel completo.", gerado.texto());
		ConteudoDoRelatorio conteudo = gerado.relatorio().conteudo();
		assertEquals("Vendas por produto em novembro de 2026", conteudo.titulo());
		assertEquals(List.of("ERP Gestão", "Portal B2B", "Integrações"),
				conteudo.series().get(0).pontos().stream().map(ConteudoDoRelatorio.Ponto::rotulo).toList());
		assertEquals("Item", conteudo.tabela().colunas().get(0));
		assertEquals(3, conteudo.destaques().size());
		assertEquals(Set.of(FormatoDaResposta.GRAFICO, FormatoDaResposta.PAINEL), gerado.relatorio().formatos());
		assertEquals("VENDAS", gerado.relatorio().assunto());
	}

	@Test
	void mesQueExisteNoSistemaFicaComOValorOficialEOTextoErradoViraResumo() {
		vendasOficiais();

		GeradorDeRelatorioComLlm.RelatorioGerado gerado = gerado(new PedidoDeDados(AssuntoDosDados.VENDAS), """
				{"titulo":"Vendas faturadas","unidade":"MOEDA","categorias":["fev/26","nov/26"],"meses":["2026-02","2026-11"],
				 "series":[{"nome":"Vendas","valores":[250000,350000]}],
				 "resposta":"Novembro vendeu R$ 350.000,00, contra R$ 250.000,00 em fevereiro."}""");

		List<Double> valores = gerado.relatorio().conteudo().series().get(0).pontos().stream()
				.map(ConteudoDoRelatorio.Ponto::valor).toList();
		assertEquals(List.of(253_209.0, 346_197.0), valores);
		assertEquals("Vendas faturadas: fevereiro de 2026, R$ 253.209,00; novembro de 2026, R$ 346.197,00. Novembro de 2026 "
				+ "ficou R$ 92.988,00 acima de fevereiro de 2026 (alta de 36,7%). Mandei o gráfico e o link do painel completo.",
				gerado.texto());
		assertEquals("Fevereiro e novembro de 2026", gerado.relatorio().conteudo().subtitulo());
	}

	@Test
	void textoComNumeroQueNaoSaiDosDadosViraResumo() {
		when(portal.indicador(eq(EMPRESA), eq("VENDAS"), anyInt())).thenThrow(new ServicoNaoContratadoException("sem vendas"));

		GeradorDeRelatorioComLlm.RelatorioGerado gerado = gerado(new PedidoDeDados(null, Set.of(), 6), """
				{"titulo":"Clientes novos","unidade":"QUANTIDADE","categorias":["out/26","nov/26"],"meses":["2026-10","2026-11"],
				 "series":[{"nome":"Clientes novos","valores":[40,52]}],
				 "resposta":"Em novembro entraram 52 clientes novos, 47% a mais que em outubro."}""");

		assertEquals("Clientes novos: outubro de 2026, 40; novembro de 2026, 52. Novembro de 2026 ficou 12 acima de outubro de "
				+ "2026 (alta de 30,0%). Mandei o gráfico e o link do painel completo.", gerado.texto());
		assertEquals(GeradorDeRelatorioComLlm.ASSUNTO_LIVRE, gerado.relatorio().assunto());
	}

	@Test
	void numeroArredondadoEmMilOuNaPorcentagemPassa() {
		vendasOficiais();

		GeradorDeRelatorioComLlm.RelatorioGerado gerado = gerado(new PedidoDeDados(AssuntoDosDados.VENDAS), """
				{"titulo":"Vendas faturadas","unidade":"MOEDA","categorias":["fev/26","nov/26"],"meses":["2026-02","2026-11"],
				 "series":[{"nome":"Vendas","valores":[253209,346197]}],
				 "resposta":"Novembro vendeu cerca de R$ 346 mil, R$ 92.988,00 a mais que fevereiro: uma alta de 36,7%."}""");

		assertTrue(gerado.texto().startsWith("Novembro vendeu cerca de R$ 346 mil"), gerado.texto());
	}

	@Test
	void pedidoVagoViraPerguntaAoCliente() {
		vendasOficiais();
		when(llm.responderEmJson(any(), any(), any())).thenReturn(
				"{\"titulo\":\"\",\"unidade\":\"MOEDA\",\"categorias\":[],\"series\":[],\"resposta\":\"\","
						+ "\"pergunta\":\"Você quer ver as vendas, as faturas ou outro dado?\"}");

		GeradorDeRelatorioComLlm.Gerado gerado = gerador.gerar(EMPRESA, new PedidoDeDados(null, Set.of(), 6), HISTORICO).orElseThrow();

		assertEquals(new GeradorDeRelatorioComLlm.PerguntaAoCliente("Você quer ver as vendas, as faturas ou outro dado?"), gerado);
	}

	@Test
	void dadoGeradoInvalidoDevolveVazioParaALilyUsarAConsultaDeSempre() {
		vendasOficiais();
		when(llm.responderEmJson(any(), any(), any())).thenReturn("""
				{"titulo":"Vendas","unidade":"MOEDA","categorias":["fev/26","nov/26"],
				 "series":[{"nome":"Vendas","valores":[1]}],"resposta":"x"}""");

		assertEquals(Optional.empty(), gerador.gerar(EMPRESA, new PedidoDeDados(AssuntoDosDados.VENDAS), HISTORICO));
	}

	@Test
	void llmForaDoArDevolveVazio() {
		vendasOficiais();
		when(llm.responderEmJson(any(), any(), any())).thenThrow(new LlmIndisponivelException("fora do ar", null));

		assertEquals(Optional.empty(), gerador.gerar(EMPRESA, new PedidoDeDados(AssuntoDosDados.VENDAS), HISTORICO));
	}

	@Test
	void promptLevaADataDeHojeEOsDadosOficiais() {
		vendasOficiais();
		when(llm.responderEmJson(any(), any(), any())).thenThrow(new LlmIndisponivelException("só para ver o prompt", null));

		gerador.gerar(EMPRESA, new PedidoDeDados(AssuntoDosDados.VENDAS), HISTORICO);

		ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
		verify(llm).responderEmJson(prompt.capture(), eq(HISTORICO), eq(GeradorDeRelatorioComLlm.ESQUEMA));
		assertTrue(prompt.getValue().contains("Hoje é 01/12/2026 (mês atual: 2026-12)."), prompt.getValue());
		assertTrue(prompt.getValue().contains("Dados oficiais:\nVendas faturadas no ERP (unidade MOEDA), por mês:"));
		assertTrue(prompt.getValue().contains("2026-11 = 346197"));
		assertFalse(prompt.getValue().contains("%%"));
	}

	// O desenho do gráfico e o que a Lily já mostrou

	/** Vendas por região, como a LLM devolveria, com o desenho sugerido por ela. */
	private static String vendasPorRegiao(String grafico) {
		return """
				{"titulo": "Vendas por região", "unidade": "MOEDA", "categorias": ["Nordeste", "Sudeste", "Sul"], "meses": [],
				 "series": [{"nome": "Vendas", "valores": [120000, 150000, 76197]}], "grafico": "%s",
				 "resposta": "O Sudeste vendeu mais: R$ 150.000,00."}""".formatted(grafico);
	}

	@Test
	void oDesenhoSugeridoPelaLlmValeQuandoServeAosDados() {
		vendasOficiais();

		GeradorDeRelatorioComLlm.RelatorioGerado gerado = gerado(new PedidoDeDados(AssuntoDosDados.VENDAS), vendasPorRegiao("PIZZA"));

		assertEquals(TipoDeGrafico.PIZZA, gerado.relatorio().conteudo().tipo());
		assertFalse(gerado.texto().contains("não fica bem"), gerado.texto());
	}

	@Test
	void barrasSugeridasPelaLlmContamComoSemPreferencia() {
		vendasOficiais();

		ConteudoDoRelatorio conteudo = gerado(new PedidoDeDados(AssuntoDosDados.VENDAS), vendasPorRegiao("BARRAS")).relatorio()
				.conteudo();

		assertEquals(null, conteudo.tipo());
		assertEquals(TipoDeGrafico.RANKING, conteudo.tipoDoGrafico());
	}

	@Test
	void desenhoPedidoPeloClienteQueNaoServeViraOAutomaticoComAviso() {
		vendasOficiais();

		GeradorDeRelatorioComLlm.RelatorioGerado gerado = gerado(
				new PedidoDeDados(AssuntoDosDados.VENDAS).comTipo(TipoDeGrafico.LINHA), vendasPorRegiao("LINHA"));

		assertEquals(TipoDeGrafico.RANKING, gerado.relatorio().conteudo().tipo());
		assertEquals("O Sudeste vendeu mais: R$ 150.000,00. Esse dado não fica bem em linha, então mandei em ranking. "
				+ "Mandei o gráfico e o link do painel completo.", gerado.texto());
	}

	@Test
	void promptLevaOsMesesEscolhidosODesenhoPedidoEOQueALilyJaMostrou() {
		vendasOficiais();
		when(llm.responderEmJson(any(), any(), any())).thenReturn("""
				{"series": [], "pergunta": "De qual produto você quer ver?"}""");
		ConteudoDoRelatorio mostrado = new ConteudoDoRelatorio("Vendas faturadas no ERP", null, "MOEDA", null,
				List.of(new Serie("Vendas", List.of(new Ponto("2026-11", "nov/26", 346_197)))), List.of(), null);
		PedidoDeDados pedido = new PedidoDeDados(AssuntoDosDados.VENDAS)
				.comMesesEspecificos(List.of(YearMonth.of(2026, 11), YearMonth.of(2026, 2))).comTipo(TipoDeGrafico.PIZZA);

		gerador.gerar(EMPRESA, pedido, HISTORICO, List.of(mostrado));

		ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
		verify(llm).responderEmJson(prompt.capture(), any(), any());
		assertTrue(prompt.getValue().contains("O cliente escolheu estes meses: 2026-02, 2026-11."), prompt.getValue());
		assertTrue(prompt.getValue().contains("O cliente pediu o gráfico em pizza (grafico PIZZA)."), prompt.getValue());
		assertTrue(prompt.getValue().contains("Dados que a Lily já mostrou nesta conversa"), prompt.getValue());
		assertTrue(prompt.getValue().contains("\n- Vendas faturadas no ERP, MOEDA: 2026-11 = 346197"), prompt.getValue());
	}

	@Test
	void graficoGeradoSobreADisponibilidadeTrazAMetaDoContrato() {
		when(portal.indicador(eq(EMPRESA), eq("DISPONIBILIDADE"), anyInt())).thenReturn(new Indicador("DISPONIBILIDADE",
				"Disponibilidade do sistema", "PERCENTUAL", 99.5,
				List.of(new Indicador.Serie("Disponibilidade", List.of(new Indicador.Ponto("2026-11", 99.82))))));

		GeradorDeRelatorioComLlm.RelatorioGerado gerado = gerado(new PedidoDeDados(AssuntoDosDados.DISPONIBILIDADE), """
				{"titulo": "Disponibilidade por semana", "unidade": "PERCENTUAL", "categorias": ["Semana 1", "Semana 2", "Semana 3"],
				 "meses": [], "series": [{"nome": "Disponibilidade", "valores": [99.9, 99.7, 99.85]}],
				 "resposta": "A pior semana foi a 2, com 99,7%."}""");

		assertEquals(99.5, gerado.relatorio().conteudo().meta());
	}
}
