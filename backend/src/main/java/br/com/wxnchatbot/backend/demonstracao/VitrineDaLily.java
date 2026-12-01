package br.com.wxnchatbot.backend.demonstracao;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import br.com.wxnchatbot.backend.chatbot.RoteadorDeIntencao;
import br.com.wxnchatbot.backend.ferramenta.AssuntoDosDados;
import br.com.wxnchatbot.backend.ferramenta.ConsultaDeDadosFerramenta;
import br.com.wxnchatbot.backend.ferramenta.PedidoDeDados;
import br.com.wxnchatbot.backend.ferramenta.ResultadoConsultaDeDados;
import br.com.wxnchatbot.backend.integracao.wxn.Demanda;
import br.com.wxnchatbot.backend.integracao.wxn.Fatura;
import br.com.wxnchatbot.backend.integracao.wxn.Indicador;
import br.com.wxnchatbot.backend.integracao.wxn.PortalDoClienteGateway;
import br.com.wxnchatbot.backend.integracao.wxn.ServicoContratado;
import br.com.wxnchatbot.backend.integracao.wxn.ServicoNaoContratadoException;
import br.com.wxnchatbot.backend.integracao.wxn.mock.MockPortalDoCliente;
import br.com.wxnchatbot.backend.integracao.wxn.mock.MockWxnDados;
import br.com.wxnchatbot.backend.model.Chatbot;
import br.com.wxnchatbot.backend.model.Cliente;
import br.com.wxnchatbot.backend.model.Conversa;
import br.com.wxnchatbot.backend.model.Empresa;
import br.com.wxnchatbot.backend.model.Mensagem;
import br.com.wxnchatbot.backend.model.OrigemConversa;
import br.com.wxnchatbot.backend.model.StatusConversa;
import br.com.wxnchatbot.backend.relatorio.FormatoDaResposta;
import br.com.wxnchatbot.backend.relatorio.GraficoPng;
import br.com.wxnchatbot.backend.relatorio.Relatorio;
import br.com.wxnchatbot.backend.relatorio.RelatorioServico;
import br.com.wxnchatbot.backend.repository.ChatbotRepositorio;
import br.com.wxnchatbot.backend.service.TicketServico;
import jakarta.persistence.EntityManager;

/**
 * Conversas de demonstração que mostram o que a Lily faz sozinha: manda gráfico, planilha e link do painel com os
 * dados da empresa, e encerra a conversa quando o cliente termina. Diferente de {@link DadosDeDemonstracao} (tudo ou
 * nada), cada conversa daqui é criada só se ainda não existe (pelo telefone do cliente): um banco que já tinha a
 * demonstração antiga, como o de produção, ganha só as que faltam na próxima subida.
 *
 * <p>Os números vêm do portal de exemplo ({@link MockPortalDoCliente}) direto, sem passar pela rede (na subida o
 * próprio /mock/wxn pode ainda não atender), e os links valem por um ano. O gráfico não é desenhado aqui: o PNG só é
 * feito quando alguém abre a imagem. Uma conversa que falha não derruba a subida, só fica de fora.
 */
@Component
@Profile("demo")
@Order(2)
public class VitrineDaLily implements CommandLineRunner {

	private static final Logger log = LoggerFactory.getLogger(VitrineDaLily.class);

	/** Os links das conversas de demonstração duram mais que os de verdade (30 dias): a apresentação pode demorar. */
	static final Duration VALIDADE_DOS_LINKS = Duration.ofDays(365);
	static final String MOTIVO_DA_FILA = "O cliente pediu para falar com um atendente";

	sealed interface Passo {
	}

	record DoCliente(String texto) implements Passo {
	}

	record DaLily(String texto) implements Passo {
	}

	/** A Lily responde com os dados da empresa (o texto da ferramenta) e manda o relatório junto. */
	record DadosDaLily(PedidoDeDados pedido) implements Passo {
	}

	enum Fim {
		ENCERRADA_PELA_LILY, NA_FILA
	}

	record Cena(String nome, String telefone, int minutosAtras, Fim fim, List<Passo> passos) {
	}

