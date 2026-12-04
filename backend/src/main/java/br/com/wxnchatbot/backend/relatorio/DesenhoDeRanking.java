package br.com.wxnchatbot.backend.relatorio;

import java.awt.Font;
import java.util.Comparator;
import java.util.List;

import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Ponto;

/** Barras deitadas, do maior para o menor, com o nome, o valor e quanto cada um é do total. */
final class DesenhoDeRanking {

	static final int LINHAS = 8;
	/** A altura de uma linha no tamanho normal; com poucas, elas crescem até {@link #AUMENTO} para ocupar a folha. */
	private static final double ALTURA = 124;
	private static final double AUMENTO = 1.35;

	private DesenhoDeRanking() {
	}

	static void desenhar(Folha folha, ConteudoDoRelatorio conteudo, double topo, double base) {
		String unidade = conteudo.unidade();
		List<Ponto> todos = conteudo.series().get(0).pontos();
		List<Ponto> ordenados = emOrdem(todos);
		List<Ponto> mostrados = ordenados.subList(0, Math.min(LINHAS, ordenados.size()));
		boolean sobrou = mostrados.size() < ordenados.size();
		boolean comParte = TipoDeGrafico.PIZZA.serve(conteudo) && !"PERCENTUAL".equals(unidade);
		double total = todos.stream().mapToDouble(Ponto::valor).sum();
		double maior = Math.max(1e-9, ordenados.get(0).valor());
		double fim = base - (sobrou ? 48 : 0);
		double altura = Math.min(ALTURA * AUMENTO, (fim - topo) / mostrados.size());
		double escala = Math.max(1, altura / ALTURA);
		double inicio = topo + Math.max(0, (fim - topo - altura * mostrados.size()) / 4);

		Font letraDaPosicao = Folha.forte((int) (29 * escala));
		Font letraDoValor = Folha.forte((int) (33 * escala));
		Font letraDaParte = Folha.normal((int) (27 * escala));
		double grossura = 24 * escala;
		double larguraTotal = Folha.DIREITA - Folha.MARGEM;
		// Nome comprido diminui a letra de todos antes de ser cortado.
		double maiorValor = mostrados.stream().mapToDouble(p -> folha.largura(FormatoBr.valor(p.valor(), unidade), letraDoValor)).max()
				.orElse(0);
		double paraONome = larguraTotal - maiorValor - 24 - folha.largura("8º  ", letraDaPosicao)
				- (comParte ? folha.largura("100,0%", letraDaParte) + 12 : 0);
		Font letraDoNome = folha.queCaiba(mostrados.stream().map(Ponto::rotulo).toList(), Folha.normal((int) (31 * escala)), 27, paraONome);
		for (int i = 0; i < mostrados.size(); i++) {
			Ponto ponto = mostrados.get(i);
			double texto = inicio + altura * i + 34 * escala;
			double direita = Folha.DIREITA;
			if (comParte) {
				folha.aDireita(FormatoBr.percentualCurto(ponto.valor() / total * 100), letraDaParte, Folha.SUAVE, direita, texto);
				direita -= folha.largura("100,0%", letraDaParte) + 12;
			}
			String valor = FormatoBr.valor(ponto.valor(), unidade);
			folha.aDireita(valor, letraDoValor, Folha.TEXTO, direita, texto);
			String posicao = (i + 1) + "º  ";
			folha.texto(posicao, letraDaPosicao, Folha.SUAVE, Folha.MARGEM, texto);
			double nome = Folha.MARGEM + folha.largura(posicao, letraDaPosicao);
			folha.texto(folha.cortar(ponto.rotulo(), letraDoNome, direita - folha.largura(valor, letraDoValor) - 24 - nome), letraDoNome,
					Folha.TEXTO, nome, texto);
			double barra = texto + 16;
			folha.cartao(Folha.MARGEM, barra, larguraTotal, grossura, grossura / 2, Folha.TRILHO);
			if (ponto.valor() > 0) {
				folha.cartao(Folha.MARGEM, barra, Math.max(grossura, larguraTotal * ponto.valor() / maior), grossura, grossura / 2,
						i == 0 ? Folha.AZUL : Folha.AZUL_CLARO);
			}
		}
		if (sobrou) {
			int resto = ordenados.size() - mostrados.size();
			folha.texto("e mais " + resto + " no painel completo", Folha.normal(28), Folha.SUAVE, Folha.MARGEM, base - 6);
		}
	}

	static List<Ponto> emOrdem(List<Ponto> pontos) {
		return pontos.stream().sorted(Comparator.comparingDouble(Ponto::valor).reversed()).toList();
	}
}
