package br.com.wxnchatbot.backend.chatbot;

/**
 * Em que ponto da conversa a Lily está quando precisa falar. O código decide a situação e traz os fatos num rascunho;
 * o {@link Redator} só escolhe as palavras. A descrição vai no prompt da LLM. Nas situações com {@code numerosExatos},
 * todo número do rascunho tem de aparecer igual no texto final, e a LLM não pode acrescentar número nenhum.
 */
public enum Situacao {

	PEDIR_PROTOCOLO("O cliente quer saber de uma demanda, mas ainda não informou o protocolo. Peça o número do protocolo."),
	PEDIR_DETALHES("O cliente quer abrir um chamado, mas ainda não explicou o problema. Peça que conte o que está acontecendo, com o máximo de detalhes."),
	PEDIR_SIM_OU_NAO("Há um chamado esperando confirmação e o cliente não respondeu sim nem não. Peça que responda sim para abrir ou não para cancelar."),
	PEDIR_CONFIRMACAO("Um chamado está pronto para ser aberto, mas só abre depois que o cliente confirmar. Mostre o que vai ser aberto e pergunte se pode confirmar."),
	CHAMADO_ABERTO("O chamado foi aberto. Avise o protocolo dele e que o cliente pode usá-lo para acompanhar o andamento com a Lily."),
	CHAMADO_CANCELADO("O cliente desistiu e nenhum chamado foi aberto. Confirme isso e pergunte se pode ajudar com mais alguma coisa."),
	CHAMADO_INDISPONIVEL("Não foi possível abrir o chamado agora. Peça que responda sim para tentar de novo em instantes, ou que peça para falar com um atendente."),
	PEDIDO_EXPIROU("Não há pedido de chamado esperando confirmação. Peça que o cliente conte de novo o que está acontecendo."),
	DEMANDA_ENCONTRADA("Informe ao cliente o andamento da demanda que ele consultou."),
	DEMANDA_NAO_ENCONTRADA("A demanda informada não existe. Diga que não encontrou e peça para conferir o número, ou ofereça chamar um atendente."),
	LISTAR_DEMANDAS("O cliente quer saber de uma demanda, mas não informou o protocolo. A mensagem-base lista as demandas da empresa dele: mostre a lista inteira, uma por linha, e pergunte qual ele quer acompanhar.", true),
	CONSULTA_INDISPONIVEL("O sistema da WXN não respondeu à consulta. Avise que não conseguiu consultar agora e sugira tentar de novo em instantes ou falar com um atendente."),
	PEDIR_ASSUNTO_DOS_DADOS("O cliente quer ver dados da empresa dele, mas não disse quais. Pergunte qual ele quer ver, citando as opções da mensagem-base."),
	DADOS_ENCONTRADOS("A Lily buscou os dados da empresa do cliente e manda junto o que a mensagem-base cita (gráfico, planilha ou link do painel). Apresente os números da mensagem-base, de forma clara, e diga o que foi enviado.", true),
	DADOS_SEM_SERVICO("A empresa do cliente não contratou o serviço que gera esse dado. Explique isso com gentileza e ofereça mostrar outro dado ou chamar a equipe comercial."),
	DADOS_INDISPONIVEIS("O sistema da WXN não respondeu à busca dos dados. Avise que não conseguiu buscar agora e sugira tentar de novo em instantes."),
	GRAFICO_TROCADO("O cliente pediu os mesmos dados num desenho de gráfico diferente, e a Lily mandou o gráfico novo. Diga isso em poucas palavras, como na mensagem-base, e cite as outras opções se ela citar.", true),
	GRAFICO_NAO_TROCADO("O cliente pediu outro desenho para o gráfico, mas a Lily não trocou: o desenho pedido não serve para esses dados, o gráfico já está nele ou o relatório não tem gráfico. Explique o motivo como na mensagem-base e ofereça as opções que ela cita.", true),
	DADOS_FORA_DO_PERIODO("Não há dados dos meses que o cliente pediu (estão no futuro ou antes do que o sistema guarda). Diga isso como na mensagem-base, com os meses que existem, e ofereça mostrar um deles.", true),
	FORA_DE_ESCOPO("O assunto não é da WXN. Explique com gentileza o que a Lily faz (como na mensagem-base) e ofereça ajuda com isso."),
	OFERECER_AJUDA_ANTES("O cliente pediu um atendente, mas ainda não contou o que precisa. Diga que a Lily resolve muita coisa na hora (como na mensagem-base), peça que conte o que aconteceu e avise que, se preferir mesmo falar com uma pessoa, é só pedir de novo."),
	PEDIR_ESCLARECIMENTO("A Lily não entendeu bem o pedido. Peça com gentileza que o cliente explique de outro jeito, citando exemplos do que ela sabe fazer, como na mensagem-base."),
	PROPOR_ATENDENTE("A Lily não conseguiu entender o pedido, nem depois de pedir que o cliente explicasse de outro jeito. Pergunte se ele quer que a Lily chame um atendente e diga que ele também pode explicar de outro jeito. Não diga que já chamou: ela só chama se o cliente aceitar."),
	PROPOR_ATENDENTE_SEM_PROTOCOLO("O cliente quer saber de uma demanda, mas não tem o protocolo e a Lily não a encontrou pelo nome. Explique que sem o protocolo não dá para localizar a demanda com segurança e pergunte se ele quer que a Lily chame um atendente para buscar pelo cadastro. Não diga que já chamou."),
	PROPOR_ATENDENTE_POR_DUVIDA("A Lily não tem certeza de que consegue ajudar com esse pedido. Diga isso com gentileza e pergunte se o cliente quer que ela chame um atendente. Não diga que já chamou."),
	ATENDENTE_RECUSADO("A Lily ofereceu chamar um atendente e o cliente não quis. Diga que tudo bem e peça que ele conte de outro jeito o que precisa, para a Lily continuar ajudando."),
	OFERECER_MAIS_AJUDA("O cliente agradeceu ou contou que deu certo. Responda com simpatia e pergunte se pode ajudar com mais alguma coisa. Não se despeça ainda."),
	ENCERRANDO("O cliente terminou e a Lily vai encerrar a conversa agora. Despeça-se com simpatia, avise que a conversa foi encerrada e que é só mandar uma mensagem quando precisar. Não faça pergunta."),
	ENCAMINHANDO("O cliente pediu uma pessoa e a conversa já entrou na fila de atendimento. Avise que logo um atendente assume.");

	private final String descricao;
	private final boolean numerosExatos;

	Situacao(String descricao) {
		this(descricao, false);
	}

	Situacao(String descricao, boolean numerosExatos) {
		this.descricao = descricao;
		this.numerosExatos = numerosExatos;
	}

	public String descricao() {
		return descricao;
	}

	/** Os números do rascunho são fatos (valores, quantidades, porcentagens): a LLM não pode mudar nem inventar. */
	public boolean numerosExatos() {
		return numerosExatos;
	}
}
