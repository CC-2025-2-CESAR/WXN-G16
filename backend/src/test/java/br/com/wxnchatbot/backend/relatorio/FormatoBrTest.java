package br.com.wxnchatbot.backend.relatorio;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;

import org.junit.jupiter.api.Test;

class FormatoBrTest {

	@Test
	void dinheiroPorcentagemEQuantidadeNoJeitoBrasileiro() {
		assertEquals("R$ 1.386.420,00", FormatoBr.moeda(1_386_420));
		assertEquals("R$ 8.610,50", FormatoBr.moeda(new BigDecimal("8610.5")));
		assertEquals("99,85%", FormatoBr.percentual(99.85));
		assertEquals("99,5%", FormatoBr.percentual(99.5));
		assertEquals("8,4%", FormatoBr.percentualCurto(8.43));
		assertEquals("182.340", FormatoBr.quantidade(182_340));
	}

	@Test
	void valorCurtoParaOGrafico() {
		assertEquals("R$ 236 mil", FormatoBr.curto(236_418, "MOEDA"));
		assertEquals("R$ 1,4 mi", FormatoBr.curto(1_386_420, "MOEDA"));
		assertEquals("1,3 mil", FormatoBr.curto(1_290, "QUANTIDADE"));
		assertEquals("47", FormatoBr.curto(47, "QUANTIDADE"));
		assertEquals("99,85%", FormatoBr.curto(99.85, "PERCENTUAL"));
	}

	@Test
	void negativosLevamOSinalAntesDoRealEQuantidadeSoTemCasasQuandoFazemFalta() {
		assertEquals("-R$ 8,50", FormatoBr.moeda(-8.5));
		assertEquals("R$ 0,00", FormatoBr.moeda(-0.001));
		assertEquals("4,7", FormatoBr.quantidade(4.7));
		assertEquals("1.290", FormatoBr.quantidade(1_290.4));
		assertEquals("0,47 p.p.", FormatoBr.pontosPercentuais(0.47));
		assertEquals("12", FormatoBr.valor(12, null));
	}

	@Test
	void valorCurtoViraDeUnidadeContandoOArredondamento() {
		assertEquals("R$ 1 mi", FormatoBr.curto(999_700, "MOEDA"));
		assertEquals("10 mil", FormatoBr.curto(9_960, "QUANTIDADE"));
		assertEquals("9,9 mil", FormatoBr.curto(9_940, "QUANTIDADE"));
		assertEquals("-R$ 236 mil", FormatoBr.curto(-236_418, "MOEDA"));
		assertEquals("R$ 8,50", FormatoBr.curto(8.5, "MOEDA"));
		assertEquals("47,25", FormatoBr.curto(47.25, "QUANTIDADE"));
	}

	@Test
	void moedaSemCentavosENumeroSemUnidadeParaRotulosApertados() {
		assertEquals("R$ 8.611", FormatoBr.moedaSemCentavos(8_610.5));
		assertEquals("-R$ 13", FormatoBr.moedaSemCentavos(-12.6));
		assertEquals("R$ 0", FormatoBr.moedaSemCentavos(-0.4));
		assertEquals("346", FormatoBr.numero(346.197, 0));
		assertEquals("9,8", FormatoBr.numero(9.84, 1));
	}

	@Test
	void mesesEPeriodos() {
		assertEquals("jun/26", FormatoBr.mesCurto(YearMonth.of(2026, 6)));
		assertEquals("março de 2026", FormatoBr.mesPorExtenso(YearMonth.of(2026, 3)));
		assertEquals("Junho a novembro de 2026", FormatoBr.periodo(YearMonth.of(2026, 6), YearMonth.of(2026, 11)));
		assertEquals("Dezembro de 2025 a maio de 2026", FormatoBr.periodo(YearMonth.of(2025, 12), YearMonth.of(2026, 5)));
		assertEquals("Novembro de 2026", FormatoBr.periodo(YearMonth.of(2026, 11), YearMonth.of(2026, 11)));
		assertEquals("10/12/2026", FormatoBr.data(LocalDate.of(2026, 12, 10)));
	}
}
