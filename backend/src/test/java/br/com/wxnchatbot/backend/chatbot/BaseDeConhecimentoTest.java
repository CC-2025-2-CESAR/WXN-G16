package br.com.wxnchatbot.backend.chatbot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import br.com.wxnchatbot.backend.chatbot.BaseDeConhecimento.Achado;

/** A busca (o "R" do RAG) com a base de conhecimento de verdade, a que vai para produção. */
class BaseDeConhecimentoTest {

	private static final BaseDeConhecimento BASE = new BaseDeConhecimento("classpath*:conhecimento/*.md",
			new PathMatchingResourcePatternResolver());

	@Test
	void carregaTodosOsArquivosDivididosEmSecoes() {
		assertTrue(BASE.trechos().size() >= 30, "trechos: " + BASE.trechos().size());
		assertTrue(BASE.trechos().stream().anyMatch(t -> t.fonte().equals("faq-acesso.md") && t.titulo().equals("Esqueci a senha do portal")));
		assertTrue(BASE.texto().contains("Quem é a WXN"));
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"esqueci minha senha do portal, como faço?|Esqueci a senha do portal",
			"não consigo logar no portal|Não consigo entrar no portal",
			"não consigo fazer login|Não consigo entrar no portal",
			"minha conta foi bloqueada depois de errar a senha|Conta bloqueada depois de várias tentativas",
			"a nota fiscal voltou rejeitada pela sefaz|Nota fiscal rejeitada pela SEFAZ",
			"o pedido não aparece no ERP|Pedido ou cadastro não aparece no ERP",
			"o sistema está muito lento hoje|Sistema lento",
			"o relatório está mostrando valores diferentes do fechamento|Relatório com valores diferentes do esperado",
			"preciso da segunda via do boleto|Faturas e segunda via do boleto",
			"qual o horário do suporte?|Horário do suporte",
			"como cancelo uma nota que emiti errado?|Cancelar uma nota fiscal" })
	void achaATrechoCertoParaAPergunta(String pergunta, String titulo) {
		List<Achado> achados = BASE.buscar(pergunta, 3);

		assertFalse(achados.isEmpty(), pergunta);
		assertEquals(titulo, achados.get(0).trecho().titulo(), pergunta + " -> " + achados.stream()
				.map(a -> a.trecho().titulo() + " " + Math.round(a.pontuacao() * 10) / 10.0).toList());
	}

	@Test
	void respostaBoaPassaDaPontuacaoMinimaEConversaSemAssuntoNao() {
		assertTrue(BASE.melhorResposta("esqueci a senha do portal").isPresent());
		assertTrue(BASE.melhorResposta("hmm").isEmpty());
		assertTrue(BASE.melhorResposta("me conta uma piada").isEmpty());
		assertTrue(BASE.melhorResposta("pode me contar uma história?").isEmpty());
	}

	@Test
	void oVerboContarNaoViraAContaDoPortal() {
		assertEquals(List.of("piada"), BaseDeConhecimento.termos("Me conta uma piada"));
		assertEquals(List.of("histo"), BaseDeConhecimento.termos("pode contar uma história"));
		assertEquals(List.of("conta", "bloqu"), BaseDeConhecimento.termos("minha conta bloqueada"));
	}

	@Test
	void promptLevaOEssencialEOsTrechosDaPerguntaNaoABaseInteira() {
		String paraOPrompt = BASE.paraAPergunta("a nota fiscal foi rejeitada pela sefaz");

		assertTrue(paraOPrompt.contains("Quem é a WXN"));
		assertTrue(paraOPrompt.contains("Nota fiscal rejeitada pela SEFAZ"));
		assertFalse(paraOPrompt.contains("Esqueci a senha do portal"));
		assertTrue(paraOPrompt.length() < BASE.texto().length());
	}

	@Test
	void basePequenaVaiInteira() {
		BaseDeConhecimento pequena = new BaseDeConhecimento("A WXN atende de segunda a sexta.");

		assertEquals("A WXN atende de segunda a sexta.", pequena.paraAPergunta("qualquer coisa"));
	}

	@Test
	void termosSaoSemAcentoSemPalavrasVaziasECortados() {
		assertEquals(List.of("integ", "acess"), BaseDeConhecimento.termos("Integração do acesso"));
		assertEquals(List.of("nota", "fisca"), BaseDeConhecimento.termos("as notas fiscais"));
	}
}
