import { useId, useState } from 'react';
import { escalaDe } from '../escala';
import { curto, nomeDoPonto, valor, type Unidade } from '../formatos';
import { larguraDoTexto, useLargura } from '../medidas';
import { COR, COR_DA_MIUDA, miuda, type DadosDoGrafico, type Ponto } from '../tipos';
import { Balao, Grade, Legenda, LinhaDaMeta, LinhaDoBalao, Miuda, Nomes } from './comum';
import { centro, coresDasSeries, ESPACO_DOS_NOMES, faixa, larguraDoEixo, LETRA, naTela, type Quadro } from './quadro';

const ALTURA = 300;
/** Até tantos pontos, cada um ganha uma bolinha; com mais, elas virariam um cordão. */
const PONTOS_COM_BOLINHA = 13;
/** A distância mínima entre os valores escritos no fim de cada linha. */
const ENTRE_VALORES = 16;
const LETRA_DO_VALOR = 13;

/** Quantidade cabe inteira ("8.950"); dinheiro vai curto ("R$ 312 mil"), e o valor completo está no balão. */
function escrever(numero: number, unidade: Unidade): string {
  return unidade === 'MOEDA' ? curto(numero, unidade) : valor(numero, unidade);
}

/** O ponto mais alto e o mais baixo (na tela) por onde a linha passa de {@code x} até o fim dela. */
function alturasDaLinha(quadro: Quadro, pontos: Ponto[], x: number): [number, number] {
  let alto = naTela(quadro, pontos[pontos.length - 1].valor);
  let baixo = alto;
  for (let i = pontos.length - 1; i > 0 && centro(quadro, i) > x; i--) {
    const direita = naTela(quadro, pontos[i].valor);
    const esquerda = naTela(quadro, pontos[i - 1].valor);
    const parte = Math.min(1, (centro(quadro, i) - x) / faixa(quadro));
    const noTrecho = direita + (esquerda - direita) * parte;
    alto = Math.min(alto, direita, noTrecho);
    baixo = Math.max(baixo, direita, noTrecho);
  }
  return [alto, baixo];
}

/** Uma linha só: o último valor em destaque e o maior, com o texto onde a linha não passa. */
function Valores({ quadro, pontos, unidade }: { quadro: Quadro; pontos: Ponto[]; unidade: Unidade }) {
  const ultimo = pontos.length - 1;
  const texto = escrever(pontos[ultimo].valor, unidade);
  const largura = larguraDoTexto(texto, LETRA_DO_VALOR, 700);
  const direita = Math.min(centro(quadro, ultimo) + 10, quadro.largura - 2);
  const altura = naTela(quadro, pontos[ultimo].valor);
  const [alto, baixo] = alturasDaLinha(quadro, pontos, direita - largura - 6);
  const livreEmCima = alto >= altura - 6 && altura - 26 > 0;
  const livreEmbaixo = baixo <= altura + 6 && altura + 26 < quadro.base;
  const linhaDoTexto = livreEmCima ? altura - 12 : livreEmbaixo ? altura + 22 : alto - 12;

  let maior = 0;
  pontos.forEach((ponto, i) => { if (ponto.valor > pontos[maior].valor) maior = i; });
  const doMaior = escrever(pontos[maior].valor, unidade);
  const larguraDoMaior = larguraDoTexto(doMaior, LETRA);
  const xDoMaior = Math.max(quadro.esquerda, Math.min(quadro.largura - larguraDoMaior, centro(quadro, maior) - larguraDoMaior / 2));
  const yDoMaior = naTela(quadro, pontos[maior].valor) - 12;
  const encosta = xDoMaior + larguraDoMaior > direita - largura - 10 && Math.abs(yDoMaior - linhaDoTexto) < 18;
  return (
    <g aria-hidden="true">
      {maior !== ultimo && !encosta && (
        <text className="grafico-valor-suave" x={xDoMaior} y={yDoMaior}>{doMaior}</text>
      )}
      <text className="grafico-valor" x={direita} y={linhaDoTexto} textAnchor="end">{texto}</text>
    </g>
  );
}

/**
 * A evolução em linha: o caminho dos meses, com o último valor e o maior escritos e a meta tracejada. Ao passar o mouse
 * (ou o dedo, ou o Tab) num ponto, uma linha vertical marca o mês e o balão mostra os valores.
 */
