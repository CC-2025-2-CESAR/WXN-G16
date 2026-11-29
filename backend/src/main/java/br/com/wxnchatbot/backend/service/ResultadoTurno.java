package br.com.wxnchatbot.backend.service;

import java.util.List;

import br.com.wxnchatbot.backend.model.StatusConversa;
import br.com.wxnchatbot.backend.relatorio.AnexoResumo;

/**
 * Resposta da Lily (nula quando a conversa está com um humano), o status da conversa depois do turno e os anexos que
 * vão junto com a resposta (gráfico, planilha, link do painel; vazio na maioria das mensagens).
 */
public record ResultadoTurno(String resposta, StatusConversa status, List<AnexoResumo> anexos) {

	public ResultadoTurno {
		anexos = anexos == null ? List.of() : List.copyOf(anexos);
	}

	public ResultadoTurno(String resposta, StatusConversa status) {
		this(resposta, status, List.of());
	}
}
