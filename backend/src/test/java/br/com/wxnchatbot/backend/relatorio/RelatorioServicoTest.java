package br.com.wxnchatbot.backend.relatorio;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Ponto;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Serie;
import tools.jackson.databind.json.JsonMapper;

class RelatorioServicoTest {

	private static final Instant AGORA = Instant.parse("2026-11-28T15:00:00Z");
	private static final ConteudoDoRelatorio CONTEUDO = new ConteudoDoRelatorio("Vendas faturadas no ERP", "Junho a novembro de 2026",
			"MOEDA", null, List.of(), List.of(), null);

	private final RelatorioRepositorio repositorio = mock(RelatorioRepositorio.class);
	private RelatorioServico servico;

	@BeforeEach
	void preparar() {
		when(repositorio.save(any())).thenAnswer(chamada -> chamada.getArgument(0));
		servico = new RelatorioServico(repositorio, JsonMapper.builder().build(), new GraficoPng(), new PlanilhaXlsx(),
				Clock.fixed(AGORA, ZoneOffset.UTC), Duration.ofDays(30), "", "https://painel.example, http://localhost:5173");
	}

	private Relatorio publicar(Set<FormatoDaResposta> formatos) {
		return servico.publicar(UUID.randomUUID(), new RelatorioPreparado("VENDAS", CONTEUDO, formatos));
	}

	@Test
	void graficoNoDesenhoEscolhidoNoPainelSoQuandoEleServeAosDados() {
		ConteudoDoRelatorio regioes = new ConteudoDoRelatorio("Vendas por região", null, "MOEDA", null, List.of(new Serie("Vendas",
				List.of(new Ponto("c1", "Nordeste", 120_000), new Ponto("c2", "Sudeste", 150_000), new Ponto("c3", "Sul", 76_197)))),
				List.of(), null);
		Relatorio relatorio = servico.publicar(UUID.randomUUID(),
				new RelatorioPreparado("VENDAS", regioes, Set.of(FormatoDaResposta.GRAFICO)));

		byte[] automatico = servico.grafico(relatorio).orElseThrow();
		assertArrayEquals(automatico, servico.grafico(relatorio, null).orElseThrow());
		// Linha ligando regiões não serve: fica o desenho do relatório (ranking).
		assertArrayEquals(automatico, servico.grafico(relatorio, TipoDeGrafico.LINHA).orElseThrow());
		assertFalse(Arrays.equals(automatico, servico.grafico(relatorio, TipoDeGrafico.PIZZA).orElseThrow()));
	}

	@Test
	void publicarGeraUmTokenAleatorioQueVenceEm30Dias() {
		Relatorio um = publicar(Set.of(FormatoDaResposta.PAINEL));
		Relatorio outro = publicar(Set.of(FormatoDaResposta.PAINEL));

		assertTrue(RelatorioServico.TOKEN_VALIDO.matcher(um.getToken()).matches());
		assertNotEquals(um.getToken(), outro.getToken());
		assertEquals(AGORA.plus(Duration.ofDays(30)), um.getExpiraEm());
		assertEquals(CONTEUDO, servico.conteudo(um));
	}

	@Test
	void buscarSoAchaTokenValidoENaoVencido() {
		Relatorio valido = publicar(Set.of(FormatoDaResposta.PAINEL));
		when(repositorio.findByToken(valido.getToken())).thenReturn(Optional.of(valido));

		assertEquals(Optional.of(valido), servico.buscar(valido.getToken()));
		assertEquals(Optional.empty(), servico.buscar("curto"));
		assertEquals(Optional.empty(), servico.buscar("../../etc/passwd-com-tamanho-suficiente"));
		assertEquals(Optional.empty(), servico.buscar(null));

		RelatorioServico depois = new RelatorioServico(repositorio, JsonMapper.builder().build(), new GraficoPng(),
				new PlanilhaXlsx(), Clock.fixed(AGORA.plus(Duration.ofDays(31)), ZoneOffset.UTC), Duration.ofDays(30), "", "");
		assertEquals(Optional.empty(), depois.buscar(valido.getToken()));
	}

	@Test
	void anexosNaOrdemGraficoPlanilhaPainelComOsCaminhos() {
		Relatorio relatorio = publicar(Set.of(FormatoDaResposta.PAINEL, FormatoDaResposta.PLANILHA, FormatoDaResposta.GRAFICO));
		String token = relatorio.getToken();

		List<AnexoResumo> anexos = RelatorioServico.anexosDe(relatorio);

		assertEquals(List.of("GRAFICO", "PLANILHA", "PAINEL"), anexos.stream().map(AnexoResumo::tipo).toList());
		assertEquals("/api/publico/relatorios/" + token + "/grafico.png", anexos.get(0).caminho());
		assertEquals("/api/publico/relatorios/" + token + "/planilha/vendas-faturadas-no-erp.xlsx", anexos.get(1).caminho());
		assertEquals("#/r/" + token, anexos.get(2).caminho());
		assertTrue(anexos.stream().allMatch(a -> a.token().equals(token) && a.titulo().equals("Vendas faturadas no ERP")));
	}

	@Test
	void linkDoPainelUsaAPrimeiraOrigemDoCorsQuandoNaoHaConfiguracao() {
		assertEquals(Optional.of("https://painel.example/#/r/abc"), servico.urlDoPainel("abc"));

		RelatorioServico configurado = new RelatorioServico(repositorio, JsonMapper.builder().build(), new GraficoPng(),
				new PlanilhaXlsx(), Clock.systemUTC(), Duration.ofDays(30), "https://outro.example/", "https://painel.example");
		assertEquals(Optional.of("https://outro.example/#/r/abc"), configurado.urlDoPainel("abc"));

		RelatorioServico semNada = new RelatorioServico(repositorio, JsonMapper.builder().build(), new GraficoPng(),
				new PlanilhaXlsx(), Clock.systemUTC(), Duration.ofDays(30), "", "");
		assertEquals(Optional.empty(), semNada.urlDoPainel("abc"));
	}

	@Test
	void nomeDoArquivoSemAcentoNemEspaco() {
		assertEquals("notas-fiscais-emitidas", RelatorioServico.slug("Notas fiscais emitidas"));
		assertEquals("faturas-da-wxn", RelatorioServico.slug("Faturas da WXN!"));
		assertEquals("relatorio", RelatorioServico.slug("***"));
	}
}
