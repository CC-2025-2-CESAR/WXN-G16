package br.com.wxnchatbot.backend.ferramenta;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import br.com.wxnchatbot.backend.integracao.wxn.Fatura;
import br.com.wxnchatbot.backend.integracao.wxn.Indicador;
import br.com.wxnchatbot.backend.integracao.wxn.PortalDoClienteGateway;
import br.com.wxnchatbot.backend.integracao.wxn.PortalIndisponivelException;
import br.com.wxnchatbot.backend.integracao.wxn.ServicoContratado;
import br.com.wxnchatbot.backend.integracao.wxn.ServicoNaoContratadoException;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Celula;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Destaque;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Ponto;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Serie;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Tabela;
import br.com.wxnchatbot.backend.relatorio.FormatoBr;
import br.com.wxnchatbot.backend.relatorio.FormatoDaResposta;
import br.com.wxnchatbot.backend.relatorio.GraficoPng;
import br.com.wxnchatbot.backend.relatorio.RelatorioPreparado;

/**
 * Busca na API da WXN os dados da empresa do cliente e monta o relatório que a Lily manda (gráfico, planilha, painel)
 * e o rascunho da mensagem. Os números do rascunho são calculados aqui, em código; a LLM só reescreve as palavras.
 */
@Service
public class ConsultaDeDadosFerramenta {

	private static final Logger log = LoggerFactory.getLogger(ConsultaDeDadosFerramenta.class);

	private final PortalDoClienteGateway portal;
	private final GraficoPng grafico;

	public ConsultaDeDadosFerramenta(PortalDoClienteGateway portal, GraficoPng grafico) {
		this.portal = portal;
		this.grafico = grafico;
	}

	public ResultadoConsultaDeDados consultar(UUID empresaId, PedidoDeDados pedido) {
		Objects.requireNonNull(empresaId, "empresaId é obrigatório");
		AssuntoDosDados assunto = Objects.requireNonNull(pedido.assunto(), "o pedido precisa de um assunto");
		Set<FormatoDaResposta> formatos = pedido.formatosParaEnviar(grafico.disponivel());
		try {
			Montado montado = switch (assunto) {
				case FATURAS -> faturas(portal.faturas(empresaId, pedido.meses()));
				case SERVICOS -> servicos(portal.servicos(empresaId));
				default -> indicador(assunto, portal.indicador(empresaId, assunto.indicador(), pedido.meses()));
			};
			if (!montado.conteudo().temGrafico()) {
				formatos = formatos.stream().filter(f -> f != FormatoDaResposta.GRAFICO).collect(java.util.stream.Collectors.toSet());
			}
			String rascunho = montado.rascunho() + " " + fraseDosAnexos(formatos);
			return new ResultadoConsultaDeDados.Encontrado(
					new RelatorioPreparado(assunto.name(), montado.conteudo(), formatos), rascunho.strip());
		} catch (ServicoNaoContratadoException e) {
			return new ResultadoConsultaDeDados.SemServico(assunto);
		} catch (PortalIndisponivelException e) {
			log.warn("API da WXN indisponível ao buscar {}: {}", assunto, e.getMessage());
			return new ResultadoConsultaDeDados.Indisponivel();
		}
	}

	private record Montado(ConteudoDoRelatorio conteudo, String rascunho) {
	}

