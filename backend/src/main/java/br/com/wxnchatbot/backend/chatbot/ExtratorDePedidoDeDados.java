package br.com.wxnchatbot.backend.chatbot;

import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import br.com.wxnchatbot.backend.ferramenta.AssuntoDosDados;
import br.com.wxnchatbot.backend.ferramenta.PedidoDeDados;
import br.com.wxnchatbot.backend.relatorio.FormatoDaResposta;
import br.com.wxnchatbot.backend.relatorio.TipoDeGrafico;

/**
 * Reconhece por palavras um pedido de dados ("me manda a planilha das vendas do último trimestre"): o assunto, os
 * formatos e o período. Serve às regras (sem LLM ou com ela fora do ar) e completa o que a LLM não preencheu.
 *
 * <p>Só um assunto não basta: "minhas notas estão sendo rejeitadas" é um problema, não um pedido de relatório. Precisa
 * também de uma pista de que o cliente quer ver dados (painel, relatório, gráfico, quantos...). Faturas, boletos e
 * "meus serviços contratados" dispensam a pista: quem fala deles quase sempre quer vê-los.
 *
 * <p>O desenho do gráfico também sai das palavras ("em pizza", "gráfico de linha", "ranking"), mas "linha", "barras" e
 * "pizza" só contam ao lado de palavras de gráfico: "linha de produto", "código de barras" e "vendas de pizza" (o
 * cliente pode ser uma pizzaria) não são pedidos de desenho.
 */
@Component
public class ExtratorDePedidoDeDados {

	private static final List<String> PISTAS = List.of("dashboard", "dashboards", "painel", "paineis", "relatorio",
			"relatorios", "grafico", "graficos", "planilha", "planilhas", "excel", "xlsx", "csv", "indicador", "indicadores",
			"metrica", "metricas", "numeros", "dados", "quanto", "quantos", "quantas", "como estao", "como esta", "como foi",
			"como foram", "mostra", "mostre", "mostrar", "me manda", "manda", "mande", "envia", "envie", "enviar", "ver",
			"visualizar", "historico", "resumo", "evolucao", "comparativo", "compare", "comparar", "compara", "comparando",
			"lista", "listar");

	/** Quem fala do andamento de uma demanda ("o andamento da integração") quer a demanda, não o painel. */
	private static final List<String> FALA_DE_DEMANDA = List.of("andamento", "demanda", "demandas", "protocolo");

	private static final List<String> PEDE_PLANILHA = List.of("planilha", "planilhas", "excel", "xlsx", "csv", "exportar",
			"exporta", "baixar", "download", "arquivo");
	private static final List<String> PEDE_GRAFICO = List.of("grafico", "graficos", "imagem", "foto", "print", "visual");
	private static final List<String> PEDE_PAINEL = List.of("link", "painel", "paineis", "dashboard", "dashboards", "site",
			"pagina", "online");

	/** O texto do cliente é só o desenho ("pizza", "barras agora"), sem mais nada. */
	private static String soODesenho(String palavras) {
		return "|^ (?:e |agora |entao |mas |so |tipo )?(?:" + palavras + ")(?: agora| entao| pf| pfv| por favor)? $";
	}

