package br.com.wxnchatbot.backend.canal.telegram;

import java.util.List;

public interface TelegramClient {

	/** Envia um texto ao chat, dividindo-o se passar do limite de 4096 caracteres do Telegram. */
	void enviarTexto(long chatId, String texto);

	/**
	 * Envia um texto com um botão que abre um link (o "Abrir painel completo" dos relatórios). Quem não sabe mandar
	 * botão manda o link no fim do texto.
	 */
	default void enviarTextoComBotao(long chatId, String texto, String rotuloDoBotao, String url) {
		enviarTexto(chatId, texto + "\n\n" + rotuloDoBotao + ": " + url);
	}

	/** Envia uma imagem (o gráfico do relatório, em PNG) com uma legenda curta. */
	default void enviarFoto(long chatId, byte[] png, String legenda) {
	}

	/** Envia um arquivo (a planilha do relatório) com uma legenda curta. */
	default void enviarDocumento(long chatId, byte[] conteudo, String nomeDoArquivo, String tipo, String legenda) {
	}

	/**
	 * Pergunta ao Telegram se há mensagens novas (long polling). {@code offset} é o id da primeira atualização
	 * desejada: pedir {@code ultimo + 1} confirma as anteriores. Espera até {@code esperaEmSegundos} por uma mensagem.
	 */
	List<AtualizacaoDoTelegram> buscarAtualizacoes(long offset, int esperaEmSegundos);
}