	/** "Mandei o gráfico, a planilha e o link do painel completo." */
	static String fraseDosAnexos(Set<FormatoDaResposta> formatos) {
		List<String> partes = new ArrayList<>();
		if (formatos.contains(FormatoDaResposta.GRAFICO)) {
			partes.add("o gráfico");
		}
		if (formatos.contains(FormatoDaResposta.PLANILHA)) {
			partes.add("a planilha");
		}
		if (formatos.contains(FormatoDaResposta.PAINEL)) {
			partes.add("o link do painel completo");
		}
		if (partes.isEmpty()) {
			return "";
		}
		String lista = partes.size() == 1 ? partes.get(0)
				: String.join(", ", partes.subList(0, partes.size() - 1)) + " e " + partes.get(partes.size() - 1);
		return "Mandei " + lista + ".";
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Indicadores
	// ---------------------------------------------------------------------------------------------------------------

	private Montado indicador(AssuntoDosDados assunto, Indicador indicador) {
		List<Indicador.Serie> brutas = indicador.series();
		if (brutas.isEmpty() || brutas.get(0).pontos().isEmpty()) {
			throw new PortalIndisponivelException("A API da WXN devolveu o indicador " + indicador.codigo() + " sem dados");
		}
		String unidade = indicador.unidade();
		List<Serie> series = brutas.stream()
				.map(s -> new Serie(s.nome(), s.pontos().stream()
						.map(p -> new Ponto(p.mes(), FormatoBr.mesCurto(YearMonth.parse(p.mes())), p.valor())).toList()))
				.toList();
		List<Ponto> principal = series.get(0).pontos();
		YearMonth inicio = YearMonth.parse(principal.get(0).mes());
		YearMonth fim = YearMonth.parse(principal.get(principal.size() - 1).mes());
		String periodo = FormatoBr.periodo(inicio, fim);
		String periodoNaFrase = periodo.substring(0, 1).toLowerCase() + periodo.substring(1);

		List<Destaque> destaques = new ArrayList<>();
		StringBuilder rascunho = new StringBuilder();
		List<String> colunas = new ArrayList<>(List.of("Mês"));
		series.forEach(s -> colunas.add(s.nome()));
		List<List<Celula>> linhas = new ArrayList<>();
		Ponto ultimo = principal.get(principal.size() - 1);
		String mesDoUltimo = FormatoBr.mesPorExtenso(YearMonth.parse(ultimo.mes()));

		switch (assunto) {
			case VENDAS -> {
				double total = soma(principal);
				Ponto melhor = principal.stream().max(Comparator.comparingDouble(Ponto::valor)).orElseThrow();
				destaques.add(new Destaque("Total no período", FormatoBr.moeda(total), periodo));
				destaques.add(new Destaque("Média por mês", FormatoBr.moeda(total / principal.size()), null));
				destaques.add(new Destaque("Melhor mês", FormatoBr.moeda(melhor.valor()),
						FormatoBr.mesPorExtenso(YearMonth.parse(melhor.mes()))));
				rascunho.append("Aqui estão as vendas faturadas de ").append(periodoNaFrase).append(": ")
						.append(FormatoBr.moeda(total)).append(" no total. O melhor mês foi ")
						.append(FormatoBr.mesPorExtenso(YearMonth.parse(melhor.mes()))).append(", com ")
						.append(FormatoBr.moeda(melhor.valor())).append(".");
				if (principal.size() > 1) {
					Ponto anterior = principal.get(principal.size() - 2);
					double variacao = (ultimo.valor() - anterior.valor()) / anterior.valor() * 100;
					String sentido = variacao >= 0 ? "alta" : "queda";
					String mesAnterior = FormatoBr.mesPorExtenso(YearMonth.parse(anterior.mes()));
					destaques.add(new Destaque("Último mês", FormatoBr.moeda(ultimo.valor()),
							sentido + " de " + FormatoBr.percentualCurto(Math.abs(variacao)) + " sobre " + mesAnterior));
					rascunho.append(" Em ").append(mesDoUltimo).append(", as vendas tiveram ").append(sentido).append(" de ")
							.append(FormatoBr.percentualCurto(Math.abs(variacao))).append(" em relação a ").append(mesAnterior)
							.append(".");
				}
				principal.forEach(p -> linhas.add(List.of(mes(p), Celula.numero(p.valor(), unidade))));
			}
			case DISPONIBILIDADE -> {
				double media = soma(principal) / principal.size();
				Ponto pior = principal.stream().min(Comparator.comparingDouble(Ponto::valor)).orElseThrow();
				double meta = indicador.meta() == null ? 0 : indicador.meta();
				long abaixo = principal.stream().filter(p -> p.valor() < meta).count();
				destaques.add(new Destaque("Média no período", FormatoBr.percentual(media), periodo));
				destaques.add(new Destaque("Pior mês", FormatoBr.percentual(pior.valor()),
						FormatoBr.mesPorExtenso(YearMonth.parse(pior.mes()))));
				destaques.add(new Destaque("Meses abaixo da meta", FormatoBr.quantidade(abaixo),
						"meta de " + FormatoBr.percentual(meta)));
				rascunho.append("A disponibilidade do sistema de ").append(periodoNaFrase).append(" ficou em ")
						.append(FormatoBr.percentual(media)).append(" na média, e a meta do contrato é ")
						.append(FormatoBr.percentual(meta)).append(".");
				if (abaixo == 0) {
					rascunho.append(" Todos os meses ficaram dentro da meta.");
				} else {
					rascunho.append(" O pior mês foi ").append(FormatoBr.mesPorExtenso(YearMonth.parse(pior.mes())))
							.append(", com ").append(FormatoBr.percentual(pior.valor())).append(", abaixo da meta.");
				}
				colunas.add("Dentro da meta");
				principal.forEach(p -> linhas.add(List.of(mes(p), Celula.numero(p.valor(), unidade),
						Celula.texto(p.valor() >= meta ? "Sim" : "Não"))));
			}
			case SINCRONIZACOES, NOTAS_FISCAIS -> {
				List<Ponto> segunda = series.size() > 1 ? series.get(1).pontos() : List.of();
				double boas = soma(principal);
				double ruins = soma(segunda);
				double total = boas + ruins;
				double ultimoRuim = segunda.isEmpty() ? 0 : segunda.get(segunda.size() - 1).valor();
				boolean notas = assunto == AssuntoDosDados.NOTAS_FISCAIS;
				double taxa = total == 0 ? 0 : (notas ? ruins : boas) / total * 100;
				colunas.add(notas ? "Taxa de rejeição" : "Taxa de sucesso");
				for (int i = 0; i < principal.size(); i++) {
					double b = principal.get(i).valor();
					double r = segunda.isEmpty() ? 0 : segunda.get(i).valor();
					double taxaDoMes = b + r == 0 ? 0 : (notas ? r : b) / (b + r) * 100;
					linhas.add(List.of(mes(principal.get(i)), Celula.numero(b, unidade), Celula.numero(r, unidade),
							Celula.numero(arredondar(taxaDoMes), "PERCENTUAL")));
				}
				if (notas) {
					destaques.add(new Destaque("Notas emitidas", FormatoBr.quantidade(total), periodo));
					destaques.add(new Destaque("Taxa de rejeição", FormatoBr.percentual(arredondar(taxa)), null));
					destaques.add(new Destaque("Rejeitadas no último mês", FormatoBr.quantidade(ultimoRuim), mesDoUltimo));
					rascunho.append("De ").append(periodoNaFrase).append(" foram emitidas ").append(FormatoBr.quantidade(total))
							.append(" notas fiscais, com ").append(FormatoBr.percentual(arredondar(taxa)))
							.append(" de rejeição. Em ").append(mesDoUltimo).append(", ")
							.append(FormatoBr.quantidade(ultimoRuim)).append(" notas foram rejeitadas.");
				} else {
					destaques.add(new Destaque("Sincronizações", FormatoBr.quantidade(total), periodo));
					destaques.add(new Destaque("Taxa de sucesso", FormatoBr.percentual(arredondar(taxa)), null));
					destaques.add(new Destaque("Falhas no último mês", FormatoBr.quantidade(ultimoRuim), mesDoUltimo));
					rascunho.append("De ").append(periodoNaFrase).append(" foram ").append(FormatoBr.quantidade(total))
							.append(" sincronizações com o ERP, com ").append(FormatoBr.percentual(arredondar(taxa)))
							.append(" de sucesso. Em ").append(mesDoUltimo).append(" houve ")
							.append(FormatoBr.quantidade(ultimoRuim)).append(" falhas.");
				}
			}
			case CHAMADOS -> {
				List<Ponto> resolvidos = series.size() > 1 ? series.get(1).pontos() : List.of();
				double abertos = soma(principal);
				double fechados = soma(resolvidos);
				destaques.add(new Destaque("Chamados abertos", FormatoBr.quantidade(abertos), periodo));
				destaques.add(new Destaque("Chamados resolvidos", FormatoBr.quantidade(fechados), null));
				destaques.add(new Destaque("Abertos no último mês", FormatoBr.quantidade(ultimo.valor()), mesDoUltimo));
				rascunho.append("De ").append(periodoNaFrase).append(" foram abertos ").append(FormatoBr.quantidade(abertos))
						.append(" chamados de suporte e ").append(FormatoBr.quantidade(fechados)).append(" foram resolvidos. Em ")
						.append(mesDoUltimo).append(" foram ").append(FormatoBr.quantidade(ultimo.valor())).append(" chamados abertos.");
				for (int i = 0; i < principal.size(); i++) {
					linhas.add(List.of(mes(principal.get(i)), Celula.numero(principal.get(i).valor(), unidade),
							Celula.numero(resolvidos.isEmpty() ? 0 : resolvidos.get(i).valor(), unidade)));
				}
			}
			case USUARIOS -> {
				Ponto primeiro = principal.get(0);
				double diferenca = ultimo.valor() - primeiro.valor();
				String mesDoPrimeiro = FormatoBr.mesPorExtenso(YearMonth.parse(primeiro.mes()));
				destaques.add(new Destaque("Usuários ativos", FormatoBr.quantidade(ultimo.valor()), mesDoUltimo));
				destaques.add(new Destaque("Variação no período", (diferenca >= 0 ? "+" : "") + FormatoBr.quantidade(diferenca),
						"desde " + mesDoPrimeiro));
				rascunho.append("Em ").append(mesDoUltimo).append(" o portal teve ").append(FormatoBr.quantidade(ultimo.valor()))
						.append(" usuários ativos");
				if (diferenca == 0) {
					rascunho.append(", o mesmo número de ").append(mesDoPrimeiro).append(".");
				} else {
					rascunho.append(", ").append(FormatoBr.quantidade(Math.abs(diferenca)))
							.append(diferenca > 0 ? " a mais" : " a menos").append(" que em ").append(mesDoPrimeiro).append(".");
				}
				principal.forEach(p -> linhas.add(List.of(mes(p), Celula.numero(p.valor(), unidade))));
			}
			default -> throw new IllegalArgumentException("Assunto sem indicador: " + assunto);
		}
		ConteudoDoRelatorio conteudo = new ConteudoDoRelatorio(indicador.titulo(), periodo, unidade, indicador.meta(), series,
				destaques, new Tabela(colunas, linhas));
		return new Montado(conteudo, rascunho.toString());
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Faturas e serviços
	// ---------------------------------------------------------------------------------------------------------------

	private Montado faturas(List<Fatura> faturas) {
		if (faturas.isEmpty()) {
			ConteudoDoRelatorio vazio = new ConteudoDoRelatorio("Faturas", null, "MOEDA", null, List.of(),
					List.of(new Destaque("Faturas", "0", null)), new Tabela(List.of("Fatura"), List.of()));
			return new Montado(vazio, "Não encontrei faturas da sua empresa nesse período.");
		}
		List<Fatura> recentes = faturas.stream().sorted(Comparator.comparing(Fatura::competencia).reversed()).toList();
		Fatura atual = recentes.get(0);
		YearMonth inicio = YearMonth.parse(recentes.get(recentes.size() - 1).competencia());
		YearMonth fim = YearMonth.parse(atual.competencia());
		String periodo = FormatoBr.periodo(inicio, fim);
		BigDecimal total = recentes.stream().map(Fatura::valor).reduce(BigDecimal.ZERO, BigDecimal::add);
		List<Fatura> pendentes = recentes.stream().filter(f -> f.status() != Fatura.Status.PAGA).toList();
		List<Fatura> vencidas = recentes.stream().filter(f -> f.status() == Fatura.Status.VENCIDA).toList();

		List<List<Celula>> linhas = recentes.stream().map(f -> List.of(
				Celula.texto(f.numero()),
				Celula.texto(capitalizar(FormatoBr.mesPorExtenso(YearMonth.parse(f.competencia())))),
				Celula.texto(FormatoBr.data(f.vencimento())),
				Celula.numero(f.valor().doubleValue(), "MOEDA"),
				Celula.texto(situacao(f.status())))).toList();
		List<Ponto> valores = recentes.reversed().stream()
				.map(f -> new Ponto(f.competencia(), FormatoBr.mesCurto(YearMonth.parse(f.competencia())), f.valor().doubleValue()))
				.toList();
		List<Destaque> destaques = List.of(
				new Destaque("Fatura mais recente", FormatoBr.moeda(atual.valor()), "vence em " + FormatoBr.data(atual.vencimento())),
				new Destaque("Em aberto", FormatoBr.quantidade(pendentes.size()), pendentes.isEmpty() ? "tudo pago" : null),
				new Destaque("Total no período", FormatoBr.moeda(total), periodo));
		ConteudoDoRelatorio conteudo = new ConteudoDoRelatorio("Faturas da WXN", periodo, "MOEDA", null,
				List.of(new Serie("Valor da fatura", valores)), destaques,
				new Tabela(List.of("Fatura", "Competência", "Vencimento", "Valor", "Situação"), linhas));

		StringBuilder rascunho = new StringBuilder("Encontrei ").append(recentes.size())
				.append(recentes.size() == 1 ? " fatura" : " faturas").append(", de ")
				.append(periodo.substring(0, 1).toLowerCase()).append(periodo.substring(1)).append(". A mais recente é a ")
				.append(atual.numero()).append(", de ").append(FormatoBr.moeda(atual.valor())).append(", com vencimento em ")
				.append(FormatoBr.data(atual.vencimento())).append(": ").append(situacao(atual.status()).toLowerCase()).append(".");
		if (!vencidas.isEmpty()) {
			Fatura vencida = vencidas.get(0);
			rascunho.append(" Atenção: a fatura ").append(vencida.numero()).append(" está vencida desde ")
					.append(FormatoBr.data(vencida.vencimento())).append(".");
		} else if (pendentes.size() <= 1) {
			rascunho.append(recentes.size() > 1 ? " As anteriores estão pagas." : "");
		}
		rascunho.append(" Se precisar do boleto ou de uma negociação, posso chamar o financeiro.");
		return new Montado(conteudo, rascunho.toString());
	}

	private Montado servicos(List<ServicoContratado> servicos) {
		List<List<Celula>> linhas = servicos.stream().map(s -> List.of(
				Celula.texto(s.nome()), Celula.texto(s.categoria()), Celula.texto(s.plano()),
				Celula.texto(s.desde() == null ? "" : capitalizar(FormatoBr.mesPorExtenso(YearMonth.from(s.desde()))))))
				.toList();
		LocalDate cliente = servicos.stream().map(ServicoContratado::desde).filter(Objects::nonNull).min(Comparator.naturalOrder())
				.orElse(null);
		List<Destaque> destaques = new ArrayList<>();
		destaques.add(new Destaque("Serviços ativos", FormatoBr.quantidade(servicos.size()), null));
		if (cliente != null) {
			destaques.add(new Destaque("Cliente WXN desde", capitalizar(FormatoBr.mesPorExtenso(YearMonth.from(cliente))), null));
		}
		ConteudoDoRelatorio conteudo = new ConteudoDoRelatorio("Serviços contratados", "Serviços ativos com a WXN Tecnologia",
				null, null, List.of(), destaques, new Tabela(List.of("Serviço", "Categoria", "Plano", "Desde"), linhas));
		if (servicos.isEmpty()) {
			return new Montado(conteudo, "Não encontrei serviços ativos no cadastro da sua empresa.");
		}
		List<String> nomes = servicos.stream().map(ServicoContratado::nome).toList();
		String lista = nomes.size() == 1 ? nomes.get(0)
				: String.join(", ", nomes.subList(0, nomes.size() - 1)) + " e " + nomes.get(nomes.size() - 1);
		String rascunho = "Sua empresa tem " + servicos.size() + (servicos.size() == 1 ? " serviço ativo" : " serviços ativos")
				+ " com a WXN: " + lista + ".";
		return new Montado(conteudo, rascunho);
	}

	// ---------------------------------------------------------------------------------------------------------------

	private static Celula mes(Ponto ponto) {
		return Celula.texto(capitalizar(FormatoBr.mesPorExtenso(YearMonth.parse(ponto.mes()))));
	}

	private static double soma(List<Ponto> pontos) {
		return pontos.stream().mapToDouble(Ponto::valor).sum();
	}

	private static double arredondar(double valor) {
		return Math.round(valor * 100) / 100.0;
	}

	private static String situacao(Fatura.Status status) {
		return switch (status) {
			case PAGA -> "Paga";
			case EM_ABERTO -> "Em aberto";
			case VENCIDA -> "Vencida";
		};
	}

	private static String capitalizar(String texto) {
		return texto.isEmpty() ? texto : Character.toUpperCase(texto.charAt(0)) + texto.substring(1);
	}
}
