package br.com.wxnchatbot.backend.demonstracao;

import static br.com.wxnchatbot.backend.demonstracao.DadosDeDemonstracao.DOMINIO_EMAIL;
import static br.com.wxnchatbot.backend.demonstracao.DadosDeDemonstracao.NOME_EMPRESA;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;

import br.com.wxnchatbot.backend.chatbot.RoteadorDeIntencao;
import br.com.wxnchatbot.backend.integracao.wxn.mock.MockPortalDoCliente;
import br.com.wxnchatbot.backend.integracao.wxn.mock.MockWxnDados;
import br.com.wxnchatbot.backend.model.Atendente;
import br.com.wxnchatbot.backend.model.Cliente;
import br.com.wxnchatbot.backend.model.Conversa;
import br.com.wxnchatbot.backend.model.Empresa;
import br.com.wxnchatbot.backend.model.Mensagem;
import br.com.wxnchatbot.backend.model.OrigemConversa;
import br.com.wxnchatbot.backend.model.StatusConversa;
import br.com.wxnchatbot.backend.model.TipoRemetente;
import br.com.wxnchatbot.backend.relatorio.FormatoDaResposta;
import br.com.wxnchatbot.backend.relatorio.Relatorio;
import br.com.wxnchatbot.backend.relatorio.RelatorioServico;
import br.com.wxnchatbot.backend.repository.ChatbotRepositorio;
import br.com.wxnchatbot.backend.service.DetalheConversaFila;
import br.com.wxnchatbot.backend.service.FilaConversasServico;
import br.com.wxnchatbot.backend.service.TicketServico;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

@SpringBootTest
@Transactional
class VitrineDaLilyIntegracaoTest {

	@Autowired
	private FilaConversasServico fila;

	@Autowired
	private TicketServico tickets;

	@Autowired
	private RelatorioServico relatorios;

	@Autowired
	private ChatbotRepositorio chatbots;

	@Autowired
	private MockPortalDoCliente portal;

	@Autowired
	private PlatformTransactionManager transacoes;

	@PersistenceContext
	private EntityManager em;

	private VitrineDaLily vitrine;

	/** Um banco com a demonstração antiga já criada, como o de produção. */
	@BeforeEach
	void prepararDemonstracaoAntiga() {
		consultar("select c from Conversa c where c.empresa.nome = :nome", Conversa.class).forEach(em::remove);
		em.flush();
		consultar("select c from Cliente c where c.empresa.nome = :nome", Cliente.class).forEach(em::remove);
		em.createQuery("select a from Atendente a where a.email like :email", Atendente.class)
				.setParameter("email", "%" + DOMINIO_EMAIL).getResultList().forEach(em::remove);
		consultar("select e from Empresa e where e.nome = :nome", Empresa.class).forEach(em::remove);
		em.flush();
		em.clear();
		new DadosDeDemonstracao(em, fila, tickets).run();
		em.flush();
		em.clear();
		vitrine = new VitrineDaLily(em, transacoes, relatorios, tickets, chatbots, portal);
	}

	private <T> List<T> consultar(String jpql, Class<T> tipo) {
		return em.createQuery(jpql, tipo).setParameter("nome", NOME_EMPRESA).getResultList();
	}

	private Map<String, Conversa> conversasDaVitrine() {
		return em.createQuery("select c from Conversa c where c.cliente.telefone like '8199999020%'", Conversa.class)
				.getResultList().stream().collect(Collectors.toMap(c -> c.getCliente().getNome(), Function.identity()));
	}

	private void criar() {
		vitrine.run();
		em.flush();
		em.clear();
	}

	private static Relatorio relatorioDe(Conversa conversa) {
		List<Relatorio> anexados = conversa.getMensagens().stream().map(Mensagem::getRelatorio)
				.flatMap(java.util.Optional::stream).toList();
		assertEquals(1, anexados.size(), conversa.getCliente().getNome());
		return anexados.get(0);
	}

