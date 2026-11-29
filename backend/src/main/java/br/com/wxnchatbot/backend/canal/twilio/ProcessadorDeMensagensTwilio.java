package br.com.wxnchatbot.backend.canal.twilio;

import java.net.URI;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import br.com.wxnchatbot.backend.model.OrigemConversa;
import br.com.wxnchatbot.backend.relatorio.AnexoResumo;
import br.com.wxnchatbot.backend.relatorio.RelatorioServico;
import br.com.wxnchatbot.backend.service.ChatServico;
import br.com.wxnchatbot.backend.service.RecursoNaoEncontradoException;
import br.com.wxnchatbot.backend.service.RespostaChat;
import jakarta.annotation.PreDestroy;

/**
 * Atende as mensagens do WhatsApp que chegam pelo Twilio fora da requisição: o Twilio quer a resposta do webhook logo,
 * e a Lily pode levar segundos (LLM, API da WXN). A resposta sai por uma chamada à API do Twilio, não pela resposta
 * do webhook. O cliente é identificado pelo telefone, como no WhatsApp da Meta.
 */
@Component
@ConditionalOnProperty(name = "twilio.habilitado", havingValue = "true")
public class ProcessadorDeMensagensTwilio {

	static final String SO_TEXTO = "Por enquanto eu só entendo mensagens de texto. Pode escrever o que você precisa?";
	static final String SEM_CADASTRO = "Não consegui liberar o seu atendimento por aqui. Fale com a equipe da WXN.";
	static final String FALHA = "Desculpe, tive um problema para processar sua mensagem. Tente de novo em instantes.";
	private static final int MENSAGENS_LEMBRADAS = 2000;

	private static final Logger log = LoggerFactory.getLogger(ProcessadorDeMensagensTwilio.class);

	private final ChatServico chat;
	private final TwilioClient twilio;
	private final RelatorioServico relatorios;
	private final String enderecoPublico;
	private final Executor executor;
	private final MensagensVistas vistas = new MensagensVistas(MENSAGENS_LEMBRADAS);

	@Autowired
	public ProcessadorDeMensagensTwilio(ChatServico chat, TwilioClient twilio, RelatorioServico relatorios,
			TwilioProperties propriedades) {
		this(chat, twilio, relatorios, propriedades, Executors.newVirtualThreadPerTaskExecutor());
	}

	ProcessadorDeMensagensTwilio(ChatServico chat, TwilioClient twilio, Executor executor) {
		this(chat, twilio, null, null, executor);
	}

	ProcessadorDeMensagensTwilio(ChatServico chat, TwilioClient twilio, RelatorioServico relatorios, TwilioProperties propriedades,
			Executor executor) {
		this.chat = chat;
		this.twilio = twilio;
		this.relatorios = relatorios;
		this.enderecoPublico = enderecoPublico(propriedades);
		this.executor = executor;
	}

	/** Devolve na hora; a resposta sai pelo WhatsApp quando ficar pronta. Uma mensagem repetida é ignorada. */
	public void aceitar(MensagemDoTwilio mensagem) {
		if (mensagem.id() == null || vistas.registrar(mensagem.id())) {
			executor.execute(() -> tratar(mensagem));
		}
	}

	void tratar(MensagemDoTwilio mensagem) {
		if (!mensagem.ehWhatsApp() || mensagem.telefone().isEmpty()) {
			log.warn("Mensagem {} do Twilio sem remetente de WhatsApp, ignorada", mensagem.id());
			return;
		}
		try {
			if (!mensagem.temTexto()) {
				twilio.enviarTexto(mensagem.de(), SO_TEXTO);
				return;
			}
			RespostaChat resposta = chat.receber(OrigemConversa.WHATSAPP, mensagem.telefone(), mensagem.nome(),
					mensagem.texto());
			if (resposta.resposta() != null) {
				responder(mensagem, resposta);
			}
		} catch (RecursoNaoEncontradoException e) {
			avisar(mensagem, SEM_CADASTRO);
		} catch (RuntimeException e) {
			log.error("Falha ao atender a mensagem {} do Twilio", mensagem.id(), e);
			avisar(mensagem, FALHA);
		}
	}

	/**
	 * Manda a resposta da Lily com o link do painel no fim (o WhatsApp não tem botão no sandbox) e, depois, a imagem do
	 * gráfico e a planilha como mídia: o Twilio busca os arquivos no link público do relatório, no endereço do backend.
	 * Um anexo que falha não apaga a resposta, que já foi.
	 */
	private void responder(MensagemDoTwilio mensagem, RespostaChat resposta) {
		String texto = resposta.resposta();
		Optional<String> painel = relatorios == null ? Optional.empty()
				: resposta.anexos().stream().filter(a -> a.tipo().equals("PAINEL")).findFirst()
						.flatMap(a -> relatorios.urlDoPainel(a.token()));
		if (painel.isPresent()) {
			texto += "\n\nPainel completo: " + painel.get();
		}
		twilio.enviarTexto(mensagem.de(), texto);
		if (enderecoPublico == null) {
			return;
		}
		for (AnexoResumo anexo : resposta.anexos()) {
			if (!anexo.tipo().equals("GRAFICO") && !anexo.tipo().equals("PLANILHA")) {
				continue;
			}
			try {
				twilio.enviarMidia(mensagem.de(), anexo.tipo().equals("GRAFICO") ? anexo.titulo() : "Planilha: " + anexo.titulo(),
						enderecoPublico + anexo.caminho());
			} catch (RuntimeException e) {
				log.warn("Não foi possível mandar o anexo {} pelo Twilio: {}", anexo.tipo(), e.getMessage());
			}
		}
	}

	/** O começo da URL do webhook (https://servidor): é onde o Twilio acha os anexos públicos dos relatórios. */
	static String enderecoPublico(TwilioProperties propriedades) {
		if (propriedades == null || propriedades.urlDoWebhook() == null || propriedades.urlDoWebhook().isBlank()) {
			return null;
		}
		URI webhook = URI.create(propriedades.urlDoWebhook().strip());
		if (!"https".equalsIgnoreCase(webhook.getScheme()) || webhook.getHost() == null) {
			return null;
		}
		return "https://" + webhook.getRawAuthority();
	}

	private void avisar(MensagemDoTwilio mensagem, String texto) {
		try {
			twilio.enviarTexto(mensagem.de(), texto);
		} catch (RuntimeException e) {
			log.error("Não foi possível avisar o cliente da mensagem {} pelo Twilio", mensagem.id(), e);
		}
	}

	@PreDestroy
	void encerrar() {
		if (executor instanceof ExecutorService servico) {
			servico.shutdown();
		}
	}
}
