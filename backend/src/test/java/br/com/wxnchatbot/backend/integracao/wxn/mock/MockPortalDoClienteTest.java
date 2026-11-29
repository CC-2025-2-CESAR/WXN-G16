package br.com.wxnchatbot.backend.integracao.wxn.mock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import br.com.wxnchatbot.backend.integracao.wxn.Fatura;
import br.com.wxnchatbot.backend.integracao.wxn.Indicador;
import br.com.wxnchatbot.backend.integracao.wxn.ServicoContratado;

class MockPortalDoClienteTest {

	/** 28/11/2026, meio-dia em São Paulo. */
	private static final Clock RELOGIO = Clock.fixed(Instant.parse("2026-11-28T15:00:00Z"), MockPortalDoCliente.FUSO);
	private final MockPortalDoCliente portal = new MockPortalDoCliente(RELOGIO);

	@Test
	void empresaDaDemonstracaoTemTodosOsServicos() {
		List<ServicoContratado> servicos = portal.servicos(MockWxnDados.EMPRESA_DEMO);

		assertEquals(6, servicos.size());
		assertTrue(servicos.stream().anyMatch(s -> s.nome().equals("Integração com o ERP Protheus")));
		assertTrue(servicos.stream().allMatch(s -> s.desde() != null && !s.plano().isBlank()));
	}

	@Test
	void outraEmpresaTemSempreOsServicosBasicos() {
		List<String> codigos = portal.servicos(UUID.randomUUID()).stream().map(ServicoContratado::codigo).toList();

		assertTrue(codigos.containsAll(List.of("PORTAL_SAAS", "NUVEM", "SUPORTE")));
	}

	@Test
	void indicadorVemComOsMesesPedidosAteOMesAtualEmOrdem() {
		Indicador vendas = portal.indicador(MockWxnDados.EMPRESA_DEMO, MockPortalDoCliente.VENDAS, 6).orElseThrow();

		List<Indicador.Ponto> pontos = vendas.series().get(0).pontos();
		assertEquals(List.of("2026-06", "2026-07", "2026-08", "2026-09", "2026-10", "2026-11"),
				pontos.stream().map(Indicador.Ponto::mes).toList());
		assertEquals("MOEDA", vendas.unidade());
		assertTrue(pontos.stream().allMatch(p -> p.valor() > 100_000));
	}

	@Test
	void mesmaEmpresaVeSempreOsMesmosNumeros() {
		Indicador primeira = portal.indicador(MockWxnDados.EMPRESA_DEMO, MockPortalDoCliente.NOTAS_FISCAIS, 4).orElseThrow();
		Indicador segunda = new MockPortalDoCliente(RELOGIO).indicador(MockWxnDados.EMPRESA_DEMO, MockPortalDoCliente.NOTAS_FISCAIS, 4)
				.orElseThrow();

		assertEquals(primeira, segunda);
	}

	@Test
	void disponibilidadeFicaEntre98e100ComMetaDoContrato() {
		Indicador disponibilidade = portal.indicador(MockWxnDados.EMPRESA_DEMO, MockPortalDoCliente.DISPONIBILIDADE, 12)
				.orElseThrow();

		assertEquals(99.5, disponibilidade.meta());
		assertTrue(disponibilidade.series().get(0).pontos().stream().allMatch(p -> p.valor() >= 98.9 && p.valor() <= 99.99));
	}

	@Test
	void indicadoresComDuasSeriesTrazemAsDuas() {
		Indicador sincronizacoes = portal.indicador(MockWxnDados.EMPRESA_DEMO, MockPortalDoCliente.SINCRONIZACOES, 3).orElseThrow();

		assertEquals(List.of("Com sucesso", "Com falha"), sincronizacoes.series().stream().map(Indicador.Serie::nome).toList());
		for (int i = 0; i < 3; i++) {
			assertTrue(sincronizacoes.series().get(0).pontos().get(i).valor() > sincronizacoes.series().get(1).pontos().get(i).valor());
		}
	}

	@Test
	void mesesForaDoLimiteSaoAjustados() {
		assertEquals(1, portal.indicador(MockWxnDados.EMPRESA_DEMO, MockPortalDoCliente.USUARIOS, 0).orElseThrow()
				.series().get(0).pontos().size());
		assertEquals(MockPortalDoCliente.MESES_MAXIMOS, portal.indicador(MockWxnDados.EMPRESA_DEMO, MockPortalDoCliente.USUARIOS, 99)
				.orElseThrow().series().get(0).pontos().size());
	}

	@Test
	void indicadorDeServicoNaoContratadoVemVazio() {
		UUID semBi = encontrarEmpresaSemOServico("BI");

		assertTrue(portal.indicador(semBi, MockPortalDoCliente.VENDAS, 6).isEmpty());
	}

	@Test
	void indicadorInexistenteEhErroDeQuemChama() {
		assertFalse(portal.indicadorExiste("PIZZAS"));
		assertThrows(IllegalArgumentException.class, () -> portal.indicador(MockWxnDados.EMPRESA_DEMO, "PIZZAS", 6));
	}

	@Test
	void faturaDoMesAtualVenceNoMesQueVemEFicaEmAbertoEAsAnterioresEstaoPagas() {
		List<Fatura> faturas = portal.faturas(MockWxnDados.EMPRESA_DEMO, 3);

		assertEquals(3, faturas.size());
		Fatura atual = faturas.get(0);
		assertEquals("2026-11", atual.competencia());
		assertEquals(LocalDate.of(2026, 12, 10), atual.vencimento());
		assertEquals(Fatura.Status.EM_ABERTO, atual.status());
		assertTrue(atual.numero().startsWith("FAT-202611-"));
		assertEquals(Fatura.Status.PAGA, faturas.get(1).status());
		assertEquals(Fatura.Status.PAGA, faturas.get(2).status());
		assertTrue(faturas.stream().allMatch(f -> f.valor().compareTo(new BigDecimal("8000")) > 0));
	}

	private UUID encontrarEmpresaSemOServico(String codigo) {
		for (int i = 0; i < 200; i++) {
			UUID empresa = UUID.nameUUIDFromBytes(("empresa-" + i).getBytes());
			if (portal.servicos(empresa).stream().noneMatch(s -> s.codigo().equals(codigo))) {
				return empresa;
			}
		}
		throw new AssertionError("nenhuma empresa sem " + codigo + " entre 200");
	}
}
