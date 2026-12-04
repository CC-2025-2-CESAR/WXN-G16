package br.com.wxnchatbot.backend.relatorio;

import java.awt.Color;
import java.awt.Font;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.util.ArrayList;
import java.util.List;

import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Ponto;

/**
 * Quanto cada parte é do total: uma rosca com o total no meio e, ao lado, cada parte com o valor e a porcentagem
 * escritos (ninguém precisa comparar fatias no olho). São no máximo 6 fatias; o que passa disso vira "Outros".
 */
final class DesenhoDePizza {

	static final int FATIAS = 6;
	private static final double RAIO = 226;
	private static final double FURO = 138;

	record Fatia(String nome, double valor, Color cor) {
	}

	private DesenhoDePizza() {
	}

	static void desenhar(Folha folha, ConteudoDoRelatorio conteudo, double topo, double base) {
		List<Ponto> pontos = conteudo.series().get(0).pontos();
		List<Fatia> fatias = fatias(pontos);
		double total = pontos.stream().mapToDouble(Ponto::valor).sum();
		double centroX = Folha.MARGEM + RAIO;
		double centroY = (topo + base) / 2;

		double inicio = 90;
		for (Fatia fatia : fatias) {
			double angulo = fatia.valor() / total * 360;
			Area pedaco = new Area(new Arc2D.Double(centroX - RAIO, centroY - RAIO, RAIO * 2, RAIO * 2, inicio, -angulo, Arc2D.PIE));
			pedaco.subtract(new Area(new Ellipse2D.Double(centroX - FURO, centroY - FURO, FURO * 2, FURO * 2)));
			folha.g.setColor(fatia.cor());
			folha.g.fill(pedaco);
			inicio -= angulo;
		}
		// O respiro branco entre as fatias: uma linha do furo até a borda em cada divisa.
		double divisa = 90;
		for (Fatia fatia : fatias) {
			if (fatias.size() > 1) {
				double radianos = Math.toRadians(divisa);
				folha.linha(centroX + Math.cos(radianos) * (FURO - 4), centroY - Math.sin(radianos) * (FURO - 4),
						centroX + Math.cos(radianos) * (RAIO + 4), centroY - Math.sin(radianos) * (RAIO + 4), Folha.FUNDO, 7f);
			}
			divisa -= fatia.valor() / total * 360;
		}
		folha.centrado("Total", Folha.normal(28), Folha.SUAVE, centroX, centroY - 22);
		boolean porcentagem = "PERCENTUAL".equals(conteudo.unidade());
		String doTotal = porcentagem ? "100%" : FormatoBr.curto(total, conteudo.unidade());
		folha.centrado(doTotal, folha.queCaiba(doTotal, Folha.forte(46), 26, FURO * 2 - 44), Folha.TEXTO, centroX, centroY + 28);

		double x = Folha.MARGEM + RAIO * 2 + 56;
		double altura = Math.min(126, (base - topo) / fatias.size());
		double y = centroY - altura * fatias.size() / 2;
		Font nome = Folha.normal(29);
		for (int i = 0; i < fatias.size(); i++) {
			Fatia fatia = fatias.get(i);
			double linha = y + altura * i + (altura - 84) / 2;
			folha.cartao(x, linha + 8, 24, 24, 7, fatia.cor());
			folha.texto(folha.cortar(fatia.nome(), nome, Folha.DIREITA - x - 42), nome, Folha.SUAVE, x + 42, linha + 30);
			String fatiaDoTotal = FormatoBr.percentualCurto(fatia.valor() / total * 100);
			Font forte = Folha.forte(36);
			folha.texto(fatiaDoTotal, forte, Folha.TEXTO, x + 42, linha + 74);
			if (!porcentagem) {
				String valor = FormatoBr.valor(fatia.valor(), conteudo.unidade());
				double depois = x + 42 + folha.largura(fatiaDoTotal, forte) + 18;
				folha.texto(valor, folha.queCaiba(valor, Folha.normal(28), 18, Folha.DIREITA - depois), Folha.SUAVE, depois, linha + 72);
			}
		}
	}

	/** Da maior para a menor, cada uma com a sua cor; passando de {@link #FATIAS}, as menores se juntam em "Outros". */
	static List<Fatia> fatias(List<Ponto> pontos) {
		List<Ponto> ordenados = DesenhoDeRanking.emOrdem(pontos).stream().filter(p -> p.valor() > 0).toList();
		boolean juntar = ordenados.size() > FATIAS;
		int comNome = juntar ? FATIAS - 1 : ordenados.size();
		List<Fatia> fatias = new ArrayList<>();
		for (int i = 0; i < comNome; i++) {
			fatias.add(new Fatia(ordenados.get(i).rotulo(), ordenados.get(i).valor(), Folha.PALETA.get(i)));
		}
		if (juntar) {
			List<Ponto> resto = ordenados.subList(comNome, ordenados.size());
			fatias.add(new Fatia("Outros (" + resto.size() + ")", resto.stream().mapToDouble(Ponto::valor).sum(), Folha.OUTROS));
		}
		return fatias;
	}
}
