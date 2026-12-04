package br.com.wxnchatbot.backend.canal.telegram;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class TelegramClientHttpTest {

	private static final String TOKEN = "123456:TOKEN-SECRETO-DO-BOT";

	private final JsonMapper json = JsonMapper.builder().build();
	private final List<String> pedidos = new CopyOnWriteArrayList<>();
	private final List<JsonNode> corpos = new CopyOnWriteArrayList<>();
	private final List<Headers> cabecalhos = new CopyOnWriteArrayList<>();
	/** O corpo como veio na rede; em ISO-8859-1, cada byte vira um caractere e nada se perde. */
	private final List<String> corposBrutos = new CopyOnWriteArrayList<>();

	private HttpServer servidor;
	private volatile int statusDaResposta = 200;
	private volatile String corpoDaResposta = "{\"ok\":true,\"result\":{}}";
	private TelegramClientHttp cliente;

	@BeforeEach
	void subirServidor() throws IOException {
		servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		servidor.createContext("/", this::tratar);
		servidor.start();
		cliente = novoCliente(servidor.getAddress().getPort());
	}

	private TelegramClientHttp novoCliente(int porta) {
		return new TelegramClientHttp(new TelegramProperties(true, "polling", TOKEN, "", "http://127.0.0.1:" + porta,
				Duration.ofMillis(500), Duration.ofMillis(500), 1), json);
	}

	@AfterEach
	void pararServidor() {
		servidor.stop(0);
	}

	private void tratar(HttpExchange troca) throws IOException {
		pedidos.add(troca.getRequestMethod() + " " + troca.getRequestURI());
		byte[] recebido = troca.getRequestBody().readAllBytes();
		cabecalhos.add(troca.getRequestHeaders());
		corposBrutos.add(new String(recebido, StandardCharsets.ISO_8859_1));
		String tipo = troca.getRequestHeaders().getFirst("Content-Type");
		if (tipo == null || !tipo.startsWith("multipart/")) {
			String corpo = new String(recebido, StandardCharsets.UTF_8);
			corpos.add(corpo.isBlank() ? json.createObjectNode() : json.readTree(corpo));
		}
		byte[] resposta = corpoDaResposta.getBytes(StandardCharsets.UTF_8);
		troca.getResponseHeaders().add("Content-Type", "application/json");
		troca.sendResponseHeaders(statusDaResposta, resposta.length);
		troca.getResponseBody().write(resposta);
		troca.close();
	}

	@Test
	void enviaOTextoNoFormatoDaBotApi() {
		cliente.enviarTexto(1111111L, "Olá, tudo bem?");

		assertEquals(List.of("POST /bot" + TOKEN + "/sendMessage"), pedidos);
		assertEquals(1111111L, corpos.get(0).get("chat_id").asLong());
		assertEquals("Olá, tudo bem?", corpos.get(0).get("text").asString());
	}

	@Test
	void textoMaiorQue4096CaracteresVaiEmVariasMensagens() {
		cliente.enviarTexto(1L, "a".repeat(5000) + " " + "b".repeat(5000));

		assertTrue(corpos.size() >= 3);
		corpos.forEach(corpo -> assertTrue(corpo.get("text").asString().length() <= TelegramClientHttp.LIMITE_DO_TEXTO));
	}

	@Test
	void dividirPrefereCortarNumaQuebraDeLinhaOuNumEspaco() {
		String texto = "x".repeat(3000) + "\n" + "y".repeat(3000);

		List<String> partes = TelegramClientHttp.dividir(texto);

		assertEquals(List.of("x".repeat(3000), "y".repeat(3000)), partes);
		assertEquals(List.of(), TelegramClientHttp.dividir("   "));
		assertEquals(List.of(), TelegramClientHttp.dividir(null));
	}

	@Test
	void recusaDoTelegramViraFalhaComOStatusESemOToken() {
		statusDaResposta = 403;
		corpoDaResposta = "{\"ok\":false,\"error_code\":403,\"description\":\"Forbidden: bot was blocked by the user\"}";

		FalhaNoTelegramException erro = assertThrows(FalhaNoTelegramException.class, () -> cliente.enviarTexto(1L, "oi"));

		assertEquals(403, erro.status());
		assertTrue(erro.getMessage().contains("bot was blocked by the user"));
		assertFalse(erro.getMessage().contains(TOKEN));
	}

	@Test
	void falhaDeRedeNaoVazaOTokenNemNaMensagemNemNaCausa() {
		int porta = servidor.getAddress().getPort();
		servidor.stop(0);

		FalhaNoTelegramException erro = assertThrows(FalhaNoTelegramException.class, () -> novoCliente(porta).enviarTexto(1L, "oi"));

		assertEquals(0, erro.status());
		assertFalse(erro.getMessage().contains(TOKEN));
		assertEquals(null, erro.getCause());
	}

	@Test
	void buscarAtualizacoesPedeOOffsetEAEsperaELeAsMensagens() {
		corpoDaResposta = "{\"ok\":true,\"result\":[{\"update_id\":41,\"message\":{\"message_id\":1,\"chat\":{\"id\":9,\"type\":\"private\"},\"text\":\"oi\"}},"
				+ "{\"update_id\":42,\"message\":{\"message_id\":2,\"chat\":{\"id\":9,\"type\":\"private\"},\"text\":\"tudo bem?\"}}]}";

		List<AtualizacaoDoTelegram> atualizacoes = cliente.buscarAtualizacoes(41, 25);

		assertEquals(2, atualizacoes.size());
		assertEquals(42, atualizacoes.get(1).updateId());
		assertEquals("tudo bem?", atualizacoes.get(1).message().text());
		String pedido = pedidos.get(0);
		assertTrue(pedido.startsWith("GET /bot" + TOKEN + "/getUpdates?"), pedido);
		assertTrue(pedido.contains("offset=41") && pedido.contains("timeout=25"), pedido);
		assertTrue(pedido.contains("allowed_updates="), pedido);
	}

	@Test
	void listaVaziaQuandoNaoHaMensagensNovas() {
		corpoDaResposta = "{\"ok\":true,\"result\":[]}";

		assertEquals(List.of(), cliente.buscarAtualizacoes(0, 1));
	}

	@Test
	void conflitoComWebhookGanhaUmaDicaNoErro() {
		statusDaResposta = 409;
		corpoDaResposta = "{\"ok\":false,\"error_code\":409,\"description\":\"Conflict: can't use getUpdates method while webhook is active\"}";

		FalhaNoTelegramException erro = assertThrows(FalhaNoTelegramException.class, () -> cliente.buscarAtualizacoes(0, 1));

		assertEquals(409, erro.status());
		assertTrue(erro.getMessage().contains("webhook"));
		assertFalse(erro.getMessage().contains(TOKEN));
	}

	@Test
	void okFalsoNaRespostaViraFalha() {
		corpoDaResposta = "{\"ok\":false,\"description\":\"Unauthorized\"}";

		FalhaNoTelegramException erro = assertThrows(FalhaNoTelegramException.class, () -> cliente.buscarAtualizacoes(0, 1));

		assertTrue(erro.getMessage().contains("Unauthorized"));
	}

	@Test
	void respostaQueNaoEJsonViraFalha() {
		corpoDaResposta = "isso nao e json";

		assertThrows(FalhaNoTelegramException.class, () -> cliente.buscarAtualizacoes(0, 1));
	}

	@Test
	void mandaAFotoDeVerdadeComOTamanhoDeclarado() {
		byte[] png = { (byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 0, (byte) 0xff, 13, 10 };

		cliente.enviarFoto(1111111L, png, "Vendas de março");

		assertEquals(List.of("POST /bot" + TOKEN + "/sendPhoto"), pedidos);
		Map<String, Parte> partes = partes(0);
		assertEquals("1111111", partes.get("chat_id").texto());
		assertEquals("Vendas de março", partes.get("caption").texto());
		assertTrue(partes.get("photo").cabecalho().contains("filename=\"grafico.png\""), partes.get("photo").cabecalho());
		assertTrue(partes.get("photo").cabecalho().contains("image/png"), partes.get("photo").cabecalho());
		assertArrayEquals(png, partes.get("photo").bytes());
		// Com o tamanho declarado (e não "chunked"), qualquer servidor no meio do caminho aceita o envio.
		assertEquals(String.valueOf(corposBrutos.get(0).length()), cabecalhos.get(0).getFirst("Content-Length"));
	}

	@Test
	void mandaAPlanilhaComoDocumentoESemLegendaQuandoElaEstaEmBranco() {
		byte[] xlsx = { 'P', 'K', 3, 4, 0, 1 };

		cliente.enviarDocumento(7L, xlsx, "vendas-faturadas-no-erp.xlsx",
				"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", " ");

		assertEquals(List.of("POST /bot" + TOKEN + "/sendDocument"), pedidos);
		Map<String, Parte> partes = partes(0);
		assertEquals(List.of("chat_id", "document"), List.copyOf(partes.keySet()));
		assertTrue(partes.get("document").cabecalho().contains("filename=\"vendas-faturadas-no-erp.xlsx\""),
				partes.get("document").cabecalho());
		assertTrue(partes.get("document").cabecalho().contains("spreadsheetml.sheet"), partes.get("document").cabecalho());
		assertArrayEquals(xlsx, partes.get("document").bytes());
	}

	@Test
	void arquivoRecusadoViraFalhaComOStatusESemOToken() {
		statusDaResposta = 400;
		corpoDaResposta = "{\"ok\":false,\"error_code\":400,\"description\":\"Bad Request: IMAGE_PROCESS_FAILED\"}";

		FalhaNoTelegramException erro = assertThrows(FalhaNoTelegramException.class,
				() -> cliente.enviarFoto(1L, new byte[] { 1 }, "Vendas"));

		assertEquals(400, erro.status());
		assertTrue(erro.getMessage().contains("IMAGE_PROCESS_FAILED"));
		assertFalse(erro.getMessage().contains(TOKEN));
	}

	/** Uma parte do multipart: os cabeçalhos dela e o conteúdo, byte a byte. */
	private record Parte(String cabecalho, String conteudo) {

		byte[] bytes() {
			return conteudo.getBytes(StandardCharsets.ISO_8859_1);
		}

		String texto() {
			return new String(bytes(), StandardCharsets.UTF_8);
		}
	}

	/** As partes do pedido, pelo nome do campo e na ordem em que vieram. */
	private Map<String, Parte> partes(int pedido) {
		String tipo = cabecalhos.get(pedido).getFirst("Content-Type");
		assertTrue(tipo.startsWith("multipart/form-data"), tipo);
		String divisa = "--" + tipo.replaceFirst(".*boundary=\"?([^\";]+)\"?.*", "$1");
		String corpo = corposBrutos.get(pedido);
		assertTrue(corpo.stripTrailing().endsWith(divisa + "--"), "o multipart não foi fechado");
		Map<String, Parte> partes = new LinkedHashMap<>();
		for (String pedaco : corpo.split(java.util.regex.Pattern.quote(divisa))) {
			int fimDoCabecalho = pedaco.indexOf("\r\n\r\n");
			if (fimDoCabecalho < 0) {
				continue;
			}
			String cabecalho = pedaco.substring(0, fimDoCabecalho);
			String conteudo = pedaco.substring(fimDoCabecalho + 4, pedaco.length() - 2);
			partes.put(cabecalho.replaceFirst("(?s).*[; ]name=\"([^\"]+)\".*", "$1"), new Parte(cabecalho, conteudo));
		}
		return partes;
	}
}
