package br.com.wxnchatbot.backend.integracao.wxn.mock;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import br.com.wxnchatbot.backend.integracao.wxn.Fatura;
import br.com.wxnchatbot.backend.integracao.wxn.Indicador;
import br.com.wxnchatbot.backend.integracao.wxn.ServicoContratado;

/**
 * Dados FICTÍCIOS do "portal do cliente" da WXN, para a Lily ter o que mostrar: serviços contratados, indicadores
 * mensais e faturas. Os serviços seguem as linhas de serviço do site da WXN (SaaS, integração com ERP/Protheus, nuvem,
 * suporte), mas nomes, planos, valores e números são inventados.
 *
 * <p>Tudo sai de um sorteio com semente fixa (empresa + indicador + mês): a mesma empresa vê sempre os mesmos números,
 * e os meses avançam com o relógio. A empresa da demonstração tem todos os serviços; as outras, uma parte deles.
 */
@Component
@Profile("mock")
public class MockPortalDoCliente {

	static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
	static final int MESES_MAXIMOS = 24;

	public static final String VENDAS = "VENDAS";
	public static final String DISPONIBILIDADE = "DISPONIBILIDADE";
	public static final String SINCRONIZACOES = "SINCRONIZACOES";
	public static final String NOTAS_FISCAIS = "NOTAS_FISCAIS";
	public static final String CHAMADOS = "CHAMADOS";
	public static final String USUARIOS = "USUARIOS";

	private record Modelo(String codigo, String nome, String categoria, String descricao, String plano, BigDecimal mensalidade,
			LocalDate desde) {
	}

	private static final List<Modelo> CATALOGO = List.of(
			new Modelo("PORTAL_SAAS", "Portal SaaS WXN", "Sistema SaaS",
					"Plataforma web e mobile que centraliza os processos da empresa, com acesso de vários usuários e atualizações automáticas.",
					"Profissional, até 60 usuários", new BigDecimal("2890.00"), LocalDate.of(2024, 3, 1)),
			new Modelo("INTEGRACAO_ERP", "Integração com o ERP Protheus", "Integração com ERPs",
					"Sincroniza pedidos, clientes, estoque e financeiro entre o Protheus e o portal, sem digitar nada duas vezes.",
					"Sincronização a cada 15 minutos", new BigDecimal("1950.00"), LocalDate.of(2024, 5, 1)),
			new Modelo("NUVEM", "Infraestrutura em nuvem WXN", "Infraestrutura em nuvem",
					"Hospedagem gerenciada com alta disponibilidade, monitoramento e backup diário.",
					"Disponibilidade de 99,5% em contrato", new BigDecimal("1280.00"), LocalDate.of(2024, 3, 1)),
			new Modelo("SUPORTE", "Suporte especializado", "Suporte",
					"Atendimento técnico para incidentes, dúvidas e correções nos sistemas entregues pela WXN.",
					"Horário comercial, primeira resposta em até 4 horas úteis", new BigDecimal("1600.00"), LocalDate.of(2024, 3, 1)),
			new Modelo("NOTAS_FISCAIS", "Emissão integrada de notas fiscais", "Integração com ERPs",
					"Emissão de NF-e e NFS-e a partir do ERP, com acompanhamento de rejeições e reenvio.",
					"Até 3.000 notas por mês", new BigDecimal("690.00"), LocalDate.of(2025, 1, 1)),
			new Modelo("BI", "Painéis de BI", "Módulos customizáveis",
					"Indicadores de vendas e da operação montados a partir dos dados do ERP.",
					"Painéis de vendas e operação", new BigDecimal("890.00"), LocalDate.of(2025, 6, 1)));

	/** Serviços que toda empresa de exemplo tem; os outros dependem do sorteio. */
	private static final List<String> BASICOS = List.of("PORTAL_SAAS", "NUVEM", "SUPORTE");

	/** De qual serviço sai cada indicador. */
	private static final Map<String, String> SERVICO_DO_INDICADOR = Map.of(
			VENDAS, "BI",
			DISPONIBILIDADE, "NUVEM",
			SINCRONIZACOES, "INTEGRACAO_ERP",
			NOTAS_FISCAIS, "NOTAS_FISCAIS",
			CHAMADOS, "SUPORTE",
			USUARIOS, "PORTAL_SAAS");

	/** Peso de cada mês do ano nas vendas e nas notas (fim de ano vende mais, janeiro menos). */
	private static final double[] SAZONALIDADE = { 0.86, 0.9, 1.0, 0.97, 1.02, 0.98, 1.0, 1.03, 1.01, 1.05, 1.12, 1.22 };

	private static final BigDecimal VALOR_DA_HORA_AVULSA = new BigDecimal("180.00");

	private final Clock relogio;

	public MockPortalDoCliente() {
		this(Clock.system(FUSO));
	}

	MockPortalDoCliente(Clock relogio) {
		this.relogio = relogio;
	}