	static final List<Cena> CENAS = List.of(
			new Cena("Carolina Prado", "81 99999-0201", 170, Fim.ENCERRADA_PELA_LILY, List.of(
					new DoCliente("Oi, Lily! Me mostra as vendas dos últimos 6 meses?"),
					new DadosDaLily(new PedidoDeDados(AssuntoDosDados.VENDAS,
							EnumSet.of(FormatoDaResposta.GRAFICO, FormatoDaResposta.PAINEL), 6)),
					new DoCliente("Perfeito, era só isso. Obrigada!"),
					new DaLily(RoteadorDeIntencao.ENCERRANDO))),
			new Cena("Eduardo Lins", "81 99999-0202", 95, Fim.ENCERRADA_PELA_LILY, List.of(
					new DoCliente("Preciso da planilha das notas fiscais do último trimestre."),
					new DadosDaLily(new PedidoDeDados(AssuntoDosDados.NOTAS_FISCAIS, EnumSet.of(FormatoDaResposta.PLANILHA), 3)),
					new DoCliente("Valeu!"),
					new DaLily(RoteadorDeIntencao.OFERECER_MAIS_AJUDA),
					new DoCliente("Não, só isso mesmo."),
					new DaLily(RoteadorDeIntencao.ENCERRANDO))),
			new Cena("Larissa Campos", "81 99999-0203", 50, Fim.ENCERRADA_PELA_LILY, List.of(
					new DoCliente("Quero a segunda via da fatura deste mês."),
					new DadosDaLily(new PedidoDeDados(AssuntoDosDados.FATURAS, EnumSet.of(FormatoDaResposta.PAINEL), 3)),
					new DoCliente("Consegui baixar, obrigada! Tchau"),
					new DaLily(RoteadorDeIntencao.ENCERRANDO))),
			new Cena("Bruno Tavares", "81 99999-0204", 22, Fim.NA_FILA, List.of(
					new DoCliente("Como está a disponibilidade do sistema?"),
					new DadosDaLily(new PedidoDeDados(AssuntoDosDados.DISPONIBILIDADE,
							EnumSet.of(FormatoDaResposta.GRAFICO, FormatoDaResposta.PAINEL), 6)),
					new DoCliente("Ontem à tarde o sistema ficou fora do ar por quase uma hora e isso não aparece aí. Quero falar com alguém da equipe."),
					new DaLily(RoteadorDeIntencao.ENCAMINHANDO))));

	private final EntityManager em;
	private final TransactionTemplate transacao;
	private final RelatorioServico relatorios;
	private final TicketServico tickets;
	private final ChatbotRepositorio chatbots;
	private final ConsultaDeDadosFerramenta consulta;

	public VitrineDaLily(EntityManager em, PlatformTransactionManager transacoes, RelatorioServico relatorios,
			TicketServico tickets, ChatbotRepositorio chatbots, MockPortalDoCliente portal) {
		this.em = em;
		this.transacao = new TransactionTemplate(transacoes);
		this.relatorios = relatorios;
		this.tickets = tickets;
		this.chatbots = chatbots;
		this.consulta = new ConsultaDeDadosFerramenta(new PortalDeExemplo(portal), new GraficoSemTeste());
	}

	@Override
	public void run(String... args) {
		Boolean temEmpresa = transacao.execute(s -> em.find(Empresa.class, MockWxnDados.EMPRESA_DEMO) != null);
		if (!Boolean.TRUE.equals(temEmpresa)) {
			log.info("Sem a empresa de demonstração {}: a vitrine da Lily fica de fora", MockWxnDados.EMPRESA_DEMO);
			return;
		}
		corrigirNomeDaEmpresa();
		Instant agora = Instant.now();
		int criadas = 0;
		for (Cena cena : CENAS) {
			try {
				if (Boolean.TRUE.equals(transacao.execute(s -> criarSeFaltar(cena, agora)))) {
					criadas++;
				}
			} catch (RuntimeException e) {
				log.warn("Não foi possível criar a conversa de demonstração de {}: {}", cena.nome(), e.toString());
			}
		}
		log.info("Vitrine da Lily: {} conversas de demonstração criadas agora", criadas);
	}

	/**
	 * A empresa padrão dos canais foi criada com o nome quebrado ("DemonstraÃ§Ã£o"): o nome com acento vinha de um
	 * .properties, que o Spring lê como ISO-8859-1. Esse nome vai no contexto que a Lily recebe, então é corrigido.
	 */
	private void corrigirNomeDaEmpresa() {
		String quebrado = new String(DadosDeDemonstracao.NOME_EMPRESA.getBytes(StandardCharsets.UTF_8),
				StandardCharsets.ISO_8859_1);
		Integer corrigidas = transacao.execute(s -> em
				.createQuery("update Empresa e set e.nome = :certo where e.id = :id and e.nome = :quebrado")
				.setParameter("certo", DadosDeDemonstracao.NOME_EMPRESA)
				.setParameter("id", MockWxnDados.EMPRESA_DEMO)
				.setParameter("quebrado", quebrado)
				.executeUpdate());
		if (corrigidas != null && corrigidas > 0) {
			log.info("Nome da empresa de demonstração corrigido para \"{}\"", DadosDeDemonstracao.NOME_EMPRESA);
		}
	}

