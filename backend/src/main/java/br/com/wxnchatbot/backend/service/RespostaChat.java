package br.com.wxnchatbot.backend.service;

import java.util.List;
import java.util.UUID;

import br.com.wxnchatbot.backend.model.StatusConversa;
import br.com.wxnchatbot.backend.relatorio.AnexoResumo;

/**
 * O que o canal (Telegram, WhatsApp, API de chat) devolve ao cliente: a conversa, a resposta da Lily (nula se está com
 * um humano), o status e os anexos da resposta (gráfico, planilha, link do painel).
 */
public record RespostaChat(UUID conversaId, String resposta, StatusConversa status, List<AnexoResumo> anexos) {

	public RespostaChat {
		anexos = anexos == null ? List.of() : List.copyOf(anexos);
	}

	public RespostaChat(UUID conversaId, String resposta, StatusConversa status) {
		this(conversaId, resposta, status, List.of());
	}
}
