package br.com.wxnchatbot.backend.canal.twilio;

public interface TwilioClient {

	/**
	 * Envia um texto por WhatsApp, dividindo-o se passar do limite de 1600 caracteres do Twilio. {@code para} é o endereço
	 * do cliente no formato do Twilio: {@code whatsapp:+5581999990001}.
	 */
	void enviarTexto(String para, String texto);

	/**
	 * Envia uma mídia (a imagem do gráfico ou a planilha do relatório) com uma legenda curta. O Twilio baixa o arquivo de
	 * {@code urlDaMidia}, que precisa ser público e HTTPS. Quem não sabe mandar mídia não manda nada.
	 */
	default void enviarMidia(String para, String legenda, String urlDaMidia) {
	}
}
