import type { ReactNode } from 'react';
import { GraficoDeBarras } from './graficos/Barras';
import { GraficoDeComparacao } from './graficos/Comparacao';
import { GraficoDeLinha } from './graficos/Linha';
import { GraficoDeNumero } from './graficos/Numero';
import { GraficoDePizza } from './graficos/Pizza';
import { GraficoDeRanking } from './graficos/Ranking';
import type { DadosDoGrafico, TipoDeGrafico } from './tipos';

/** Um desenho que não serve a estes dados (link antigo, dado esquisito) vira barras, que servem a quase tudo. */
function desenhoQueServe(tipo: TipoDeGrafico, { series }: DadosDoGrafico): TipoDeGrafico {
  const pontos = series[0].pontos;
  const positivos = pontos.every((ponto) => ponto.valor >= 0);
  const serve: Record<TipoDeGrafico, boolean> = {
    NUMERO: pontos.length >= 1,
    COMPARACAO: series.length === 1 && pontos.length === 2,
    LINHA: pontos.length >= 2,
    BARRAS: true,
    RANKING: series.length === 1 && positivos,
    PIZZA: series.length === 1 && positivos && pontos.some((ponto) => ponto.valor > 0),
  };
  return serve[tipo] ? tipo : 'BARRAS';
}

/**
 * O gráfico do painel, no desenho escolhido (o da Lily ou o que o cliente trocou nos botões): barras, linha, ranking,
 * pizza, comparação ou um número em destaque. Os mesmos desenhos da imagem que vai no chat.
 */
export function GraficoInterativo({ tipo, ...dados }: DadosDoGrafico & { tipo: TipoDeGrafico }) {
  if (!dados.series[0]?.pontos.length) return null;
  switch (desenhoQueServe(tipo, dados)) {
    case 'NUMERO':
      return <GraficoDeNumero {...dados} />;
    case 'COMPARACAO':
      return <GraficoDeComparacao {...dados} />;
    case 'LINHA':
      return <GraficoDeLinha {...dados} />;
    case 'RANKING':
      return <GraficoDeRanking {...dados} />;
    case 'PIZZA':
      return <GraficoDePizza {...dados} />;
    default:
      return <GraficoDeBarras {...dados} />;
  }
}

/** O desenhinho de cada tipo nos botões "Ver como". */
export function IconeDoDesenho({ tipo }: { tipo: TipoDeGrafico }) {
  const desenho: Record<TipoDeGrafico, ReactNode> = {
    BARRAS: <path d="M3 17V10M8.5 17V5M14 17V8" />,
    LINHA: <path d="M2.5 14.5 7 9.5l3.5 3 7-8" />,
    RANKING: <path d="M3 4.5h13M3 10h9M3 15.5h5" />,
    PIZZA: (
      <>
        <circle cx="10" cy="10" r="7" />
        <path d="M10 3v7l5 5" />
      </>
    ),
    COMPARACAO: <path d="M3 7h9M3 13h14" />,
    NUMERO: <path d="M5 7.5 7.5 5.5V15M11.5 7.5a2.5 2.5 0 1 1 4 2L11.5 15h5" />,
  };
  return (
    <svg className="desenho-icone" viewBox="0 0 20 20" aria-hidden="true">
      {desenho[tipo]}
    </svg>
  );
}
