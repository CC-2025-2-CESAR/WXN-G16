package br.com.wxnchatbot.backend.chatbot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import br.com.wxnchatbot.backend.chatbot.DecisaoDoTurno.Encaminhar;
import br.com.wxnchatbot.backend.chatbot.DecisaoDoTurno.Encerrar;
import br.com.wxnchatbot.backend.chatbot.DecisaoDoTurno.Responder;
import br.com.wxnchatbot.backend.ferramenta.AssuntoDosDados;
import br.com.wxnchatbot.backend.ferramenta.ConfirmacaoChamadoServico;
import br.com.wxnchatbot.backend.ferramenta.ConsultaDeDadosFerramenta;
import br.com.wxnchatbot.backend.ferramenta.ConsultaDemandaFerramenta;
import br.com.wxnchatbot.backend.ferramenta.PedidoDeConfirmacao;
import br.com.wxnchatbot.backend.ferramenta.PedidoDeDados;
import br.com.wxnchatbot.backend.ferramenta.ResultadoConsultaDeDados;
import br.com.wxnchatbot.backend.ferramenta.SolicitacaoChamadoFerramenta;
import br.com.wxnchatbot.backend.integracao.wxn.Demanda;
import br.com.wxnchatbot.backend.integracao.wxn.PortalDoClienteGateway;
import br.com.wxnchatbot.backend.integracao.wxn.StatusDemanda;
import br.com.wxnchatbot.backend.llm.LlmClient;
import br.com.wxnchatbot.backend.llm.LlmIndisponivelException;
import br.com.wxnchatbot.backend.llm.MensagemLlm;
import br.com.wxnchatbot.backend.llm.MensagemLlm.Papel;
import br.com.wxnchatbot.backend.model.Chatbot;
import br.com.wxnchatbot.backend.model.Cliente;
import br.com.wxnchatbot.backend.model.Conversa;
import br.com.wxnchatbot.backend.model.Empresa;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio;
import br.com.wxnchatbot.backend.relatorio.FormatoDaResposta;
import br.com.wxnchatbot.backend.relatorio.RelatorioPreparado;
import br.com.wxnchatbot.backend.service.ClassificadorUrgencia;

/** O roteador com as ferramentas novas: dados da empresa, lista de demandas, contexto do cliente e a base real (RAG). */
class RoteadorComDadosTest {

	private static final Empresa EMPRESA = new Empresa("Empresa Demo");
	private static final BaseDeConhecimento BASE = new BaseDeConhecimento("classpath*:conhecimento/*.md",
			new PathMatchingResourcePatternResolver());

	private final ClassificadorDeIntencao classificador = mock(ClassificadorDeIntencao.class);
	private final ConsultaDemandaFerramenta consultaDemanda = mock(ConsultaDemandaFerramenta.class);
	private final SolicitacaoChamadoFerramenta solicitacaoChamado = mock(SolicitacaoChamadoFerramenta.class);
	private final ConfirmacaoChamadoServico confirmacaoChamado = mock(ConfirmacaoChamadoServico.class);
	private final ConsultaDeDadosFerramenta consultaDeDados = mock(ConsultaDeDadosFerramenta.class);
	private final PortalDoClienteGateway portal = mock(PortalDoClienteGateway.class);
	private final LlmClient llm = mock(LlmClient.class);

	private RoteadorDeIntencao roteador;
	private Conversa conversa;
	private final List<MensagemLlm> historico = new ArrayList<>();

	@BeforeEach
	void preparar() {
		roteador = new RoteadorDeIntencao(classificador, new ExtratorDeProtocolo(), new InterpretadorDeConfirmacao(),
				consultaDemanda, solicitacaoChamado, confirmacaoChamado, llm, BASE, new RedatorPorModelos(), 0.7,
				new ExtratorDePedidoDeDados(), consultaDeDados, portal, new ContextoDoCliente(portal), new ClassificadorUrgencia());
		conversa = new Conversa(new Cliente(EMPRESA, "Maria Souza", "81999990001"), new Chatbot("Lily", "Oi, sou a Lily!"));
	}

