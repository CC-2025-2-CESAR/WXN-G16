package br.com.wxnchatbot.backend.ferramenta;

import java.time.YearMonth;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import br.com.wxnchatbot.backend.relatorio.FormatoDaResposta;
import br.com.wxnchatbot.backend.relatorio.TipoDeGrafico;

/**
 * O que o cliente pediu para ver: o assunto (null quando ele não disse qual), os formatos que pediu (vazio = a Lily
 * escolhe) e o período. O período é os últimos {@code meses} meses (de 2 a 12; 6 quando não disse) ou, quando o cliente
 * escolhe meses ("só o mês passado", "compare novembro com fevereiro"), os {@code mesesEspecificos}, que valem no lugar
 * dos últimos meses. O {@code tipo} é o desenho do gráfico que o cliente pediu ("em pizza", "em linha"); null quando
 * não pediu (a Lily escolhe pelo formato dos dados).
 */
public record PedidoDeDados(AssuntoDosDados assunto, Set<FormatoDaResposta> formatos, int meses,
		List<YearMonth> mesesEspecificos, TipoDeGrafico tipo) {

	public static final int MESES_PADRAO = 6;
	static final int MESES_MINIMO = 2;
	static final int MESES_MAXIMO = 12;
	/** Mais meses que isso numa comparação vira uma lista comprida demais para o chat: ficam os mais recentes. */
	public static final int MESES_ESPECIFICOS_MAXIMO = 6;

	public PedidoDeDados {
		formatos = formatos == null || formatos.isEmpty() ? Set.of() : Set.copyOf(formatos);
		meses = meses <= 0 ? MESES_PADRAO : Math.max(MESES_MINIMO, Math.min(MESES_MAXIMO, meses));
		List<YearMonth> ordenados = mesesEspecificos == null ? List.of()
				: mesesEspecificos.stream().filter(Objects::nonNull).distinct().sorted().toList();
		mesesEspecificos = ordenados.size() <= MESES_ESPECIFICOS_MAXIMO ? ordenados
				: ordenados.subList(ordenados.size() - MESES_ESPECIFICOS_MAXIMO, ordenados.size());
	}

	public PedidoDeDados(AssuntoDosDados assunto, Set<FormatoDaResposta> formatos, int meses,
			List<YearMonth> mesesEspecificos) {
		this(assunto, formatos, meses, mesesEspecificos, null);
	}

	public PedidoDeDados(AssuntoDosDados assunto, Set<FormatoDaResposta> formatos, int meses) {
		this(assunto, formatos, meses, List.of());
	}

	public PedidoDeDados(AssuntoDosDados assunto) {
		this(assunto, Set.of(), MESES_PADRAO);
	}

	public PedidoDeDados comAssunto(AssuntoDosDados outro) {
		return new PedidoDeDados(outro, formatos, meses, mesesEspecificos, tipo);
	}

	public PedidoDeDados comMesesEspecificos(List<YearMonth> escolhidos) {
		return new PedidoDeDados(assunto, formatos, meses, escolhidos, tipo);
	}

	public PedidoDeDados comTipo(TipoDeGrafico desenho) {
		return new PedidoDeDados(assunto, formatos, meses, mesesEspecificos, desenho);
	}

	/** O cliente escolheu meses (um só ou alguns para comparar), em vez de "os últimos meses". */
	public boolean temMesesEspecificos() {
		return !mesesEspecificos.isEmpty();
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
