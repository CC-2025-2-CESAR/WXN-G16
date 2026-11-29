package br.com.wxnchatbot.backend.integracao.wxn;

/** O indicador pedido depende de um serviço que a empresa não contratou (por exemplo, vendas sem o serviço de BI). */
public class ServicoNaoContratadoException extends RuntimeException {

	public ServicoNaoContratadoException(String mensagem) {
		super(mensagem);
	}
}