	private DecisaoDoTurno turno(String texto, ResultadoIntencao classificacao) {
		conversa.adicionarMensagem(conversa.getCliente(), texto);
		historico.add(new MensagemLlm(Papel.USUARIO, texto));
		when(classificador.classificar(any())).thenReturn(classificacao);
		DecisaoDoTurno decisao = roteador.decidir(conversa, List.copyOf(historico));
		String resposta = switch (decisao) {
			case Responder r -> r.texto();
			case Encaminhar e -> e.texto();
			case Encerrar e -> e.texto();
		};
		conversa.adicionarMensagem(conversa.getChatbot(), resposta);
		historico.add(new MensagemLlm(Papel.ASSISTENTE, resposta));
		return decisao;
	}

	private static ResultadoIntencao dados(AssuntoDosDados assunto) {
		return ResultadoIntencao.dados(new PedidoDeDados(assunto));
	}

	@Test
	void pedidoDeDadosVaiParaAFerramentaEVoltaComORelatorio() {
		RelatorioPreparado relatorio = new RelatorioPreparado("VENDAS",
				new ConteudoDoRelatorio("Vendas", null, "MOEDA", null, List.of(), List.of(), null), Set.of(FormatoDaResposta.PAINEL));
		when(consultaDeDados.consultar(eq(EMPRESA.getId()), any()))
				.thenReturn(new ResultadoConsultaDeDados.Encontrado(relatorio, "Aqui estão as vendas. Mandei o link do painel completo."));

		Responder resposta = assertInstanceOf(Responder.class, turno("quero ver as vendas", dados(AssuntoDosDados.VENDAS)));

		assertEquals("Aqui estão as vendas. Mandei o link do painel completo.", resposta.texto());
		assertSame(relatorio, resposta.relatorio());
	}

	@Test
	void semAssuntoPerguntaQualDadoEAProximaMensagemResponde() {
		Responder pergunta = assertInstanceOf(Responder.class,
				turno("quero ver uns números da empresa", ResultadoIntencao.dados(new PedidoDeDados(null))));
		assertEquals(RoteadorDeIntencao.PEDIR_ASSUNTO_DOS_DADOS, pergunta.texto());
		when(consultaDeDados.consultar(eq(EMPRESA.getId()), any())).thenReturn(new ResultadoConsultaDeDados.Indisponivel());

		turno("as notas fiscais em planilha", ResultadoIntencao.certa(Intencao.DUVIDA));

		verify(consultaDeDados).consultar(EMPRESA.getId(),
				new PedidoDeDados(AssuntoDosDados.NOTAS_FISCAIS, Set.of(FormatoDaResposta.PLANILHA), 0));
	}

	@Test
	void servicoNaoContratadoOfereceOutroDadoOuOComercial() {
		when(consultaDeDados.consultar(any(), any())).thenReturn(new ResultadoConsultaDeDados.SemServico(AssuntoDosDados.VENDAS));

		Responder resposta = assertInstanceOf(Responder.class, turno("painel de vendas", dados(AssuntoDosDados.VENDAS)));

		assertTrue(resposta.texto().contains("vendas faturadas"));
		assertTrue(resposta.texto().contains("equipe comercial"));
	}

	@Test
	void semProtocoloMostraAsDemandasDaEmpresa() {
		when(portal.demandas(EMPRESA.getId())).thenReturn(List.of(
				new Demanda("WXN-2026-0002", "Integração de notas", StatusDemanda.CONCLUIDA, Instant.parse("2026-10-14T18:05:00Z"), null),
				new Demanda("WXN-2026-0001", "Ajuste no relatório de vendas", StatusDemanda.EM_ANDAMENTO,
						Instant.parse("2026-10-20T14:30:00Z"), null)));

		Responder resposta = assertInstanceOf(Responder.class,
				turno("como está a minha demanda?", ResultadoIntencao.certa(Intencao.CONSULTAR_DEMANDA)));

		assertEquals("Encontrei estas demandas da sua empresa:\nWXN-2026-0001 - Ajuste no relatório de vendas (em andamento)\n"
				+ "WXN-2026-0002 - Integração de notas (concluída)\nQual delas você quer acompanhar? Pode mandar o protocolo ou o nome.",
				resposta.texto());
	}