	/** "Gráfico de pizza", "formato de linha", "um de barras". */
	private static final String NOME_DE = "(?<= (?:grafico|graficos|formato|tipo|modo|versao|visao|estilo|o|a|um|uma|outro|outra) de)";
	/** "Linha de produto", "em linha com a meta", "linha de crédito": a palavra linha sem ser o desenho. */
	private static final String LINHA_SEM_SER_GRAFICO = "(?! (?:com |de produt|do produt|dos produt|das produt|de produc|de credit"
			+ "|de montag|de frente|de chegad|telefonic|fixa |direta |reta ))";
	/**
	 * As palavras de cada desenho, na ordem em que são conferidas. "Linha" fica sem "por" antes ("vendas por linha" é por
	 * linha de produto), e "colunas" só com "gráfico de" ("a planilha em colunas" é outra coisa).
	 */
	private static final Map<TipoDeGrafico, Pattern> PEDE_DESENHO = new LinkedHashMap<>();
	static {
		PEDE_DESENHO.put(TipoDeGrafico.RANKING, Pattern.compile(
				" (?:ranking|rankings|rank|ranqueado|ranqueada|ranqueados|ranqueadas|ranquear|ranqueamento)(?= )"
						+ "| (?:barra|barras|coluna|colunas) horizonta(?:l|is)(?= )"
						+ "| do maior (?:para|pra|pro|ao) (?:o )?menor(?= )| em ordem decrescente(?= )"));
		String pizza = "pizza|pizzas|rosca|roscas|donut|donuts|torta|tortas";
		PEDE_DESENHO.put(TipoDeGrafico.PIZZA, Pattern.compile(
				"(?<= (?:em|pra|para|como|por|pela|pelo|tipo|num|numa|um|uma)) (?:" + pizza + ")(?= )"
						+ "|" + NOME_DE + " (?:" + pizza + "|setores)(?= )" + soODesenho(pizza)));
		PEDE_DESENHO.put(TipoDeGrafico.LINHA, Pattern.compile(
				"(?<= (?:em|pra|para|como|pela|tipo)) (?:linha|linhas)(?= )" + LINHA_SEM_SER_GRAFICO
						+ "|" + NOME_DE + " (?:linha|linhas)(?= )" + LINHA_SEM_SER_GRAFICO
						+ "| linha do tempo(?= )" + soODesenho("linha|linhas")));
		PEDE_DESENHO.put(TipoDeGrafico.BARRAS, Pattern.compile(
				"(?<= (?:em|pra|para|como|por|pela|pelas|tipo)) (?:barra|barras)(?= )(?! horizonta)"
						+ "|" + NOME_DE + " (?:barra|barras|coluna|colunas)(?= )(?! horizonta)"
						+ soODesenho("barra|barras|coluna|colunas")));
	}
	/** "Em vez de barras", "no lugar da pizza": o desenho citado é o que o cliente quer trocar, não o que quer ver. */
	private static final Pattern NO_LUGAR_DE = Pattern.compile(
			"(?:em vez|ao inves|no lugar) d[aeo]s?(?: (?:grafico|graficos|formato|tipo))?(?: (?:de|em|da|do))?$");

	private static final Pattern MESES_EM_NUMERO = Pattern.compile(" (\\d{1,2}) (meses|mes) ");
	private static final Map<String, Integer> NUMEROS = Map.ofEntries(Map.entry("dois", 2), Map.entry("tres", 3),
			Map.entry("quatro", 4), Map.entry("cinco", 5), Map.entry("seis", 6), Map.entry("sete", 7), Map.entry("oito", 8),
			Map.entry("nove", 9), Map.entry("dez", 10), Map.entry("onze", 11), Map.entry("doze", 12));

	/** Os nomes dos meses já sem acento ("março" vira "marco"), na ordem do ano. */
	private static final List<String> NOMES_DOS_MESES = List.of("janeiro", "fevereiro", "marco", "abril", "maio", "junho",
			"julho", "agosto", "setembro", "outubro", "novembro", "dezembro");
	private static final String UM_MES = "(" + String.join("|", NOMES_DOS_MESES) + ")";
	private static final Pattern MES_COM_ANO = Pattern.compile("(?<= )" + UM_MES + "(?: de| do)? (\\d{4})(?= )");
	private static final Pattern MES_SEM_ANO = Pattern.compile("(?<= )" + UM_MES + "(?= )");
	private static final List<String> MES_PASSADO = List.of("mes passado", "ultimo mes", "mes anterior");
	private static final List<String> MES_ATUAL = List.of("este mes", "esse mes", "deste mes", "desse mes", "mes atual",
			"neste mes", "nesse mes");
	private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

