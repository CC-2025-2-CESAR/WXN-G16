package br.com.wxnchatbot.backend.chatbot;

import java.util.Arrays;
import java.util.Set;

import org.springframework.stereotype.Component;

/**
 * Entende o "sim" ou o "não" do cliente depois que a Lily pergunta se pode abrir o chamado. Fica de fora da LLM de
 * propósito: abrir um chamado grava na API da WXN, então só um sim claro, feito apenas de palavras de concordância,
 * confirma. Qualquer outra coisa não abre o chamado.
 */
@Component
public class InterpretadorDeConfirmacao {

	public enum Resposta {
		SIM, NAO, INDEFINIDA
	}

	private static final Set<String> NEGATIVAS = Set.of("nao", "cancela", "cancelar", "cancele", "deixa", "desisto",
			"desistir", "nunca");

	private static final Set<String> AFIRMATIVAS = Set.of("sim", "s", "pode", "confirmo", "confirma", "confirmar",
			"isso", "ok", "okay", "certo", "claro", "quero", "beleza", "positivo", "uhum", "aham", "fechado");

	private static final Set<String> ENFEITES = Set.of("por", "favor", "pf", "pfv", "abrir", "abre", "abra", "mesmo",
			"com", "certeza", "tudo", "bem", "obrigado", "obrigada", "valeu", "o", "a", "e", "pode", "sim");

	/** O que pode aparecer num "sim" à oferta de um atendente ("pode chamar", "chama sim, por favor"). */
	private static final Set<String> ACEITES_DE_ATENDENTE = Set.of("sim", "s", "pode", "quero", "claro", "ok", "okay",
			"isso", "beleza", "por", "favor", "pf", "pfv", "chama", "chame", "chamar", "manda", "mande", "um", "uma",
			"atendente", "pessoa", "alguem", "prefiro", "ser", "gostaria", "obrigado", "obrigada", "e", "o", "a", "mesmo",
			"agora", "aceito", "positivo", "uhum", "aham", "fechado");

	private static final Set<String> SINAIS_DE_SIM = Set.of("sim", "s", "pode", "quero", "claro", "ok", "okay", "chama",
			"chame", "chamar", "manda", "mande", "prefiro", "gostaria", "beleza", "isso", "aceito", "positivo", "uhum",
			"aham", "fechado");

	/**
	 * O "sim" à oferta de um atendente. É mais solto que o do chamado ("pode chamar" vale), porque aceitar só coloca a
	 * conversa na fila, sem gravar nada na API da WXN. Qualquer negativa ou pedido diferente não é aceite.
	 */
	public boolean aceitaAtendente(String mensagem) {
		String[] palavras = Texto.normalizar(mensagem).strip().split(" ");
		return palavras.length <= 8 && Arrays.stream(palavras).noneMatch(NEGATIVAS::contains)
				&& Arrays.stream(palavras).allMatch(ACEITES_DE_ATENDENTE::contains)
				&& Arrays.stream(palavras).anyMatch(SINAIS_DE_SIM::contains);
	}

	public Resposta interpretar(String mensagem) {
		String[] palavras = Texto.normalizar(mensagem).strip().split(" ");
		if (Arrays.stream(palavras).anyMatch(NEGATIVAS::contains)) {
			return Resposta.NAO;
		}
		boolean soConcordancia = Arrays.stream(palavras).allMatch(p -> AFIRMATIVAS.contains(p) || ENFEITES.contains(p));
		boolean afirma = Arrays.stream(palavras).anyMatch(AFIRMATIVAS::contains);
		return soConcordancia && afirma ? Resposta.SIM : Resposta.INDEFINIDA;
	}
}
