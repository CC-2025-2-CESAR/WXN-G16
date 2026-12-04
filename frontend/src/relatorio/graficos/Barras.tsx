import { useState } from 'react';
import { baseDaEscala, escalaDe } from '../escala';
import { curto, nomeDoPonto, valor } from '../formatos';
import { larguraDoTexto, useLargura } from '../medidas';
import { COR, COR_DA_MIUDA, miuda, type DadosDoGrafico } from '../tipos';
import { Balao, Grade, Legenda, LinhaDaMeta, LinhaDoBalao, Miuda, Nomes } from './comum';
import { caminhoDaColuna, centro, coresDasSeries, ESPACO_DOS_NOMES, faixa, larguraDoEixo, LETRA, naTela, type Quadro } from './quadro';

const ALTURA = 300;
const ESPACO_NO_GRUPO = 3;

/**
 * Colunas lado a lado, do zero (o tamanho delas é o dado). Mês a mês, a mais recente vem destacada e com o valor
 * escrito; o resto aparece no balão, ao passar o mouse (ou o dedo, ou o Tab) num ponto, e na tabela.
 */
export function GraficoDeBarras({ series: todas, unidade, meta, emSequencia }: DadosDoGrafico) {
  const [ref, largura] = useLargura<HTMLDivElement>();
  const [ativo, setAtivo] = useState<number | null>(null);
  const pequena = miuda(todas);
  const series = todas.filter((serie) => serie !== pequena);
  const cores = coresDasSeries(series);
  const pontos = series[0].pontos;
  const ultimo = pontos.length - 1;
  const escala = escalaDe(series, unidade, meta, true);
  const quadro: Quadro = {
    largura,
    esquerda: larguraDoEixo(escala, unidade),
    direita: largura - 4,
    // Com a série miúda embaixo, o nome da grande vai em cima do desenho dela.
    topo: pequena ? 44 : 26,
    base: ALTURA - ESPACO_DOS_NOMES,
    escala,
    pontos: pontos.length,
  };
  const larguraDaFaixa = faixa(quadro);
  const grossura = series.length === 1
    ? Math.min(44, larguraDaFaixa * 0.6)
    : Math.max(2, Math.min(28, (larguraDaFaixa * 0.78 - ESPACO_NO_GRUPO * (series.length - 1)) / series.length));
  const larguraDoGrupo = series.length * grossura + (series.length - 1) * ESPACO_NO_GRUPO;
  const zero = naTela(quadro, baseDaEscala(escala));
  const corDa = (s: number, i: number) => (series.length > 1 ? cores[s] : emSequencia && i < ultimo ? COR.azulClaro : COR.azul);

  // O valor escrito vai só na coluna em destaque (a mais recente): número em todas viraria ruído.
  const destaque = emSequencia && series.length === 1 ? pontos[ultimo].valor : null;
  const textoDoDestaque = destaque === null ? '' : larguraDoTexto(valor(destaque, unidade), LETRA, 700) <= larguraDaFaixa + 8
    ? valor(destaque, unidade) : curto(destaque, unidade);

  const topoDoGrupo = (i: number) => Math.min(zero, ...series.map((serie) => naTela(quadro, serie.pontos[i]?.valor ?? 0)));

  return (
    <div className="grafico" ref={ref} onMouseLeave={() => setAtivo(null)}>
      <svg width={largura} height={ALTURA} role="group" aria-label={`Gráfico de barras: ${series.map((s) => s.nome).join(' e ')}`}>
        {pequena && <text className="grafico-titulo-da-serie" x={0} y={14}>{series[0].nome}</text>}
        <Grade quadro={quadro} unidade={unidade} />
        {pontos.map((ponto, i) => (
          <g
            key={ponto.mes}
            className={`grafico-ponto ${ativo === i ? 'ativo' : ''}`}
            tabIndex={0}
            role="img"
            aria-label={`${nomeDoPonto(ponto)}: ${todas.map((s) => `${s.nome} ${valor(s.pontos[i]?.valor ?? 0, unidade)}`).join(', ')}`}
            onMouseEnter={() => setAtivo(i)}
            onFocus={() => setAtivo(i)}
            onBlur={() => setAtivo(null)}
            onClick={() => setAtivo(i)}
            style={{ ['--i' as string]: i }}
          >
            <rect className="grafico-alvo" x={quadro.esquerda + larguraDaFaixa * i} y={quadro.topo - 20} width={larguraDaFaixa} height={quadro.base - quadro.topo + 20} />
            {series.map((serie, s) => {
              const x = centro(quadro, i) - larguraDoGrupo / 2 + s * (grossura + ESPACO_NO_GRUPO);
              return (
                <path
                  key={serie.nome}
                  className="grafico-coluna"
                  d={caminhoDaColuna(x, zero, naTela(quadro, serie.pontos[i]?.valor ?? 0), grossura)}
                  fill={corDa(s, i)}
                />
              );
            })}
          </g>
        ))}
        <LinhaDaMeta quadro={quadro} meta={meta} />
        {destaque !== null && (
          <text className="grafico-valor" x={centro(quadro, ultimo)} y={Math.min(naTela(quadro, destaque), zero) - 8} textAnchor="middle">
            {textoDoDestaque}
          </text>
        )}
        <Nomes quadro={quadro} pontos={pontos} emSequencia={emSequencia} />
      </svg>
      {pequena && <Miuda serie={pequena} unidade={unidade} quadro={quadro} ativo={ativo} aoApontar={setAtivo} />}
      {ativo !== null && pontos[ativo] && (
        <Balao x={centro(quadro, ativo)} y={topoDoGrupo(ativo)} largura={largura} linhas={todas.length} titulo={nomeDoPonto(pontos[ativo])}>
          {todas.map((serie) => (
            <LinhaDoBalao
              key={serie.nome}
              cor={serie === pequena ? COR_DA_MIUDA : series.length > 1 ? cores[series.indexOf(serie)] : COR.azul}
              nome={serie.nome}
              numero={serie.pontos[ativo]?.valor ?? 0}
              unidade={unidade}
            />
          ))}
        </Balao>
      )}
      <Legenda series={series} cores={cores} meta={meta} unidade={unidade} />
    </div>
  );
}