export function GraficoDeLinha({ series: todas, unidade, meta, emSequencia }: DadosDoGrafico) {
  const [ref, largura] = useLargura<HTMLDivElement>();
  const [ativo, setAtivo] = useState<number | null>(null);
  const idDoFundo = useId();
  const pequena = miuda(todas);
  const series = todas.filter((serie) => serie !== pequena);
  const cores = coresDasSeries(series);
  const pontos = series[0].pontos;
  const ultimo = pontos.length - 1;
  const escala = escalaDe(series, unidade, meta, false);
  // Com mais de uma linha, o último valor de cada uma vai à direita dela: o desenho abre espaço para ele.
  const ultimos = series.map((serie) => escrever(serie.pontos[serie.pontos.length - 1]?.valor ?? 0, unidade));
  const espacoDosUltimos = series.length > 1 ? Math.max(...ultimos.map((texto) => larguraDoTexto(texto, LETRA, 700))) + 12 : 0;
  const quadro: Quadro = {
    largura,
    esquerda: larguraDoEixo(escala, unidade),
    direita: largura - 4 - espacoDosUltimos,
    topo: pequena ? 44 : 30,
    base: ALTURA - ESPACO_DOS_NOMES,
    escala,
    pontos: pontos.length,
  };
  const larguraDaFaixa = faixa(quadro);
  const caminho = (lista: Ponto[]) =>
    lista.map((ponto, i) => `${i ? 'L' : 'M'}${centro(quadro, i)},${naTela(quadro, ponto.valor)}`).join(' ');
  // O fundo azulado só com uma linha e o eixo começando no zero: num eixo cortado ele exageraria a diferença.
  const comFundo = series.length === 1 && escala.minimo === 0;

  // Os valores do fim, de cima para baixo, afastados para não encavalarem.
  const ordem = series.map((_, s) => s).sort((a, b) =>
    naTela(quadro, series[a].pontos[ultimo]?.valor ?? 0) - naTela(quadro, series[b].pontos[ultimo]?.valor ?? 0));
  const alturasDoFim = ordem.map((s) => naTela(quadro, series[s].pontos[ultimo]?.valor ?? 0) + 4);
  for (let i = 1; i < alturasDoFim.length; i++) alturasDoFim[i] = Math.max(alturasDoFim[i], alturasDoFim[i - 1] + ENTRE_VALORES);
  let limite = quadro.base;
  for (let i = alturasDoFim.length - 1; i >= 0; i--) {
    alturasDoFim[i] = Math.min(alturasDoFim[i], limite);
    limite = alturasDoFim[i] - ENTRE_VALORES;
  }

  const maisAlto = (i: number) => Math.min(...series.map((serie) => naTela(quadro, serie.pontos[i]?.valor ?? 0)));

  return (
    <div className="grafico" ref={ref} onMouseLeave={() => setAtivo(null)}>
      <svg width={largura} height={ALTURA} role="group" aria-label={`Gráfico de linha: ${series.map((s) => s.nome).join(' e ')}`}>
        {pequena && <text className="grafico-titulo-da-serie" x={0} y={14}>{series[0].nome}</text>}
        <Grade quadro={quadro} unidade={unidade} />
        {comFundo && (
          <>
            <defs>
              <linearGradient id={idDoFundo} x1="0" y1="0" x2="0" y2="1">
                <stop offset="0%" stopColor={COR.azul} stopOpacity={0.2} />
                <stop offset="100%" stopColor={COR.azul} stopOpacity={0.02} />
              </linearGradient>
            </defs>
            <path
              className="grafico-area"
              d={`${caminho(pontos)} L${centro(quadro, ultimo)},${quadro.base} L${centro(quadro, 0)},${quadro.base} Z`}
              fill={`url(#${idDoFundo})`}
            />
          </>
        )}
        <LinhaDaMeta quadro={quadro} meta={meta} />
        {ativo !== null && (
          <line className="grafico-mira" x1={centro(quadro, ativo)} x2={centro(quadro, ativo)} y1={quadro.topo - 8} y2={quadro.base} />
        )}
        {/* A primeira série é desenhada por último, por cima das outras. */}
        {series.map((_, s) => s).reverse().map((s) => (
          <g key={series[s].nome} className="grafico-linha">
            {/* pathLength 1: a animação desenha a linha do começo ao fim, qualquer que seja o tamanho dela. */}
            <path d={caminho(series[s].pontos)} stroke={cores[s]} pathLength={1} />
            {series[s].pontos.map((ponto, i) => {
              const destaque = i === ultimo || i === ativo;
              if (!destaque && pontos.length > PONTOS_COM_BOLINHA) return null;
              return (
                <circle key={ponto.mes} cx={centro(quadro, i)} cy={naTela(quadro, ponto.valor)} r={destaque ? 5.5 : 4} fill={cores[s]} />
              );
            })}
          </g>
        ))}
        {series.length === 1 ? (
          <Valores quadro={quadro} pontos={pontos} unidade={unidade} />
        ) : (
          ordem.map((s, i) => (
            <text key={series[s].nome} className="grafico-valor" x={centro(quadro, ultimo) + 10} y={alturasDoFim[i]}>
              {ultimos[s]}
            </text>
          ))
        )}
        {pontos.map((ponto, i) => (
          <rect
            key={ponto.mes}
            className="grafico-alvo"
            x={quadro.esquerda + larguraDaFaixa * i}
            y={quadro.topo - 20}
            width={larguraDaFaixa}
            height={quadro.base - quadro.topo + 20}
            tabIndex={0}
            role="img"
            aria-label={`${nomeDoPonto(ponto)}: ${todas.map((serie) => `${serie.nome} ${valor(serie.pontos[i]?.valor ?? 0, unidade)}`).join(', ')}`}
            onMouseEnter={() => setAtivo(i)}
            onFocus={() => setAtivo(i)}
            onBlur={() => setAtivo(null)}
            onClick={() => setAtivo(i)}
          />
        ))}
        <Nomes quadro={quadro} pontos={pontos} emSequencia={emSequencia} />
      </svg>
      {pequena && <Miuda serie={pequena} unidade={unidade} quadro={quadro} ativo={ativo} aoApontar={setAtivo} />}
      {ativo !== null && pontos[ativo] && (
        <Balao x={centro(quadro, ativo)} y={maisAlto(ativo)} largura={largura} linhas={todas.length} titulo={nomeDoPonto(pontos[ativo])}>
          {todas.map((serie) => (
            <LinhaDoBalao
              key={serie.nome}
              cor={serie === pequena ? COR_DA_MIUDA : cores[series.indexOf(serie)]}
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
