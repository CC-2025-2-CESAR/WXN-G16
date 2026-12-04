package br.com.wxnchatbot.backend.relatorio;

import java.security.SecureRandom;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.json.JsonMapper;

/**
 * Guarda os relatórios que a Lily manda e os entrega pelo link público: o painel na web lê o JSON, e o gráfico e a
 * planilha são montados na hora a partir dele.
 *
 * <p>O link é um token aleatório de 192 bits que vence em {@code relatorios.validade} (30 dias por padrão). Quem tem o
 * link vê os dados, como num link compartilhado; por isso só vão neles dados da empresa da própria conversa.
 */
@Service
public class RelatorioServico {

	static final Pattern TOKEN_VALIDO = Pattern.compile("^[A-Za-z0-9_-]{20,64}$");
	private static final String CAMINHO = "/api/publico/relatorios/";

	private final RelatorioRepositorio repositorio;
	private final JsonMapper json;
	private final GraficoPng grafico;
	private final PlanilhaXlsx planilha;
	private final Clock relogio;
	private final Duration validade;
	private final String urlDoPainel;
	private final SecureRandom aleatorio = new SecureRandom();

	@Autowired
	public RelatorioServico(RelatorioRepositorio repositorio, JsonMapper json, GraficoPng grafico, PlanilhaXlsx planilha,
			@Value("${relatorios.validade:30d}") Duration validade,
			@Value("${relatorios.url-do-painel:}") String urlDoPainel,
			@Value("${app.cors.allowed-origins:}") String origensDoPainel) {
		this(repositorio, json, grafico, planilha, Clock.systemUTC(), validade, urlDoPainel, origensDoPainel);
	}

	RelatorioServico(RelatorioRepositorio repositorio, JsonMapper json, GraficoPng grafico, PlanilhaXlsx planilha, Clock relogio,
			Duration validade, String urlDoPainel, String origensDoPainel) {
		this.repositorio = repositorio;
		this.json = json;
		this.grafico = grafico;
		this.planilha = planilha;
		this.relogio = relogio;
		this.validade = validade;
		this.urlDoPainel = enderecoDoPainel(urlDoPainel, origensDoPainel);
	}

	/**
	 * O endereço do painel web, para o link "abrir painel completo". Sem configuração própria, usa a primeira origem do
	 * CORS: é o endereço do frontend em produção (Static Web App) e em desenvolvimento (localhost:5173).
	 */
	private static String enderecoDoPainel(String configurado, String origens) {
		String escolhido = configurado == null || configurado.isBlank()
				? (origens == null ? "" : origens.split(",")[0])
				: configurado;
		escolhido = escolhido.strip();
		while (escolhido.endsWith("/")) {
			escolhido = escolhido.substring(0, escolhido.length() - 1);
		}
		return escolhido;
	}

	/** Gera o token e guarda o relatório. Fica na mesma transação da mensagem da Lily que o leva. */
	@Transactional
	public Relatorio publicar(UUID conversaId, RelatorioPreparado preparado) {
		return publicar(conversaId, preparado, validade);
	}

	/** Com outra validade para o link: as conversas de demonstração usam links que duram mais. */
	@Transactional
	public Relatorio publicar(UUID conversaId, RelatorioPreparado preparado, Duration validadeDoLink) {
		ConteudoDoRelatorio conteudo = preparado.conteudo();
		Instant agora = relogio.instant();
		Relatorio relatorio = new Relatorio(novoToken(), conversaId, preparado.assunto(), conteudo.titulo(),
				json.writeValueAsString(conteudo), preparado.formatos(), agora, agora.plus(validadeDoLink));
		return repositorio.save(relatorio);
	}

	/** O relatório do link, se ele existe e ainda não venceu. */
	@Transactional(readOnly = true)
	public Optional<Relatorio> buscar(String token) {
		if (token == null || !TOKEN_VALIDO.matcher(token).matches()) {
			return Optional.empty();
		}
		return repositorio.findByToken(token).filter(r -> !r.vencido(relogio.instant()));
	}

	public ConteudoDoRelatorio conteudo(Relatorio relatorio) {
		return json.readValue(relatorio.getConteudo(), ConteudoDoRelatorio.class);
	}

	public Optional<byte[]> grafico(Relatorio relatorio) {
		return grafico.desenhar(conteudo(relatorio));
	}

	/** O gráfico em outro desenho (o painel da web troca); um tipo null ou que não serve a estes dados fica com o do relatório. */
	public Optional<byte[]> grafico(Relatorio relatorio, TipoDeGrafico tipo) {
		ConteudoDoRelatorio conteudo = conteudo(relatorio);
		if (tipo != null && conteudo.temGrafico() && TipoDeGrafico.possiveis(conteudo).contains(tipo)) {
			conteudo = conteudo.comTipo(tipo);
		}
		return grafico.desenhar(conteudo);
	}

	public byte[] planilha(Relatorio relatorio) {
		return planilha.gerar(conteudo(relatorio));
	}

	/** O servidor consegue desenhar o gráfico? Sem isso a Lily nem promete a imagem. */
	public boolean graficoDisponivel() {
		return grafico.disponivel();
	}

	/** "vendas-faturadas-no-erp.xlsx": o nome com que a planilha chega ao cliente. */
	public static String nomeDaPlanilha(Relatorio relatorio) {
		return slug(relatorio.getTitulo()) + ".xlsx";
	}

	public static String caminhoDoGrafico(String token) {
		return CAMINHO + token + "/grafico.png";
	}

	public static String caminhoDaPlanilha(Relatorio relatorio) {
		return CAMINHO + relatorio.getToken() + "/planilha/" + nomeDaPlanilha(relatorio);
	}

	/** O link completo do painel na web; vazio se o endereço do painel não está configurado. */
	public Optional<String> urlDoPainel(String token) {
		return urlDoPainel.isEmpty() ? Optional.empty() : Optional.of(urlDoPainel + "/#/r/" + token);
	}

	/** Os anexos que a mensagem com este relatório mostra, na ordem gráfico, planilha, painel. */
	public static List<AnexoResumo> anexosDe(Relatorio relatorio) {
		List<AnexoResumo> anexos = new ArrayList<>();
		String token = relatorio.getToken();
		String titulo = relatorio.getTitulo();
		for (FormatoDaResposta formato : List.of(FormatoDaResposta.GRAFICO, FormatoDaResposta.PLANILHA, FormatoDaResposta.PAINEL)) {
			if (!relatorio.getFormatos().contains(formato)) {
				continue;
			}
			switch (formato) {
				case GRAFICO -> anexos.add(new AnexoResumo("GRAFICO", titulo, caminhoDoGrafico(token), token));
				case PLANILHA -> anexos.add(new AnexoResumo("PLANILHA", titulo, caminhoDaPlanilha(relatorio), token));
				case PAINEL -> anexos.add(new AnexoResumo("PAINEL", titulo, "#/r/" + token, token));
			}
		}
		return anexos;
	}

	private String novoToken() {
		byte[] bytes = new byte[24];
		aleatorio.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	static String slug(String texto) {
		String semAcento = Normalizer.normalize(texto == null ? "" : texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
		String slug = semAcento.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
		if (slug.length() > 60) {
			slug = slug.substring(0, 60).replaceAll("-$", "");
		}
		return slug.isEmpty() ? "relatorio" : slug;
	}
}
