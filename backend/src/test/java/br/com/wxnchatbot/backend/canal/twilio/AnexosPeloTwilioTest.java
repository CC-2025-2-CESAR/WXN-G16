package br.com.wxnchatbot.backend.canal.twilio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import br.com.wxnchatbot.backend.model.OrigemConversa;
import br.com.wxnchatbot.backend.model.StatusConversa;
import br.com.wxnchatbot.backend.relatorio.AnexoResumo;
import br.com.wxnchatbot.backend.relatorio.RelatorioServico;
import br.com.wxnchatbot.backend.service.ChatServico;
import br.com.wxnchatbot.backend.service.RespostaChat;

/** No WhatsApp, o link do painel vai no texto e o gráfico e a planilha vão como mídia, buscados no link público. */
class AnexosPeloTwilioTest {

	private static final String DE = "whatsapp:+5581999990001";
	private static final String TOKEN = "token-de-teste-com-tamanho-ok";
	private static final String WEBHOOK = "https://wxn-g16-backend.azurewebsites.net/webhook/twilio/whatsapp";

	private final ChatServico chat = mock(ChatServico.class);
	private final TwilioClient twilio = mock(TwilioClient.class);
	private final RelatorioServico relatorios = mock(RelatorioServico.class);

	private static TwilioProperties propriedades(String webhook) {
		return new TwilioProperties(true, "AC_SID_FALSO_PARA_TESTES", "token", "+14155238886", webhook, "https://api.twilio.com",
				Duration.ofSeconds(3), Duration.ofSeconds(10));
	}

	@Test
	void textoComLinkDoPainelEDepoisAsMidiasDoLinkPublico() {
		ProcessadorDeMensagensTwilio processador = new ProcessadorDeMensagensTwilio(chat, twilio, relatorios, propriedades(WEBHOOK),
				Runnable::run);
		when(relatorios.urlDoPainel(TOKEN)).thenReturn(Optional.of("https://painel.example/#/r/" + TOKEN));
		when(chat.receber(OrigemConversa.WHATSAPP, "5581999990001", "Maria", "vendas")).thenReturn(new RespostaChat(UUID.randomUUID(),
				"Aqui estão as vendas.", StatusConversa.COM_CHATBOT, List.of(
						new AnexoResumo("GRAFICO", "Vendas", "/api/publico/relatorios/" + TOKEN + "/grafico.png", TOKEN),
						new AnexoResumo("PLANILHA", "Vendas", "/api/publico/relatorios/" + TOKEN + "/planilha/vendas.xlsx", TOKEN),
						new AnexoResumo("PAINEL", "Vendas", "#/r/" + TOKEN, TOKEN))));

		processador.aceitar(new MensagemDoTwilio("SM1", DE, "Maria", "vendas"));

		verify(twilio).enviarTexto(DE, "Aqui estão as vendas.\n\nPainel completo: https://painel.example/#/r/" + TOKEN);
		verify(twilio).enviarMidia(DE, "Vendas",
				"https://wxn-g16-backend.azurewebsites.net/api/publico/relatorios/" + TOKEN + "/grafico.png");
		verify(twilio).enviarMidia(DE, "Planilha: Vendas",
				"https://wxn-g16-backend.azurewebsites.net/api/publico/relatorios/" + TOKEN + "/planilha/vendas.xlsx");
	}

	@Test
	void semEnderecoHttpsNaoMandaMidia() {
		ProcessadorDeMensagensTwilio processador = new ProcessadorDeMensagensTwilio(chat, twilio, relatorios,
				propriedades("http://localhost:8080/webhook/twilio/whatsapp"), Runnable::run);
		when(chat.receber(OrigemConversa.WHATSAPP, "5581999990001", "Maria", "vendas")).thenReturn(new RespostaChat(UUID.randomUUID(),
				"Aqui estão as vendas.", StatusConversa.COM_CHATBOT,
				List.of(new AnexoResumo("GRAFICO", "Vendas", "/api/publico/relatorios/" + TOKEN + "/grafico.png", TOKEN))));

		processador.aceitar(new MensagemDoTwilio("SM2", DE, "Maria", "vendas"));

		verify(twilio).enviarTexto(DE, "Aqui estão as vendas.");
		verify(twilio, never()).enviarMidia(anyString(), anyString(), anyString());
	}

	@Test
	void enderecoPublicoEhOComecoDaUrlDoWebhook() {
		assertEquals("https://wxn-g16-backend.azurewebsites.net", ProcessadorDeMensagensTwilio.enderecoPublico(propriedades(WEBHOOK)));
		assertEquals("https://exemplo.com:8443",
				ProcessadorDeMensagensTwilio.enderecoPublico(propriedades("https://exemplo.com:8443/webhook")));
		assertNull(ProcessadorDeMensagensTwilio.enderecoPublico(propriedades("")));
		assertNull(ProcessadorDeMensagensTwilio.enderecoPublico(null));
	}
}
