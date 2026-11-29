package br.com.wxnchatbot.backend.integracao.wxn;

import java.util.List;
import java.util.UUID;

/**
 * Os dados da empresa do cliente na WXN (serviços contratados, indicadores, faturas e demandas), lidos da API da WXN.
 * É daqui que a Lily tira os painéis, gráficos e planilhas que manda no chat.
 *
 * <p>Falhas de comunicação viram {@link PortalIndisponivelException}; um indicador de um serviço que a empresa não
 * contratou vira {@link ServicoNaoContratadoException}.
 */
public interface PortalDoClienteGateway {

	List<ServicoContratado> servicos(UUID empresaId);

	/** O indicador dos últimos {@code meses} meses, do mais antigo para o mais recente (o mês atual entra). */
	Indicador indicador(UUID empresaId, String codigo, int meses);

	/** As faturas dos últimos {@code meses} meses, da mais recente para a mais antiga. */
	List<Fatura> faturas(UUID empresaId, int meses);

	/** As demandas da empresa, das atualizadas há menos tempo para as mais antigas. */
	List<Demanda> demandas(UUID empresaId);
}
