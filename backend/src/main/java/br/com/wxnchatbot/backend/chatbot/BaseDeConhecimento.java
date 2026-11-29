package br.com.wxnchatbot.backend.chatbot;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.stereotype.Component;

/**
 * O que a Lily sabe da WXN e de como resolver os problemas mais comuns (os arquivos de {@code conhecimento/}), com a
 * busca que escolhe os trechos certos para cada pergunta (o "R" do RAG).
 *
 * <p>Cada arquivo é dividido nas seções "## ". O arquivo {@code base-wxn.md} é o essencial (quem é a WXN, o que a Lily
 * faz) e vai sempre no prompt; das outras seções vão só as mais parecidas com a pergunta, escolhidas pelo BM25 (o
 * ranking clássico dos buscadores: conta as palavras da pergunta em cada trecho, dando mais peso às palavras raras).
 * Uma base pequena (até {@value #LIMITE_INTEIRA} caracteres) vai inteira, sem busca.
 */
@Component
public class BaseDeConhecimento {

	static final int LIMITE_INTEIRA = 6000;
	static final int TRECHOS_NO_PROMPT = 5;
	/** Pontuação do BM25 a partir da qual um trecho responde de verdade à pergunta (calibrada com a base da WXN). */
	static final double PONTUACAO_RELEVANTE = 4.0;
	private static final String ESSENCIAL = "base-wxn.md";
	private static final double K1 = 1.2;
	private static final double B = 0.75;

	// Set.copyOf (e não Set.of) porque, sem acento, palavras diferentes viram a mesma ("nós" e "nos", "está" e "esta").
	private static final Set<String> PALAVRAS_VAZIAS = Set.copyOf(List.of("a", "o", "as", "os", "um", "uma", "uns", "umas", "de", "do",
			"da", "dos", "das", "em", "no", "na", "nos", "nas", "por", "pelo", "pela", "para", "pra", "com", "sem", "e", "ou",
			"que", "se", "eu", "voce", "voces", "ele", "ela", "nos", "eles", "elas", "meu", "minha", "meus", "minhas", "seu",
			"sua", "seus", "suas", "nosso", "nossa", "isso", "isto", "esse", "essa", "este", "esta", "aquele", "aquela", "ja",
			"nao", "sim", "mais", "muito", "muita", "como", "qual", "quais", "quando", "onde", "porque", "pois", "tem", "ter",
			"esta", "estao", "estou", "foi", "ser", "sao", "era", "fazer", "faco", "faz", "ao", "aos", "ate", "me", "te", "lhe",
			"oi", "ola", "bom", "boa", "dia", "tarde", "noite", "obrigado", "obrigada", "favor", "preciso", "quero", "queria",
			"consigo", "pode", "posso", "tudo", "algo", "alguma", "algum", "la", "aqui", "ai", "entao", "tambem", "so", "ainda"));

	/*
	 * O verbo contar ("me conta", "pode contar") vira o mesmo radical de "conta" (a do portal), e "me conta uma piada"
	 * achava o trecho da conta bloqueada. O infinitivo e o gerúndio são sempre o verbo; "conta" só é o verbo logo depois
	 * de me, te, lhe ou nos. "Minha conta" continua sendo a conta.
	 */
	private static final Set<String> SEMPRE_VERBO_CONTAR = Set.of("contar", "contando");
	private static final Set<String> PRONOMES_ANTES_DO_VERBO = Set.of("me", "te", "lhe", "nos");

	/** Um pedaço da base: uma seção de um arquivo. */
	public record Trecho(String fonte, String titulo, String texto) {
	}

	/** Um trecho achado pela busca e a pontuação dele (maior = mais parecido com a pergunta). */
	public record Achado(Trecho trecho, double pontuacao) {
	}

	private final String texto;
	private final String essencial;
	private final List<Trecho> trechos;
	private final List<Map<String, Integer>> frequencias;
	private final int[] tamanhos;
	private final Map<String, Integer> documentosComTermo = new HashMap<>();
	private final double tamanhoMedio;

