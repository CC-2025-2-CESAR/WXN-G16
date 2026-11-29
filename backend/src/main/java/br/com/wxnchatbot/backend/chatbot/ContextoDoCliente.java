package br.com.wxnchatbot.backend.chatbot;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import br.com.wxnchatbot.backend.ferramenta.ResultadoConsultaDemanda;
import br.com.wxnchatbot.backend.integracao.wxn.Demanda;
import br.com.wxnchatbot.backend.integracao.wxn.PortalDoClienteGateway;
import br.com.wxnchatbot.backend.integracao.wxn.PortalIndisponivelException;
import br.com.wxnchatbot.backend.integracao.wxn.ServicoContratado;
import br.com.wxnchatbot.backend.model.Conversa;

/**
 * O que a Lily sabe de quem está falando com ela: a empresa, os serviços que ela contratou e as demandas recentes.
 * Vai no prompt das dúvidas, para a resposta levar em conta o caso do cliente ("a sua integração com o Protheus...").
 * Os dados ficam guardados por 5 minutos por empresa; se a API da WXN não responder, a Lily segue sem eles.
 */
@Component
public class ContextoDoCliente {

	private static final Logger log = LoggerFactory.getLogger(ContextoDoCliente.class);
	private static final Duration VALIDADE = Duration.ofMinutes(5);
	private static final int DEMANDAS_NO_CONTEXTO = 5;

	private record Guardado(Instant ate, List<ServicoContratado> servicos, List<Demanda> demandas) {
	}

	private final PortalDoClienteGateway portal;
	private final Clock relogio;
	private final Map<UUID, Guardado> guardados = new ConcurrentHashMap<>();

	@Autowired
	public ContextoDoCliente(PortalDoClienteGateway portal) {
		this(portal, Clock.systemUTC());
	}

	ContextoDoCliente(PortalDoClienteGateway portal, Clock relogio) {
		this.portal = portal;
		this.relogio = relogio;
	}

	/** Um resumo em texto para o prompt; vazio se não há nada a dizer. */
	public String descrever(Conversa conversa) {
		StringBuilder texto = new StringBuilder();
		if (conversa.getEmpresa() != null) {
			texto.append("Empresa do cliente: ").append(conversa.getEmpresa().getNome()).append(".");
		}
		if (conversa.getCliente() != null) {
			texto.append(" Nome do cliente: ").append(conversa.getCliente().getNome()).append(".");
		}
		if (conversa.getEmpresa() != null) {
			Guardado dados = dados(conversa.getEmpresa().getId());
			if (!dados.servicos().isEmpty()) {
				texto.append("\nServiços contratados com a WXN: ").append(dados.servicos().stream()
						.map(s -> s.nome() + " (" + s.plano() + ")").collect(Collectors.joining("; "))).append(".");
			}
			if (!dados.demandas().isEmpty()) {
				texto.append("\nDemandas recentes da empresa: ").append(dados.demandas().stream().limit(DEMANDAS_NO_CONTEXTO)
						.map(d -> d.protocolo() + " - " + d.titulo() + " (" + ResultadoConsultaDemanda.Encontrada.rotulo(d.status()) + ")")
						.collect(Collectors.joining("; "))).append(".");
			}
		}
		return texto.toString().strip();
	}

	private Guardado dados(UUID empresaId) {
		Instant agora = relogio.instant();
		Guardado guardado = guardados.get(empresaId);
		if (guardado != null && agora.isBefore(guardado.ate())) {
			return guardado;
		}
		List<ServicoContratado> servicos = List.of();
		List<Demanda> demandas = List.of();
		try {
			servicos = portal.servicos(empresaId);
			demandas = portal.demandas(empresaId);
		} catch (PortalIndisponivelException e) {
			log.debug("Sem o contexto do cliente da empresa {}: {}", empresaId, e.getMessage());
		}
		Guardado novo = new Guardado(agora.plus(VALIDADE), servicos, demandas);
		guardados.put(empresaId, novo);
		return novo;
	}
}
