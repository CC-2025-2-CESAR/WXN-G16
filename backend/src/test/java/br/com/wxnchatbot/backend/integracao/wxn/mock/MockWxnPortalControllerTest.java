package br.com.wxnchatbot.backend.integracao.wxn.mock;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import br.com.wxnchatbot.backend.integracao.wxn.CabecalhosWxn;

/** As rotas do "portal do cliente" da API simulada: serviços, indicadores, faturas e a lista de demandas. */
class MockWxnPortalControllerTest {

	private static final String DEMO = MockWxnDados.EMPRESA_DEMO.toString();
	private MockMvc mvc;

	@BeforeEach
	void preparar() {
		mvc = MockMvcBuilders.standaloneSetup(new MockWxnController(new MockWxnDados(), new MockPortalDoCliente(), 0)).build();
	}

	@Test
	void servicosDaEmpresa() throws Exception {
		mvc.perform(get("/mock/wxn/portal/servicos").header(CabecalhosWxn.EMPRESA_ID, DEMO))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(6)))
				.andExpect(jsonPath("$[0].codigo").value("PORTAL_SAAS"));
	}

	@Test
	void indicadorComOsMesesPedidos() throws Exception {
		mvc.perform(get("/mock/wxn/portal/indicadores/VENDAS?meses=3").header(CabecalhosWxn.EMPRESA_ID, DEMO))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.codigo").value("VENDAS"))
				.andExpect(jsonPath("$.series[0].pontos", hasSize(3)));
	}

	@Test
	void indicadorInexistenteDevolve404ComOCodigo() throws Exception {
		mvc.perform(get("/mock/wxn/portal/indicadores/PIZZAS").header(CabecalhosWxn.EMPRESA_ID, DEMO))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.codigo").value("INDICADOR_INEXISTENTE"));
	}

	@Test
	void indicadorDeServicoNaoContratadoDevolve404ComOCodigo() throws Exception {
		MockPortalDoCliente portal = new MockPortalDoCliente();
		UUID semBi = null;
		for (int i = 0; i < 200 && semBi == null; i++) {
			UUID empresa = UUID.nameUUIDFromBytes(("empresa-" + i).getBytes());
			if (portal.servicos(empresa).stream().noneMatch(s -> s.codigo().equals("BI"))) {
				semBi = empresa;
			}
		}
		mvc.perform(get("/mock/wxn/portal/indicadores/VENDAS").header(CabecalhosWxn.EMPRESA_ID, semBi.toString()))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.codigo").value("SERVICO_NAO_CONTRATADO"));
	}

	@Test
	void faturasDaEmpresa() throws Exception {
		mvc.perform(get("/mock/wxn/portal/faturas?meses=2").header(CabecalhosWxn.EMPRESA_ID, DEMO))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(2)))
				.andExpect(jsonPath("$[0].status").value("EM_ABERTO"));
	}

	@Test
	void listaDeDemandasSemADemandaInternaDeLentidao() throws Exception {
		mvc.perform(get("/mock/wxn/demandas").header(CabecalhosWxn.EMPRESA_ID, DEMO))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$", hasSize(3)))
				.andExpect(jsonPath("$[*].protocolo", not(hasItem("WXN-LENTO"))));
	}

	@Test
	void semAEmpresaNoCabecalhoDevolve400() throws Exception {
		mvc.perform(get("/mock/wxn/portal/servicos")).andExpect(status().isBadRequest());
	}
}
