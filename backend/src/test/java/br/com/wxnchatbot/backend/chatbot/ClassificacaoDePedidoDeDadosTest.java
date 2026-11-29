package br.com.wxnchatbot.backend.chatbot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import br.com.wxnchatbot.backend.ferramenta.AssuntoDosDados;
import br.com.wxnchatbot.backend.llm.LlmClient;
import br.com.wxnchatbot.backend.llm.MensagemLlm;
import br.com.wxnchatbot.backend.llm.MensagemLlm.Papel;
import br.com.wxnchatbot.backend.relatorio.FormatoDaResposta;
import tools.jackson.databind.json.JsonMapper;

/** Os dois classificadores (regras e LLM) reconhecendo pedidos de dados da empresa. */
class ClassificacaoDePedidoDeDadosTest {

	private final ClassificadorPorRegras regras = new ClassificadorPorRegras(new ExtratorDeProtocolo());
	private final LlmClient llm = mock(LlmClient.class);
	private final ClassificadorComLlm comLlm = new ClassificadorComLlm(llm, regras, JsonMapper.builder().build());

	private static List<MensagemLlm> conversa(String texto) {
		return List.of(new MensagemLlm(Papel.USUARIO, texto));
	}

	@Test
	void regrasReconhecemOPedidoDeDados() {
		ResultadoIntencao resultado = regras.classificar(conversa("me manda a planilha de vendas do último trimestre"));

		assertEquals(Intencao.CONSULTAR_DADOS, resultado.intencao());
		assertEquals(AssuntoDosDados.VENDAS, resultado.dados().assunto());
		assertEquals(Set.of(FormatoDaResposta.PLANILHA), resultado.dados().formatos());
		assertEquals(3, resultado.dados().meses());
	}

	@Test
	void regrasDeixamProtocoloEPedidoDeAtendenteNaFrente() {
		assertEquals(Intencao.CONSULTAR_DEMANDA, regras.classificar(conversa("relatório da WXN-2026-0001")).intencao());
		assertEquals(Intencao.FALAR_COM_HUMANO, regras.classificar(conversa("quero um atendente para ver as vendas")).intencao());
		assertEquals(Intencao.ABRIR_CHAMADO, regras.classificar(conversa("abrir chamado sobre o relatório de vendas")).intencao());
	}

	@Test
	void llmTrazAssuntoFormatosEMeses() {
		when(llm.responderEmJson(anyString(), any(), any())).thenReturn("""
				{"intencao":"CONSULTAR_DADOS","confianca":0.93,"assunto":"DISPONIBILIDADE","formatos":["GRAFICO","PAINEL"],"meses":12}""");

		ResultadoIntencao resultado = comLlm.classificar(conversa("disponibilidade do último ano com gráfico e link"));

		assertEquals(Intencao.CONSULTAR_DADOS, resultado.intencao());
		assertEquals(AssuntoDosDados.DISPONIBILIDADE, resultado.dados().assunto());
		assertEquals(Set.of(FormatoDaResposta.GRAFICO, FormatoDaResposta.PAINEL), resultado.dados().formatos());
		assertEquals(12, resultado.dados().meses());
	}

	@Test
	void quandoALlmEsqueceOAssuntoAsPalavrasCompletam() {
		when(llm.responderEmJson(anyString(), any(), any())).thenReturn("""
				{"intencao":"CONSULTAR_DADOS","confianca":0.9,"assunto":"INVENTADO","formatos":["NADA"]}""");

		ResultadoIntencao resultado = comLlm.classificar(conversa("manda a planilha das notas fiscais"));

		assertEquals(AssuntoDosDados.NOTAS_FISCAIS, resultado.dados().assunto());
		assertEquals(Set.of(FormatoDaResposta.PLANILHA), resultado.dados().formatos());
		assertEquals(6, resultado.dados().meses());
	}

	@Test
	void pedidoDeDadosSemAssuntoFicaSemAssunto() {
		when(llm.responderEmJson(anyString(), any(), any())).thenReturn("""
				{"intencao":"CONSULTAR_DADOS","confianca":0.9}""");

		ResultadoIntencao resultado = comLlm.classificar(conversa("quero ver uns números"));

		assertNull(resultado.dados().assunto());
	}

	@Test
	void outrasIntencoesNaoTrazemPedidoDeDados() {
		when(llm.responderEmJson(anyString(), any(), any())).thenReturn("""
				{"intencao":"DUVIDA","confianca":0.9,"assunto":"VENDAS"}""");

		assertNull(comLlm.classificar(conversa("como funciona o painel de vendas?")).dados());
	}
}
