package br.com.wxnchatbot.backend.chatbot;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import br.com.wxnchatbot.backend.chatbot.BaseDeConhecimento.Trecho;
import br.com.wxnchatbot.backend.chatbot.DecisaoDoTurno.Encaminhar;
import br.com.wxnchatbot.backend.chatbot.DecisaoDoTurno.Encerrar;
import br.com.wxnchatbot.backend.chatbot.DecisaoDoTurno.Responder;
import br.com.wxnchatbot.backend.chatbot.InterpretadorDeConfirmacao.Resposta;
import br.com.wxnchatbot.backend.ferramenta.AssuntoDosDados;
import br.com.wxnchatbot.backend.ferramenta.ConfirmacaoChamadoServico;
import br.com.wxnchatbot.backend.ferramenta.ConsultaDeDadosFerramenta;
import br.com.wxnchatbot.backend.ferramenta.ConsultaDemandaFerramenta;
import br.com.wxnchatbot.backend.ferramenta.GeradorDeRelatorioComLlm;
import br.com.wxnchatbot.backend.ferramenta.PedidoDeConfirmacao;
import br.com.wxnchatbot.backend.ferramenta.PedidoDeDados;
import br.com.wxnchatbot.backend.ferramenta.ResultadoAbertura;
import br.com.wxnchatbot.backend.ferramenta.ResultadoConsultaDeDados;
import br.com.wxnchatbot.backend.ferramenta.ResultadoConsultaDemanda;
import br.com.wxnchatbot.backend.ferramenta.SolicitacaoChamadoFerramenta;
import br.com.wxnchatbot.backend.integracao.wxn.Demanda;
import br.com.wxnchatbot.backend.integracao.wxn.NovoChamado;
import br.com.wxnchatbot.backend.integracao.wxn.PortalDoClienteGateway;
import br.com.wxnchatbot.backend.integracao.wxn.PortalIndisponivelException;
import br.com.wxnchatbot.backend.integracao.wxn.StatusDemanda;
import br.com.wxnchatbot.backend.llm.LlmClient;
import br.com.wxnchatbot.backend.llm.LlmIndisponivelException;
import br.com.wxnchatbot.backend.llm.MensagemLlm;
import br.com.wxnchatbot.backend.llm.MensagemLlm.Papel;
import br.com.wxnchatbot.backend.llm.PromptDaLily;
import br.com.wxnchatbot.backend.model.Conversa;
import br.com.wxnchatbot.backend.model.Mensagem;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio;
import br.com.wxnchatbot.backend.relatorio.FormatoDaResposta;
import br.com.wxnchatbot.backend.relatorio.Relatorio;
import br.com.wxnchatbot.backend.relatorio.RelatorioPreparado;
import br.com.wxnchatbot.backend.relatorio.RelatorioServico;
import br.com.wxnchatbot.backend.relatorio.TipoDeGrafico;
import br.com.wxnchatbot.backend.model.NivelUrgencia;
import br.com.wxnchatbot.backend.model.TipoRemetente;
import br.com.wxnchatbot.backend.service.ClassificadorUrgencia;

/**
 * Escolhe o caminho de cada mensagem: descobre a intenção e chama a ferramenta certa. O que mexe em dados (consultar
 * a demanda, buscar os painéis da empresa, abrir o chamado) é decidido aqui, em código. As palavras de cada resposta
 * passam pelo {@link Redator}: com uma LLM configurada é ela que escreve (sem mudar os fatos), sem LLM valem os
 * textos prontos abaixo.
 *
 * <p>A Lily tenta resolver antes de chamar uma pessoa: dúvida vai para a base de conhecimento (RAG) com o contexto do
 * cliente; pedido sem protocolo mostra a lista de demandas; mensagem confusa ganha uma pergunta antes; e quem pede um
 * atendente logo de cara ouve antes o que ela consegue fazer (se insistir, ou se o caso for grave, vai para a fila).
 * Quando é ela que não consegue ajudar, pergunta se pode chamar um atendente e só chama se o cliente aceitar.
 *
 * <p>A Lily também encerra a conversa: na despedida ("tchau", "era só isso") encerra na hora; num agradecimento ou
 * quando o cliente conta que deu certo, pergunta antes se pode ajudar em mais alguma coisa.
 *
 * <p>Logo depois de um relatório, "mostra em pizza" ou "outro gráfico" manda os mesmos dados em outro desenho, sem
 * passar pela classificação nem gerar dados de novo (os números continuam os mesmos).
 */
@Component
public class RoteadorDeIntencao {

	private static final Logger log = LoggerFactory.getLogger(RoteadorDeIntencao.class);

	static final String PEDIR_PROTOCOLO = "Claro! Qual é o protocolo da demanda? Ele tem o formato WXN-2026-0001.";
	static final String PEDIR_DETALHES = "Posso abrir um chamado para você. Me conta o que está acontecendo, com o máximo de detalhes que puder.";
	static final String PEDIR_SIM_OU_NAO = "Responda sim para eu abrir o chamado ou não para cancelar.";
	static final String FORA_DE_ESCOPO = "Eu só consigo ajudar com assuntos da WXN: dúvidas e problemas nos sistemas, painéis, relatórios e faturas da sua empresa, o andamento de demandas e a abertura de chamados. Posso ajudar com algum deles?";
	static final String CONSULTA_INDISPONIVEL = "Não consegui consultar a demanda agora. Tente de novo em instantes ou peça para falar com um atendente.";
	static final String CHAMADO_INDISPONIVEL = "Não consegui abrir o chamado agora. Responda sim para eu tentar de novo em instantes ou peça para falar com um atendente.";
	static final String PEDIDO_EXPIROU = "Não encontrei um pedido de chamado esperando confirmação. Se quiser, me conte de novo o que está acontecendo.";
	static final String CHAMADO_CANCELADO = "Tudo bem, não abri o chamado. Posso ajudar com mais alguma coisa?";
	public static final String ENCAMINHANDO = "Claro! Vou chamar um atendente para te ajudar. Você já está na fila e logo alguém assume a conversa.";
	static final String PROPOR_ATENDENTE = "Ainda não consegui entender o que você precisa. Quer que eu chame um atendente? Se preferir, me conte de outro jeito que eu continuo tentando.";
	static final String PROPOR_ATENDENTE_SEM_PROTOCOLO = "Sem o protocolo eu não consigo localizar a demanda com segurança. Quer que eu chame um atendente para buscar pelo seu cadastro?";
	static final String PROPOR_ATENDENTE_POR_DUVIDA = "Não tenho certeza de que consigo ajudar com isso por aqui. Quer que eu chame um atendente?";
	static final String ATENDENTE_RECUSADO = "Tudo bem! Então me conta de outro jeito o que você precisa, que eu continuo tentando por aqui.";
	public static final String OFERECER_MAIS_AJUDA = "Fico feliz em ajudar! Posso ajudar com mais alguma coisa?";
	public static final String ENCERRANDO = "Combinado! Vou encerrar nossa conversa por aqui. Quando precisar, é só mandar uma mensagem que eu te atendo de novo.";
	public static final String RESUMO_DO_ENCERRAMENTO = "Encerrada pela Lily: o cliente terminou (se despediu ou disse que não precisava de mais nada).";
	static final String PEDIR_ASSUNTO_DOS_DADOS = "Posso te mostrar estes dados da sua empresa: vendas faturadas, disponibilidade do sistema, sincronizações com o ERP, notas fiscais, chamados de suporte, usuários ativos, faturas e serviços contratados. Qual você quer ver? Mando com gráfico, planilha ou link do painel.";
	static final String DADOS_INDISPONIVEIS = "Não consegui buscar esses dados agora. Tente de novo em instantes, por favor.";
	static final String OFERECER_AJUDA_ANTES = "Posso resolver muita coisa por aqui agora mesmo: tirar dúvidas e resolver problemas no sistema, mostrar painéis, relatórios e faturas, ver o andamento de demandas e abrir chamados. Me conta o que aconteceu? Se preferir mesmo falar com uma pessoa, é só pedir de novo que eu te passo para um atendente.";
	static final String SEM_GRAFICO = "Esse relatório é uma lista, sem números para desenhar num gráfico. Se quiser, me peça outro dado que eu mando em gráfico.";
	static final String PEDIR_ESCLARECIMENTO = "Não entendi bem o que você precisa. Pode me contar de outro jeito? Por exemplo: não consigo entrar no portal, quero ver o painel de vendas ou como está a minha demanda.";

