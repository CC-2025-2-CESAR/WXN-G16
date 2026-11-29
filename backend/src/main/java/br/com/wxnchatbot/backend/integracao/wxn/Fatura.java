package br.com.wxnchatbot.backend.integracao.wxn;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Uma fatura mensal dos serviços da WXN. {@code competencia} é o mês cobrado, no formato AAAA-MM. */
public record Fatura(
		String numero,
		String competencia,
		LocalDate vencimento,
		BigDecimal valor,
		Status status) {

	public enum Status {
		PAGA, EM_ABERTO, VENCIDA
	}
}
