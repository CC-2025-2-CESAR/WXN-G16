package br.com.wxnchatbot.backend.ferramenta;

import java.util.List;

/**
 * Que dados da empresa o cliente quer ver. Os seis primeiros são indicadores mensais (viram gráfico); faturas e
 * serviços são listas (viram tabela). A descrição vai no prompt do classificador; as palavras (sem acento) servem às
 * regras, quando não há LLM.
 */
public enum AssuntoDosDados {

	VENDAS("VENDAS", "vendas faturadas",
			"vendas e faturamento da empresa registrados no ERP (painel de BI de vendas)",
			List.of("vendas", "venda", "faturamento", "faturou", "faturado", "faturados", "receita", "vendemos", "vendeu")),
	DISPONIBILIDADE("DISPONIBILIDADE", "disponibilidade do sistema",
			"disponibilidade (uptime) do sistema e do portal no mês, comparada à meta do contrato",
			List.of("disponibilidade", "uptime", "estabilidade", "instabilidade", "quedas", "tempo no ar")),
	SINCRONIZACOES("SINCRONIZACOES", "sincronizações com o ERP",
			"sincronizações da integração com o ERP (Protheus), com sucessos e falhas por mês",
			List.of("sincronizacao", "sincronizacoes", "sincronismo", "integracao", "integracoes", "protheus")),
	NOTAS_FISCAIS("NOTAS_FISCAIS", "notas fiscais emitidas",
			"notas fiscais emitidas (NF-e e NFS-e), autorizadas e rejeitadas por mês",
			List.of("nota fiscal", "notas fiscais", "notas", "nfe", "nf e", "nfse", "nfs e", "rejeicoes", "rejeitadas")),
	CHAMADOS("CHAMADOS", "chamados de suporte",
			"quantidade de chamados de suporte abertos e resolvidos por mês (indicador, não um chamado específico)",
			List.of("chamados", "atendimentos de suporte", "tickets", "sla")),
	USUARIOS("USUARIOS", "usuários ativos no portal",
			"usuários ativos no portal SaaS por mês",
			List.of("usuarios", "usuario ativo", "usuarios ativos", "licencas", "logins", "acessos")),
	FATURAS(null, "faturas",
			"faturas, boletos, cobranças e pagamentos dos serviços da WXN (segunda via, valores, vencimentos)",
			List.of("fatura", "faturas", "boleto", "boletos", "segunda via", "2 via", "cobranca", "cobrancas",
					"mensalidade", "mensalidades", "pagamento", "pagamentos")),
	SERVICOS(null, "serviços contratados",
			"serviços que a empresa do cliente contratou com a WXN (planos e desde quando), não o catálogo geral da WXN",
			List.of("servicos contratados", "meus servicos", "nossos servicos", "o que contratei", "o que contratamos",
					"meu plano", "nosso plano", "meu contrato", "nosso contrato", "contratado", "contratados"));

	private final String indicador;
	private final String rotulo;
	private final String descricao;
	private final List<String> palavras;

	AssuntoDosDados(String indicador, String rotulo, String descricao, List<String> palavras) {
		this.indicador = indicador;
		this.rotulo = rotulo;
		this.descricao = descricao;
		this.palavras = palavras;
	}

	/** O código do indicador na API da WXN; null em faturas e serviços. */
	public String indicador() {
		return indicador;
	}

	public boolean ehIndicador() {
		return indicador != null;
	}

	/** Como o assunto aparece numa frase ("vendas faturadas"). */
	public String rotulo() {
		return rotulo;
	}

	public String descricao() {
		return descricao;
	}

	public List<String> palavras() {
		return palavras;
	}
}
