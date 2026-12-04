package br.com.wxnchatbot.backend.relatorio;

import java.util.ArrayList;
import java.util.List;

import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Ponto;
import br.com.wxnchatbot.backend.relatorio.ConteudoDoRelatorio.Serie;

/**
 * O eixo dos valores: de onde até onde ele vai, sempre em números redondos. O painel da web faz a mesma conta
 * (frontend/src/relatorio/escala.ts), para a imagem e a tela mostrarem o mesmo eixo.
 */
record Escala(double minimo, double teto, double passo) {

	private static final int PASSOS = 4;

	/**
	 * @param doZero para barras: o tamanho delas é o dado, então o eixo não pode ser cortado; a linha mostra a variação, e
	 *               uma porcentagem alta (98% a 100%) só aparece num eixo que comece mais perto dela
	 */
	static Escala de(List<Serie> series, String unidade, Double meta, boolean doZero) {
		double maior = series.stream().flatMap(s -> s.pontos().stream()).mapToDouble(Ponto::valor).max().orElse(0);
		double menor = series.stream().flatMap(s -> s.pontos().stream()).mapToDouble(Ponto::valor).min().orElse(0);
		if (meta != null) {
			maior = Math.max(maior, meta);
			menor = Math.min(menor, meta);
		}
		boolean porcentagemDoTodo = "PERCENTUAL".equals(unidade) && maior <= 100 && menor >= 0;
		if (porcentagemDoTodo && menor >= 50 && !doZero) {
			// O eixo vai até 100, em 4 passos redondos que caibam o menor valor (e a meta) com uma folga.
			for (double passo : new double[] { 0.25, 0.5, 1, 2.5, 5, 10 }) {
				if (100 - PASSOS * passo <= menor - 0.2) {
					return new Escala(100 - PASSOS * passo, 100, passo);
				}
			}
			return new Escala(0, 100, 25);
		}
		if (menor >= 0) {
			double teto = maior > 0 ? redondo(maior) : PASSOS;
			if (porcentagemDoTodo) {
				teto = Math.min(teto, 100);
			}
			return new Escala(0, teto, teto / PASSOS);
		}
		// Com negativos, o zero precisa cair numa linha da grade: o mesmo passo, contado para os dois lados.
		double passo = redondo(Math.max(maior, 0) - menor) / PASSOS;
		return new Escala(-Math.ceil(-menor / passo) * passo, Math.ceil(Math.max(maior, 0) / passo) * passo, passo);
	}

	/** Os valores em que a grade tem uma linha. */
	List<Double> marcas() {
		List<Double> marcas = new ArrayList<>();
		for (long i = 0; i <= Math.round((teto - minimo) / passo); i++) {
			marcas.add(minimo + i * passo);
		}
		return marcas;
	}

	double y(double valor, double yTopo, double yBase) {
		return yBase - (yBase - yTopo) * (valor - minimo) / (teto - minimo);
	}

	/** Onde as barras começam: no zero, ou no começo do eixo quando ele não passa pelo zero. */
	double base() {
		return Math.max(minimo, Math.min(0, teto));
	}

	/**
	 * Um teto "redondo" para o eixo, com uma folga para o rótulo da barra. Os passos dividem bem em 4 linhas de grade
	 * (300 mil vira 75, 150, 225 e 300 mil).
	 */
	static double redondo(double maximo) {
		double alcance = Math.max(maximo, 1e-9) * 1.08;
		double potencia = Math.pow(10, Math.floor(Math.log10(alcance)));
		for (double passo : new double[] { 1, 1.2, 1.6, 2, 2.4, 3, 4, 5, 6, 8, 10 }) {
			if (passo * potencia >= alcance) {
				return passo * potencia;
			}
		}
		return 10 * potencia;
	}
}
