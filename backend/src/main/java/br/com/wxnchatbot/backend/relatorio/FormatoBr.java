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

	public static String moeda(double valor) {
		return "R$ " + novo("#,##0.00").format(BigDecimal.valueOf(valor).setScale(2, RoundingMode.HALF_UP));
	}

	public static String moeda(BigDecimal valor) {
		return moeda(valor.doubleValue());
	}

	/** {@code valor} já em pontos percentuais (99,85 = 99,85%). */
	public static String percentual(double valor) {
		return novo("#,##0.0#").format(valor) + "%";
	}

	/** Uma casa decimal, para variações ("8,4%"). */
	public static String percentualCurto(double valor) {
		return novo("#,##0.0").format(valor) + "%";
	}

	public static String quantidade(double valor) {
		return novo("#,##0").format(Math.round(valor));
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
		String prefixo = "MOEDA".equals(unidade) ? "R$ " : "";
		double absoluto = Math.abs(valor);
		if (absoluto >= 1_000_000) {
			return prefixo + novo("#,##0.#").format(valor / 1_000_000) + " mi";
		}
		if (absoluto >= 10_000) {
			return prefixo + novo("#,##0").format(valor / 1_000) + " mil";
		}
		if (absoluto >= 1_000) {
			return prefixo + novo("#,##0.#").format(valor / 1_000) + " mil";
		}
		return prefixo + novo("#,##0").format(valor);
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