	private boolean criarSeFaltar(Cena cena, Instant agora) {
		Empresa empresa = em.find(Empresa.class, MockWxnDados.EMPRESA_DEMO);
		// O telefone é comparado já normalizado (só dígitos), como o Cliente guarda.
		Cliente cliente = new Cliente(empresa, cena.nome(), cena.telefone());
		long existentes = em.createQuery(
				"select count(c) from Cliente c where c.empresa.id = :empresa and c.telefone = :telefone", Long.class)
				.setParameter("empresa", empresa.getId())
				.setParameter("telefone", cliente.getTelefone())
				.getSingleResult();
		if (existentes > 0) {
			return false;
		}
		Chatbot lily = chatbots.findFirstByAtivoTrueOrderByIdAsc()
				.orElseThrow(() -> new IllegalStateException("Não há chatbot ativo"));
		em.persist(cliente);
		Conversa conversa = new Conversa(cliente, lily, OrigemConversa.DEMONSTRACAO);
		em.persist(conversa);
		for (Passo passo : cena.passos()) {
			switch (passo) {
				case DoCliente fala -> conversa.adicionarMensagem(cliente, fala.texto());
				case DaLily fala -> conversa.adicionarMensagem(lily, fala.texto());
				case DadosDaLily dados -> responderComDados(conversa, lily, empresa.getId(), dados.pedido());
			}
		}
		em.flush();
		if (cena.fim() == Fim.NA_FILA) {
			tickets.abrir(conversa.getId(), MOTIVO_DA_FILA);
		} else {
			conversa.encerrar(RoteadorDeIntencao.RESUMO_DO_ENCERRAMENTO);
		}
		em.flush();
		ajustarHorarios(conversa, agora.minus(cena.minutosAtras(), ChronoUnit.MINUTES));
		return true;
	}

	private void responderComDados(Conversa conversa, Chatbot lily, UUID empresaId, PedidoDeDados pedido) {
		if (!(consulta.consultar(empresaId, pedido) instanceof ResultadoConsultaDeDados.Encontrado encontrado)) {
			throw new IllegalStateException("O portal de exemplo não tem os dados de " + pedido.assunto());
		}
		Mensagem daLily = conversa.adicionarMensagem(lily, encontrado.rascunho());
		Relatorio relatorio = relatorios.publicar(conversa.getId(), encontrado.relatorio(), VALIDADE_DOS_LINKS);
		daLily.anexarRelatorio(relatorio);
	}

	/** Espalha as mensagens a partir de {@code inicio}, uma a cada 50 segundos, como numa conversa de verdade. */
	private void ajustarHorarios(Conversa conversa, Instant inicio) {
		List<Mensagem> mensagens = conversa.getMensagens();
		Instant ultima = inicio;
		for (int i = 0; i < mensagens.size(); i++) {
			ultima = inicio.plusSeconds(50L * i);
			atualizar("update Mensagem m set m.enviadaEm = :quando where m.id = :id", ultima, mensagens.get(i).getId());
		}
		atualizar("update Conversa c set c.iniciadaEm = :quando where c.id = :id", inicio.minusSeconds(5), conversa.getId());
		Instant fim = ultima.plusSeconds(5);
		conversa.getTicket().ifPresent(ticket -> atualizar("update Ticket t set t.abertoEm = :quando where t.id = :id",
				fim, ticket.getId()));
		if (conversa.getStatus() == StatusConversa.ENCERRADA) {
			atualizar("update Conversa c set c.encerradaEm = :quando where c.id = :id", fim, conversa.getId());
		}
	}

	private void atualizar(String jpql, Instant quando, UUID id) {
		em.createQuery(jpql).setParameter("quando", quando).setParameter("id", id).executeUpdate();
	}

	/** O portal de exemplo, chamado direto (sem HTTP). */
	private record PortalDeExemplo(MockPortalDoCliente portal) implements PortalDoClienteGateway {

		@Override
		public List<ServicoContratado> servicos(UUID empresaId) {
			return portal.servicos(empresaId);
		}

		@Override
		public Indicador indicador(UUID empresaId, String codigo, int meses) {
			return portal.indicador(empresaId, codigo, meses).orElseThrow(
					() -> new ServicoNaoContratadoException("A empresa não contratou o serviço do indicador " + codigo));
		}

		@Override
		public List<Fatura> faturas(UUID empresaId, int meses) {
			return portal.faturas(empresaId, meses);
		}

		@Override
		public List<Demanda> demandas(UUID empresaId) {
			return List.of();
		}
	}

	/**
	 * Promete o gráfico sem testar o desenho na subida: o teste do Java2D fica para quando alguém pedir a imagem, e se
	 * o servidor não conseguir desenhar, o painel e a planilha continuam valendo.
	 */
	private static final class GraficoSemTeste extends GraficoPng {

		@Override
		public boolean disponivel() {
			return true;
		}
	}
}
