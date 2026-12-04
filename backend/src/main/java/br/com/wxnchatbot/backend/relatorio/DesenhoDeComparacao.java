package br.com.wxnchatbot.backend.relatorio;

import java.awt.Font;
import java.awt.geom.Path2D;
import java.time.YearMonth;
import java.util.List;

import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Ponto;

/** Dois valores frente a frente: a diferença em letra grande e, embaixo, cada um com a sua barra, na mesma medida. */
final class DesenhoDeComparacao {

	private DesenhoDeComparacao() {
	}

	static void desenhar(Folha folha, ConteudoDoRelatorio conteudo, double topo, double base) {
		List<Ponto> pontos = conteudo.series().get(0).pontos();
		String unidade = conteudo.unidade();
		double antes = pontos.get(0).valor();
		double depois = pontos.get(1).valor();
		double diferenca = depois - antes;

		double meio = Folha.LADO / 2.0;
		String grande = diferenca(antes, depois, unidade);
		Font fonte = folha.queCaiba(grande, Folha.forte(140), 70, 700);
		double yDoGrande = topo + 132;
		double larguraDoGrande = folha.largura(grande, fonte);
		double seta = diferenca == 0 ? 0 : 62;
		double inicio = meio - (larguraDoGrande + (seta > 0 ? seta + 30 : 0)) / 2;
		if (seta > 0) {
			seta(folha, inicio, yDoGrande - 6, seta, diferenca > 0);
		}
		folha.texto(grande, fonte, Folha.AZUL, inicio + (seta > 0 ? seta + 30 : 0), yDoGrande);
		Font legenda = Folha.normal(33);
		List<String> linhas = folha.quebrar(explicacao(pontos, unidade), legenda, 860, 2);
		for (int i = 0; i < linhas.size(); i++) {
			folha.centrado(linhas.get(i), legenda, Folha.SUAVE, meio, yDoGrande + 62 + i * 42);
		}

		double inicioDasBarras = yDoGrande + 62 + linhas.size() * 42 + 46;
		double fim = base - (conteudo.meta() == null ? 0 : 56);
		double altura = Math.min(250, (fim - inicioDasBarras) / 2);
		double maior = Math.max(1e-9, Math.max(antes, depois));
		for (int i = 0; i < 2; i++) {
			double y = inicioDasBarras + altura * i;
			boolean segundo = i == 1;
			double valor = pontos.get(i).valor();
			folha.texto(folha.cortar(nome(pontos.get(i)), Folha.normal(33), 900), Folha.normal(33), Folha.SUAVE, Folha.MARGEM, y + 32);
			folha.texto(FormatoBr.valor(valor, unidade), Folha.forte(60), Folha.TEXTO, Folha.MARGEM, y + 98);
			double larguraTotal = Folha.DIREITA - Folha.MARGEM;
			folha.cartao(Folha.MARGEM, y + 124, larguraTotal, 44, 16, Folha.TRILHO);
			if (valor > 0) {
				folha.cartao(Folha.MARGEM, y + 124, Math.max(32, larguraTotal * valor / maior), 44, 16,
						segundo ? Folha.AZUL : Folha.AZUL_CLARO);
			}
			if (conteudo.meta() != null) {
				// Duas porcentagens altas (99,31% e 99,78%) dão barras quase iguais: quem passou da meta vai escrito.
				String situacao = valor > conteudo.meta() ? "acima da meta" : valor < conteudo.meta() ? "abaixo da meta" : "na meta";
				folha.aDireita(situacao, Folha.forte(30), valor < conteudo.meta() ? Folha.META : Folha.SUAVE, Folha.DIREITA, y + 98);
			}
		}
		if (conteudo.meta() != null) {
			folha.texto(Quadro.meta(conteudo), Folha.normal(30), Folha.TEXTO, Folha.MARGEM, base - 8);
		}
	}

	/** "36,7%"; entre duas porcentagens, a distância em pontos percentuais ("0,64 p.p."); sem base, o valor. */
	private static String diferenca(double antes, double depois, String unidade) {
		double distancia = Math.abs(depois - antes);
		if (distancia == 0) {
			return "Igual";
		}
		if ("PERCENTUAL".equals(unidade)) {
			return FormatoBr.pontosPercentuais(distancia);
		}
		return antes == 0 ? FormatoBr.curto(distancia, unidade) : FormatoBr.percentualCurto(distancia / Math.abs(antes) * 100);
	}

	/** "Novembro ficou R$ 92.988,00 acima de fevereiro" (com o ano só quando são anos diferentes: o subtítulo já o diz). */
	private static String explicacao(List<Ponto> pontos, String unidade) {
		double distancia = pontos.get(1).valor() - pontos.get(0).valor();
		String primeiro = nome(pontos.get(0));
		String segundo = nome(pontos.get(1));
		String ano = " de " + pontos.get(0).mes().split("-")[0];
		if (primeiro.endsWith(ano) && segundo.endsWith(ano)) {
			primeiro = primeiro.substring(0, primeiro.length() - ano.length());
			segundo = segundo.substring(0, segundo.length() - ano.length());
		}
		if (distancia == 0) {
			return primeiro + " e " + minuscula(segundo, pontos.get(1)) + " tiveram o mesmo resultado";
		}
		String quanto = "PERCENTUAL".equals(unidade)
				? FormatoBr.pontosPercentuais(Math.abs(distancia)).replace("p.p.", "pontos percentuais")
				: FormatoBr.valor(Math.abs(distancia), unidade);
		return segundo + " ficou " + quanto + (distancia > 0 ? " acima de " : " abaixo de ") + minuscula(primeiro, pontos.get(0));
	}

	/** "Novembro de 2026", para mês; o próprio nome ("Loja física"), para o resto. */
	static String nome(Ponto ponto) {
		if (!ponto.mes().matches("\\d{4}-\\d{2}")) {
			return ponto.rotulo();
		}
		String extenso = FormatoBr.mesPorExtenso(YearMonth.parse(ponto.mes()));
		return Character.toUpperCase(extenso.charAt(0)) + extenso.substring(1);
	}

	private static String minuscula(String nome, Ponto ponto) {
		return nome.equals(ponto.rotulo()) ? nome : Character.toLowerCase(nome.charAt(0)) + nome.substring(1);
	}

	/** A seta é desenhada: nem toda fonte de servidor tem o caractere dela. */
	private static void seta(Folha folha, double x, double y, double lado, boolean paraCima) {
		double alto = lado * 0.86;
		Path2D triangulo = new Path2D.Double();
		triangulo.moveTo(x, paraCima ? y - 14 : y - 14 - alto);
		triangulo.lineTo(x + lado, paraCima ? y - 14 : y - 14 - alto);
		triangulo.lineTo(x + lado / 2, paraCima ? y - 14 - alto : y - 14);
		triangulo.closePath();
		folha.g.setColor(Folha.AZUL);
		folha.g.fill(triangulo);
	}
}
