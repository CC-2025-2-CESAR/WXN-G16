import { useEffect, useState } from 'react';
import { API_URL } from '../services/api';
import { GraficoInterativo, type Serie } from './GraficoInterativo';
import { data, ehMes, type Unidade } from './formatos';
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

function Painel({ relatorio }: { relatorio: Relatorio }) {
  const { conteudo } = relatorio;
  // Os dados que a Lily gera na hora podem ser por produto ou região, e não mês a mês.
  const porMes = conteudo.series.every((serie) => serie.pontos.every((ponto) => ehMes(ponto.mes)));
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
          {relatorio.grafico && (
            <a className="rel-botao secundario" href={`${API_URL}${relatorio.grafico}`} download>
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
          <h2>{porMes ? 'Mês a mês' : 'Comparativo'}</h2>
          <p className="rel-dica">Passe o mouse ou toque {porMes ? 'num mês' : 'numa barra'} para ver os valores.</p>
          <GraficoInterativo series={conteudo.series} unidade={conteudo.unidade} meta={conteudo.meta} />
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
