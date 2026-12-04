package br.com.wxnchatbot.backend.canal.telegram;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.com.wxnchatbot.backend.canal.telegram.AtualizacaoDoTelegram.ChatDoTelegram;
import br.com.wxnchatbot.backend.canal.telegram.AtualizacaoDoTelegram.MensagemDoTelegram;
import br.com.wxnchatbot.backend.canal.telegram.AtualizacaoDoTelegram.UsuarioDoTelegram;
import br.com.wxnchatbot.backend.model.OrigemConversa;
import br.com.wxnchatbot.backend.model.StatusConversa;
import br.com.wxnchatbot.backend.relatorio.AnexoResumo;
import br.com.wxnchatbot.backend.relatorio.PlanilhaXlsx;
import br.com.wxnchatbot.backend.relatorio.Relatorio;
import br.com.wxnchatbot.backend.relatorio.RelatorioServico;
import br.com.wxnchatbot.backend.service.ChatServico;
import br.com.wxnchatbot.backend.service.RespostaChat;

/** A resposta com relatório chega ao Telegram com o botão do painel, a imagem do gráfico e a planilha. */
class AnexosPeloTelegramTest {

	private static final long CHAT = 555L;
	private static final String TOKEN = "token-de-teste-com-tamanho-ok";
	private static final String TEXTO = "Aqui estão as vendas. Mandei o gráfico, a planilha e o link do painel completo.";
	private static final byte[] PNG = { 1, 2, 3 };
	private static final byte[] XLSX = { 4, 5, 6 };

	private final ChatServico chat = mock(ChatServico.class);
	private final TelegramClient telegram = mock(TelegramClient.class);
	private final RelatorioServico relatorios = mock(RelatorioServico.class);
	private final Relatorio relatorio = mock(Relatorio.class);
	private ProcessadorDeAtualizacoesTelegram processador;

	@BeforeEach
	void preparar() {
		processador = new ProcessadorDeAtualizacoesTelegram(chat, telegram, relatorios, Runnable::run);
		when(relatorio.getTitulo()).thenReturn("Vendas faturadas no ERP");
		when(relatorios.buscar(TOKEN)).thenReturn(Optional.of(relatorio));
		when(relatorios.grafico(relatorio)).thenReturn(Optional.of(PNG));
		when(relatorios.planilha(relatorio)).thenReturn(XLSX);
	}

	private void clienteEscreve(String texto, List<AnexoResumo> anexos) {
		when(chat.receber(eq(OrigemConversa.TELEGRAM), eq("tg:" + CHAT), any(), eq(texto)))
				.thenReturn(new RespostaChat(UUID.randomUUID(), TEXTO, StatusConversa.COM_CHATBOT, anexos));
		processador.aceitar(new AtualizacaoDoTelegram(1, new MensagemDoTelegram(1,
				new UsuarioDoTelegram(9, false, "Maria", null, null), new ChatDoTelegram(CHAT, "private"), texto)));
	}

	private static List<AnexoResumo> anexos() {
		return List.of(new AnexoResumo("GRAFICO", "Vendas faturadas no ERP", "/api/publico/relatorios/" + TOKEN + "/grafico.png", TOKEN),
				new AnexoResumo("PLANILHA", "Vendas faturadas no ERP", "/x.xlsx", TOKEN),
				new AnexoResumo("PAINEL", "Vendas faturadas no ERP", "#/r/" + TOKEN, TOKEN));
	}

	@Test
	void textoComBotaoDoPainelDepoisImagemEPlanilha() {
		when(relatorios.urlDoPainel(TOKEN)).thenReturn(Optional.of("https://painel.example/#/r/" + TOKEN));

		clienteEscreve("painel de vendas", anexos());

		verify(telegram).enviarTextoComBotao(CHAT, TEXTO, ProcessadorDeAtualizacoesTelegram.ROTULO_DO_PAINEL,
				"https://painel.example/#/r/" + TOKEN);
		verify(telegram).enviarFoto(CHAT, PNG, "Vendas faturadas no ERP");
		verify(telegram).enviarDocumento(CHAT, XLSX, "vendas-faturadas-no-erp.xlsx", PlanilhaXlsx.TIPO, "Vendas faturadas no ERP");
		verify(telegram, never()).enviarTexto(anyLong(), anyString());
	}

	@Test
	void linkSemHttpsVaiNoTexto() {
		when(relatorios.urlDoPainel(TOKEN)).thenReturn(Optional.of("http://localhost:5173/#/r/" + TOKEN));

		clienteEscreve("painel de vendas", anexos());

		verify(telegram).enviarTexto(CHAT, TEXTO + "\n\nPainel completo: http://localhost:5173/#/r/" + TOKEN);
		verify(telegram, never()).enviarTextoComBotao(anyLong(), anyString(), anyString(), anyString());
	}

	@Test
	void anexoQueFalhaNaoImpedeOsOutrosEOClienteFicaSabendo() {
		when(relatorios.urlDoPainel(TOKEN)).thenReturn(Optional.empty());
		doThrow(new FalhaNoTelegramException("recusou", 400)).when(telegram).enviarFoto(anyLong(), any(), anyString());

		clienteEscreve("painel de vendas", anexos());

		verify(telegram).enviarTexto(CHAT, TEXTO);
		verify(telegram).enviarDocumento(eq(CHAT), eq(XLSX), anyString(), anyString(), anyString());
		verify(telegram).enviarTexto(CHAT,
				ProcessadorDeAtualizacoesTelegram.ANEXO_NAO_SAIU_SEM_PAINEL.formatted("o gráfico"));
	}

	/** Foi assim que a foto sumiu em produção: faltava uma biblioteca, e o Error passava por fora do catch. */
	@Test
	void bibliotecaQueFaltaNoServidorTambemViraAviso() {
		when(relatorios.urlDoPainel(TOKEN)).thenReturn(Optional.of("https://painel.example/#/r/" + TOKEN));
		doThrow(new NoClassDefFoundError("org/reactivestreams/Publisher")).when(telegram).enviarFoto(anyLong(), any(), anyString());
		doThrow(new NoClassDefFoundError("org/reactivestreams/Publisher")).when(telegram)
				.enviarDocumento(anyLong(), any(), anyString(), anyString(), anyString());

		clienteEscreve("painel de vendas", anexos());

		verify(telegram).enviarTexto(CHAT,
				ProcessadorDeAtualizacoesTelegram.ANEXO_NAO_SAIU.formatted("o gráfico e a planilha"));
	}

	@Test
	void graficoQueOServidorNaoConseguiuDesenharTambemViraAviso() {
		when(relatorios.urlDoPainel(TOKEN)).thenReturn(Optional.of("https://painel.example/#/r/" + TOKEN));
		when(relatorios.grafico(relatorio)).thenReturn(Optional.empty());

		clienteEscreve("painel de vendas", anexos());

		verify(telegram, never()).enviarFoto(anyLong(), any(), anyString());
		verify(telegram).enviarTexto(CHAT, ProcessadorDeAtualizacoesTelegram.ANEXO_NAO_SAIU.formatted("o gráfico"));
	}

	@Test
	void respostaSemAnexoSaiComoAntes() {
		clienteEscreve("oi", List.of());

		verify(telegram).enviarTexto(CHAT, TEXTO);
		verify(telegram, never()).enviarFoto(anyLong(), any(), anyString());
	}
}
