package br.com.wxnchatbot.backend.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import br.com.wxnchatbot.backend.chatbot.FiltroDeEntrada;
import br.com.wxnchatbot.backend.repository.AtendenteRepositorio;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import br.com.wxnchatbot.backend.chatbot.DecisaoDoTurno;
import br.com.wxnchatbot.backend.chatbot.DecisaoDoTurno.Encaminhar;
import br.com.wxnchatbot.backend.chatbot.DecisaoDoTurno.Responder;
import br.com.wxnchatbot.backend.chatbot.RoteadorDeIntencao;
import br.com.wxnchatbot.backend.llm.LlmIndisponivelException;
import br.com.wxnchatbot.backend.llm.MensagemLlm;
import br.com.wxnchatbot.backend.model.Conversa;
import br.com.wxnchatbot.backend.model.Mensagem;
import br.com.wxnchatbot.backend.model.StatusConversa;
import br.com.wxnchatbot.backend.model.TipoRemetente;
import br.com.wxnchatbot.backend.relatorio.AnexoResumo;
import br.com.wxnchatbot.backend.relatorio.Relatorio;
import br.com.wxnchatbot.backend.relatorio.RelatorioServico;
import br.com.wxnchatbot.backend.repository.ConversaRepositorio;

@Service
public class OrquestradorConversaServico {

	private static final Logger log = LoggerFactory.getLogger(OrquestradorConversaServico.class);
	private static final String MENSAGEM_LLM_INDISPONIVEL = "Desculpe, não consegui processar sua mensagem agora. Vou chamar um atendente para continuar com você.";
	private static final int LIMITE_HISTORICO = 20;
	/** Vale quando a configuração do horário não existe ou vem em branco (variável de ambiente vazia chega como texto vazio). */
	static final String HORARIO_PADRAO = "de segunda a sexta, das 8h às 18h";
	static final String SEM_ATENDENTE_DISPONIVEL = "No momento não há atendentes disponíveis. Seu pedido ficou registrado na fila e será atendido assim que alguém estiver livre. Nosso horário de atendimento é %s.";

	private final ConversaRepositorio conversaRepositorio;
	private final RoteadorDeIntencao roteador;
	private final TicketServico ticketServico;
	private final AtendenteRepositorio atendenteRepositorio;
	private final String horarioDeAtendimento;
	private final RelatorioServico relatorios;

	@Autowired
	public OrquestradorConversaServico(ConversaRepositorio conversaRepositorio, RoteadorDeIntencao roteador,
									   TicketServico ticketServico, AtendenteRepositorio atendenteRepositorio,
									   @Value("${atendimento.horario}") String horarioDeAtendimento,
									   RelatorioServico relatorios) {
		this.conversaRepositorio = conversaRepositorio;
		this.roteador = roteador;
		this.ticketServico = ticketServico;
		this.atendenteRepositorio = atendenteRepositorio;
		this.horarioDeAtendimento = horarioDeAtendimento == null || horarioDeAtendimento.isBlank() ? HORARIO_PADRAO
				: horarioDeAtendimento.strip();
		this.relatorios = relatorios;
	}

	/** Sem relatórios: a Lily responde só com texto (usado nos testes que não precisam dos painéis). */
	public OrquestradorConversaServico(ConversaRepositorio conversaRepositorio, RoteadorDeIntencao roteador,
									   TicketServico ticketServico, AtendenteRepositorio atendenteRepositorio,
									   String horarioDeAtendimento) {
		this(conversaRepositorio, roteador, ticketServico, atendenteRepositorio, horarioDeAtendimento, null);
	}

	/**
	 * Salva a mensagem do cliente e, se a conversa está com a Lily, descobre o que ele quer, responde e salva a
	 * resposta. Quando a Lily encaminha, a conversa entra na fila de atendimento com um ticket.
	 */
	@Transactional
	public ResultadoTurno processarTurno(UUID conversaId, String texto) {
		Conversa conversa = conversaRepositorio.findById(conversaId)
				.orElseThrow(() -> new RecursoNaoEncontradoException("Conversa", conversaId));
		conversa.adicionarMensagem(conversa.getCliente(), texto);
		String resposta = null;
		List<AnexoResumo> anexos = List.of();
		if (conversa.getStatus() == StatusConversa.COM_CHATBOT) {
			Optional<String> barrada = FiltroDeEntrada.barrar(texto);
			DecisaoDoTurno decisao = barrada.isPresent() ? new Responder(barrada.get()) : decidir(conversa);
			resposta = textoDe(decisao);
			if (decisao instanceof Encaminhar && !atendenteRepositorio.existsByDisponivelTrue()) {
				resposta = SEM_ATENDENTE_DISPONIVEL.formatted(horarioDeAtendimento);
			}
			Mensagem daLily = conversa.adicionarMensagem(conversa.getChatbot(), resposta);
			if (decisao instanceof Responder responder && responder.relatorio() != null && relatorios != null) {
				Relatorio relatorio = relatorios.publicar(conversa.getId(), responder.relatorio());
				daLily.anexarRelatorio(relatorio);
				anexos = RelatorioServico.anexosDe(relatorio);
			}
			if (decisao instanceof Encaminhar encaminhar) {
				ticketServico.abrir(conversa.getId(), encaminhar.motivo());
			}
		}
		conversaRepositorio.save(conversa);
		return new ResultadoTurno(resposta, conversa.getStatus(), anexos);
	}

	/** Pede a decisão ao roteador; se a LLM estiver fora do ar, responde a mensagem padrão em vez de falhar o turno. */
	private DecisaoDoTurno decidir(Conversa conversa) {
		try {
			return roteador.decidir(conversa, montarHistorico(conversa));
		} catch (LlmIndisponivelException e) {
			log.warn("LLM indisponível na conversa {}: {}", conversa.getId(), e.getMessage());
			return new Encaminhar("A LLM ficou indisponível e a Lily não conseguiu responder", MENSAGEM_LLM_INDISPONIVEL);
		}
	}

	private static String textoDe(DecisaoDoTurno decisao) {
		return switch (decisao) {
			case Responder responder -> responder.texto();
			case Encaminhar encaminhar -> encaminhar.texto();
		};
	}

	/** Converte as últimas mensagens da conversa para o formato da LLM. */
	private List<MensagemLlm> montarHistorico(Conversa conversa) {
		List<Mensagem> mensagens = conversa.getMensagens();
		int inicio = Math.max(0, mensagens.size() - LIMITE_HISTORICO);
		return mensagens.subList(inicio, mensagens.size()).stream()
				.filter(m -> m.getTipoRemetente() != TipoRemetente.CLIENTE || FiltroDeEntrada.barrar(m.getConteudo()).isEmpty())
				.map(m -> new MensagemLlm(papelDe(m.getTipoRemetente()), m.getConteudo()))
				.toList();
	}

	private MensagemLlm.Papel papelDe(TipoRemetente tipo) {
		return tipo == TipoRemetente.CLIENTE ? MensagemLlm.Papel.USUARIO : MensagemLlm.Papel.ASSISTENTE;
	}
}
