package br.com.wxnchatbot.backend.chatbot;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * Reconhece, sem LLM, quando o cliente terminou: uma despedida ("tchau", "era só isso", "pode encerrar"), um problema
 * resolvido ("deu certo"), um agradecimento sozinho ("valeu!") ou um "não" quando a Lily pergunta se pode ajudar em mais
 * alguma coisa. Só vale para mensagens curtas e sem pergunta: "o chamado já foi resolvido?" é consulta, e "obrigado,
 * mas ainda não abre" é um problema. Na dúvida, não é despedida: a Lily continua a conversa.
 */
final class Despedida {

	private static final int PALAVRAS_MAXIMAS = 10;

	private static final List<String> DESPEDIDAS = List.of("tchau", "tchauzinho", "ate mais", "ate logo",
			"ate a proxima", "ate breve", "falou", "flw", "era so isso", "e so isso", "so isso", "por enquanto e so",
			"por hoje e so", "nao preciso de mais nada", "nao preciso mais de nada", "nao precisa de mais nada", "nada mais",
			"mais nada", "tudo resolvido", "bom fim de semana", "boa semana");

	/** Pedido para encerrar: não vale se a mensagem cita outra coisa que se encerra ("pode encerrar o chamado"). */
	private static final List<String> PEDIDOS_DE_ENCERRAR = List.of("pode encerrar", "pode fechar", "pode finalizar",
			"encerrar a conversa", "encerra a conversa", "encerre a conversa", "encerrar o atendimento",
			"encerra o atendimento", "finalizar o atendimento", "finaliza o atendimento");

	/** Problema resolvido, dito pelo cliente. Só conta sem negação: "ainda não deu certo" é um problema. */
	private static final List<String> RESOLVIDO = List.of("deu certo", "funcionou", "voltou a funcionar", "ja resolvi",
			"resolvi", "consegui resolver", "ja consegui", "consegui", "me ajudou", "ajudou muito", "ajudou bastante");

	private static final Set<String> AGRADECIMENTOS = Set.of("obrigado", "obrigada", "obrigadao", "obrigadinho",
			"obrigadinha", "obg", "obgd", "brigado", "brigada", "valeu", "vlw", "agradeco", "grato", "grata");

	/** O que pode vir junto do agradecimento sem mudar o sentido ("muito obrigada pela ajuda, Lily!"). */
	private static final Set<String> ENFEITES = Set.of("muito", "mt", "mto", "muitissimo", "pela", "pelo", "a", "o",
			"ajuda", "atencao", "lily", "ok", "okay", "certo", "beleza", "blz", "show", "top", "otimo", "otima", "perfeito",
			"perfeita", "legal", "joia", "entendi", "tudo", "demais", "viu", "ta", "bacana", "massa", "maravilha", "de",
			"novo", "mais", "uma", "vez", "e", "sua", "seu", "boa", "bom", "dia", "tarde", "noite", "ai", "querida");

	/** As palavras de quem responde que não precisa de mais nada ("não, obrigado", "nada não", "por enquanto é só"). */
	private static final Set<String> RECUSAS = Set.of("nao", "nada", "so", "isso", "era", "e", "por", "enquanto", "hoje",
			"tudo", "certo", "bem", "precisa", "preciso", "mesmo", "ta", "esta", "agora", "no", "momento", "mais", "de",
			"ok", "beleza", "obrigado", "obrigada", "valeu", "vlw", "brigado", "brigada", "obg", "a", "o");

	/** Uma ressalva ou um pedido novo: a mensagem não termina a conversa ("valeu, mas queria ver as faturas"). */
	private static final Set<String> CONTINUACOES = Set.of("mas", "porem", "entretanto", "contudo", "quero", "queria",
			"gostaria", "poderia", "como", "qual", "quais", "quando", "onde", "porque", "pq", "mostra", "mostrar", "manda",
			"mandar", "ver");

	private static final Set<String> NEGACOES = Set.of("nao", "nunca", "ainda", "sem", "nem");

	/** Coisas que o cliente também pode querer encerrar ou fechar, e que não são a conversa. */
	private static final Set<String> OUTROS_ASSUNTOS = Set.of("chamado", "chamados", "demanda", "demandas", "ticket",
			"protocolo", "pedido", "conta", "contrato", "assinatura", "plano", "usuario", "acesso", "cadastro", "servico",
			"fatura", "boleto", "nota", "notas");

	/** Como a Lily pergunta se pode ajudar em mais alguma coisa. */
	private static final List<String> PERGUNTAS_DE_MAIS_AJUDA = List.of("mais alguma coisa", "algo mais", "mais algo",
			"mais alguma duvida", "outra coisa", "em que mais", "mais algum");

