package br.com.wxnchatbot.backend.chatbot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;

import br.com.wxnchatbot.backend.llm.LlmClient;
import br.com.wxnchatbot.backend.llm.MensagemLlm;
import br.com.wxnchatbot.backend.llm.MensagemLlm.Papel;

/** Nos dados da empresa, a LLM pode mudar as palavras, mas não os números. */
class RedatorNumerosExatosTest {

	private static final String RASCUNHO = "Aqui estão as vendas faturadas de junho a novembro de 2026: R$ 1.386.420,00 no total. "
			+ "O melhor mês foi novembro de 2026, com R$ 268.330,00.";
	private static final List<MensagemLlm> HISTORICO = List.of(new MensagemLlm(Papel.USUARIO, "vendas"));

	private final LlmClient llm = mock(LlmClient.class);
	private final RedatorComLlm redator = new RedatorComLlm(llm);

	@Test
	void textoComOsMesmosNumerosPassa() {
		String texto = "Prontinho! De junho a novembro de 2026 vocês faturaram R$ 1.386.420,00, e o mês mais forte foi "
				+ "novembro de 2026, com R$ 268.330,00.";
		when(llm.responder(anyString(), any())).thenReturn(texto);

		assertEquals(texto, redator.escrever(Situacao.DADOS_ENCONTRADOS, RASCUNHO, HISTORICO));
	}

	@Test
	void numeroArredondadoOuInventadoVoltaParaORascunho() {
		when(llm.responder(anyString(), any())).thenReturn(
				"De junho a novembro de 2026 foram cerca de R$ 1,4 milhão; o melhor mês foi novembro de 2026, com R$ 268.330,00.");
		assertEquals(RASCUNHO, redator.escrever(Situacao.DADOS_ENCONTRADOS, RASCUNHO, HISTORICO));

		when(llm.responder(anyString(), any())).thenReturn(RASCUNHO + " Isso dá 15% a mais que no ano passado.");
		assertEquals(RASCUNHO, redator.escrever(Situacao.DADOS_ENCONTRADOS, RASCUNHO, HISTORICO));
	}

	@Test
	void comparaOsNumerosComoTexto() {
		assertTrue(RedatorComLlm.mesmosNumeros("Total: 1.200,50 e 99,5%.", "Deu 99,5% e 1.200,50 no total."));
		assertFalse(RedatorComLlm.mesmosNumeros("Total: 1.200,50.", "Total: 1.200,5."));
	}
}