	@Autowired
	public BaseDeConhecimento(@Value("${chatbot.base-de-conhecimento:classpath*:conhecimento/*.md}") String padrao,
			ResourcePatternResolver recursos) {
		this(ler(padrao, recursos));
	}

	/** Uma base com um texto só (usada nos testes e quando a base é pequena). */
	public BaseDeConhecimento(String texto) {
		this(List.of(new Arquivo(ESSENCIAL, texto == null ? "" : texto.strip())));
	}

	private record Arquivo(String nome, String conteudo) {
	}

	private BaseDeConhecimento(List<Arquivo> arquivos) {
		this.texto = arquivos.stream().map(Arquivo::conteudo).filter(c -> !c.isBlank()).collect(Collectors.joining("\n\n"));
		this.essencial = arquivos.stream().filter(a -> a.nome().equals(ESSENCIAL)).map(Arquivo::conteudo).findFirst().orElse("");
		this.trechos = arquivos.stream().flatMap(a -> dividir(a).stream()).toList();
		this.frequencias = new ArrayList<>();
		this.tamanhos = new int[trechos.size()];
		long soma = 0;
		for (int i = 0; i < trechos.size(); i++) {
			Trecho trecho = trechos.get(i);
			List<String> termos = new ArrayList<>(termos(trecho.titulo()));
			termos.addAll(termos(trecho.titulo()));
			termos.addAll(termos(trecho.texto()));
			Map<String, Integer> contagem = new HashMap<>();
			termos.forEach(t -> contagem.merge(t, 1, Integer::sum));
			frequencias.add(contagem);
			tamanhos[i] = termos.size();
			soma += termos.size();
			contagem.keySet().forEach(t -> documentosComTermo.merge(t, 1, Integer::sum));
		}
		this.tamanhoMedio = trechos.isEmpty() ? 1 : (double) soma / trechos.size();
	}

	/** A base inteira, como texto. */
	public String texto() {
		return texto;
	}

	public List<Trecho> trechos() {
		return trechos;
	}

	/**
	 * O que vai no prompt para responder a esta pergunta: a base inteira, se ela é pequena; senão o essencial mais os
	 * trechos mais parecidos com a pergunta.
	 */
	public String paraAPergunta(String pergunta) {
		if (texto.length() <= LIMITE_INTEIRA) {
			return texto;
		}
		StringBuilder escolhido = new StringBuilder(essencial);
		// O essencial já vai inteiro; dos outros arquivos, os trechos mais parecidos com a pergunta.
		buscar(pergunta, trechos.size()).stream()
				.filter(achado -> !achado.trecho().fonte().equals(ESSENCIAL))
				.limit(TRECHOS_NO_PROMPT)
				.forEach(achado -> escolhido.append("\n\n## ").append(achado.trecho().titulo()).append('\n')
						.append(achado.trecho().texto()));
		return escolhido.toString().strip();
	}

	/** O trecho que responde de verdade à pergunta, se algum passa da pontuação mínima. */
	public java.util.Optional<Trecho> melhorResposta(String pergunta) {
		List<Achado> achados = buscar(pergunta, 1);
		return achados.isEmpty() || achados.get(0).pontuacao() < PONTUACAO_RELEVANTE ? java.util.Optional.empty()
				: java.util.Optional.of(achados.get(0).trecho());
	}

	/** Os {@code quantidade} trechos mais parecidos com a pergunta (sem os que não têm nenhuma palavra em comum). */
	public List<Achado> buscar(String pergunta, int quantidade) {
		List<String> consulta = termos(pergunta).stream().distinct().toList();
		if (consulta.isEmpty() || trechos.isEmpty()) {
			return List.of();
		}
		List<Achado> achados = new ArrayList<>();
		for (int i = 0; i < trechos.size(); i++) {
			double pontuacao = 0;
			for (String termo : consulta) {
				int frequencia = frequencias.get(i).getOrDefault(termo, 0);
				if (frequencia == 0) {
					continue;
				}
				int comTermo = documentosComTermo.getOrDefault(termo, 0);
				double idf = Math.log(1 + (trechos.size() - comTermo + 0.5) / (comTermo + 0.5));
				pontuacao += idf * frequencia * (K1 + 1) / (frequencia + K1 * (1 - B + B * tamanhos[i] / tamanhoMedio));
			}
			if (pontuacao > 0) {
				achados.add(new Achado(trechos.get(i), pontuacao));
			}
		}
		return achados.stream().sorted(Comparator.comparingDouble(Achado::pontuacao).reversed()).limit(quantidade).toList();
	}