	private final Clock relogio;

	public ExtratorDePedidoDeDados() {
		this(Clock.system(FUSO));
	}

	ExtratorDePedidoDeDados(Clock relogio) {
		this.relogio = relogio;
	}

	/** O pedido de dados da mensagem, se ela claramente pede para ver dados da empresa. */
	public Optional<PedidoDeDados> extrair(String mensagem) {
		String texto = Texto.normalizar(mensagem);
		Optional<AssuntoDosDados> assunto = assuntoNormalizado(texto);
		if (assunto.isEmpty() || FALA_DE_DEMANDA.stream().anyMatch(p -> Texto.contemPalavra(texto, p))) {
			return Optional.empty();
		}
		Optional<TipoDeGrafico> desenho = tipoDeGrafico(texto);
		boolean pista = desenho.isPresent() || PISTAS.stream().anyMatch(p -> Texto.contemSemNegar(texto, p));
		boolean dispensaPista = assunto.get() == AssuntoDosDados.FATURAS || assunto.get() == AssuntoDosDados.SERVICOS;
		if (!pista && !dispensaPista) {
			return Optional.empty();
		}
		return Optional.of(new PedidoDeDados(assunto.get(), formatos(texto), meses(texto), mesesEspecificos(texto),
				desenho.orElse(null)));
	}

	/**
	 * O que der para tirar da mensagem sem exigir pista (o assunto pode ficar vazio): para a resposta à pergunta "qual
	 * dado você quer ver?" e para completar o que a LLM não preencheu.
	 */
	public PedidoDeDados lerSemPista(String mensagem) {
		String texto = Texto.normalizar(mensagem);
		return new PedidoDeDados(assuntoNormalizado(texto).orElse(null), formatos(texto), meses(texto),
				mesesEspecificos(texto), tipoDeGrafico(texto).orElse(null));
	}

	/**
	 * O desenho de gráfico que o cliente pediu ("em pizza", "gráfico de linha", "em barras", "ranking"), se pediu um.
	 * Com mais de um citado, vale o último ("troca a pizza por barras"), menos o que vem depois de "em vez de" e o
	 * negado ("não quero em pizza").
	 */
	public Optional<TipoDeGrafico> tipoDeGrafico(String mensagemOuNormalizado) {
		String texto = mensagemOuNormalizado.startsWith(" ") ? mensagemOuNormalizado : Texto.normalizar(mensagemOuNormalizado);
		TipoDeGrafico escolhido = null;
		int posicaoDoEscolhido = -1;
		for (Map.Entry<TipoDeGrafico, Pattern> desenho : PEDE_DESENHO.entrySet()) {
			Matcher citado = desenho.getValue().matcher(texto);
			while (citado.find()) {
				int inicio = citado.start();
				boolean querEste = !Texto.temNegacaoAntes(texto, inicio) && !NO_LUGAR_DE.matcher(texto.substring(0, inicio)).find();
				if (querEste && inicio > posicaoDoEscolhido) {
					escolhido = desenho.getKey();
					posicaoDoEscolhido = inicio;
				}
			}
		}
		return Optional.ofNullable(escolhido);
	}

