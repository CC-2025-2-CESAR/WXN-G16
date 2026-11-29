package br.com.wxnchatbot.backend.integracao.wxn;

import java.io.IOException;
import java.net.http.HttpClient;
import java.util.List;
import java.util.UUID;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse;
import org.springframework.web.client.RestClientException;

/** Busca os dados da empresa na API da WXN (ou na API simulada, em /mock/wxn), com os mesmos limites de tempo das demandas. */
public class PortalDoClienteGatewayHttp implements PortalDoClienteGateway {

	private static final ParameterizedTypeReference<List<ServicoContratado>> SERVICOS = new ParameterizedTypeReference<>() {
	};
	private static final ParameterizedTypeReference<List<Fatura>> FATURAS = new ParameterizedTypeReference<>() {
	};
	private static final ParameterizedTypeReference<List<Demanda>> DEMANDAS = new ParameterizedTypeReference<>() {
	};

	private final RestClient cliente;

	public PortalDoClienteGatewayHttp(WxnApiProperties propriedades) {
		HttpClient http = HttpClient.newBuilder().connectTimeout(propriedades.timeoutConexao()).build();
		JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(http);
		fabrica.setReadTimeout(propriedades.timeoutLeitura());
		this.cliente = RestClient.builder().baseUrl(propriedades.baseUrl()).requestFactory(fabrica).build();
	}

	@Override
	public List<ServicoContratado> servicos(UUID empresaId) {
		return buscar("/portal/servicos", empresaId, "os serviços contratados",
				resposta -> lista(resposta, SERVICOS, "os serviços contratados"));
	}

	@Override
	public Indicador indicador(UUID empresaId, String codigo, int meses) {
		return buscar("/portal/indicadores/" + codigo + "?meses=" + meses, empresaId, "o indicador " + codigo, resposta -> {
			int status = resposta.getStatusCode().value();
			if (status == 200) {
				Indicador indicador = resposta.bodyTo(Indicador.class);
				if (indicador == null) {
					throw new PortalIndisponivelException("A API da WXN respondeu 200 sem o indicador " + codigo);
				}
				return indicador;
			}
			if (status == 404 && ErroApi.SERVICO_NAO_CONTRATADO.equals(codigoDoErro(resposta))) {
				throw new ServicoNaoContratadoException("A empresa não contratou o serviço do indicador " + codigo);
			}
			throw new PortalIndisponivelException("A API da WXN respondeu " + status + " ao buscar o indicador " + codigo);
		});
	}

	@Override
	public List<Fatura> faturas(UUID empresaId, int meses) {
		return buscar("/portal/faturas?meses=" + meses, empresaId, "as faturas", resposta -> lista(resposta, FATURAS, "as faturas"));
	}

	@Override
	public List<Demanda> demandas(UUID empresaId) {
		return buscar("/demandas", empresaId, "as demandas", resposta -> lista(resposta, DEMANDAS, "as demandas"));
	}

	private interface Leitura<T> {
		T ler(ConvertibleClientHttpResponse resposta) throws IOException;
	}

	private <T> T buscar(String caminho, UUID empresaId, String oQue, Leitura<T> leitura) {
		try {
			return cliente.get()
					.uri(caminho)
					.header(CabecalhosWxn.EMPRESA_ID, empresaId.toString())
					.accept(MediaType.APPLICATION_JSON)
					.exchange((requisicao, resposta) -> leitura.ler(resposta));
		} catch (RestClientException e) {
			throw new PortalIndisponivelException("Falha ao buscar " + oQue + " na API da WXN: " + e.getMessage(), e);
		}
	}

	private static <T> List<T> lista(ConvertibleClientHttpResponse resposta, ParameterizedTypeReference<List<T>> tipo,
			String oQue) throws IOException {
		int status = resposta.getStatusCode().value();
		if (status != 200) {
			throw new PortalIndisponivelException("A API da WXN respondeu " + status + " ao buscar " + oQue);
		}
		List<T> itens = resposta.bodyTo(tipo);
		return itens == null ? List.of() : List.copyOf(itens);
	}

	private static String codigoDoErro(ConvertibleClientHttpResponse resposta) {
		try {
			ErroApi erro = resposta.bodyTo(ErroApi.class);
			return erro == null ? "" : erro.codigo();
		} catch (RestClientException e) {
			return "";
		}
	}
}
