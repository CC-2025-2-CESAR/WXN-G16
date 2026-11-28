package br.com.wxnchatbot.backend.chatbot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import br.com.wxnchatbot.backend.ferramenta.AssuntoDosDados;
import br.com.wxnchatbot.backend.ferramenta.PedidoDeDados;
import br.com.wxnchatbot.backend.relatorio.FormatoDaResposta;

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
			"como foram as vendas este mês?|2",
			"relatório de vendas|6" })
	void leOPeriodo(String mensagem, int meses) {
		assertEquals(meses, extrator.extrair(mensagem).orElseThrow().meses());
	}

	@Test
	void lerSemPistaAceitaSoOAssunto() {
		assertEquals(AssuntoDosDados.NOTAS_FISCAIS, extrator.lerSemPista("as notas").assunto());
		assertEquals(null, extrator.lerSemPista("tanto faz").assunto());
	}
}