	private static final int TITULO_USADO_MAXIMO = 100;
	private static final int DEMANDAS_NA_LISTA = 5;
	/** Palavras que não ajudam a achar uma demanda pelo nome ("como está a minha demanda do relatório"). */
	private static final Set<String> PALAVRAS_DE_CONSULTA = Set.of("deman", "chama", "statu", "andam", "proto", "acomp",
			"consu", "situa", "pedid", "sobre", "favor", "quero", "saber", "minha", "nossa");

	/** O que a Lily acabou de pedir ao cliente: a próxima mensagem dele é a resposta a esse pedido. */
	private enum Pendencia {
		PROTOCOLO, DETALHES, ASSUNTO_DOS_DADOS, ATENDENTE_OFERECIDO, ESCLARECIMENTO,
		/** A Lily perguntou se pode ajudar em mais alguma coisa: um "não" agora encerra a conversa. */
		ENCERRAMENTO_OFERECIDO,
		/** A Lily não conseguiu ajudar e perguntou se pode chamar um atendente: só um "sim" chama. */
		ATENDENTE_PROPOSTO
	}

	/** O caminho escolhido para a mensagem e o que o classificador achou dela. */
	private record Rota(Intencao intencao, Boolean descricaoSuficiente, PedidoDeDados dados) {
	}

	private final ClassificadorDeIntencao classificador;
	private final ExtratorDeProtocolo extrator;
	private final InterpretadorDeConfirmacao interpretador;
	private final ConsultaDemandaFerramenta consultaDemanda;
	private final SolicitacaoChamadoFerramenta solicitacaoChamado;
	private final ConfirmacaoChamadoServico confirmacaoChamado;
	private final LlmClient llm;
	private final BaseDeConhecimento conhecimento;
	private final Redator redator;
	private final double limiarDeConfianca;
	private final ExtratorDePedidoDeDados extratorDeDados;
	private final ConsultaDeDadosFerramenta consultaDeDados;
	private final PortalDoClienteGateway portal;
	private final ContextoDoCliente contextoDoCliente;
	private final ClassificadorUrgencia urgencia;
	/**
	 * Em memória, como os pedidos de chamado esperando confirmação. Antes o pedido era reconhecido pelo texto pronto da
	 * Lily na conversa, o que não vale mais quando é a LLM que escreve.
	 */
	private final Map<UUID, Pendencia> pendencias = new ConcurrentHashMap<>();
	/** Por que a Lily ofereceu o atendente (vai para o ticket se o cliente aceitar). */
	private final Map<UUID, String> motivosDaProposta = new ConcurrentHashMap<>();
	/** Só existe com a Gemini ligada; sem ele a Lily usa a consulta de sempre. */
	private GeradorDeRelatorioComLlm gerador;
	/** Lê os relatórios já mandados (para trocar o desenho e para a geração não contradizer números); opcional nos testes. */
	private RelatorioServico relatorios;

	@Autowired
	public RoteadorDeIntencao(ClassificadorDeIntencao classificador, ExtratorDeProtocolo extrator,
			InterpretadorDeConfirmacao interpretador, ConsultaDemandaFerramenta consultaDemanda,
			SolicitacaoChamadoFerramenta solicitacaoChamado, ConfirmacaoChamadoServico confirmacaoChamado, LlmClient llm,
			BaseDeConhecimento conhecimento, Redator redator,
			@Value("${chatbot.intencao.limiar-confianca:0.7}") double limiarDeConfianca,
			ExtratorDePedidoDeDados extratorDeDados, ConsultaDeDadosFerramenta consultaDeDados, PortalDoClienteGateway portal,
			ContextoDoCliente contextoDoCliente, ClassificadorUrgencia urgencia) {
		this.classificador = classificador;
		this.extrator = extrator;
		this.interpretador = interpretador;
		this.consultaDemanda = consultaDemanda;
		this.solicitacaoChamado = solicitacaoChamado;
		this.confirmacaoChamado = confirmacaoChamado;
		this.llm = llm;
		this.conhecimento = conhecimento;
		this.redator = redator;
		this.limiarDeConfianca = limiarDeConfianca;
		this.extratorDeDados = extratorDeDados == null ? new ExtratorDePedidoDeDados() : extratorDeDados;
		this.consultaDeDados = consultaDeDados;
		this.portal = portal;
		this.contextoDoCliente = contextoDoCliente;
		this.urgencia = urgencia == null ? new ClassificadorUrgencia() : urgencia;
	}

	/** Com a Gemini ligada, a Lily gera os dados de qualquer pedido na hora (veja {@link GeradorDeRelatorioComLlm}). */
	@Autowired(required = false)
	void usarGeradorDeRelatorio(GeradorDeRelatorioComLlm gerador) {
		this.gerador = gerador;
	}

	/** Com os relatórios já mandados à mão, a Lily troca o desenho do gráfico ("mostra em pizza") sem gerar dados de novo. */
	@Autowired(required = false)
	void usarRelatorios(RelatorioServico relatorios) {
		this.relatorios = relatorios;
	}

	/** Sem as ferramentas de dados (painéis, lista de demandas, contexto do cliente): só as ferramentas de demanda. */
	public RoteadorDeIntencao(ClassificadorDeIntencao classificador, ExtratorDeProtocolo extrator,
			InterpretadorDeConfirmacao interpretador, ConsultaDemandaFerramenta consultaDemanda,
			SolicitacaoChamadoFerramenta solicitacaoChamado, ConfirmacaoChamadoServico confirmacaoChamado, LlmClient llm,
			BaseDeConhecimento conhecimento, Redator redator, double limiarDeConfianca) {
		this(classificador, extrator, interpretador, consultaDemanda, solicitacaoChamado, confirmacaoChamado, llm, conhecimento,
				redator, limiarDeConfianca, null, null, null, null, null);
	}