	@Test
	void criaTresConversasEncerradasPelaLilyEUmaNaFilaTodasComRelatorio() {
		criar();

		Map<String, Conversa> conversas = conversasDaVitrine();
		assertEquals(Set.of("Carolina Prado", "Eduardo Lins", "Larissa Campos", "Bruno Tavares"), conversas.keySet());
		assertTrue(conversas.values().stream().allMatch(c -> c.getOrigem() == OrigemConversa.DEMONSTRACAO));
		assertTrue(conversas.values().stream().allMatch(c -> c.getEmpresa().getId().equals(MockWxnDados.EMPRESA_DEMO)));
		for (String nome : List.of("Carolina Prado", "Eduardo Lins", "Larissa Campos")) {
			Conversa encerrada = conversas.get(nome);
			assertEquals(StatusConversa.ENCERRADA, encerrada.getStatus(), nome);
			assertEquals(RoteadorDeIntencao.RESUMO_DO_ENCERRAMENTO, encerrada.getResumoEncerramento().orElseThrow());
			assertTrue(encerrada.getTicket().isEmpty(), nome);
			assertTrue(encerrada.getAtendente().isEmpty(), nome);
			Mensagem ultima = encerrada.getMensagens().get(encerrada.getMensagens().size() - 1);
			assertEquals(RoteadorDeIntencao.ENCERRANDO, ultima.getConteudo());
			assertTrue(encerrada.getEncerradaEm().orElseThrow().isAfter(ultima.getEnviadaEm()));
		}
		Conversa naFila = conversas.get("Bruno Tavares");
		assertEquals(StatusConversa.AGUARDANDO_ATENDENTE, naFila.getStatus());
		assertEquals(VitrineDaLily.MOTIVO_DA_FILA, naFila.getTicket().orElseThrow().getMotivo());
	}

	@Test
	void cadaRelatorioTemOsFormatosPedidosEUmLinkQueDuraUmAno() {
		criar();

		Map<String, Conversa> conversas = conversasDaVitrine();
		assertEquals(Set.of(FormatoDaResposta.GRAFICO, FormatoDaResposta.PAINEL),
				relatorioDe(conversas.get("Carolina Prado")).getFormatos());
		assertEquals(Set.of(FormatoDaResposta.PLANILHA, FormatoDaResposta.PAINEL),
				relatorioDe(conversas.get("Eduardo Lins")).getFormatos());
		assertEquals(Set.of(FormatoDaResposta.PAINEL), relatorioDe(conversas.get("Larissa Campos")).getFormatos());
		assertEquals(Set.of(FormatoDaResposta.GRAFICO, FormatoDaResposta.PAINEL),
				relatorioDe(conversas.get("Bruno Tavares")).getFormatos());
		for (Conversa conversa : conversas.values()) {
			Relatorio relatorio = relatorioDe(conversa);
			assertTrue(relatorio.getExpiraEm().isAfter(Instant.now().plus(Duration.ofDays(360))));
			assertTrue(relatorios.buscar(relatorio.getToken()).isPresent());
		}
	}

	@Test
	void aConversaNaFilaMostraOsAnexosDaLilyParaOAtendente() {
		criar();

		Conversa naFila = conversasDaVitrine().get("Bruno Tavares");
		DetalheConversaFila detalhe = fila.abrirConversaDaFila(naFila.getId());

		DetalheConversaFila.MensagemResumo comDados = detalhe.mensagens().stream()
				.filter(m -> !m.anexos().isEmpty()).findFirst().orElseThrow();
		assertEquals(TipoRemetente.CHATBOT, comDados.tipoRemetente());
		assertTrue(comDados.conteudo().contains("Mandei o gráfico e o link do painel completo."), comDados.conteudo());
		assertEquals(detalhe.mensagens().stream().map(DetalheConversaFila.MensagemResumo::enviadaEm).sorted().toList(),
				detalhe.mensagens().stream().map(DetalheConversaFila.MensagemResumo::enviadaEm).toList());
	}

	@Test
	void rodarDeNovoNaoDuplicaNada() {
		criar();
		criar();

		assertEquals(4, conversasDaVitrine().size());
	}

	@Test
	void corrigeONomeQuebradoDaEmpresaDaDemonstracao() {
		String quebrado = new String(NOME_EMPRESA.getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1);
		em.createQuery("update Empresa e set e.nome = :nome where e.id = :id").setParameter("nome", quebrado)
				.setParameter("id", MockWxnDados.EMPRESA_DEMO).executeUpdate();
		em.clear();

		criar();

		assertEquals(NOME_EMPRESA, em.find(Empresa.class, MockWxnDados.EMPRESA_DEMO).getNome());
	}
}
