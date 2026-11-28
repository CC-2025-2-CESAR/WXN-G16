package br.com.wxnchatbot.backend.integracao.wxn;

/** A API da WXN não respondeu (fora do ar, lenta demais ou com erro) ao buscar os dados da empresa. */
public class PortalIndisponivelException extends RuntimeException {

	public PortalIndisponivelException(String mensagem) {
		super(mensagem);
	}

	public PortalIndisponivelException(String mensagem, Throwable causa) {
		super(mensagem, causa);
	}
}