	/** Igual ao anterior, com os textos prontos da Lily (sem LLM escrevendo as respostas). */
	public RoteadorDeIntencao(ClassificadorDeIntencao classificador, ExtratorDeProtocolo extrator,
			InterpretadorDeConfirmacao interpretador, ConsultaDemandaFerramenta consultaDemanda,
			SolicitacaoChamadoFerramenta solicitacaoChamado, ConfirmacaoChamadoServico confirmacaoChamado, LlmClient llm,
			BaseDeConhecimento conhecimento, double limiarDeConfianca) {
		this(classificador, extrator, interpretador, consultaDemanda, solicitacaoChamado, confirmacaoChamado, llm,
				conhecimento, new RedatorPorModelos(), limiarDeConfianca);
	}

	/** Decide o que fazer com a última mensagem do histórico (a do cliente, já gravada na conversa). */
	public DecisaoDoTurno decidir(Conversa conversa, List<MensagemLlm> historico) {
		String texto = ultimaDoCliente(historico);
		UUID empresaId = conversa.getEmpresa().getId();
		Pendencia pendente = pendencias.remove(conversa.getId());
		String motivoDaProposta = motivosDaProposta.remove(conversa.getId());
		if (confirmacaoChamado.temPedidoPendente(empresaId, conversa.getId())) {
			return tratarConfirmacao(empresaId, conversa, historico, texto);
		}
		String anterior = ultimaDoChatbot(conversa).orElse("");
		if (pendente == Pendencia.ATENDENTE_PROPOSTO) {
			Optional<DecisaoDoTurno> resposta = respostaAoAtendenteProposto(texto, motivoDaProposta, historico);
			if (resposta.isPresent()) {
				return resposta.get();
			}
		}
		boolean ofereceuMaisAjuda = pendente == Pendencia.ENCERRAMENTO_OFERECIDO || Despedida.perguntouSeQuerMaisAlgo(anterior);
		if (ofereceuMaisAjuda && Despedida.recusaMaisAjuda(texto)) {
			return encerrar(historico);
		}
		boolean esperaProtocolo = pendente == Pendencia.PROTOCOLO || anterior.equals(PEDIR_PROTOCOLO);
		boolean esperaDetalhes = pendente == Pendencia.DETALHES || anterior.equals(PEDIR_DETALHES);
		boolean esperaAssunto = pendente == Pendencia.ASSUNTO_DOS_DADOS;
		if (!esperaProtocolo && !esperaDetalhes) {
			Optional<DecisaoDoTurno> troca = trocarDeGrafico(conversa, texto, historico);
			if (troca.isPresent()) {
				return troca.get();
			}
		}
		Rota rota = rotaDe(historico, texto, esperaProtocolo, esperaDetalhes, esperaAssunto);
		if (rota.intencao() == Intencao.DUVIDA || rota.intencao() == Intencao.INCERTO) {
			Optional<PedidoDeDados> continuacao = continuacaoDeDados(conversa, texto);
			if (continuacao.isPresent()) {
				rota = new Rota(Intencao.CONSULTAR_DADOS, null, continuacao.get());
			}
		}
		return switch (rota.intencao()) {
			case CONSULTAR_DEMANDA -> consultar(empresaId, conversa.getId(), texto, esperaProtocolo, historico);
			case CONSULTAR_DADOS -> consultarDados(conversa, rota.dados(), texto, historico);
			case ABRIR_CHAMADO -> abrirChamado(empresaId, conversa.getId(), texto, esperaDetalhes, rota.descricaoSuficiente(),
					historico);
			case DUVIDA -> responderDuvida(conversa, historico);
			case FALAR_COM_HUMANO -> pedidoDeAtendente(conversa, texto, historico, pendente);
			case ENCERRAR -> fimDaConversa(conversa.getId(), texto, ofereceuMaisAjuda, historico);
			case FORA_DE_ESCOPO -> responder(Situacao.FORA_DE_ESCOPO, FORA_DE_ESCOPO, historico);
			case INCERTO -> incerto(conversa, texto, historico, pendente);
		};
	}

	private Responder responder(Situacao situacao, String rascunho, List<MensagemLlm> historico) {
		return new Responder(redator.escrever(situacao, rascunho, historico));
	}

