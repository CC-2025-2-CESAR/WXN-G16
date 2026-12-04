package br.com.wxnchatbot.backend.relatorio;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

import br.com.wxnchatbot.backend.integracao.wxn.Demanda;
import br.com.wxnchatbot.backend.integracao.wxn.Fatura;
import br.com.wxnchatbot.backend.integracao.wxn.Indicador;
import br.com.wxnchatbot.backend.integracao.wxn.PortalDoClienteGateway;
import br.com.wxnchatbot.backend.integracao.wxn.ServicoContratado;
import br.com.wxnchatbot.backend.integracao.wxn.ServicoNaoContratadoException;
import br.com.wxnchatbot.backend.integracao.wxn.mock.MockPortalDoCliente;
import br.com.wxnchatbot.backend.integracao.wxn.mock.MockWxnDados;
import br.com.wxnchatbot.backend.model.Conversa;
import br.com.wxnchatbot.backend.model.Mensagem;
import br.com.wxnchatbot.backend.model.TipoRemetente;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import tools.jackson.databind.json.JsonMapper;

/**
 * Do começo ao fim, com o banco e a API simulada da WXN: o cliente pede um painel, a Lily responde com os anexos, o
 * relatório fica guardado junto com a mensagem dela e o link público entrega o JSON, o PNG e a planilha sem login.
 * Roda dentro de uma transação desfeita no fim.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RelatorioDaLilyIntegracaoTest {

	private static final String TELEFONE = "5581988880077";

	@Autowired
	private MockMvc mvc;
	@Autowired
	private JsonMapper json;
	@PersistenceContext
	private EntityManager em;

	/** O gateway HTTP chamaria localhost:8080, que não existe num teste com MockMvc: aqui ele lê o mock direto. */
	@TestConfiguration
	static class PortalQueLeOMock {
		@Bean
		@Primary
		PortalDoClienteGateway portalDoMock(MockPortalDoCliente portal, MockWxnDados dados) {
			return new PortalDoClienteGateway() {
				@Override
				public List<ServicoContratado> servicos(UUID empresaId) {
					return portal.servicos(empresaId);
				}

				@Override
				public Indicador indicador(UUID empresaId, String codigo, int meses) {
					return portal.indicador(empresaId, codigo, meses)
							.orElseThrow(() -> new ServicoNaoContratadoException(codigo));
				}

				@Override
				public List<Fatura> faturas(UUID empresaId, int meses) {
					return portal.faturas(empresaId, meses);
				}

				@Override
				public List<Demanda> demandas(UUID empresaId) {
					return dados.listar(empresaId);
				}
			};
		}
	}

	private String enviar(String texto) throws Exception {
		return mvc.perform(post("/api/chat/mensagens").with(csrf()).with(user("equipe")).contentType(MediaType.APPLICATION_JSON)
				.content(json.writeValueAsString(Map.of("telefone", TELEFONE, "nome", "Cliente do Painel", "texto", texto))))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
	}

	@Test
	void pedidoDePainelVoltaComGraficoELinkEOLinkPublicoFunciona() throws Exception {
		String resposta = enviar("me manda o painel de vendas");

		List<String> tipos = JsonPath.read(resposta, "$.anexos[*].tipo");
		assertEquals(List.of("GRAFICO", "PAINEL"), tipos);
		String texto = JsonPath.read(resposta, "$.resposta");
		assertTrue(texto.startsWith("Aqui estão as vendas faturadas de "), texto);
		assertTrue(texto.endsWith("Mandei o gráfico e o link do painel completo."), texto);
		String token = JsonPath.read(resposta, "$.anexos[0].token");

		// O relatório ficou guardado junto com a mensagem da Lily.
		em.flush();
		UUID conversaId = UUID.fromString(JsonPath.read(resposta, "$.conversaId"));
		Conversa conversa = em.find(Conversa.class, conversaId);
		Mensagem daLily = conversa.getMensagens().getLast();
		assertEquals(TipoRemetente.CHATBOT, daLily.getTipoRemetente());
		assertEquals(token, daLily.getRelatorio().orElseThrow().getToken());

		// O link público, sem login.
		String publico = mvc.perform(get("/api/publico/relatorios/{token}", token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.titulo").value("Vendas faturadas no ERP"))
				.andExpect(jsonPath("$.conteudo.series[0].pontos", hasSize(6)))
				.andExpect(jsonPath("$.conteudo.destaques[0].rotulo").value("Total no período"))
				.andExpect(jsonPath("$.grafico").value("/api/publico/relatorios/" + token + "/grafico.png"))
				.andExpect(jsonPath("$.planilha", startsWith("/api/publico/relatorios/" + token + "/planilha/")))
				.andExpect(jsonPath("$.tipoDeGrafico").value("BARRAS"))
				.andExpect(jsonPath("$.tiposPossiveis[0]").value("BARRAS"))
				.andExpect(jsonPath("$.tiposPossiveis", hasSize(4)))
				.andExpect(jsonPath("$.emSequencia").value(true))
				.andReturn().getResponse().getContentAsString();
		mvc.perform(get("/api/publico/relatorios/{token}/grafico.png", token))
				.andExpect(status().isOk())
				.andExpect(content().contentType(MediaType.IMAGE_PNG));
		// O painel troca o desenho; um tipo desconhecido fica com o do relatório.
		mvc.perform(get("/api/publico/relatorios/{token}/grafico.png", token).param("tipo", "PIZZA"))
				.andExpect(status().isOk())
				.andExpect(content().contentType(MediaType.IMAGE_PNG));
		mvc.perform(get("/api/publico/relatorios/{token}/grafico.png", token).param("tipo", "qualquer-coisa"))
				.andExpect(status().isOk())
				.andExpect(content().contentType(MediaType.IMAGE_PNG));
		String planilha = JsonPath.read(publico, "$.planilha");
		mvc.perform(get(planilha))
				.andExpect(status().isOk())
				.andExpect(content().contentType(PlanilhaXlsx.TIPO))
				.andExpect(header().string("Content-Disposition", "attachment; filename=\"vendas-faturadas-no-erp.xlsx\""));
	}

	@Test
	void pedidoDePlanilhaDeFaturasVoltaComPlanilhaEPainel() throws Exception {
		String resposta = enviar("preciso da planilha das minhas faturas");

		List<String> tipos = JsonPath.read(resposta, "$.anexos[*].tipo");
		assertEquals(List.of("PLANILHA", "PAINEL"), tipos);
		String texto = JsonPath.read(resposta, "$.resposta");
		assertTrue(texto.startsWith("Encontrei 6 faturas"), texto);
	}

	@Test
	void linkInexistenteOuMalFormadoDa404() throws Exception {
		mvc.perform(get("/api/publico/relatorios/{token}", "nao-existe-mas-tem-tamanho-valido"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.detail").value("Este link não existe ou já venceu."));
		mvc.perform(get("/api/publico/relatorios/{token}/grafico.png", "curto")).andExpect(status().isNotFound());
	}
}
