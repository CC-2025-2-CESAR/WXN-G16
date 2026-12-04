package br.com.wxnchatbot.backend.relatorio;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** Números, dinheiro, porcentagens e meses do jeito que se escreve no Brasil ("R$ 1.234,50", "99,85%", "jun/26"). */
public final class FormatoBr {

	private static final Locale BRASIL = Locale.of("pt", "BR");
	private static final DecimalFormatSymbols SIMBOLOS = DecimalFormatSymbols.getInstance(BRASIL);
	private static final List<String> MESES = List.of("janeiro", "fevereiro", "março", "abril", "maio", "junho", "julho",
			"agosto", "setembro", "outubro", "novembro", "dezembro");
	private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

	private FormatoBr() {
	}

	/** O sinal vem antes do "R$", como se escreve aqui ("-R$ 8,50"). */
	public static String moeda(double valor) {
		BigDecimal arredondado = BigDecimal.valueOf(valor).setScale(2, RoundingMode.HALF_UP);
		return (arredondado.signum() < 0 ? "-" : "") + "R$ " + novo("#,##0.00").format(arredondado.abs());
	}

	public static String moeda(BigDecimal valor) {
		return moeda(valor.doubleValue());
	}

	/** Para rótulo apertado de valor pequeno: "R$ 8.611" diz mais que "R$ 8,6 mil", no mesmo espaço. */
	static String moedaSemCentavos(double valor) {
		long inteiro = Math.round(Math.abs(valor));
		return (valor < 0 && inteiro > 0 ? "-" : "") + "R$ " + novo("#,##0").format(inteiro);
	}

	/** {@code valor} já em pontos percentuais (99,85 = 99,85%). */
	public static String percentual(double valor) {
		return novo("#,##0.0#").format(valor) + "%";
	}

	/** Uma casa decimal, para variações ("8,4%"). */
	public static String percentualCurto(double valor) {
		return novo("#,##0.0").format(valor) + "%";
	}

	/** A distância entre duas porcentagens: de 99,31% para 99,78% são "0,47 p.p.". */
	public static String pontosPercentuais(double valor) {
		return novo("#,##0.0#").format(valor) + " p.p.";
	}

	/** Inteiro, a não ser que as casas façam falta: "1.290" notas emitidas, mas nota média "4,7". */
	public static String quantidade(double valor) {
		return temCasas(valor) ? novo("#,##0.##").format(valor) : novo("#,##0").format(Math.round(valor));
	}

	/** De 100 para cima, a casa decimal de uma quantidade só atrapalha a leitura. */
	static boolean temCasas(double valor) {
		return Math.abs(valor) < 100 && Math.abs(valor - Math.rint(valor)) >= 0.005;
	}

	/** O valor de um indicador na unidade dele. */
	public static String valor(double valor, String unidade) {
		return switch (unidade == null ? "" : unidade) {
			case "MOEDA" -> moeda(valor);
			case "PERCENTUAL" -> percentual(valor);
			default -> quantidade(valor);
		};
	}

	/** Versão curta para rótulos de gráfico: "R$ 236 mil", "1,2 mi", "99,85%", "1,3 mil". */
	public static String curto(double valor, String unidade) {
		if ("PERCENTUAL".equals(unidade)) {
			return percentual(valor);
		}
		double absoluto = Math.abs(valor);
		boolean moeda = "MOEDA".equals(unidade);
		String prefixo = (valor < 0 ? "-" : "") + (moeda ? "R$ " : "");
		// As viradas contam o arredondamento: 999.700 já é "1 mi", e não "1.000 mil".
		if (absoluto >= 999_500) {
			return prefixo + novo("#,##0.#").format(absoluto / 1_000_000) + " mi";
		}
		if (absoluto >= 9_950) {
			return prefixo + novo("#,##0").format(absoluto / 1_000) + " mil";
		}
		if (absoluto >= 1_000) {
			return prefixo + novo("#,##0.#").format(absoluto / 1_000) + " mil";
		}
		return prefixo + (moeda && temCasas(absoluto) ? novo("#,##0.00").format(absoluto) : quantidade(absoluto));
	}

	/** Só o número, com até tantas casas ("346", "9,8"), para quando a unidade já está escrita em outro lugar. */
	static String numero(double valor, int casas) {
		return novo("#,##0" + (casas > 0 ? "." + "#".repeat(casas) : "")).format(valor);
	}

	/** "jun/26". */
	public static String mesCurto(YearMonth mes) {
		return MESES.get(mes.getMonthValue() - 1).substring(0, 3) + "/" + String.format("%02d", mes.getYear() % 100);
	}

	/** "junho de 2026". */
	public static String mesPorExtenso(YearMonth mes) {
		return MESES.get(mes.getMonthValue() - 1) + " de " + mes.getYear();
	}

	/** "Junho a novembro de 2026" ou "Dezembro de 2025 a maio de 2026"; um mês só: "Novembro de 2026". */
	public static String periodo(YearMonth inicio, YearMonth fim) {
		String texto;
		if (inicio.equals(fim)) {
			texto = mesPorExtenso(fim);
		} else if (inicio.getYear() == fim.getYear()) {
			texto = MESES.get(inicio.getMonthValue() - 1) + " a " + mesPorExtenso(fim);
		} else {
			texto = mesPorExtenso(inicio) + " a " + mesPorExtenso(fim);
		}
		return Character.toUpperCase(texto.charAt(0)) + texto.substring(1);
	}

	public static String data(LocalDate data) {
		return DATA.format(data);
	}

	private static DecimalFormat novo(String padrao) {
		DecimalFormat formato = new DecimalFormat(padrao, SIMBOLOS);
		formato.setRoundingMode(RoundingMode.HALF_UP);
		return formato;
	}
}
