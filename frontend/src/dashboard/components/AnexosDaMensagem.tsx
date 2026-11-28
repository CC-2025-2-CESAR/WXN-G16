import { useState } from 'react';
import { API_URL } from '../../services/api';
import type { Anexo } from '../../types/fila';
import { Icon } from '../icons';
import './anexos.css';

/** O link do painel web (#/r/...) neste mesmo site, para abrir numa aba nova. */
function linkDoPainel(anexo: Anexo) {
  return `${window.location.origin}${window.location.pathname}${anexo.caminho}`;
}

function nomeDoArquivo(caminho: string) {
  const nome = caminho.split('/').pop() ?? 'planilha.xlsx';
  return decodeURIComponent(nome);
}

function ImagemDoGrafico({ anexo }: { anexo: Anexo }) {
  const [falhou, setFalhou] = useState(false);
  const url = `${API_URL}${anexo.caminho}`;
  if (falhou) return null;
  return (
    <a className="anexo-grafico" href={url} target="_blank" rel="noreferrer" title="Abrir o gráfico em tamanho real">
      <img src={url} alt={`Gráfico: ${anexo.titulo}`} loading="lazy" onError={() => setFalhou(true)} />
    </a>
  );
}

/**
 * O que a Lily mandou junto com a mensagem, do jeito que o cliente recebeu: a imagem do gráfico, a planilha para
 * baixar e o botão do painel completo. Os arquivos vêm do link público do relatório, sem login.
 */
export function AnexosDaMensagem({ anexos }: { anexos?: Anexo[] }) {
  if (!anexos?.length) return null;
  return (
    <div className="anexos" aria-label="Anexos enviados pela Lily">
      {anexos.map((anexo) => {
        if (anexo.tipo === 'GRAFICO') return <ImagemDoGrafico key={anexo.tipo} anexo={anexo} />;
        if (anexo.tipo === 'PLANILHA') {
          return (
            <a key={anexo.tipo} className="anexo-arquivo" href={`${API_URL}${anexo.caminho}`} download>
              <span className="anexo-icone"><Icon name="file" /></span>
              <span className="anexo-texto">
                <strong>{nomeDoArquivo(anexo.caminho)}</strong>
                <small>Planilha do Excel</small>
              </span>
              <Icon name="download" />
            </a>
          );
        }
        return (
          <a key={anexo.tipo} className="anexo-painel" href={linkDoPainel(anexo)} target="_blank" rel="noreferrer">
            <Icon name="chart" />
            <span>Abrir painel completo</span>
            <Icon name="external" />
          </a>
        );
      })}
    </div>
  );
}
