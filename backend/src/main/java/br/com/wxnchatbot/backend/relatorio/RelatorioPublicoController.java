package br.com.wxnchatbot.backend.relatorio;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * O link público dos relatórios da Lily, sem login: o painel na web (JSON), a imagem do gráfico e a planilha. É por
 * aqui que o Telegram, o WhatsApp e o navegador do cliente buscam os anexos. Link inexistente ou vencido dá 404.
 */
@RestController
@RequestMapping("/api/publico/relatorios")
public class RelatorioPublicoController {

	private static final CacheControl GUARDAR_UM_DIA = CacheControl.maxAge(Duration.ofDays(1)).cachePublic();

	private final RelatorioServico relatorios;

	public RelatorioPublicoController(RelatorioServico relatorios) {
		this.relatorios = relatorios;
	}

	/**
	 * O que o painel web mostra. {@code tipoDeGrafico} é o desenho que vale para estes dados (o escolhido ou o automático) e
	 * {@code tiposPossiveis}, os que o painel pode oferecer para trocar (vazios num relatório sem gráfico).
	 * {@code emSequencia} diz se os pontos seguem a ordem do tempo (meses, semanas): aí o mais recente vem destacado.
	 */
	public record RelatorioPublico(String titulo, String assunto, ConteudoDoRelatorio conteudo, String grafico,
			String planilha, Instant criadoEm, Instant expiraEm, TipoDeGrafico tipoDeGrafico,
			List<TipoDeGrafico> tiposPossiveis, boolean emSequencia) {
	}

	@GetMapping("/{token}")
	public ResponseEntity<?> ver(@PathVariable String token) {
		Optional<Relatorio> achado = relatorios.buscar(token);
		if (achado.isEmpty()) {
			return naoEncontrado();
		}
		Relatorio relatorio = achado.get();
		ConteudoDoRelatorio conteudo = relatorios.conteudo(relatorio);
		String grafico = conteudo.temGrafico() && relatorios.graficoDisponivel() ? RelatorioServico.caminhoDoGrafico(token) : null;
		TipoDeGrafico tipo = conteudo.temGrafico() ? conteudo.tipoDoGrafico() : null;
		List<TipoDeGrafico> possiveis = conteudo.temGrafico() ? TipoDeGrafico.alternativas(conteudo) : List.of();
		return ResponseEntity.ok()
				.cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic())
				.body(new RelatorioPublico(relatorio.getTitulo(), relatorio.getAssunto(), conteudo, grafico,
						RelatorioServico.caminhoDaPlanilha(relatorio), relatorio.getCriadoEm(), relatorio.getExpiraEm(), tipo,
						possiveis, conteudo.emSequencia()));
	}

	/**
	 * A imagem do gráfico. Com {@code ?tipo=PIZZA}, no desenho que o cliente escolheu no painel (para baixar igual ao que
	 * está vendo); um tipo desconhecido ou que não serve a estes dados fica com o desenho do relatório.
	 */
	@GetMapping("/{token}/grafico.png")
	public ResponseEntity<?> grafico(@PathVariable String token, @RequestParam(required = false) String tipo) {
		TipoDeGrafico escolhido = TipoDeGrafico.ler(tipo).orElse(null);
		Optional<byte[]> png = relatorios.buscar(token).flatMap(relatorio -> relatorios.grafico(relatorio, escolhido));
		if (png.isEmpty()) {
			return naoEncontrado();
		}
		return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).cacheControl(GUARDAR_UM_DIA).body(png.get());
	}

	/** O nome do arquivo no fim do caminho é só para o cliente receber a planilha com um nome que faça sentido. */
	@GetMapping("/{token}/planilha/{arquivo}")
	public ResponseEntity<?> planilha(@PathVariable String token, @PathVariable String arquivo) {
		Optional<Relatorio> achado = relatorios.buscar(token);
		if (achado.isEmpty()) {
			return naoEncontrado();
		}
		Relatorio relatorio = achado.get();
		return ResponseEntity.ok()
				.contentType(MediaType.parseMediaType(PlanilhaXlsx.TIPO))
				.cacheControl(GUARDAR_UM_DIA)
				.header(HttpHeaders.CONTENT_DISPOSITION,
						ContentDisposition.attachment().filename(RelatorioServico.nomeDaPlanilha(relatorio)).build().toString())
				.body(relatorios.planilha(relatorio));
	}

	private static ResponseEntity<ProblemDetail> naoEncontrado() {
		return ResponseEntity.status(HttpStatus.NOT_FOUND)
				.body(ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Este link não existe ou já venceu."));
	}
}
