import { useEffect, useState } from 'react';
import { API_URL } from '../services/api';
import { GraficoInterativo, IconeDoDesenho } from './GraficoInterativo';
import { data, ehMes, type Unidade } from './formatos';
import { DESENHOS, type Serie, type TipoDeGrafico } from './tipos';
import './relatorio.css';

type Celula = { texto: string; numero: number | null; formato: string };

/** Números alinham à direita (a coluna e o título dela); texto, à esquerda. */
const ehNumero = (celula?: Celula) => !!celula && celula.numero !== null && celula.formato !== 'TEXTO';
type Conteudo = {
  titulo: string;
  subtitulo: string | null;
  unidade: Unidade;
  meta: number | null;
  series: Serie[];
  destaques: Array<{ rotulo: string; valor: string; detalhe: string | null }>;
  tabela: { colunas: string[]; linhas: Celula[][] } | null;
};
type Relatorio = {
  titulo: string;
  assunto: string;
  conteudo: Conteudo;
  grafico: string | null;
  planilha: string;
  criadoEm: string;
  expiraEm: string;
  /** O desenho em que a Lily mandou o gráfico. Os três campos abaixo faltam num backend antigo: aí vão barras, sem troca. */
  tipoDeGrafico?: TipoDeGrafico | null;
  /** Os desenhos que servem a estes dados, o automático primeiro: viram os botões "Ver como". */
  tiposPossiveis?: TipoDeGrafico[];
  /** Os pontos seguem a ordem do tempo (meses, semanas): o mais recente vem destacado. */
  emSequencia?: boolean;
};
type Estado = { tipo: 'carregando' } | { tipo: 'erro'; mensagem: string } | { tipo: 'pronto'; relatorio: Relatorio };

const ASSUNTO: Record<string, string> = {
  VENDAS: 'Painel de vendas',
  DISPONIBILIDADE: 'Disponibilidade',
  SINCRONIZACOES: 'Integração com o ERP',
  NOTAS_FISCAIS: 'Notas fiscais',
  CHAMADOS: 'Suporte',
  USUARIOS: 'Portal SaaS',
  FATURAS: 'Financeiro',
  SERVICOS: 'Seus serviços',
};

/**
 * O painel que a Lily manda no chat (o link "Abrir painel completo"). Abre sem login: o link é o acesso, e vence em
 * 30 dias. Mostra os destaques, o gráfico interativo, a tabela e os botões para baixar a planilha e a imagem.
 */
export default function RelatorioPublico({ token }: { token: string }) {
  const [estado, setEstado] = useState<Estado>({ tipo: 'carregando' });

  useEffect(() => {
    const controle = new AbortController();
    fetch(`${API_URL}/api/publico/relatorios/${encodeURIComponent(token)}`, { signal: controle.signal })
      .then(async (resposta) => {
        if (resposta.status === 404) throw new Error('Este link não existe ou já venceu. Peça à Lily um painel novo.');
        if (!resposta.ok) throw new Error('Não foi possível abrir o painel agora. Tente de novo em instantes.');
        setEstado({ tipo: 'pronto', relatorio: await resposta.json() });
      })
      .catch((erro: unknown) => {
        if (controle.signal.aborted) return;
        setEstado({ tipo: 'erro', mensagem: erro instanceof Error && !(erro instanceof TypeError) ? erro.message : 'Não foi possível falar com o servidor.' });
      });
    return () => controle.abort();
  }, [token]);

  useEffect(() => {
    if (estado.tipo === 'pronto') document.title = `${estado.relatorio.titulo} · WXN Tecnologia`;
  }, [estado]);

  return (
    <div className="rel">
      <header className="rel-topo">
        <img src="/marca/wxn-azul.png" alt="WXN Tecnologia" width="597" height="279" />
        <span>Painel enviado pela Lily</span>
      </header>
      {estado.tipo === 'carregando' && (
        <main className="rel-conteudo" aria-busy="true">
          <div className="rel-esqueleto rel-esqueleto-titulo" />
          <div className="rel-destaques">
            {[0, 1, 2].map((i) => <div key={i} className="rel-esqueleto rel-esqueleto-cartao" />)}
          </div>
          <div className="rel-esqueleto rel-esqueleto-grafico" />
        </main>
      )}
      {estado.tipo === 'erro' && (
        <main className="rel-conteudo">
          <div className="rel-erro" role="alert">
            <strong>Não deu para abrir este painel</strong>
            <p>{estado.mensagem}</p>
          </div>
        </main>
      )}
      {estado.tipo === 'pronto' && <Painel relatorio={estado.relatorio} />}
    </div>
  );
}

/** O título do cartão do gráfico, que muda com o desenho. */
function tituloDoGrafico(tipo: TipoDeGrafico, porMes: boolean, emSequencia: boolean): string {
  switch (tipo) {
    case 'NUMERO':
      return 'Resultado';
    case 'COMPARACAO':
      return 'Comparação';
    case 'RANKING':
      return 'Ranking';
    case 'PIZZA':
      return 'Participação no total';
    default:
      return porMes ? 'Mês a mês' : emSequencia ? 'Evolução' : 'Comparativo';
  }
}