	@Test
	void demandaAchadaPeloNomeSemProtocolo() {
		when(portal.demandas(EMPRESA.getId())).thenReturn(List.of(
				new Demanda("WXN-2026-0002", "Integração de notas fiscais", StatusDemanda.CONCLUIDA, Instant.parse("2026-10-14T18:05:00Z"), null),
				new Demanda("WXN-2026-0001", "Ajuste no relatório de vendas", StatusDemanda.EM_ANDAMENTO,
						Instant.parse("2026-10-20T14:30:00Z"), "Em desenvolvimento")));

		Responder resposta = assertInstanceOf(Responder.class,
				turno("como está a demanda do relatório de vendas?", ResultadoIntencao.certa(Intencao.CONSULTAR_DEMANDA)));

		assertTrue(resposta.texto().startsWith("Demanda WXN-2026-0001 - Ajuste no relatório de vendas. Status: em andamento."),
				resposta.texto());
		verify(consultaDemanda, never()).consultarStatus(any(), anyString());
	}

	@Test
	void duvidaLevaOsTrechosCertosDaBaseEOContextoDoCliente() {
		when(portal.servicos(EMPRESA.getId())).thenReturn(List.of());
		when(portal.demandas(EMPRESA.getId())).thenReturn(List.of());
		when(llm.responder(anyString(), any())).thenReturn("1. Clique em Esqueci minha senha. 2. Confira o e-mail.");

		turno("esqueci minha senha do portal", ResultadoIntencao.certa(Intencao.DUVIDA));

		org.mockito.ArgumentCaptor<String> prompt = org.mockito.ArgumentCaptor.forClass(String.class);
		verify(llm).responder(prompt.capture(), any());
		assertTrue(prompt.getValue().contains("## Esqueci a senha do portal"));
		assertTrue(prompt.getValue().contains("Empresa do cliente: Empresa Demo."));
		assertTrue(prompt.getValue().contains("Nome do cliente: Maria Souza."));
	}

	@Test
	void comALlmForaDoArADuvidaUsaOTrechoDaBase() {
		when(llm.responder(anyString(), any())).thenThrow(new LlmIndisponivelException("503", null));

		Responder resposta = assertInstanceOf(Responder.class,
				turno("esqueci minha senha do portal", ResultadoIntencao.certa(Intencao.DUVIDA)));

		assertTrue(resposta.texto().startsWith("Encontrei isto na nossa base de ajuda (esqueci a senha do portal):"));
		assertTrue(resposta.texto().contains("Esqueci minha senha"));
	}

	@Test
	void mensagemConfusaQueABaseResolveViraRespostaNaoPergunta() {
		when(llm.responder(anyString(), any())).thenReturn("Para nota rejeitada, veja o código da rejeição.");

		Responder resposta = assertInstanceOf(Responder.class,
				turno("nota rejeitada sefaz certificado", new ResultadoIntencao(Intencao.INCERTO, 0.4)));

		assertEquals("Para nota rejeitada, veja o código da rejeição.", resposta.texto());
	}

	@Test
	void abrirChamadoAproveitaADescricaoQueOClienteJaDeu() {
		when(classificador.classificar(any())).thenReturn(ResultadoIntencao.certa(Intencao.DUVIDA));
		when(llm.responder(anyString(), any())).thenReturn("Confira os filtros do relatório.");
		turno("O relatório de vendas está mostrando valores diferentes do fechamento desde ontem", ResultadoIntencao.certa(Intencao.DUVIDA));
		when(solicitacaoChamado.solicitarAbertura(any(), any(), anyString(), anyString()))
				.thenReturn(new PedidoDeConfirmacao(conversa.getId(),
						"O relatório de vendas está mostrando valores diferentes do fechamento desde ontem", "", Instant.now()));

		turno("abre um chamado", ResultadoIntencao.certa(Intencao.ABRIR_CHAMADO));

		verify(solicitacaoChamado).solicitarAbertura(eq(EMPRESA.getId()), eq(conversa.getId()),
				eq("O relatório de vendas está mostrando valores diferentes do fechamento desde ontem"), anyString());
	}

	@Test
	void quemInsisteDepoisDaOfertaVaiParaAFila() {
		turno("quero falar com um atendente", ResultadoIntencao.certa(Intencao.FALAR_COM_HUMANO));

		assertInstanceOf(Encaminhar.class, turno("atendente", ResultadoIntencao.certa(Intencao.FALAR_COM_HUMANO)));
	}
}
