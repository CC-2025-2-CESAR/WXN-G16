# WXN Chatbot — frontend

React + TypeScript + Vite. Instruções completas de instalação e execução
estão no [README da raiz do repositório](../README.md).

Resumo:

```bash
npm install
npm run dev      # http://localhost:5173
npm run build    # build de produção em dist/
npm run lint     # oxlint
```

Variáveis de ambiente: veja [`.env.example`](.env.example).

### Prévia local com conversas fictícias

Com o Vite em execução, abra `http://localhost:5173/?demo=1`. A prévia local
aceita estas contas de teste:

| Atendente | E-mail | Senha |
| --- | --- | --- |
| Ana Martins | `ana.martins@demo.wxn.example` | `Demo@2026` |
| Paulo Mendes | `paulo.mendes@demo.wxn.example` | `Paulo@2026` |

Elas permitem testar a fila, assumir conversas, responder e consultar o histórico sem
iniciar o backend. São dados fictícios no navegador: nenhuma resposta é
enviada a um cliente real. A sessão e os atendimentos de exemplo ficam no
`sessionStorage` da aba e sobrevivem a uma atualização da página. Sem
`?demo=1`, o funcionário entra com seu próprio e-mail e senha, validados pela
API real em `VITE_API_URL`. A tela não permite escolher a identidade de outro
funcionário.

O simulador de WhatsApp (`#/simulador`) saiu do painel. Para conversar com a
Lily de verdade, use o Telegram, o WhatsApp do Twilio ou a API de chat: veja
[`docs/simulador-chat.md`](../docs/simulador-chat.md).

## Tela de atendimento

A tela mostra a fila de conversas que aguardam um atendente humano. Todos os
dados vêm da API do backend (`VITE_API_URL`, padrão `http://localhost:8080`),
que precisa estar no ar e com o CORS liberado para a origem do Vite.

| O que a tela faz | Endpoint |
| --- | --- |
| Entrar e manter sessão de funcionário | `GET /api/auth/csrf`, `POST /api/auth/login`, `GET /api/auth/me`, `POST /api/auth/logout` |
| Carregar a fila: ao abrir, no botão "Atualizar fila" e a cada 15 s (só com a aba visível) | `GET /api/fila` |
| Abrir uma conversa da fila | `GET /api/fila/{conversaId}` |
| Assumir uma conversa como funcionário autenticado | `POST /api/fila/{conversaId}/assumir` |
| Retomar as conversas do funcionário após recarregar | `GET /api/atendimentos/ativos` |
| Ver histórico e responder ao cliente | `GET/POST /api/conversas/{conversaId}/atendimento/mensagens` |
| Encerrar uma conversa assumida, com resumo opcional | `POST /api/conversas/{conversaId}/encerrar` |
| Consultar conversas encerradas, com busca, filtros e paginação | `GET /api/historico` |
| Ler uma conversa encerrada e suas mensagens | `GET /api/historico/{conversaId}` |
| Mostrar o status do backend no menu da central | `GET /api/health` |
| Abrir um painel enviado pela Lily (`#/r/{token}`, sem login) | `GET /api/publico/relatorios/{token}` |

Quando o servidor recusa uma operação, a tela mostra o campo `detail` da
resposta de erro (RFC 9457) e recarrega a fila. Se a conversa aberta já saiu da
fila (404 ou 409), o painel avisa e a fila é recarregada.

- **Acesso da equipe**: o backend cria uma sessão que vai no cabeçalho
  `X-Auth-Token` (sem cookie, por isso funciona também no Safari e no iPhone) e
  protege os pedidos com CSRF. Veja [como provisionar contas](../docs/autenticacao-atendentes.md).
- **Fila de conversas**: uma página com as abas Aguardando, Em atendimento e
  Histórico (teclas `1`, `2` e `3`), indicadores clicáveis no topo e filtro por
  urgência. Detalhes em [`docs/ui-fila-atendimento.md`](../docs/ui-fila-atendimento.md).
- **Em atendimento**: a aba abre as conversas atribuídas ao funcionário
  autenticado. A lista é recuperada do servidor após recarregar. Ao selecionar
  um cliente, abre-se uma área de conversa no centro da tela, com histórico,
  respostas e acesso às outras conversas do atendente.
- **Entrega da resposta**: a API informa se a mensagem chegou ao canal do
  cliente. Se ela foi apenas salva no histórico, a tela mostra um aviso.
- **Histórico**: a aba reúne as conversas encerradas. É possível buscar
  por cliente, telefone, assunto, resumo e texto das mensagens; filtrar por
  período, atendente e canal; e abrir o atendimento completo em leitura. A
  tecla `/` foca a busca. O resumo opcional escrito ao encerrar também aparece
  nessa página.
- **Ainda em breve**: transferência de atendimento.

## Estrutura de `src`

| Pasta | Conteúdo |
| --- | --- |
| `services/api.ts` | chamadas HTTP e tratamento de erro |
| `types/` | tipos fiéis ao contrato da API |
| `hooks/` | fila, detalhe da conversa, atendentes, status do backend e atualização automática |
| `dashboard/` | componentes e estilos da tela |
| `relatorio/` | página pública dos painéis enviados pela Lily (`#/r/{token}`) |
| `components/` | `StatusBadge` e `SeloDeOrigem` |