/** Como ver os valores no desenho: só onde eles não estão escritos. */
function dicaDoGrafico(tipo: TipoDeGrafico, porMes: boolean): string | null {
  switch (tipo) {
    case 'BARRAS':
      return `Passe o mouse ou toque ${porMes ? 'num mês' : 'numa barra'} para ver os valores.`;
    case 'LINHA':
      return `Passe o mouse ou toque ${porMes ? 'num mês' : 'num ponto'} para ver os valores.`;
    case 'PIZZA':
      return 'Passe o mouse ou toque numa fatia para destacá-la.';
    case 'RANKING':
      return 'Do maior para o menor.';
    default:
      return null;
  }
}

/** Os botões "Ver como": os desenhos que servem a estes dados, o automático primeiro; o que está na tela vem marcado. */
function TrocaDeDesenho({ tipos, atual, aoTrocar }: { tipos: TipoDeGrafico[]; atual: TipoDeGrafico; aoTrocar: (tipo: TipoDeGrafico) => void }) {
  return (
    <div className="desenhos" role="group" aria-label="Ver o gráfico como">
      <span className="desenhos-rotulo" aria-hidden="true">Ver como</span>
      {tipos.map((tipo) => (
        <button
          key={tipo}
          type="button"
          className={`desenho ${tipo === atual ? 'atual' : ''}`}
          aria-pressed={tipo === atual}
          aria-label={`${DESENHOS[tipo].nome}: ${DESENHOS[tipo].dica}`}
          data-dica={DESENHOS[tipo].dica}
          onClick={() => aoTrocar(tipo)}
        >
          <IconeDoDesenho tipo={tipo} />
          <span>{DESENHOS[tipo].nome}</span>
        </button>
      ))}
    </div>
  );
}

function Painel({ relatorio }: { relatorio: Relatorio }) {
  const { conteudo } = relatorio;
  // Os dados que a Lily gera na hora podem ser por produto ou região, e não mês a mês.
  const porMes = conteudo.series.every((serie) => serie.pontos.every((ponto) => ehMes(ponto.mes)));
  const emSequencia = relatorio.emSequencia ?? porMes;
  const possiveis = relatorio.tiposPossiveis ?? [];
  const [tipo, setTipo] = useState<TipoDeGrafico>(relatorio.tipoDeGrafico ?? 'BARRAS');
  // A imagem baixada vem no desenho que o cliente está vendo.
  const imagem = relatorio.grafico && `${API_URL}${relatorio.grafico}${possiveis.includes(tipo) ? `?tipo=${tipo}` : ''}`;
  const dica = dicaDoGrafico(tipo, porMes);
  return (
    <main className="rel-conteudo">
      <section className="rel-cabecalho rel-surgir">
        <span className="rel-kicker">{ASSUNTO[relatorio.assunto] ?? 'Relatório'}</span>
        <h1>{conteudo.titulo}</h1>
        <p>
          {conteudo.subtitulo && <>{conteudo.subtitulo} · </>}
          Gerado em {data(relatorio.criadoEm)}
        </p>
        <div className="rel-acoes">
          <a className="rel-botao" href={`${API_URL}${relatorio.planilha}`} download>
            Baixar planilha (.xlsx)
          </a>
          {imagem && (
            <a className="rel-botao secundario" href={imagem} download>
              Baixar imagem do gráfico
            </a>
          )}
        </div>
      </section>

      {conteudo.destaques.length > 0 && (
        <section className="rel-destaques" aria-label="Destaques">
          {conteudo.destaques.map((destaque, i) => (
            <article key={destaque.rotulo} className="rel-destaque rel-surgir" style={{ ['--i' as string]: i + 1 }}>
              <span>{destaque.rotulo}</span>
              <strong>{destaque.valor}</strong>
              {destaque.detalhe && <small>{destaque.detalhe}</small>}
            </article>
          ))}
        </section>
      )}

      {conteudo.series.length > 0 && (
        <section className="rel-cartao rel-surgir" style={{ ['--i' as string]: 4 }}>
          <div className="rel-cartao-topo">
            <div>
              <h2>{tituloDoGrafico(tipo, porMes, emSequencia)}</h2>
              {dica && <p className="rel-dica">{dica}</p>}
            </div>
            {possiveis.length > 1 && <TrocaDeDesenho tipos={possiveis} atual={tipo} aoTrocar={setTipo} />}
          </div>
          {/* A chave faz o desenho novo entrar com a animação dele. */}
          <div key={tipo} className="rel-grafico">
            <GraficoInterativo
              tipo={tipo}
              series={conteudo.series}
              unidade={conteudo.unidade}
              meta={conteudo.meta}
              emSequencia={emSequencia}
              formamUmTotal={possiveis.includes('PIZZA')}
            />
          </div>
        </section>
      )}

      {conteudo.tabela && conteudo.tabela.linhas.length > 0 && (
        <section className="rel-cartao rel-surgir" style={{ ['--i' as string]: 5 }}>
          <h2>Detalhes</h2>
          <div className="rel-tabela">
            <table>
              <thead>
                <tr>
                  {conteudo.tabela.colunas.map((coluna, j) => (
                    <th key={coluna} className={ehNumero(conteudo.tabela?.linhas[0]?.[j]) ? 'numero' : ''}>{coluna}</th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {conteudo.tabela.linhas.map((linha, i) => (
                  <tr key={i}>
                    {linha.map((celula, j) => (
                      <td key={j} className={ehNumero(celula) ? 'numero' : ''}>
                        {celula.texto}
                      </td>
                    ))}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}

      <footer className="rel-rodape">
        Dados de exemplo da demonstração · Link válido até {data(relatorio.expiraEm)} · WXN Tecnologia
      </footer>
    </main>
  );
}
