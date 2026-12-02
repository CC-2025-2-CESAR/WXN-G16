/** Números do relatório do jeito brasileiro, iguais aos que o backend escreve na mensagem e na planilha. */
const moeda = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' });
const decimal = new Intl.NumberFormat('pt-BR', { maximumFractionDigits: 2 });
const inteiro = new Intl.NumberFormat('pt-BR', { maximumFractionDigits: 0 });
const umaCasa = new Intl.NumberFormat('pt-BR', { maximumFractionDigits: 1 });

export type Unidade = 'MOEDA' | 'PERCENTUAL' | 'QUANTIDADE' | null;

export function valor(numero: number, unidade: Unidade): string {
  if (unidade === 'MOEDA') return moeda.format(numero);
  if (unidade === 'PERCENTUAL') return `${decimal.format(numero)}%`;
  return inteiro.format(numero);
}

/** Versão curta para o eixo do gráfico: "R$ 236 mil", "1,3 mil", "99,5%". */
export function curto(numero: number, unidade: Unidade): string {
  if (unidade === 'PERCENTUAL') return `${decimal.format(numero)}%`;
  const prefixo = unidade === 'MOEDA' ? 'R$ ' : '';
  const absoluto = Math.abs(numero);
  if (absoluto >= 1_000_000) return `${prefixo}${umaCasa.format(numero / 1_000_000)} mi`;
  if (absoluto >= 10_000) return `${prefixo}${inteiro.format(numero / 1_000)} mil`;
  if (absoluto >= 1_000) return `${prefixo}${umaCasa.format(numero / 1_000)} mil`;
  return `${prefixo}${inteiro.format(numero)}`;
}

export function data(iso: string): string {
  return new Intl.DateTimeFormat('pt-BR', { day: '2-digit', month: '2-digit', year: 'numeric', timeZone: 'America/Sao_Paulo' })
    .format(new Date(iso));
}

/** O mês por extenso a partir de AAAA-MM ("novembro de 2026"). */
export function mesPorExtenso(mes: string): string {
  const [ano, numero] = mes.split('-').map(Number);
  return new Intl.DateTimeFormat('pt-BR', { month: 'long', year: 'numeric', timeZone: 'UTC' })
    .format(new Date(Date.UTC(ano, numero - 1, 15)));
}

/** O ponto é um mês ("2026-11")? Os dados que a Lily gera na hora também podem ser produtos ou regiões. */
export function ehMes(chave: string): boolean {
  return /^\d{4}-\d{2}$/.test(chave);
}

/** O nome do ponto por extenso: "novembro de 2026" para mês; o próprio rótulo ("Produto A") para o resto. */
export function nomeDoPonto(ponto: { mes: string; rotulo: string }): string {
  return ehMes(ponto.mes) ? mesPorExtenso(ponto.mes) : ponto.rotulo;
}