	/**
	 * Os meses que o cliente escolheu, do mais antigo para o mais recente: "fevereiro de 2026", "novembro" (sem ano é o
	 * mais recente que não está no futuro: em dezembro de 2026, fevereiro é o de 2026; em janeiro de 2027, novembro é o
	 * de 2026), "mês passado" e "último mês" (o anterior ao atual) e "este mês" (o atual). Vazio se não citou nenhum.
	 */
	public List<YearMonth> mesesEspecificos(String mensagemOuNormalizado) {
		String texto = mensagemOuNormalizado.startsWith(" ") ? mensagemOuNormalizado : Texto.normalizar(mensagemOuNormalizado);
		YearMonth atual = YearMonth.now(relogio);
		TreeSet<YearMonth> meses = new TreeSet<>();
		Matcher comAno = MES_COM_ANO.matcher(texto);
		while (comAno.find()) {
			meses.add(YearMonth.of(Integer.parseInt(comAno.group(2)), NOMES_DOS_MESES.indexOf(comAno.group(1)) + 1));
		}
		Matcher semAno = MES_SEM_ANO.matcher(MES_COM_ANO.matcher(texto).replaceAll(" "));
		while (semAno.find()) {
			YearMonth candidato = YearMonth.of(atual.getYear(), NOMES_DOS_MESES.indexOf(semAno.group(1)) + 1);
			meses.add(candidato.isAfter(atual) ? candidato.minusYears(1) : candidato);
		}
		if (MES_PASSADO.stream().anyMatch(frase -> Texto.contemFrase(texto, frase))) {
			meses.add(atual.minusMonths(1));
		}
		if (MES_ATUAL.stream().anyMatch(frase -> Texto.contemFrase(texto, frase))) {
			meses.add(atual);
		}
		return List.copyOf(meses);
	}

	/** Só o assunto, sem exigir pista: para a resposta à pergunta "qual dado você quer ver?". */
	public Optional<AssuntoDosDados> assunto(String mensagem) {
		return assuntoNormalizado(Texto.normalizar(mensagem));
	}

	/** Os formatos citados na mensagem (vazio se nenhum). Quem pede um desenho ("em pizza") quer o gráfico. */
	public Set<FormatoDaResposta> formatos(String mensagemOuNormalizado) {
		String texto = mensagemOuNormalizado.startsWith(" ") ? mensagemOuNormalizado : Texto.normalizar(mensagemOuNormalizado);
		Set<FormatoDaResposta> formatos = EnumSet.noneOf(FormatoDaResposta.class);
		if (PEDE_PLANILHA.stream().anyMatch(p -> Texto.contemSemNegar(texto, p))) {
			formatos.add(FormatoDaResposta.PLANILHA);
		}
		if (PEDE_GRAFICO.stream().anyMatch(p -> Texto.contemSemNegar(texto, p)) || tipoDeGrafico(texto).isPresent()) {
			formatos.add(FormatoDaResposta.GRAFICO);
		}
		if (PEDE_PAINEL.stream().anyMatch(p -> Texto.contemSemNegar(texto, p))) {
			formatos.add(FormatoDaResposta.PAINEL);
		}
		return formatos;
	}

	/** Quantos meses o cliente pediu; 0 quando não disse (a Lily usa o padrão). */
	static int meses(String texto) {
		Matcher numero = MESES_EM_NUMERO.matcher(texto);
		if (numero.find()) {
			return Integer.parseInt(numero.group(1));
		}
		for (Map.Entry<String, Integer> extenso : NUMEROS.entrySet()) {
			if (Texto.contemFrase(texto, extenso.getKey() + " meses")) {
				return extenso.getValue();
			}
		}
		if (Texto.contemAlguma(texto, List.of("ultimo ano", "um ano", "12 meses", "anual", "este ano", "esse ano", "no ano"))) {
			return 12;
		}
		if (Texto.contemPalavra(texto, "semestre")) {
			return 6;
		}
		if (Texto.contemPalavra(texto, "trimestre")) {
			return 3;
		}
		// "Este mês", "mês passado" e "último mês" são meses escolhidos (veja mesesEspecificos), não "os últimos meses".
		if (Texto.contemPalavra(texto, "bimestre")) {
			return 2;
		}
		return 0;
	}

	private static Optional<AssuntoDosDados> assuntoNormalizado(String texto) {
		for (AssuntoDosDados assunto : AssuntoDosDados.values()) {
			if (assunto.palavras().stream().anyMatch(p -> Texto.contemFrase(texto, p))) {
				return Optional.of(assunto);
			}
		}
		return Optional.empty();
	}
}
