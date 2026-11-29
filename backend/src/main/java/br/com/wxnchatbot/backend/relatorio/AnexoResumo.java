package br.com.wxnchatbot.backend.relatorio;

/**
 * Um anexo de uma mensagem da Lily, como o painel e os canais o veem.
 *
 * @param tipo    GRAFICO (imagem PNG), PLANILHA (arquivo .xlsx) ou PAINEL (página na web)
 * @param caminho o arquivo na API (/api/publico/relatorios/...) ou, no PAINEL, a rota do painel web (#/r/...)
 * @param token   o identificador público do relatório, igual em todos os anexos da mesma mensagem
 */
public record AnexoResumo(String tipo, String titulo, String caminho, String token) {
}
