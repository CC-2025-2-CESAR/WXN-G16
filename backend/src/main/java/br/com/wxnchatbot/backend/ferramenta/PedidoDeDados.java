package br.com.wxnchatbot.backend.ferramenta;

import java.util.EnumSet;
import java.util.Set;

import br.com.wxnchatbot.backend.relatorio.FormatoDaResposta;

/**
 * O que o cliente pediu para ver: o assunto (null quando ele não disse qual), os formatos que pediu (vazio = a Lily
 * escolhe) e quantos meses (de 2 a 12; 6 quando não disse).
 */
public record PedidoDeDados(AssuntoDosDados assunto, Set<FormatoDaResposta> formatos, int meses) {

	public static final int MESES_PADRAO = 6;
	static final int MESES_MINIMO = 2;
	static final int MESES_MAXIMO = 12;

	public PedidoDeDados {
		formatos = formatos == null || formatos.isEmpty() ? Set.of() : Set.copyOf(formatos);
		meses = meses <= 0 ? MESES_PADRAO : Math.max(MESES_MINIMO, Math.min(MESES_MAXIMO, meses));
	}

	public PedidoDeDados(AssuntoDosDados assunto) {
		this(assunto, Set.of(), MESES_PADRAO);
	}

	public PedidoDeDados comAssunto(AssuntoDosDados outro) {
		return new PedidoDeDados(outro, formatos, meses);
	}

	/**
	 * Os formatos que a Lily manda: os pedidos, mais o link do painel (que sempre ajuda). Indicador vai com o gráfico,
	 * a não ser que o cliente tenha pedido só a planilha; faturas só têm gráfico se pedido, e serviços nunca (é uma tabela).
	 */
	public Set<FormatoDaResposta> formatosParaEnviar(boolean podeDesenhar) {
		Set<FormatoDaResposta> escolhidos = EnumSet.noneOf(FormatoDaResposta.class);
		escolhidos.addAll(formatos);
		boolean soPlanilha = formatos.size() == 1 && formatos.contains(FormatoDaResposta.PLANILHA);
		if (assunto != null && assunto.ehIndicador() && !soPlanilha) {
			escolhidos.add(FormatoDaResposta.GRAFICO);
		}
		escolhidos.add(FormatoDaResposta.PAINEL);
		if (!podeDesenhar || assunto == null || assunto == AssuntoDosDados.SERVICOS) {
			escolhidos.remove(FormatoDaResposta.GRAFICO);
		}
		return escolhidos;
	}
}
