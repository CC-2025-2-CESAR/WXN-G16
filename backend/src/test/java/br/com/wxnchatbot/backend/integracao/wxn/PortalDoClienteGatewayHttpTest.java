package br.com.wxnchatbot.backend.integracao.wxn;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

class PortalDoClienteGatewayHttpTest {

	private final AtomicReference<String> empresaRecebida = new AtomicReference<>();
	private final AtomicReference<String> caminhoRecebido = new AtomicReference<>();
	private final UUID empresaId = UUID.randomUUID();
	private HttpServer servidor;
	private PortalDoClienteGatewayHttp gateway;

	@BeforeEach
	void subirServidor() throws IOException {
		servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		servidor.createContext("/", this::tratar);
		servidor.start();
		gateway = new PortalDoClienteGatewayHttp(new WxnApiProperties("http://127.0.0.1:" + servidor.getAddress().getPort(),
				Duration.ofMillis(500), Duration.ofMillis(300)));
	}

	@AfterEach
	void pararServidor() {
		servidor.stop(0);
	}

	private void tratar(HttpExchange troca) throws IOException {
		empresaRecebida.set(troca.getRequestHeaders().getFirst(CabecalhosWxn.EMPRESA_ID));
		caminhoRecebido.set(troca.getRequestURI().toString());
		String caminho = troca.getRequestURI().getPath();
		switch (caminho) {
			case "/portal/servicos" -> responder(troca, 200, """
					[{"codigo":"BI","nome":"Painéis de BI","categoria":"Módulos","descricao":"d","plano":"p","desde":"2025-06-01"}]""");
			case "/portal/indicadores/VENDAS" -> responder(troca, 200, """
					{"codigo":"VENDAS","titulo":"Vendas","unidade":"MOEDA","meta":null,
					"series":[{"nome":"Vendas","pontos":[{"mes":"2026-10","valor":10.5},{"mes":"2026-11","valor":20}]}]}""");
			case "/portal/indicadores/NOTAS_FISCAIS" -> responder(troca, 404,
					"{\"codigo\":\"SERVICO_NAO_CONTRATADO\",\"mensagem\":\"nao\"}");
			case "/portal/indicadores/ERRO" -> responder(troca, 500, "{\"codigo\":\"ERRO_INTERNO\",\"mensagem\":\"x\"}");
			case "/portal/faturas" -> responder(troca, 200, """
					[{"numero":"FAT-1","competencia":"2026-11","vencimento":"2026-12-10","valor":8610.00,"status":"EM_ABERTO"}]""");
			case "/demandas" -> responder(troca, 200, """
					[{"protocolo":"WXN-2026-0001","titulo":"Ajuste","status":"EM_ANDAMENTO","atualizadaEm":"2026-10-20T14:30:00Z"}]""");
			case "/lento" -> {
				dormir(1000);
				responder(troca, 200, "[]");
			}
			default -> responder(troca, 404, "");
		}
	}

	@Test
	void leOsServicosMandandoAEmpresaNoCabecalho() {
		List<ServicoContratado> servicos = gateway.servicos(empresaId);

		assertEquals(1, servicos.size());
		assertEquals(LocalDate.of(2025, 6, 1), servicos.get(0).desde());
		assertEquals(empresaId.toString(), empresaRecebida.get());
	}

	@Test
	void leOIndicadorComOsMeses() {
		Indicador vendas = gateway.indicador(empresaId, "VENDAS", 2);

		assertEquals("/portal/indicadores/VENDAS?meses=2", caminhoRecebido.get());
		assertEquals(20.0, vendas.series().get(0).pontos().get(1).valor());
	}

	@Test
	void servicoNaoContratadoViraExcecaoPropria() {
		assertThrows(ServicoNaoContratadoException.class, () -> gateway.indicador(empresaId, "NOTAS_FISCAIS", 6));
	}

	@Test
	void erroDaApiViraIndisponivel() {
		assertThrows(PortalIndisponivelException.class, () -> gateway.indicador(empresaId, "ERRO", 6));
		assertThrows(PortalIndisponivelException.class, () -> gateway.indicador(empresaId, "QUALQUER", 6));
	}

	@Test
	void leAsFaturasEAsDemandas() {
		List<Fatura> faturas = gateway.faturas(empresaId, 6);
		assertEquals(new BigDecimal("8610.00").compareTo(faturas.get(0).valor()), 0);
		assertEquals(Fatura.Status.EM_ABERTO, faturas.get(0).status());

		List<Demanda> demandas = gateway.demandas(empresaId);
		assertEquals("WXN-2026-0001", demandas.get(0).protocolo());
	}

	@Test
	void servidorForaDoArViraIndisponivel() {
		servidor.stop(0);

		assertThrows(PortalIndisponivelException.class, () -> gateway.servicos(empresaId));
	}

	private static void responder(HttpExchange troca, int status, String corpo) throws IOException {
		byte[] bytes = corpo.getBytes(StandardCharsets.UTF_8);
		troca.getResponseHeaders().add("Content-Type", "application/json");
		troca.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
		if (bytes.length > 0) {
			troca.getResponseBody().write(bytes);
		}
		troca.close();
	}

	private static void dormir(long ms) {
		try {
			Thread.sleep(ms);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}
}
