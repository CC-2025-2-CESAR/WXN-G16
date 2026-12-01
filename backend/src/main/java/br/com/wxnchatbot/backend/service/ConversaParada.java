package br.com.wxnchatbot.backend.service;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.Optional;
import java.util.stream.Stream;

import br.com.wxnchatbot.backend.model.Conversa;
import br.com.wxnchatbot.backend.model.Mensagem;
import br.com.wxnchatbot.backend.model.TipoRemetente;

/**
 * Diz quando a nova mensagem do cliente não deve cair na conversa que ficou aberta. Com a Lily, depois de um tempo
 * parada; na fila ou com um atendente, depois de um tempo sem ninguém da equipe responder (sem isso o cliente ficaria
 * esperando em silêncio uma pessoa que não vem). A conversa velha é encerrada com o motivo no resumo, e a Lily atende
 * a mensagem numa conversa nova: o atendente é o último recurso.
 *
 * <p>Só olha a conversa quando o cliente volta a escrever: nada é encerrado sozinho, então as conversas de
 * demonstração na fila continuam lá.
 */
final class ConversaParada {

	private ConversaParada() {
	}

	/** O resumo do encerramento, se a conversa deve ser encerrada antes da nova mensagem; vazio se ela continua. */
	static Optional<String> motivoParaEncerrar(Conversa conversa, Instant agora, Duration inatividadeComALily,
			Duration esperaPelaEquipe) {
		return switch (conversa.getStatus()) {
			case COM_CHATBOT -> ultimaMensagem(conversa).plus(inatividadeComALily).isBefore(agora)
					? Optional.of("Encerrada pela Lily: a conversa ficou parada por mais de " + descrever(inatividadeComALily) + ".")
					: Optional.empty();
			case AGUARDANDO_ATENDENTE, COM_ATENDENTE -> ultimaRespostaDaEquipe(conversa).plus(esperaPelaEquipe).isBefore(agora)
					? Optional.of("Encerrada pela Lily: ninguém da equipe respondeu por mais de " + descrever(esperaPelaEquipe)
							+ ". O cliente voltou a escrever e foi atendido pela Lily numa conversa nova.")
					: Optional.empty();
			case ENCERRADA -> Optional.empty();
		};
	}

	/** A mensagem mais recente da conversa, de quem for; sem mensagens, quando ela começou. */
	static Instant ultimaMensagem(Conversa conversa) {
		return conversa.getMensagens().stream().map(Mensagem::getEnviadaEm).max(Comparator.naturalOrder())
				.orElse(conversa.getIniciadaEm());
	}

	/** Quando a equipe se mexeu por último: o pedido de atendente, a hora em que assumiu ou a última fala do atendente. */
	static Instant ultimaRespostaDaEquipe(Conversa conversa) {
		Stream<Instant> doAtendente = conversa.getMensagens().stream()
				.filter(m -> m.getTipoRemetente() == TipoRemetente.ATENDENTE).map(Mensagem::getEnviadaEm);
		Stream<Instant> marcos = Stream.of(conversa.getTicket().map(t -> t.getAbertoEm()), conversa.getAssumidaEm())
				.flatMap(Optional::stream);
		return Stream.concat(doAtendente, marcos).max(Comparator.naturalOrder()).orElse(conversa.getIniciadaEm());
	}

	/** "24 horas", "1 hora", "30 minutos". */
	static String descrever(Duration tempo) {
		long horas = tempo.toHours();
		if (horas >= 1 && tempo.toMinutesPart() == 0) {
			return horas == 1 ? "1 hora" : horas + " horas";
		}
		long minutos = Math.max(1, tempo.toMinutes());
		return minutos == 1 ? "1 minuto" : minutos + " minutos";
	}
}