	private Encaminhar encaminhar(String motivo, Situacao situacao, String rascunho, List<MensagemLlm> historico) {
		return new Encaminhar(motivo, redator.escrever(situacao, rascunho, historico));
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Fim da conversa e atendente como último recurso
	// ---------------------------------------------------------------------------------------------------------------

	/** Despedida clara encerra na hora; agradecimento ou "deu certo" ganha antes um "posso ajudar em mais alguma coisa?". */
	private DecisaoDoTurno fimDaConversa(UUID conversaId, String texto, boolean jaOfereceu, List<MensagemLlm> historico) {
		if (jaOfereceu || Despedida.seDespediu(texto)) {
			return encerrar(historico);
		}
		pendencias.put(conversaId, Pendencia.ENCERRAMENTO_OFERECIDO);
		return responder(Situacao.OFERECER_MAIS_AJUDA, OFERECER_MAIS_AJUDA, historico);
	}

	private Encerrar encerrar(List<MensagemLlm> historico) {
		return new Encerrar(RESUMO_DO_ENCERRAMENTO, redator.escrever(Situacao.ENCERRANDO, ENCERRANDO, historico));
	}

	/** A Lily não conseguiu ajudar: pergunta se pode chamar um atendente e só chama se o cliente aceitar. */
	private Responder proporAtendente(UUID conversaId, String motivo, Situacao situacao, String rascunho,
			List<MensagemLlm> historico) {
		pendencias.put(conversaId, Pendencia.ATENDENTE_PROPOSTO);
		motivosDaProposta.put(conversaId, motivo);
		return responder(situacao, rascunho, historico);
	}

	/**
	 * A resposta à oferta de um atendente: "sim" chama, "não" segue com a Lily e uma despedida encerra. Qualquer outra
	 * coisa é um pedido novo e segue o caminho normal (vazio).
	 */
	private Optional<DecisaoDoTurno> respostaAoAtendenteProposto(String texto, String motivo, List<MensagemLlm> historico) {
		if (interpretador.interpretar(texto) == Resposta.SIM || interpretador.aceitaAtendente(texto)) {
			String doTicket = motivo == null ? "O cliente aceitou falar com um atendente" : motivo;
			return Optional.of(encaminhar(doTicket, Situacao.ENCAMINHANDO, ENCAMINHANDO, historico));
		}
		if (Despedida.seDespediu(texto)) {
			return Optional.of(encerrar(historico));
		}
		if (Despedida.recusaMaisAjuda(texto) && !Despedida.encerra(texto)) {
			return Optional.of(responder(Situacao.ATENDENTE_RECUSADO, ATENDENTE_RECUSADO, historico));
		}
		return Optional.empty();
	}

	/** Classifica a mensagem; quando ela responde a uma pergunta da Lily, segue o assunto dessa pergunta. */
	private Rota rotaDe(List<MensagemLlm> historico, String texto, boolean esperaProtocolo, boolean esperaDetalhes,
			boolean esperaAssunto) {
		ResultadoIntencao resultado = classificador.classificar(historico);
		Intencao intencao = resultado.confianca() < limiarDeConfianca ? Intencao.INCERTO : resultado.intencao();
		boolean semAssuntoClaro = intencao == Intencao.DUVIDA || intencao == Intencao.INCERTO;
		if (esperaProtocolo && semAssuntoClaro) {
			return new Rota(Intencao.CONSULTAR_DEMANDA, null, null);
		}
		if (esperaDetalhes && (semAssuntoClaro || intencao == Intencao.CONSULTAR_DEMANDA)) {
			return new Rota(Intencao.ABRIR_CHAMADO, null, null);
		}
		if (esperaAssunto && (semAssuntoClaro || intencao == Intencao.CONSULTAR_DADOS)) {
			PedidoDeDados lido = extratorDeDados.lerSemPista(texto);
			if (lido.assunto() != null) {
				return new Rota(Intencao.CONSULTAR_DADOS, null, lido);
			}
		}
		return new Rota(intencao, resultado.descricaoSuficiente(), resultado.dados());
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Dúvidas (RAG) e mensagens confusas
	// ---------------------------------------------------------------------------------------------------------------

	/**
	 * A LLM responde com o essencial da base, os trechos achados para a pergunta e o contexto do cliente. Se ela cair, a
	 * Lily ainda responde com o trecho da base que mais combina com a pergunta, quando há um bom o bastante.
	 */
	private DecisaoDoTurno responderDuvida(Conversa conversa, List<MensagemLlm> historico) {
		String pergunta = perguntaParaABusca(historico);
		String contexto = contextoDoCliente == null ? "" : contextoDoCliente.descrever(conversa);
		String texto;
		try {
			texto = llm.responder(PromptDaLily.paraDuvida(conhecimento.paraAPergunta(pergunta), contexto), historico);
		} catch (LlmIndisponivelException e) {
			Optional<Trecho> trecho = conhecimento.melhorResposta(pergunta);
			if (trecho.isEmpty()) {
				throw e;
			}
			log.warn("LLM indisponível numa dúvida; respondendo com o trecho \"{}\" da base", trecho.get().titulo());
			return new Responder(respostaDaBase(trecho.get()));
		}
		if (FiltroDeSaida.seguro(texto)) {
			return new Responder(texto);
		}
		// A resposta da LLM foi barrada: vale o trecho da base, se houver um bom; senão a Lily oferece um atendente.
		Optional<Trecho> trecho = conhecimento.melhorResposta(pergunta);
		if (trecho.isPresent()) {
			return new Responder(respostaDaBase(trecho.get()));
		}
		return proporAtendente(conversa.getId(), "A resposta da LLM foi barrada pelo filtro de saída",
				Situacao.PROPOR_ATENDENTE_POR_DUVIDA, PROPOR_ATENDENTE_POR_DUVIDA, historico);
	}

	static String respostaDaBase(Trecho trecho) {
		return "Encontrei isto na nossa base de ajuda (" + trecho.titulo().toLowerCase() + "):\n\n" + trecho.texto()
				+ "\n\nSe não resolver, me conte o que aconteceu que eu continuo ajudando.";
	}

	/** A última mensagem do cliente; se ela é curta ("e agora?"), junta a anterior para a busca ter assunto. */
	private static String perguntaParaABusca(List<MensagemLlm> historico) {
		List<String> doCliente = new ArrayList<>();
		for (int i = historico.size() - 1; i >= 0 && doCliente.size() < 2; i--) {
			if (historico.get(i).papel() == Papel.USUARIO) {
				doCliente.add(historico.get(i).conteudo());
			}
		}
		if (doCliente.isEmpty()) {
			return "";
		}
		String ultima = doCliente.get(0);
		if (BaseDeConhecimento.termos(ultima).size() < 4 && doCliente.size() > 1) {
			return doCliente.get(1) + " " + ultima;
		}
		return ultima;
	}

	/**
	 * Mensagem confusa: se a base tem a resposta, responde; senão pergunta de novo; na segunda vez oferece um atendente
	 * (e só chama se o cliente aceitar).
	 */
	private DecisaoDoTurno incerto(Conversa conversa, String texto, List<MensagemLlm> historico, Pendencia pendente) {
		if (pendente == Pendencia.ESCLARECIMENTO) {
			return proporAtendente(conversa.getId(), "A Lily não conseguiu entender o pedido do cliente",
					Situacao.PROPOR_ATENDENTE, PROPOR_ATENDENTE, historico);
		}
		if (conhecimento.melhorResposta(texto).isPresent()) {
			return responderDuvida(conversa, historico);
		}
		pendencias.put(conversa.getId(), Pendencia.ESCLARECIMENTO);
		return responder(Situacao.PEDIR_ESCLARECIMENTO, PEDIR_ESCLARECIMENTO, historico);
	}

	/**
	 * Atendente é o último recurso: quem pede logo de cara, sem ter contado nada, ouve antes o que a Lily resolve na
	 * hora. Vai direto para a fila quem insiste, quem já tentou com a Lily nesta conversa ou quem relata algo grave.
	 */
	private DecisaoDoTurno pedidoDeAtendente(Conversa conversa, String texto, List<MensagemLlm> historico, Pendencia pendente) {
		// Pedir uma pessoa logo depois de a Lily oferecer o atendente também é aceitar a oferta.
		boolean insistiu = pendente == Pendencia.ATENDENTE_OFERECIDO || pendente == Pendencia.ATENDENTE_PROPOSTO;
		boolean grave = urgencia.classificar(texto).getNivel() == NivelUrgencia.ALTA;
		if (insistiu || grave || jaContouAlgo(historico)) {
			return encaminhar("O cliente pediu para falar com um atendente", Situacao.ENCAMINHANDO, ENCAMINHANDO, historico);
		}
		pendencias.put(conversa.getId(), Pendencia.ATENDENTE_OFERECIDO);
		return responder(Situacao.OFERECER_AJUDA_ANTES, OFERECER_AJUDA_ANTES, historico);
	}

	/** Antes da mensagem atual, o cliente já escreveu algo com conteúdo (não só "oi"): a Lily já teve a chance dela. */
	private static boolean jaContouAlgo(List<MensagemLlm> historico) {
		for (int i = historico.size() - 2; i >= 0; i--) {
			MensagemLlm mensagem = historico.get(i);
			if (mensagem.papel() == Papel.USUARIO && Texto.quantidadeDePalavras(Texto.normalizar(mensagem.conteudo())) >= 4) {
				return true;
			}
		}
		return false;
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Dados da empresa (painéis, relatórios, faturas)
	// ---------------------------------------------------------------------------------------------------------------

	/**
	 * O assunto e o período vêm da classificação; o que faltar sai das palavras da mensagem. Sem assunto nenhum, vale o
	 * do último relatório da conversa ("agora compare novembro com fevereiro" continua falando das vendas).
	 */
	private DecisaoDoTurno consultarDados(Conversa conversa, PedidoDeDados pedido, String texto, List<MensagemLlm> historico) {
		PedidoDeDados lido = extratorDeDados.lerSemPista(texto);
		PedidoDeDados efetivo = pedido == null ? lido : pedido;
		if (efetivo.assunto() == null && lido.assunto() != null) {
			efetivo = efetivo.comAssunto(lido.assunto());
		}
		if (!efetivo.temMesesEspecificos() && lido.temMesesEspecificos()) {
			efetivo = efetivo.comMesesEspecificos(lido.mesesEspecificos());
		}
		if (efetivo.tipo() == null && lido.tipo() != null) {
			efetivo = efetivo.comTipo(lido.tipo());
		}
		if (efetivo.assunto() == null) {
			Optional<AssuntoDosDados> doRelatorioAnterior = assuntoDoUltimoRelatorio(conversa);
			if (doRelatorioAnterior.isPresent()) {
				efetivo = efetivo.comAssunto(doRelatorioAnterior.get());
			}
		}
		Optional<DecisaoDoTurno> gerado = gerarNaHora(conversa, efetivo, historico);
		if (gerado.isPresent()) {
			return gerado.get();
		}
		if (efetivo.assunto() == null) {
			pendencias.put(conversa.getId(), Pendencia.ASSUNTO_DOS_DADOS);
			return responder(Situacao.PEDIR_ASSUNTO_DOS_DADOS, PEDIR_ASSUNTO_DOS_DADOS, historico);
		}
		if (consultaDeDados == null) {
			return responder(Situacao.DADOS_INDISPONIVEIS, DADOS_INDISPONIVEIS, historico);
		}
		return switch (consultaDeDados.consultar(conversa.getEmpresa().getId(), efetivo)) {
			case ResultadoConsultaDeDados.Encontrado encontrado -> new Responder(
					redator.escrever(Situacao.DADOS_ENCONTRADOS, encontrado.rascunho(), historico), encontrado.relatorio());
			case ResultadoConsultaDeDados.SemServico semServico -> responder(Situacao.DADOS_SEM_SERVICO,
					"Sua empresa não tem contratado o serviço que gera os dados de " + semServico.assunto().rotulo()
							+ ". Posso mostrar outro dado ou chamar a equipe comercial para te apresentar esse serviço.",
					historico);
			case ResultadoConsultaDeDados.Indisponivel indisponivel ->
				responder(Situacao.DADOS_INDISPONIVEIS, DADOS_INDISPONIVEIS, historico);
			case ResultadoConsultaDeDados.ForaDoPeriodo fora ->
				responder(Situacao.DADOS_FORA_DO_PERIODO, fora.explicacao(), historico);
		};
	}

	/** Palavras de quem pede para comparar períodos ("compare", "comparando", "comparação"). */
	private static final List<String> PEDIDOS_DE_COMPARACAO = List.of("compare", "comparar", "compara", "comparando",
			"comparacao", "comparativo", "comparado", "versus", "vs");
	/** Mensagem curta que só muda o período ("e de fevereiro?", "só o mês passado") continua o pedido anterior. */
	private static final int PALAVRAS_DE_UMA_CONTINUACAO = 6;
	/** Até quantas mensagens para trás um relatório ainda é "o pedido anterior". */
	private static final int MENSAGENS_DE_CONTEXTO_DOS_DADOS = 6;

	/**
	 * "Agora compare novembro com fevereiro", "e do último ano?", "só o mês passado": logo depois de um relatório, uma
	 * mensagem que fala do período (meses, ano, comparação) continua o mesmo pedido de dados, com o mesmo assunto, mesmo
	 * que a classificação tenha achado que é uma dúvida. Uma frase longa que só cita um mês ("o sistema caiu em novembro,
	 * o que houve?") não conta: precisa pedir comparação ou ser curta.
	 */
	private Optional<PedidoDeDados> continuacaoDeDados(Conversa conversa, String texto) {
		if (ultimoRelatorio(conversa).isEmpty()) {
			return Optional.empty();
		}
		String normalizado = Texto.normalizar(texto);
		PedidoDeDados lido = extratorDeDados.lerSemPista(texto);
		boolean comparacao = PEDIDOS_DE_COMPARACAO.stream().anyMatch(p -> Texto.contemPalavra(normalizado, p));
		boolean falaDoPeriodo = lido.temMesesEspecificos() || ExtratorDePedidoDeDados.meses(normalizado) > 0;
		boolean detalhamento = gerador != null && DETALHAMENTO.matcher(normalizado).find();
		boolean curta = Texto.quantidadeDePalavras(normalizado) <= PALAVRAS_DE_UMA_CONTINUACAO;
		if (!(falaDoPeriodo || detalhamento) || !(comparacao || curta)) {
			return Optional.empty();
		}
		Optional<AssuntoDosDados> anterior = assuntoDoUltimoRelatorio(conversa);
		return Optional.of(lido.assunto() == null && anterior.isPresent() ? lido.comAssunto(anterior.get()) : lido);
	}

	/**
	 * "Por produto", "por região", "por filial": o mesmo dado, detalhado (só a geração na hora sabe fazer). "Por favor"
	 * e "por isso" não detalham nada.
	 */
	private static final Pattern DETALHAMENTO = Pattern.compile(" por (?!(?:favor|gentileza|isso|isto|exemplo|enquanto|acaso"
			+ "|causa|conta|aqui|agora|fora|cima|dentro|completo|completa|inteiro|inteira) )[a-z]{4,} ");

	/**
	 * Com a Gemini ligada, a Lily gera os dados na hora (veja {@link GeradorDeRelatorioComLlm}). Vazio quando não há
	 * gerador, quando ele falha ou quando o texto dele é barrado pelo filtro de saída: aí vale a consulta de sempre.
	 */
	private Optional<DecisaoDoTurno> gerarNaHora(Conversa conversa, PedidoDeDados pedido, List<MensagemLlm> historico) {
		if (gerador == null) {
			return Optional.empty();
		}
		return gerador.gerar(conversa.getEmpresa().getId(), pedido, historico, relatoriosAnteriores(conversa))
				.flatMap(gerado -> switch (gerado) {
			case GeradorDeRelatorioComLlm.RelatorioGerado relatorio -> FiltroDeSaida.seguro(relatorio.texto())
					? Optional.<DecisaoDoTurno>of(new Responder(relatorio.texto(), relatorio.relatorio()))
					: Optional.<DecisaoDoTurno>empty();
			case GeradorDeRelatorioComLlm.PerguntaAoCliente pergunta -> FiltroDeSaida.seguro(pergunta.texto())
					? Optional.<DecisaoDoTurno>of(new Responder(pergunta.texto()))
					: Optional.<DecisaoDoTurno>empty();
		});
	}

	/** Até quantos relatórios já mandados vão para a geração na hora, e de até quantas mensagens para trás. */
	private static final int RELATORIOS_PARA_A_GERACAO = 3;
	private static final int MENSAGENS_PARA_A_GERACAO = 20;

	/**
	 * Os dados dos últimos relatórios desta conversa, do mais antigo para o mais recente: a geração na hora recebe o que
	 * a Lily já mostrou, para "e por produto?" somar o mesmo total e "compare com fevereiro" repetir o mesmo novembro.
	 */
	private List<ConteudoDoRelatorio> relatoriosAnteriores(Conversa conversa) {
		if (relatorios == null) {
			return List.of();
		}
		List<ConteudoDoRelatorio> conteudos = new ArrayList<>();
		List<Mensagem> mensagens = conversa.getMensagens();
		for (int i = mensagens.size() - 1; i >= Math.max(0, mensagens.size() - MENSAGENS_PARA_A_GERACAO)
				&& conteudos.size() < RELATORIOS_PARA_A_GERACAO; i--) {
			Mensagem mensagem = mensagens.get(i);
			if (mensagem.getTipoRemetente() != TipoRemetente.CHATBOT || mensagem.getRelatorio().isEmpty()) {
				continue;
			}
			try {
				ConteudoDoRelatorio conteudo = relatorios.conteudo(mensagem.getRelatorio().get());
				if (conteudo != null) {
					conteudos.add(conteudo);
				}
			} catch (RuntimeException e) {
				log.debug("Relatório anterior ilegível, fica fora da geração: {}", e.getMessage());
			}
		}
		return List.copyOf(conteudos.reversed());
	}

	/** O relatório mais recente que a Lily mandou nesta conversa, se foi há poucas mensagens. */
	private static Optional<Relatorio> ultimoRelatorio(Conversa conversa) {
		List<Mensagem> mensagens = conversa.getMensagens();
		for (int i = mensagens.size() - 1; i >= Math.max(0, mensagens.size() - MENSAGENS_DE_CONTEXTO_DOS_DADOS); i--) {
			Mensagem mensagem = mensagens.get(i);
			if (mensagem.getTipoRemetente() == TipoRemetente.CHATBOT && mensagem.getRelatorio().isPresent()) {
				return mensagem.getRelatorio();
			}
		}
		return Optional.empty();
	}

	/** O assunto do relatório mais recente que a Lily mandou nesta conversa, se foi há poucas mensagens. */
	private static Optional<AssuntoDosDados> assuntoDoUltimoRelatorio(Conversa conversa) {
		return ultimoRelatorio(conversa).flatMap(relatorio -> {
			try {
				return Optional.of(AssuntoDosDados.valueOf(relatorio.getAssunto()));
			} catch (IllegalArgumentException e) {
				// Relatório gerado na hora sobre um dado que não é um dos assuntos fixos ("vendas por produto").
				return Optional.empty();
			}
		});
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Outro desenho para o mesmo relatório ("mostra em pizza", "outro gráfico")
	// ---------------------------------------------------------------------------------------------------------------

	/** Pedido de troca é curto: "e em pizza?", "consegue me mostrar isso em linha, por favor?". */
	private static final int PALAVRAS_DE_UMA_TROCA = 12;
	/** Quem quer os mesmos dados em outro desenho sem dizer qual: "outro gráfico", "muda o gráfico", "mostra de outro jeito". */
	private static final Pattern OUTRO_DESENHO = Pattern.compile(
			" (?:outro|outra|novo|nova)(?: (?:modelo|tipo|estilo|formato) de)? (?:grafico|visualizacao|desenho|visual)(?= )"
					+ "| (?:grafico|desenho|visual) diferente(?= )"
					+ "| (?:muda|mude|mudar|troca|troque|trocar|altera|altere|alterar|varia|varie|variar)"
					+ "(?: (?:o|a|esse|essa|este|esta|de|do|da))?(?: (?:modelo|tipo|estilo|formato) (?:de|do))?"
					+ " (?:grafico|visualizacao|desenho|visual)(?= )"
					+ "| (?:mostra|mostre|mostrar|manda|mande|mandar|faz|faca|fazer|desenha|desenhe|ver|exibe|exiba|apresenta|apresente)"
					+ "(?: [a-z]+){0,3} de (?:outro jeito|outra forma|outra maneira)(?= )");

	/**
	 * Logo depois de um relatório, uma mensagem curta que só pede outro desenho ("mostra em pizza", "e em linha?",
	 * "outro gráfico") manda os mesmos dados nele, sem LLM e sem gerar números novos. Se o desenho não serve a esses
	 * dados (pizza de porcentagens que não somam 100%), a Lily explica e oferece os que servem. Vazio quando a mensagem
	 * não é isso: traz outro assunto, outro período ou um detalhamento ("em pizza por região" é um pedido novo).
	 */
	private Optional<DecisaoDoTurno> trocarDeGrafico(Conversa conversa, String texto, List<MensagemLlm> historico) {
		if (relatorios == null) {
			return Optional.empty();
		}
		String normalizado = Texto.normalizar(texto);
		Optional<TipoDeGrafico> pedido = extratorDeDados.tipoDeGrafico(normalizado);
		if (pedido.isEmpty() && !pedeOutroDesenho(normalizado)
				|| Texto.quantidadeDePalavras(normalizado) > PALAVRAS_DE_UMA_TROCA) {
			return Optional.empty();
		}
		Optional<Relatorio> anterior = ultimoRelatorio(conversa);
		if (anterior.isEmpty() || trazPedidoNovo(anterior.get(), normalizado)) {
			return Optional.empty();
		}
		Relatorio relatorio = anterior.get();
		ConteudoDoRelatorio conteudo;
		try {
			conteudo = relatorios.conteudo(relatorio);
		} catch (RuntimeException e) {
			log.warn("Não consegui ler o relatório {} para trocar o desenho: {}", relatorio.getId(), e.getMessage());
			return Optional.empty();
		}
		if (conteudo == null) {
			return Optional.empty();
		}
		if (!conteudo.temGrafico()) {
			return Optional.of(responder(Situacao.GRAFICO_NAO_TROCADO, SEM_GRAFICO, historico));
		}
		TipoDeGrafico atual = conteudo.tipoDoGrafico();
		List<TipoDeGrafico> opcoes = TipoDeGrafico.alternativas(conteudo);
		List<TipoDeGrafico> outras = opcoes.stream().filter(tipo -> tipo != atual).toList();
		Optional<TipoDeGrafico> novo = pedido.isPresent() ? pedido : TipoDeGrafico.seguinte(conteudo);
		if (novo.isEmpty()) {
			return Optional.of(responder(Situacao.GRAFICO_NAO_TROCADO,
					"Esses dados só ficam bem " + atual.naFrase() + ", que é como eu mandei.", historico));
		}
		if (novo.get() == atual) {
			return Optional.of(responder(Situacao.GRAFICO_NAO_TROCADO, "Esse gráfico já está " + atual.naFrase() + "."
					+ (outras.isEmpty() ? "" : " Também posso mandar em " + TipoDeGrafico.lista(outras) + "."), historico));
		}
		if (!opcoes.contains(novo.get())) {
			return Optional.of(responder(Situacao.GRAFICO_NAO_TROCADO, "Esse dado não fica bem " + novo.get().naFrase() + ": "
					+ novo.get().porQueNaoServe(conteudo) + "."
					+ (outras.isEmpty() ? "" : " Posso mandar em " + TipoDeGrafico.lista(outras) + ", se preferir."), historico));
		}
		Set<FormatoDaResposta> formatos = relatorios.graficoDisponivel()
				? EnumSet.of(FormatoDaResposta.GRAFICO, FormatoDaResposta.PAINEL)
				: EnumSet.of(FormatoDaResposta.PAINEL);
		List<TipoDeGrafico> restantes = outras.stream().filter(tipo -> tipo != novo.get()).toList();
		String rascunho = "Pronto! Aqui estão os mesmos dados " + novo.get().naFrase() + "."
				+ (restantes.isEmpty() ? "" : " Também posso mandar em " + TipoDeGrafico.lista(restantes) + ".") + " "
				+ ConsultaDeDadosFerramenta.fraseDosAnexos(formatos);
		return Optional.of(new Responder(redator.escrever(Situacao.GRAFICO_TROCADO, rascunho.strip(), historico),
				new RelatorioPreparado(relatorio.getAssunto(), conteudo.comTipo(novo.get()), formatos)));
	}

	private static boolean pedeOutroDesenho(String normalizado) {
		Matcher pedido = OUTRO_DESENHO.matcher(normalizado);
		while (pedido.find()) {
			if (!Texto.temNegacaoAntes(normalizado, pedido.start())) {
				return true;
			}
		}
		return false;
	}

	/** Outro assunto, outro período, um detalhamento ou a planilha: é um pedido novo, não só outro desenho. */
	private boolean trazPedidoNovo(Relatorio relatorio, String normalizado) {
		PedidoDeDados lido = extratorDeDados.lerSemPista(normalizado);
		boolean outroAssunto = lido.assunto() != null && !falaDoMesmoAssunto(relatorio, lido.assunto());
		boolean outroPeriodo = lido.temMesesEspecificos() || ExtratorDePedidoDeDados.meses(normalizado) > 0;
		return outroAssunto || outroPeriodo || DETALHAMENTO.matcher(normalizado).find()
				|| lido.formatos().contains(FormatoDaResposta.PLANILHA);
	}

	/** O relatório é deste assunto? Um gerado na hora sobre outro dado ("chamados por categoria") vale pelo título. */
	private static boolean falaDoMesmoAssunto(Relatorio relatorio, AssuntoDosDados assunto) {
		if (assunto.name().equals(relatorio.getAssunto())) {
			return true;
		}
		boolean assuntoFixo = Arrays.stream(AssuntoDosDados.values()).anyMatch(a -> a.name().equals(relatorio.getAssunto()));
		String titulo = Texto.normalizar(relatorio.getTitulo());
		return !assuntoFixo && assunto.palavras().stream().anyMatch(palavra -> Texto.contemFrase(titulo, palavra));
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Demandas
	// ---------------------------------------------------------------------------------------------------------------

	private DecisaoDoTurno consultar(UUID empresaId, UUID conversaId, String texto, boolean esperaProtocolo,
			List<MensagemLlm> historico) {
		Optional<String> protocolo = extrator.extrair(texto);
		if (protocolo.isEmpty()) {
			List<Demanda> demandas = demandasDaEmpresa(empresaId);
			Optional<Demanda> pelaDescricao = demandaPelaDescricao(demandas, texto);
			if (pelaDescricao.isPresent()) {
				return responder(Situacao.DEMANDA_ENCONTRADA,
						new ResultadoConsultaDemanda.Encontrada(pelaDescricao.get()).resumoParaCliente(), historico);
			}
			if (esperaProtocolo) {
				return proporAtendente(conversaId, "O cliente quer consultar uma demanda, mas não tem o protocolo",
						Situacao.PROPOR_ATENDENTE_SEM_PROTOCOLO, PROPOR_ATENDENTE_SEM_PROTOCOLO, historico);
			}
			if (!demandas.isEmpty()) {
				pendencias.put(conversaId, Pendencia.PROTOCOLO);
				return responder(Situacao.LISTAR_DEMANDAS, listaDeDemandas(demandas), historico);
			}
			return pedirProtocolo(conversaId, historico);
		}
		return switch (consultaDemanda.consultarStatus(empresaId, protocolo.get())) {
			case ResultadoConsultaDemanda.Encontrada encontrada ->
				responder(Situacao.DEMANDA_ENCONTRADA, encontrada.resumoParaCliente(), historico);
			case ResultadoConsultaDemanda.NaoEncontrada naoEncontrada -> responder(Situacao.DEMANDA_NAO_ENCONTRADA,
					"Não encontrei a demanda " + naoEncontrada.protocolo()
							+ ". Confira o número ou me diga se prefere falar com um atendente.",
					historico);
			case ResultadoConsultaDemanda.ProtocoloInvalido invalido -> pedirProtocolo(conversaId, historico);
			case ResultadoConsultaDemanda.Indisponivel indisponivel ->
				responder(Situacao.CONSULTA_INDISPONIVEL, CONSULTA_INDISPONIVEL, historico);
		};
	}

	private List<Demanda> demandasDaEmpresa(UUID empresaId) {
		if (portal == null) {
			return List.of();
		}
		try {
			return portal.demandas(empresaId);
		} catch (PortalIndisponivelException e) {
			log.warn("API da WXN indisponível ao listar as demandas: {}", e.getMessage());
			return List.of();
		}
	}

	/** A demanda cujo título tem as palavras do pedido ("a do relatório de vendas"), se só uma combina. */
	static Optional<Demanda> demandaPelaDescricao(List<Demanda> demandas, String texto) {
		Set<String> palavras = new HashSet<>(BaseDeConhecimento.termos(texto));
		palavras.removeAll(PALAVRAS_DE_CONSULTA);
		if (palavras.isEmpty() || demandas.isEmpty()) {
			return Optional.empty();
		}
		int melhor = 0;
		int empatadas = 0;
		Demanda escolhida = null;
		for (Demanda demanda : demandas) {
			Set<String> doTitulo = new HashSet<>(BaseDeConhecimento.termos(demanda.titulo()));
			doTitulo.retainAll(palavras);
			int pontos = doTitulo.size();
			if (pontos > melhor) {
				melhor = pontos;
				escolhida = demanda;
				empatadas = 1;
			} else if (pontos == melhor && pontos > 0) {
				empatadas++;
			}
		}
		return melhor > 0 && empatadas == 1 ? Optional.of(escolhida) : Optional.empty();
	}

	/** As demandas em aberto primeiro, depois as encerradas; no máximo cinco. */
	static String listaDeDemandas(List<Demanda> demandas) {
		StringBuilder lista = new StringBuilder("Encontrei estas demandas da sua empresa:");
		demandas.stream()
				.sorted(Comparator.comparing((Demanda d) -> d.status() == StatusDemanda.CONCLUIDA || d.status() == StatusDemanda.CANCELADA)
						.thenComparing(Demanda::atualizadaEm, Comparator.reverseOrder()))
				.limit(DEMANDAS_NA_LISTA)
				.forEach(d -> lista.append('\n').append(d.protocolo()).append(" - ").append(d.titulo()).append(" (")
						.append(ResultadoConsultaDemanda.Encontrada.rotulo(d.status())).append(")"));
		return lista.append("\nQual delas você quer acompanhar? Pode mandar o protocolo ou o nome.").toString();
	}

	private Responder pedirProtocolo(UUID conversaId, List<MensagemLlm> historico) {
		pendencias.put(conversaId, Pendencia.PROTOCOLO);
		return responder(Situacao.PEDIR_PROTOCOLO, PEDIR_PROTOCOLO, historico);
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Chamados
	// ---------------------------------------------------------------------------------------------------------------

	/**
	 * Só pede confirmação quando o cliente já contou o que está acontecendo; se a mensagem for vaga ("aquele problema do
	 * relatório"), pergunta primeiro. Na dúvida, pergunta: basta as palavras ou o classificador acharem pouco. Depois de
	 * ter perguntado, aceita o que vier. Quem já descreveu o problema antes ("abre o chamado", depois de contar o que
	 * acontece) não precisa contar de novo: vale a descrição anterior.
	 */
	private DecisaoDoTurno abrirChamado(UUID empresaId, UUID conversaId, String texto, boolean esperaDetalhes,
			Boolean descricaoSuficiente, List<MensagemLlm> historico) {
		String limpo = texto.strip().replaceAll("\\s+", " ");
		boolean suficiente = DetalhesDoChamado.suficientes(limpo) && !Boolean.FALSE.equals(descricaoSuficiente);
		if (!esperaDetalhes && !suficiente) {
			Optional<String> anterior = descricaoAnterior(historico);
			if (anterior.isPresent()) {
				limpo = anterior.get();
				suficiente = true;
			}
		}
		if (!esperaDetalhes && !suficiente) {
			pendencias.put(conversaId, Pendencia.DETALHES);
			return responder(Situacao.PEDIR_DETALHES, PEDIR_DETALHES, historico);
		}
		String titulo = tituloDe(limpo);
		String descricao = limpo.equals(titulo) ? "" : abreviar(limpo, NovoChamado.DESCRICAO_MAXIMA);
		PedidoDeConfirmacao pedido = solicitacaoChamado.solicitarAbertura(empresaId, conversaId, titulo, descricao);
		return responder(Situacao.PEDIR_CONFIRMACAO, pedido.resumoParaCliente(), historico);
	}

	/** A descrição de problema mais recente que o cliente já mandou (até três mensagens dele para trás). */
	private static Optional<String> descricaoAnterior(List<MensagemLlm> historico) {
		int vistas = 0;
		for (int i = historico.size() - 2; i >= 0 && vistas < 3; i--) {
			MensagemLlm mensagem = historico.get(i);
			if (mensagem.papel() != Papel.USUARIO) {
				continue;
			}
			vistas++;
			String limpo = mensagem.conteudo().strip().replaceAll("\\s+", " ");
			if (DetalhesDoChamado.suficientes(limpo)) {
				return Optional.of(limpo);
			}
		}
		return Optional.empty();
	}

	private DecisaoDoTurno tratarConfirmacao(UUID empresaId, Conversa conversa, List<MensagemLlm> historico, String texto) {
		Resposta resposta = interpretador.interpretar(texto);
		return switch (resposta) {
			case SIM -> switch (confirmacaoChamado.confirmar(empresaId, conversa.getId())) {
				case ResultadoAbertura.Aberto aberto -> responder(Situacao.CHAMADO_ABERTO,
						"Pronto! Abri o chamado " + aberto.chamado().protocolo()
								+ ". Guarde esse protocolo para acompanhar o andamento comigo.",
						historico);
				case ResultadoAbertura.SemPedidoPendente semPedido -> responder(Situacao.PEDIDO_EXPIROU, PEDIDO_EXPIROU, historico);
				case ResultadoAbertura.Indisponivel indisponivel ->
					responder(Situacao.CHAMADO_INDISPONIVEL, CHAMADO_INDISPONIVEL, historico);
			};
			case NAO -> {
				confirmacaoChamado.cancelar(conversa.getId());
				yield responder(Situacao.CHAMADO_CANCELADO, CHAMADO_CANCELADO, historico);
			}
			case INDEFINIDA -> pedirSimOuNaoOuEncaminhar(conversa, historico);
		};
	}

	/** O cliente não respondeu sim nem não: se ele quer uma pessoa, desiste do chamado; senão, repete a pergunta. */
	private DecisaoDoTurno pedirSimOuNaoOuEncaminhar(Conversa conversa, List<MensagemLlm> historico) {
		ResultadoIntencao resultado = classificador.classificar(historico);
		if (resultado.intencao() == Intencao.FALAR_COM_HUMANO && resultado.confianca() >= limiarDeConfianca) {
			confirmacaoChamado.cancelar(conversa.getId());
			return encaminhar("O cliente pediu para falar com um atendente", Situacao.ENCAMINHANDO, ENCAMINHANDO, historico);
		}
		return responder(Situacao.PEDIR_SIM_OU_NAO, PEDIR_SIM_OU_NAO, historico);
	}

	static String tituloDe(String texto) {
		int fim = indiceDoFimDaFrase(texto);
		String frase = (fim > 0 ? texto.substring(0, fim) : texto).strip();
		if (frase.length() > TITULO_USADO_MAXIMO) {
			String corte = frase.substring(0, TITULO_USADO_MAXIMO);
			int espaco = corte.lastIndexOf(' ');
			frase = (espaco > TITULO_USADO_MAXIMO / 2 ? corte.substring(0, espaco) : corte).strip();
		}
		return frase.length() >= NovoChamado.TITULO_MINIMO ? frase : "Chamado pedido pelo WhatsApp";
	}

	private static int indiceDoFimDaFrase(String texto) {
		for (int i = 0; i < texto.length(); i++) {
			char c = texto.charAt(i);
			if (c == '.' || c == '!' || c == '?') {
				return i;
			}
		}
		return -1;
	}

	private static String abreviar(String texto, int limite) {
		return texto.length() <= limite ? texto : texto.substring(0, limite).strip();
	}

	private static String ultimaDoCliente(List<MensagemLlm> historico) {
		for (int i = historico.size() - 1; i >= 0; i--) {
			if (historico.get(i).papel() == Papel.USUARIO) {
				return historico.get(i).conteudo();
			}
		}
		throw new IllegalArgumentException("histórico sem mensagem do cliente");
	}

	private static Optional<String> ultimaDoChatbot(Conversa conversa) {
		List<Mensagem> mensagens = conversa.getMensagens();
		for (int i = mensagens.size() - 1; i >= 0; i--) {
			if (mensagens.get(i).getTipoRemetente() == TipoRemetente.CHATBOT) {
				return Optional.of(mensagens.get(i).getConteudo());
			}
		}
		return Optional.empty();
	}
}
