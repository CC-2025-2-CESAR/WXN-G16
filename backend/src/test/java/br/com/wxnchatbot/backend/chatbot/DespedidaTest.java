package br.com.wxnchatbot.backend.chatbot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DespedidaTest {

	@ParameterizedTest
	@ValueSource(strings = { "tchau", "Era só isso, obrigada!", "Até mais, Lily", "Não preciso de mais nada",
			"pode encerrar", "Pode encerrar a conversa, valeu", "por hoje é só" })
	void despedidaClaraEncerraNaHora(String mensagem) {
		assertTrue(Despedida.seDespediu(mensagem), mensagem);
	}

	@ParameterizedTest
	@ValueSource(strings = { "Tchau? Já vai?", "Tchau, mas antes queria ver as faturas", "Pode encerrar o chamado",
			"pode fechar minha conta", "Só isso?", "Como eu encerro a conversa?" })
	void naoEDespedidaQuandoTemPerguntaRessalvaOuOutroAssunto(String mensagem) {
		assertFalse(Despedida.seDespediu(mensagem), mensagem);
	}

	@ParameterizedTest
	@ValueSource(strings = { "Deu certo!", "funcionou, obrigado", "Consegui, valeu", "Agora voltou a funcionar" })
	void problemaResolvido(String mensagem) {
		assertTrue(Despedida.resolveu(mensagem), mensagem);
		assertFalse(Despedida.seDespediu(mensagem), mensagem);
	}

	@ParameterizedTest
	@ValueSource(strings = { "Ainda não deu certo", "não funcionou", "Consegui entrar, mas o relatório sumiu",
			"deu certo?" })
	void problemaQueContinuaNaoEResolvido(String mensagem) {
		assertFalse(Despedida.resolveu(mensagem), mensagem);
	}

	@ParameterizedTest
	@ValueSource(strings = { "Obrigada!", "valeu", "Muito obrigado pela ajuda, Lily!", "vlw" })
	void agradecimentoSozinho(String mensagem) {
		assertTrue(Despedida.soAgradece(mensagem), mensagem);
	}

	@ParameterizedTest
	@ValueSource(strings = { "Obrigado, quero ver as faturas", "Obrigado pela informação sobre o chamado", "ok" })
	void agradecimentoComPedidoNaoEAgradecimentoSozinho(String mensagem) {
		assertFalse(Despedida.soAgradece(mensagem), mensagem);
	}

	@ParameterizedTest
	@ValueSource(strings = { "não", "Não, obrigado", "nada não", "só isso", "tudo certo", "por enquanto não", "valeu",
			"tchau" })
	void recusaDeMaisAjuda(String mensagem) {
		assertTrue(Despedida.recusaMaisAjuda(mensagem), mensagem);
	}

	@ParameterizedTest
	@ValueSource(strings = { "não sei", "Não, quero ver as faturas", "sim", "não consigo entrar no sistema" })
	void naoERecusaDeMaisAjuda(String mensagem) {
		assertFalse(Despedida.recusaMaisAjuda(mensagem), mensagem);
	}

	@Test
	void reconheceAPerguntaDeMaisAjudaSoNaUltimaFrase() {
		assertTrue(Despedida.perguntouSeQuerMaisAlgo("Pronto! Posso ajudar com mais alguma coisa?"));
		assertTrue(Despedida.perguntouSeQuerMaisAlgo("Está tudo certo.\nQuer ajuda com algo mais?"));
		assertFalse(Despedida.perguntouSeQuerMaisAlgo("Se precisar de mais alguma coisa, é só chamar. Quer que eu abra o chamado?"));
		assertFalse(Despedida.perguntouSeQuerMaisAlgo("Posso ajudar com mais alguma coisa."));
		assertFalse(Despedida.perguntouSeQuerMaisAlgo(null));
	}

	@Test
	void ultimaPerguntaPegaAFraseQueTerminaNoUltimoPontoDeInterrogacao() {
		assertEquals("Qual delas?", Despedida.ultimaPergunta("Achei três demandas. Qual delas?"));
		assertEquals("", Despedida.ultimaPergunta("Sem pergunta aqui."));
	}
}
