package br.com.wxnchatbot.backend.ferramenta;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.com.wxnchatbot.backend.integracao.wxn.Fatura;
import br.com.wxnchatbot.backend.integracao.wxn.Indicador;
import br.com.wxnchatbot.backend.integracao.wxn.PortalDoClienteGateway;
import br.com.wxnchatbot.backend.integracao.wxn.PortalIndisponivelException;
import br.com.wxnchatbot.backend.integracao.wxn.ServicoContratado;
import br.com.wxnchatbot.backend.integracao.wxn.ServicoNaoContratadoException;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio;
import br.com.wxnchatbot.backend.relatorio.FormatoDaResposta;
import br.com.wxnchatbot.backend.relatorio.GraficoPng;

class ConsultaDeDadosFerramentaTest {

	private static final UUID EMPRESA = UUID.randomUUID();

	private final PortalDoClienteGateway portal = mock(PortalDoClienteGateway.class);
	private final GraficoPng grafico = mock(GraficoPng.class);
	private ConsultaDeDadosFerramenta ferramenta;

	@BeforeEach
	void preparar() {
		when(grafico.disponivel()).thenReturn(true);
		ferramenta = new ConsultaDeDadosFerramenta(portal, grafico);
	}

	private static Indicador vendas() {
		return new Indicador("VENDAS", "Vendas faturadas no ERP", "MOEDA", null, List.of(new Indicador.Serie("Vendas", List.of(
				new Indicador.Ponto("2026-09", 200_000), new Indicador.Ponto("2026-10", 250_000), new Indicador.Ponto("2026-11", 230_000)))));
	}

	@Test
	void vendasTrazemTotalMelhorMesEVariacaoNoRascunhoEOGraficoComOPainel() {
		when(portal.indicador(EMPRESA, "VENDAS", 6)).thenReturn(vendas());

		ResultadoConsultaDeDados.Encontrado encontrado = assertInstanceOf(ResultadoConsultaDeDados.Encontrado.class,
				ferramenta.consultar(EMPRESA, new PedidoDeDados(AssuntoDosDados.VENDAS)));

		assertEquals("Aqui estão as vendas faturadas de setembro a novembro de 2026: R$ 680.000,00 no total. O melhor mês foi "
				+ "outubro de 2026, com R$ 250.000,00. Em novembro de 2026, as vendas tiveram queda de 8,0% em relação a "
				+ "outubro de 2026. Mandei o gráfico e o link do painel completo.", encontrado.rascunho());
		assertEquals(Set.of(FormatoDaResposta.GRAFICO, FormatoDaResposta.PAINEL), encontrado.relatorio().formatos());
		ConteudoDoRelatorio conteudo = encontrado.relatorio().conteudo();
		assertEquals("Setembro a novembro de 2026", conteudo.subtitulo());
		assertEquals(List.of("set/26", "out/26", "nov/26"),
				conteudo.series().get(0).pontos().stream().map(ConteudoDoRelatorio.Ponto::rotulo).toList());
		assertEquals(3, conteudo.tabela().linhas().size());
		assertEquals(230_000.0, conteudo.tabela().linhas().get(2).get(1).numero());
	}

	@Test
	void planilhaPedidaVaiJuntoESemDesenhoNaoPrometeOGrafico() {
		when(grafico.disponivel()).thenReturn(false);
		when(portal.indicador(EMPRESA, "VENDAS", 3)).thenReturn(vendas());

		ResultadoConsultaDeDados.Encontrado encontrado = (ResultadoConsultaDeDados.Encontrado) ferramenta.consultar(EMPRESA,
				new PedidoDeDados(AssuntoDosDados.VENDAS, Set.of(FormatoDaResposta.PLANILHA, FormatoDaResposta.GRAFICO), 3));

		assertEquals(Set.of(FormatoDaResposta.PLANILHA, FormatoDaResposta.PAINEL), encontrado.relatorio().formatos());
		assertTrue(encontrado.rascunho().endsWith("Mandei a planilha e o link do painel completo."));
	}

