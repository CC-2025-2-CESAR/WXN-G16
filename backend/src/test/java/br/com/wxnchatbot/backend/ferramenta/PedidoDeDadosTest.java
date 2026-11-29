package br.com.wxnchatbot.backend.ferramenta;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;

import org.junit.jupiter.api.Test;

import br.com.wxnchatbot.backend.relatorio.FormatoDaResposta;

class PedidoDeDadosTest {

	private static Set<FormatoDaResposta> formatos(AssuntoDosDados assunto, FormatoDaResposta... pedidos) {
		return new PedidoDeDados(assunto, Set.of(pedidos), 6).formatosParaEnviar(true);
	}

	@Test
	void indicadorVaiComGraficoEPainelAMenosQueOClientePecaSoAPlanilha() {
		assertEquals(Set.of(FormatoDaResposta.GRAFICO, FormatoDaResposta.PAINEL), formatos(AssuntoDosDados.VENDAS));
		assertEquals(Set.of(FormatoDaResposta.GRAFICO, FormatoDaResposta.PAINEL),
				formatos(AssuntoDosDados.VENDAS, FormatoDaResposta.PAINEL));
		assertEquals(Set.of(FormatoDaResposta.PLANILHA, FormatoDaResposta.PAINEL),
				formatos(AssuntoDosDados.VENDAS, FormatoDaResposta.PLANILHA));
		assertEquals(Set.of(FormatoDaResposta.GRAFICO, FormatoDaResposta.PLANILHA, FormatoDaResposta.PAINEL),
				formatos(AssuntoDosDados.VENDAS, FormatoDaResposta.PLANILHA, FormatoDaResposta.GRAFICO));
	}

	@Test
	void faturasSoTemGraficoSePedidoEServicosNunca() {
		assertEquals(Set.of(FormatoDaResposta.PAINEL), formatos(AssuntoDosDados.FATURAS));
		assertEquals(Set.of(FormatoDaResposta.GRAFICO, FormatoDaResposta.PAINEL),
				formatos(AssuntoDosDados.FATURAS, FormatoDaResposta.GRAFICO));
		assertEquals(Set.of(FormatoDaResposta.PAINEL), formatos(AssuntoDosDados.SERVICOS, FormatoDaResposta.GRAFICO));
	}

	@Test
	void semDesenhoNaoHaGrafico() {
		assertEquals(Set.of(FormatoDaResposta.PAINEL), new PedidoDeDados(AssuntoDosDados.VENDAS).formatosParaEnviar(false));
	}

	@Test
	void mesesFicamEntre2e12E6QuandoNaoDito() {
		assertEquals(6, new PedidoDeDados(AssuntoDosDados.VENDAS, Set.of(), 0).meses());
		assertEquals(2, new PedidoDeDados(AssuntoDosDados.VENDAS, Set.of(), 1).meses());
		assertEquals(12, new PedidoDeDados(AssuntoDosDados.VENDAS, Set.of(), 40).meses());
	}
}
