package br.com.wxnchatbot.backend.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import br.com.wxnchatbot.backend.model.Cliente;
import br.com.wxnchatbot.backend.model.Conversa;
import br.com.wxnchatbot.backend.model.Mensagem;
import br.com.wxnchatbot.backend.model.OrigemConversa;
import br.com.wxnchatbot.backend.model.Ticket;
import br.com.wxnchatbot.backend.model.TipoRemetente;
import br.com.wxnchatbot.backend.relatorio.AnexoResumo;
import br.com.wxnchatbot.backend.relatorio.RelatorioServico;

public record DetalheConversaFila(
		UUID conversaId,
		String clienteNome,
		String clienteTelefone,
		String motivo,
		Instant abertoEm,
		OrigemConversa origem,
		List<MensagemResumo> mensagens) {

	/** Uma mensagem da conversa; {@code anexos} traz o que a Lily mandou junto (gráfico, planilha, painel). */
	public record MensagemResumo(TipoRemetente tipoRemetente, String conteudo, Instant enviadaEm, List<AnexoResumo> anexos) {

		public MensagemResumo {
			anexos = anexos == null ? List.of() : List.copyOf(anexos);
		}

		public MensagemResumo(TipoRemetente tipoRemetente, String conteudo, Instant enviadaEm) {
			this(tipoRemetente, conteudo, enviadaEm, List.of());
		}

		public static MensagemResumo de(Mensagem mensagem) {
			return new MensagemResumo(mensagem.getTipoRemetente(), mensagem.getConteudo(), mensagem.getEnviadaEm(),
					mensagem.getRelatorio().map(RelatorioServico::anexosDe).orElse(List.of()));
		}
	}

	static DetalheConversaFila de(Conversa conversa) {
		Ticket ticket = conversa.getTicket()
				.orElseThrow(() -> new IllegalStateException("Conversa na fila sem ticket: " + conversa.getId()));
		Cliente cliente = conversa.getCliente();
		List<MensagemResumo> mensagens = conversa.getMensagens().stream()
				.map(MensagemResumo::de)
				.toList();
		return new DetalheConversaFila(conversa.getId(), cliente.getNome(), cliente.getTelefone(),
				ticket.getMotivo(), ticket.getAbertoEm(), conversa.getOrigem(), mensagens);
	}
}