	private Despedida() {
	}

	/** Qualquer sinal de fim: despedida, problema resolvido ou só um agradecimento. */
	static boolean encerra(String mensagem) {
		return seDespediu(mensagem) || resolveu(mensagem) || soAgradece(mensagem);
	}

	/** Despedida clara ou pedido para encerrar a conversa: a Lily encerra na hora. */
	static boolean seDespediu(String mensagem) {
		String texto = Texto.normalizar(mensagem);
		if (!curtaSemPergunta(mensagem, texto) || algumaPalavra(texto, CONTINUACOES)) {
			return false;
		}
		if (DESPEDIDAS.stream().anyMatch(frase -> Texto.contemFrase(texto, frase))) {
			return true;
		}
		return PEDIDOS_DE_ENCERRAR.stream().anyMatch(frase -> Texto.contemFrase(texto, frase))
				&& !algumaPalavra(texto, OUTROS_ASSUNTOS);
	}

	/** O cliente conta que deu certo ("funcionou!", "consegui, obrigado"). */
	static boolean resolveu(String mensagem) {
		String texto = Texto.normalizar(mensagem);
		return curtaSemPergunta(mensagem, texto) && !algumaPalavra(texto, CONTINUACOES)
				&& !algumaPalavra(texto, NEGACOES) && RESOLVIDO.stream().anyMatch(frase -> Texto.contemFrase(texto, frase));
	}

	/** Só um agradecimento ("obrigada!", "valeu, Lily", "muito obrigado pela ajuda"), sem pedido nenhum. */
	static boolean soAgradece(String mensagem) {
		String texto = Texto.normalizar(mensagem);
		if (!curtaSemPergunta(mensagem, texto)) {
			return false;
		}
		String[] palavras = palavras(texto);
		return Arrays.stream(palavras).anyMatch(AGRADECIMENTOS::contains)
				&& Arrays.stream(palavras).allMatch(p -> AGRADECIMENTOS.contains(p) || ENFEITES.contains(p));
	}

	/**
	 * A resposta de quem não precisa de mais nada, quando a Lily pergunta se pode ajudar em mais alguma coisa: "não",
	 * "não, obrigado", "nada não", "só isso", "tudo certo", um agradecimento ou uma despedida. "Não sei" e "não, quero
	 * ver as faturas" não são.
	 */
	static boolean recusaMaisAjuda(String mensagem) {
		if (encerra(mensagem)) {
			return true;
		}
		String texto = Texto.normalizar(mensagem);
		if (!curtaSemPergunta(mensagem, texto)) {
			return false;
		}
		boolean recusa = Texto.contemPalavra(texto, "nao") || Texto.contemPalavra(texto, "nada")
				|| Texto.contemFrase(texto, "so isso") || Texto.contemFrase(texto, "tudo certo")
				|| Texto.contemFrase(texto, "tudo bem");
		return recusa && Arrays.stream(palavras(texto)).allMatch(RECUSAS::contains);
	}

	/** A última pergunta da mensagem da Lily é se ela pode ajudar em mais alguma coisa. */
	static boolean perguntouSeQuerMaisAlgo(String daLily) {
		String pergunta = ultimaPergunta(daLily);
		if (pergunta.isEmpty()) {
			return false;
		}
		String texto = Texto.normalizar(pergunta);
		return PERGUNTAS_DE_MAIS_AJUDA.stream().anyMatch(frase -> Texto.contemFrase(texto, frase));
	}

	/** A frase que termina no último "?" do texto; vazio se não há pergunta. */
	static String ultimaPergunta(String texto) {
		if (texto == null) {
			return "";
		}
		int fim = texto.lastIndexOf('?');
		if (fim < 0) {
			return "";
		}
		int inicio = fim - 1;
		while (inicio >= 0 && ".!?\n".indexOf(texto.charAt(inicio)) < 0) {
			inicio--;
		}
		return texto.substring(inicio + 1, fim + 1).strip();
	}

	private static boolean curtaSemPergunta(String original, String normalizado) {
		int palavras = Texto.quantidadeDePalavras(normalizado);
		return original != null && !original.contains("?") && palavras > 0 && palavras <= PALAVRAS_MAXIMAS;
	}

	private static boolean algumaPalavra(String normalizado, Set<String> lista) {
		return Arrays.stream(palavras(normalizado)).anyMatch(lista::contains);
	}

	private static String[] palavras(String normalizado) {
		String simples = normalizado.strip();
		return simples.isEmpty() ? new String[0] : simples.split(" ");
	}
}
