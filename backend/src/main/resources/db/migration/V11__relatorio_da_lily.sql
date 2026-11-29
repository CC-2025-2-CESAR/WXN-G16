-- Relatórios que a Lily manda no chat (painel na web, gráfico e planilha). O conteúdo fica guardado em JSON para o link
-- mostrar sempre o que foi enviado; o token é o pedaço aleatório do link público e vence em expira_em.
CREATE TABLE relatorio (
    id          UUID         PRIMARY KEY,
    token       VARCHAR(64)  NOT NULL UNIQUE,
    conversa_id UUID         NOT NULL REFERENCES conversa (id),
    assunto     VARCHAR(40)  NOT NULL,
    titulo      VARCHAR(200) NOT NULL,
    conteudo    TEXT         NOT NULL,
    formatos    VARCHAR(100) NOT NULL,
    criado_em   TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    expira_em   TIMESTAMP(6) WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_relatorio_conversa ON relatorio (conversa_id);

-- A mensagem da Lily que levou o relatório (as outras mensagens ficam com null).
ALTER TABLE mensagem ADD COLUMN relatorio_id UUID REFERENCES relatorio (id);