	/**
	 * As palavras que contam na busca: sem acento, sem palavras vazias e cortadas em 5 letras (um "radical" simples, que
	 * junta integração/integrar e acesso/acessar). O plural com "s" sai antes do corte.
	 */
	static List<String> termos(String texto) {
		if (texto == null || texto.isBlank()) {
			return List.of();
		}
		String simples = Normalizer.normalize(texto.toLowerCase(), Normalizer.Form.NFD).replaceAll("\\p{M}", "")
				.replaceAll("[^a-z0-9]+", " ").strip();
		if (simples.isEmpty()) {
			return List.of();
		}
		String[] palavras = simples.split(" ");
		List<String> termos = new ArrayList<>(palavras.length);
		for (int i = 0; i < palavras.length; i++) {
			String palavra = palavras[i];
			if (palavra.length() > 1 && !PALAVRAS_VAZIAS.contains(palavra) && !verboContar(palavra, i > 0 ? palavras[i - 1] : "")) {
				termos.add(radical(palavra));
			}
		}
		return List.copyOf(termos);
	}

	private static boolean verboContar(String palavra, String anterior) {
		return SEMPRE_VERBO_CONTAR.contains(palavra) || palavra.equals("conta") && PRONOMES_ANTES_DO_VERBO.contains(anterior);
	}

	private static String radical(String palavra) {
		String semPlural = palavra.length() > 4 && palavra.endsWith("s") ? palavra.substring(0, palavra.length() - 1) : palavra;
		return semPlural.length() > 5 ? semPlural.substring(0, 5) : semPlural;
	}

	/** Divide um arquivo nas seções "## ". O texto antes da primeira seção vira um trecho com o título do arquivo. */
	private static List<Trecho> dividir(Arquivo arquivo) {
		List<Trecho> partes = new ArrayList<>();
		String titulo = arquivo.nome().replaceAll("\\.md$", "");
		StringBuilder corpo = new StringBuilder();
		for (String linha : arquivo.conteudo().split("\\R")) {
			if (linha.startsWith("# ") && !linha.startsWith("## ")) {
				titulo = linha.substring(2).strip();
				continue;
			}
			if (linha.startsWith("## ")) {
				adicionar(partes, arquivo.nome(), titulo, corpo);
				titulo = linha.substring(3).strip();
				corpo.setLength(0);
				continue;
			}
			corpo.append(linha).append('\n');
		}
		adicionar(partes, arquivo.nome(), titulo, corpo);
		return partes;
	}

	private static void adicionar(List<Trecho> partes, String fonte, String titulo, StringBuilder corpo) {
		String texto = corpo.toString().strip();
		if (!texto.isEmpty()) {
			partes.add(new Trecho(fonte, titulo, texto));
		}
	}

	private static List<Arquivo> ler(String padrao, ResourcePatternResolver recursos) {
		try {
			Resource[] achados = recursos.getResources(padrao);
			return Arrays.stream(achados)
					.filter(Resource::exists)
					.sorted(Comparator.comparing(r -> r.getFilename() == null ? "" : r.getFilename()))
					.map(r -> {
						try {
							return new Arquivo(r.getFilename(),
									new String(r.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip());
						} catch (IOException e) {
							throw new UncheckedIOException("Não foi possível ler a base de conhecimento " + r, e);
						}
					})
					.toList();
		} catch (IOException e) {
			throw new UncheckedIOException("Não foi possível ler a base de conhecimento em " + padrao, e);
		}
	}
}
