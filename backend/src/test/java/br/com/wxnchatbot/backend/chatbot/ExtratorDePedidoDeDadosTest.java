package br.com.wxnchatbot.backend.chatbot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import br.com.wxnchatbot.backend.ferramenta.AssuntoDosDados;
import br.com.wxnchatbot.backend.ferramenta.PedidoDeDados;
import br.com.wxnchatbot.backend.relatorio.FormatoDaResposta;
import br.com.wxnchatbot.backend.relatorio.TipoDeGrafico;

class ExtratorDePedidoDeDadosTest {

	private final ExtratorDePedidoDeDados extrator = new ExtratorDePedidoDeDados();

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"Quero ver o dashboard de vendas|VENDAS",
			"me manda a planilha das notas fiscais|NOTAS_FISCAIS",
			"Como está a disponibilidade do sistema?|DISPONIBILIDADE",
			"quantos chamados tivemos no último trimestre?|CHAMADOS",
			"relatório das sincronizações com o ERP|SINCRONIZACOES",
			"Mostra os usuários ativos do portal|USUARIOS",
			"preciso da segunda via do boleto|FATURAS",
			"minhas faturas|FATURAS",
			"quais são os meus serviços contratados?|SERVICOS" })
	void reconhecePedidosDeDados(String mensagem, AssuntoDosDados esperado) {
		assertEquals(esperado, extrator.extrair(mensagem).map(PedidoDeDados::assunto).orElse(null));
	}

	@ParameterizedTest
	@ValueSource(strings = { "minhas notas fiscais estão sendo rejeitadas", "a integração parou de funcionar",
			"Queria acompanhar o andamento da integração", "qual o status da minha demanda de vendas?",
			"oi, tudo bem?", "não quero ver as vendas" })
	void naoConfundeProblemaOuDemandaComPedidoDeDados(String mensagem) {
		assertEquals(Optional.empty(), extrator.extrair(mensagem));
	}

	@Test
	void leOsFormatosPedidos() {
		assertEquals(Set.of(FormatoDaResposta.PLANILHA), extrator.extrair("exporta as vendas em excel").orElseThrow().formatos());
		assertEquals(Set.of(FormatoDaResposta.GRAFICO), extrator.extrair("quero o gráfico das vendas").orElseThrow().formatos());
		assertEquals(Set.of(FormatoDaResposta.PAINEL, FormatoDaResposta.PLANILHA),
				extrator.extrair("manda o link do painel e a planilha de vendas").orElseThrow().formatos());
		assertTrue(extrator.extrair("como estão as vendas?").orElseThrow().formatos().isEmpty());
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"relatório de vendas dos últimos 3 meses|3",
			"relatório de vendas de doze meses|12",
			"mostra as vendas do último ano|12",
			"relatório de vendas do semestre|6",
			"gráfico de vendas do trimestre|3",
			"gráfico de vendas do bimestre|2",
			"relatório de vendas|6" })
	void leOPeriodo(String mensagem, int meses) {
		assertEquals(meses, extrator.extrair(mensagem).orElseThrow().meses());
	}

	@Test
	void esteMesEhOMesAtualEscolhidoENaoOsUltimosDoisMeses() {
		PedidoDeDados pedido = extrator.extrair("como foram as vendas este mês?").orElseThrow();

		assertEquals(List.of(YearMonth.now(java.time.ZoneId.of("America/Sao_Paulo"))), pedido.mesesEspecificos());
	}

	@Test
	void lerSemPistaAceitaSoOAssunto() {
		assertEquals(AssuntoDosDados.NOTAS_FISCAIS, extrator.lerSemPista("as notas").assunto());
		assertEquals(null, extrator.lerSemPista("tanto faz").assunto());
	}

	private static ExtratorDePedidoDeDados em(String instante) {
		return new ExtratorDePedidoDeDados(Clock.fixed(Instant.parse(instante), ZoneId.of("America/Sao_Paulo")));
	}

	@Test
	void mesesEscolhidosPeloNomePeloMesPassadoOuPeloMesAtual() {
		ExtratorDePedidoDeDados emDezembro = em("2026-12-01T15:00:00Z");

		assertEquals(List.of(YearMonth.of(2026, 2), YearMonth.of(2026, 11)),
				emDezembro.mesesEspecificos("Agora compare o mês de novembro com o de fevereiro"));
		assertEquals(List.of(YearMonth.of(2026, 11)), emDezembro.mesesEspecificos("me traz só as vendas do último mês"));
		assertEquals(List.of(YearMonth.of(2026, 11)), emDezembro.mesesEspecificos("e o mês passado?"));
		assertEquals(List.of(YearMonth.of(2026, 12)), emDezembro.mesesEspecificos("e deste mês?"));
		assertEquals(List.of(YearMonth.of(2026, 3)), emDezembro.mesesEspecificos("e março?"));
		assertEquals(List.of(YearMonth.of(2025, 2)), emDezembro.mesesEspecificos("as vendas de fevereiro de 2025"));
		assertEquals(List.of(), emDezembro.mesesEspecificos("as vendas dos últimos dez meses"));
	}

	@Test
	void mesSemAnoQueAindaNaoChegouEhODoAnoPassado() {
		ExtratorDePedidoDeDados emJaneiro = em("2027-01-10T15:00:00Z");

		assertEquals(List.of(YearMonth.of(2026, 11)), emJaneiro.mesesEspecificos("como foram as vendas de novembro"));
		assertEquals(List.of(YearMonth.of(2026, 12)), emJaneiro.mesesEspecificos("o mês passado"));
	}

	@Test
	void ultimoMesViraMesEscolhidoENaoOsUltimosDoisMeses() {
		PedidoDeDados pedido = em("2026-12-01T15:00:00Z").extrair("me mostra as vendas do último mês").orElseThrow();

		assertEquals(List.of(YearMonth.of(2026, 11)), pedido.mesesEspecificos());
		assertEquals(0, ExtratorDePedidoDeDados.meses(Texto.normalizar("só o último mês")));
	}

	// O desenho do gráfico

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"mostra em pizza|PIZZA",
			"faz um gráfico de pizza das vendas por região|PIZZA",
			"pizza|PIZZA",
			"e em rosca?|PIZZA",
			"e em linha?|LINHA",
			"quero o gráfico de linha|LINHA",
			"muda pra linha, por favor|LINHA",
			"me mostra a linha do tempo|LINHA",
			"manda em barras|BARRAS",
			"um gráfico de colunas|BARRAS",
			"ranking dos produtos|RANKING",
			"em barras horizontais|RANKING",
			"ordena do maior para o menor|RANKING",
			"troca a pizza por barras|BARRAS",
			"quero em linha, em vez de em barras|LINHA",
			"não em pizza, em linha|LINHA" })
	void reconheceODesenhoPedido(String mensagem, TipoDeGrafico esperado) {
		assertEquals(Optional.of(esperado), extrator.tipoDeGrafico(mensagem));
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"quero as vendas por linha de produto",
			"as vendas estão em linha com a meta?",
			"o leitor de código de barras parou",
			"quantas pizzas vendemos em novembro?",
			"manda a planilha com os meses em colunas",
			"não quero em pizza",
			"me mostra as vendas" })
	void naoConfundeOutrasPalavrasComODesenho(String mensagem) {
		assertEquals(Optional.empty(), extrator.tipoDeGrafico(mensagem));
	}

	@Test
	void desenhoPedidoEntraNoPedidoComOGraficoEServeDePista() {
		PedidoDeDados pedido = extrator.extrair("vendas em pizza").orElseThrow();

		assertEquals(AssuntoDosDados.VENDAS, pedido.assunto());
		assertEquals(TipoDeGrafico.PIZZA, pedido.tipo());
		assertTrue(pedido.formatos().contains(FormatoDaResposta.GRAFICO));
		assertEquals(TipoDeGrafico.LINHA, extrator.lerSemPista("e em linha?").tipo());
		assertEquals(null, extrator.lerSemPista("e de fevereiro?").tipo());
	}
}
