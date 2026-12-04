/**
 * Números do relatório do jeito brasileiro, iguais aos que o backend escreve na imagem, na mensagem e na planilha
 * (backend: relatorio/FormatoBr.java). Mudou lá, muda aqui.
 */
export type Unidade = 'MOEDA' | 'PERCENTUAL' | 'QUANTIDADE' | null;

/** O espaço depois do "R$" não quebra: o valor nunca fica numa linha e o "R$" em outra. */
const ESPACO = ' ';

const formatos = new Map<string, Intl.NumberFormat>();

/** O número com o ponto de milhar e entre {@code minimo} e {@code maximo} casas depois da vírgula. */
function numero(valor: number, minimo: number, maximo: number): string {
  const chave = `${minimo}:${maximo}`;
  let formato = formatos.get(chave);
  if (!formato) {
    formato = new Intl.NumberFormat('pt-BR', { minimumFractionDigits: minimo, maximumFractionDigits: maximo });
    formatos.set(chave, formato);
  }
  return formato.format(valor);
}

/** O sinal vem antes do "R$", como se escreve aqui ("-R$ 8,50"). */
export function moeda(valor: number): string {
  const texto = numero(Math.abs(valor), 2, 2);
  return `${valor < 0 && /[1-9]/.test(texto) ? '-' : ''}R$${ESPACO}${texto}`;
}

/** {@code valor} já em pontos percentuais (99,85 = 99,85%). */
export function percentual(valor: number): string {
  return `${numero(valor, 1, 2)}%`;
}

/** Uma casa decimal, para variações ("8,4%"). */
export function percentualCurto(valor: number): string {
  return `${numero(valor, 1, 1)}%`;
}

/** A distância entre duas porcentagens: de 99,31% para 99,78% são "0,47 p.p.". */
export function pontosPercentuais(valor: number): string {
  return `${numero(valor, 1, 2)}${ESPACO}p.p.`;
}

/** De 100 para cima, a casa decimal de uma quantidade só atrapalha a leitura. */
function temCasas(valor: number): boolean {
  return Math.abs(valor) < 100 && Math.abs(valor - Math.round(valor)) >= 0.005;
}

/** Inteiro, a não ser que as casas façam falta: "1.290" notas emitidas, mas nota média "4,7". */
export function quantidade(valor: number): string {
  return temCasas(valor) ? numero(valor, 0, 2) : numero(Math.round(valor), 0, 0);
}

/** O valor de um indicador na unidade dele. */
export function valor(numeroDoValor: number, unidade: Unidade): string {
  if (unidade === 'MOEDA') return moeda(numeroDoValor);
  if (unidade === 'PERCENTUAL') return percentual(numeroDoValor);
  return quantidade(numeroDoValor);
}

/** Versão curta para eixos e rótulos: "R$ 236 mil", "1,2 mi", "99,85%", "1,3 mil". */
export function curto(numeroDoValor: number, unidade: Unidade): string {
  if (unidade === 'PERCENTUAL') return percentual(numeroDoValor);
  const absoluto = Math.abs(numeroDoValor);
  const ehMoeda = unidade === 'MOEDA';
  const prefixo = `${numeroDoValor < 0 ? '-' : ''}${ehMoeda ? `R$${ESPACO}` : ''}`;
  // As viradas contam o arredondamento: 999.700 já é "1 mi", e não "1.000 mil".
  if (absoluto >= 999_500) return `${prefixo}${numero(absoluto / 1_000_000, 0, 1)}${ESPACO}mi`;
  if (absoluto >= 9_950) return `${prefixo}${numero(absoluto / 1_000, 0, 0)}${ESPACO}mil`;
  if (absoluto >= 1_000) return `${prefixo}${numero(absoluto / 1_000, 0, 1)}${ESPACO}mil`;
  return prefixo + (ehMoeda && temCasas(absoluto) ? numero(absoluto, 2, 2) : quantidade(absoluto));
}

export function data(iso: string): string {
  return new Intl.DateTimeFormat('pt-BR', { day: '2-digit', month: '2-digit', year: 'numeric', timeZone: 'America/Sao_Paulo' })
    .format(new Date(iso));
}

/** O mês por extenso a partir de AAAA-MM ("novembro de 2026"). */
export function mesPorExtenso(mes: string): string {
  const [ano, numeroDoMes] = mes.split('-').map(Number);
  return new Intl.DateTimeFormat('pt-BR', { month: 'long', year: 'numeric', timeZone: 'UTC' })
    .format(new Date(Date.UTC(ano, numeroDoMes - 1, 15)));
}

/** O ponto é um mês ("2026-11")? Os dados que a Lily gera na hora também podem ser produtos ou regiões. */
export function ehMes(chave: string): boolean {
  return /^\d{4}-\d{2}$/.test(chave);
}

/** O nome do ponto por extenso: "novembro de 2026" para mês; o próprio rótulo ("Produto A") para o resto. */
export function nomeDoPonto(ponto: { mes: string; rotulo: string }): string {
  return ehMes(ponto.mes) ? mesPorExtenso(ponto.mes) : ponto.rotulo;
}

/** O mesmo, começando com maiúscula, para abrir uma linha: "Novembro de 2026". */
export function nomeNoComeco(ponto: { mes: string; rotulo: string }): string {
  const nome = nomeDoPonto(ponto);
  return nome.charAt(0).toUpperCase() + nome.slice(1);
}