	@Test
	void disponibilidadeAbaixoDaMetaApareceNoRascunho() {
		when(portal.indicador(EMPRESA, "DISPONIBILIDADE", 6)).thenReturn(new Indicador("DISPONIBILIDADE", "Disponibilidade do sistema",
				"PERCENTUAL", 99.5, List.of(new Indicador.Serie("Disponibilidade", List.of(
						new Indicador.Ponto("2026-10", 99.31), new Indicador.Ponto("2026-11", 99.97))))));

		String rascunho = ((ResultadoConsultaDeDados.Encontrado) ferramenta.consultar(EMPRESA,
				new PedidoDeDados(AssuntoDosDados.DISPONIBILIDADE))).rascunho();

		assertTrue(rascunho.contains("99,64% na média"), rascunho);
		assertTrue(rascunho.contains("meta do contrato é 99,5%"), rascunho);
		assertTrue(rascunho.contains("O pior mês foi outubro de 2026, com 99,31%, abaixo da meta."), rascunho);
	}

	@Test
	void faturasListamAMaisRecenteComVencimentoESituacao() {
		when(portal.faturas(EMPRESA, 6)).thenReturn(List.of(
				new Fatura("FAT-202611-1234", "2026-11", LocalDate.of(2026, 12, 10), new BigDecimal("8610.00"), Fatura.Status.EM_ABERTO),
				new Fatura("FAT-202610-1234", "2026-10", LocalDate.of(2026, 11, 10), new BigDecimal("8610.00"), Fatura.Status.PAGA)));

		ResultadoConsultaDeDados.Encontrado encontrado = (ResultadoConsultaDeDados.Encontrado) ferramenta.consultar(EMPRESA,
				new PedidoDeDados(AssuntoDosDados.FATURAS));

		assertTrue(encontrado.rascunho().startsWith("Encontrei 2 faturas, de outubro a novembro de 2026. A mais recente é a "
				+ "FAT-202611-1234, de R$ 8.610,00, com vencimento em 10/12/2026: em aberto. As anteriores estão pagas."),
				encontrado.rascunho());
		assertEquals(Set.of(FormatoDaResposta.PAINEL), encontrado.relatorio().formatos());
		assertEquals(List.of("Fatura", "Competência", "Vencimento", "Valor", "Situação"),
				encontrado.relatorio().conteudo().tabela().colunas());
	}

	@Test
	void servicosViramTabelaSemGrafico() {
		when(portal.servicos(EMPRESA)).thenReturn(List.of(
				new ServicoContratado("BI", "Painéis de BI", "Módulos", "d", "Painéis de vendas", LocalDate.of(2025, 6, 1)),
				new ServicoContratado("SUPORTE", "Suporte especializado", "Suporte", "d", "8x5", LocalDate.of(2024, 3, 1))));

		ResultadoConsultaDeDados.Encontrado encontrado = (ResultadoConsultaDeDados.Encontrado) ferramenta.consultar(EMPRESA,
				new PedidoDeDados(AssuntoDosDados.SERVICOS, Set.of(FormatoDaResposta.GRAFICO), 6));

		assertEquals("Sua empresa tem 2 serviços ativos com a WXN: Painéis de BI e Suporte especializado. "
				+ "Mandei o link do painel completo.", encontrado.rascunho());
		assertFalse(encontrado.relatorio().formatos().contains(FormatoDaResposta.GRAFICO));
	}

	@Test
	void servicoNaoContratadoEApiForaDoAr() {
		when(portal.indicador(EMPRESA, "VENDAS", 6)).thenThrow(new ServicoNaoContratadoException("sem BI"));
		when(portal.indicador(EMPRESA, "CHAMADOS", 6)).thenThrow(new PortalIndisponivelException("fora"));

		assertEquals(new ResultadoConsultaDeDados.SemServico(AssuntoDosDados.VENDAS),
				ferramenta.consultar(EMPRESA, new PedidoDeDados(AssuntoDosDados.VENDAS)));
		assertEquals(new ResultadoConsultaDeDados.Indisponivel(),
				ferramenta.consultar(EMPRESA, new PedidoDeDados(AssuntoDosDados.CHAMADOS)));
	}
}