	public List<ServicoContratado> servicos(UUID empresaId) {
		return contratados(empresaId).stream()
				.map(m -> new ServicoContratado(m.codigo(), m.nome(), m.categoria(), m.descricao(), m.plano(), m.desde()))
				.toList();
	}

	public boolean indicadorExiste(String codigo) {
		return SERVICO_DO_INDICADOR.containsKey(codigo);
	}

	/** Vazio quando a empresa não contratou o serviço de onde o indicador sai. */
	public Optional<Indicador> indicador(UUID empresaId, String codigo, int meses) {
		String servico = SERVICO_DO_INDICADOR.get(codigo);
		if (servico == null) {
			throw new IllegalArgumentException("Indicador inexistente: " + codigo);
		}
		if (contratados(empresaId).stream().noneMatch(m -> m.codigo().equals(servico))) {
			return Optional.empty();
		}
		List<YearMonth> periodo = periodo(meses);
		double escala = escala(empresaId);
		return Optional.of(switch (codigo) {
			case VENDAS -> new Indicador(codigo, "Vendas faturadas no ERP", "MOEDA", null,
					List.of(new Indicador.Serie("Vendas", serie(periodo, mes -> vendas(empresaId, escala, mes)))));
			case DISPONIBILIDADE -> new Indicador(codigo, "Disponibilidade do sistema", "PERCENTUAL", 99.5,
					List.of(new Indicador.Serie("Disponibilidade", serie(periodo, mes -> disponibilidade(empresaId, mes)))));
			case SINCRONIZACOES -> sincronizacoes(empresaId, escala, periodo);
			case NOTAS_FISCAIS -> notasFiscais(empresaId, escala, periodo);
			case CHAMADOS -> chamados(empresaId, periodo);
			case USUARIOS -> new Indicador(codigo, "Usuários ativos no portal", "QUANTIDADE", null,
					List.of(new Indicador.Serie("Usuários ativos", serie(periodo, mes -> usuarios(empresaId, escala, mes)))));
			default -> throw new IllegalArgumentException("Indicador inexistente: " + codigo);
		});
	}

	/** Uma fatura por mês, da mais recente para a mais antiga. A do mês atual vence no mês que vem e fica em aberto. */
	public List<Fatura> faturas(UUID empresaId, int meses) {
		List<Modelo> servicos = contratados(empresaId);
		LocalDate hoje = LocalDate.now(relogio);
		String sufixo = String.format("%04d", 1000 + Math.floorMod(empresaId.hashCode(), 9000));
		List<Fatura> faturas = new ArrayList<>();
		List<YearMonth> periodo = periodo(meses);
		for (int i = periodo.size() - 1; i >= 0; i--) {
			YearMonth competencia = periodo.get(i);
			BigDecimal valor = servicos.stream()
					.filter(m -> !YearMonth.from(m.desde()).isAfter(competencia))
					.map(Modelo::mensalidade)
					.reduce(BigDecimal.ZERO, BigDecimal::add);
			SplittableRandom sorteio = sorteio(empresaId, "FATURA", competencia);
			if (sorteio.nextDouble() < 0.35) {
				valor = valor.add(VALOR_DA_HORA_AVULSA.multiply(BigDecimal.valueOf(4 + sorteio.nextInt(9))));
			}
			if (valor.signum() == 0) {
				continue;
			}
			LocalDate vencimento = competencia.plusMonths(1).atDay(10);
			Fatura.Status status = vencimento.isBefore(hoje) ? Fatura.Status.PAGA : Fatura.Status.EM_ABERTO;
			faturas.add(new Fatura("FAT-" + competencia.getYear() + String.format("%02d", competencia.getMonthValue()) + "-" + sufixo,
					competencia.toString(), vencimento, valor.setScale(2, RoundingMode.HALF_UP), status));
		}
		return faturas;
	}

	private List<Modelo> contratados(UUID empresaId) {
		if (MockWxnDados.EMPRESA_DEMO.equals(empresaId)) {
			return CATALOGO;
		}
		return CATALOGO.stream()
				.filter(m -> BASICOS.contains(m.codigo()) || Math.floorMod((empresaId + m.codigo()).hashCode(), 2) == 0)
				.toList();
	}

	private List<YearMonth> periodo(int meses) {
		int quantidade = Math.max(1, Math.min(MESES_MAXIMOS, meses));
		YearMonth atual = YearMonth.now(relogio);
		List<YearMonth> periodo = new ArrayList<>(quantidade);
		for (int i = quantidade - 1; i >= 0; i--) {
			periodo.add(atual.minusMonths(i));
		}
		return periodo;
	}

	private interface Valor {
		double de(YearMonth mes);
	}

	private static List<Indicador.Ponto> serie(List<YearMonth> periodo, Valor valor) {
		return periodo.stream().map(mes -> new Indicador.Ponto(mes.toString(), valor.de(mes))).toList();
	}

	private double vendas(UUID empresaId, double escala, YearMonth mes) {
		SplittableRandom sorteio = sorteio(empresaId, VENDAS, mes);
		double tendencia = Math.pow(1.012, mesesDesde2024(mes));
		double valor = 210_000 * escala * tendencia * SAZONALIDADE[mes.getMonthValue() - 1] * (0.94 + sorteio.nextDouble() * 0.12);
		return Math.round(valor);
	}

	private double disponibilidade(UUID empresaId, YearMonth mes) {
		SplittableRandom sorteio = sorteio(empresaId, DISPONIBILIDADE, mes);
		// Quase sempre acima da meta; de vez em quando um mês com incidente fica abaixo.
		double queda = sorteio.nextDouble() < 0.18 ? 0.25 + sorteio.nextDouble() * 0.5 : sorteio.nextDouble() * 0.22;
		return arredondar(Math.max(98.9, 99.99 - queda), 2);
	}

	private Indicador sincronizacoes(UUID empresaId, double escala, List<YearMonth> periodo) {
		List<Indicador.Ponto> sucesso = new ArrayList<>();
		List<Indicador.Ponto> falha = new ArrayList<>();
		for (YearMonth mes : periodo) {
			SplittableRandom sorteio = sorteio(empresaId, SINCRONIZACOES, mes);
			double total = 28_000 * escala * Math.pow(1.008, mesesDesde2024(mes)) * (0.93 + sorteio.nextDouble() * 0.14);
			double falhas = Math.round(total * (0.002 + sorteio.nextDouble() * 0.012));
			sucesso.add(new Indicador.Ponto(mes.toString(), Math.round(total) - falhas));
			falha.add(new Indicador.Ponto(mes.toString(), falhas));
		}
		return new Indicador(SINCRONIZACOES, "Sincronizações com o ERP", "QUANTIDADE", null,
				List.of(new Indicador.Serie("Com sucesso", sucesso), new Indicador.Serie("Com falha", falha)));
	}

	private Indicador notasFiscais(UUID empresaId, double escala, List<YearMonth> periodo) {
		List<Indicador.Ponto> autorizadas = new ArrayList<>();
		List<Indicador.Ponto> rejeitadas = new ArrayList<>();
		for (YearMonth mes : periodo) {
			SplittableRandom sorteio = sorteio(empresaId, NOTAS_FISCAIS, mes);
			double emitidas = 1_600 * escala * SAZONALIDADE[mes.getMonthValue() - 1] * (0.92 + sorteio.nextDouble() * 0.16);
			double recusadas = Math.round(emitidas * (0.004 + sorteio.nextDouble() * 0.02));
			autorizadas.add(new Indicador.Ponto(mes.toString(), Math.round(emitidas) - recusadas));
			rejeitadas.add(new Indicador.Ponto(mes.toString(), recusadas));
		}
		return new Indicador(NOTAS_FISCAIS, "Notas fiscais emitidas", "QUANTIDADE", null,
				List.of(new Indicador.Serie("Autorizadas", autorizadas), new Indicador.Serie("Rejeitadas", rejeitadas)));
	}

	private Indicador chamados(UUID empresaId, List<YearMonth> periodo) {
		List<Indicador.Ponto> abertos = new ArrayList<>();
		List<Indicador.Ponto> resolvidos = new ArrayList<>();
		for (YearMonth mes : periodo) {
			SplittableRandom sorteio = sorteio(empresaId, CHAMADOS, mes);
			int quantidade = 9 + sorteio.nextInt(15);
			abertos.add(new Indicador.Ponto(mes.toString(), quantidade));
			resolvidos.add(new Indicador.Ponto(mes.toString(), Math.max(0, quantidade - 2 + sorteio.nextInt(4))));
		}
		return new Indicador(CHAMADOS, "Chamados de suporte", "QUANTIDADE", null,
				List.of(new Indicador.Serie("Abertos", abertos), new Indicador.Serie("Resolvidos", resolvidos)));
	}

	private double usuarios(UUID empresaId, double escala, YearMonth mes) {
		SplittableRandom sorteio = sorteio(empresaId, USUARIOS, mes);
		return Math.round(Math.min(60, 30 * escala + 0.7 * mesesDesde2024(mes) + sorteio.nextInt(5) - 2));
	}

	/** Entre 0,75 e 1,25: deixa cada empresa com um porte diferente. */
	private static double escala(UUID empresaId) {
		return MockWxnDados.EMPRESA_DEMO.equals(empresaId) ? 1.0 : 0.75 + Math.floorMod(empresaId.hashCode(), 51) / 100.0;
	}

	private static int mesesDesde2024(YearMonth mes) {
		return (mes.getYear() - 2024) * 12 + mes.getMonthValue() - 1;
	}

	private static SplittableRandom sorteio(UUID empresaId, String assunto, YearMonth mes) {
		long semente = empresaId.getMostSignificantBits() * 31 + empresaId.getLeastSignificantBits();
		semente = semente * 31 + assunto.hashCode();
		semente = semente * 31 + mes.getYear() * 12L + mes.getMonthValue();
		return new SplittableRandom(semente);
	}

	private static double arredondar(double valor, int casas) {
		return BigDecimal.valueOf(valor).setScale(casas, RoundingMode.HALF_UP).doubleValue();
	}
}
