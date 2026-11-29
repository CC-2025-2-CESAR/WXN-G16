# Acesso dos atendentes ao painel

O painel usa contas de atendentes com e-mail e senha. A senha nunca é gravada em texto puro: o backend guarda apenas um hash BCrypt na coluna `atendente.senha_hash`. As três pessoas fictícias criadas pelo perfil `demo` continuam sem senha e não conseguem entrar até uma conta ser provisionada.

## Criar contas de funcionários

Configure as variáveis abaixo no ambiente do backend (ou como segredos da plataforma de hospedagem) para criar uma conta:

| Variável | Conteúdo |
| --- | --- |
| `ATENDENTE_PROVISIONAR_NOME` | Nome que aparecerá no painel |
| `ATENDENTE_PROVISIONAR_EMAIL` | E-mail do funcionário |
| `ATENDENTE_PROVISIONAR_SENHA` | Senha inicial com pelo menos 12 caracteres |

As três devem ser definidas juntas. Inicie o backend para criar a conta e depois remova a senha da configuração. Para cadastrar outro funcionário, repita com outro e-mail; contas já provisionadas não têm a senha alterada ao reiniciar. Não coloque valores reais em `.env.example` nem no Git. Redefinição de senha ainda requer um fluxo administrativo próprio. Os nomes antigos `ATENDENTE_INICIAL_*` continuam aceitos por compatibilidade.

## Contrato HTTP da SPA

| Ação | Requisição | Resultado |
| --- | --- | --- |
| Obter proteção CSRF | `GET /api/auth/csrf` | `{ "token": "..." }` |
| Entrar | `POST /api/auth/login` com `{ "email": "...", "senha": "..." }` | Dados públicos do atendente e sessão |
| Ver sessão | `GET /api/auth/me` | Dados públicos do atendente ou `401` |
| Sair | `POST /api/auth/logout` | `204`, sessão invalidada |

A sessão vai no cabeçalho `X-Auth-Token`, **não em cookie**. O servidor devolve esse cabeçalho quando cria a sessão (no `GET /api/auth/csrf`) e quando troca o identificador (no login, para evitar fixation), e devolve ele **vazio** no logout. O frontend guarda o valor mais recente e o repete em toda chamada da API; um `401` fora do login quer dizer que a sessão não vale mais (venceu, saiu ou o backend reiniciou) e o frontend a descarta. Além disso, todo `POST`, `PUT`, `PATCH` ou `DELETE` leva o token CSRF no cabeçalho `X-XSRF-TOKEN`: obtenha um antes de entrar e de novo depois de entrar ou sair.

O painel guarda a sessão no `sessionStorage` da aba: recarregar a página mantém o login, fechar a aba o encerra. As sessões ficam na memória do backend e valem por 8 horas sem uso; reiniciar o backend (deploy, troca de variável) pede login de novo. O código está em `SessaoPorCabecalhoConfig` (backend) e `services/api.ts` (frontend).

As rotas `/api/fila`, `/api/atendentes`, `/api/conversas`, `/api/atendimentos`, `/api/historico` e a API de chat exigem login. Ao assumir, responder ou encerrar, o backend usa o ID da sessão e confere se a conversa pertence ao atendente; o navegador não escolhe outro ID. `/api/health`, login, CSRF, Actuator health, webhooks externos e os painéis públicos da Lily (`GET /api/publico/**`, protegidos pelo token aleatório do link) continuam acessíveis sem sessão. O modo local `?demo=1` do frontend usa dados fictícios no navegador e não é uma autenticação real.

## Origem do frontend e por que não usamos cookie

`CORS_ALLOWED_ORIGINS` deve conter apenas as origens exatas do frontend, separadas por vírgula (nunca `*`). No desenvolvimento, o padrão é `http://localhost:5173`. O CORS libera o cabeçalho `X-Auth-Token` nos dois sentidos (o navegador só deixa o JavaScript ler um cabeçalho da resposta se o servidor o expuser).

Em produção o frontend (`azurestaticapps.net`) e o backend (`azurewebsites.net`) são **sites diferentes**. Para o navegador, um cookie do backend usado pela página do frontend é um *cookie de terceiros*, e o Safari (inclusive no iPhone), o modo anônimo e vários bloqueadores não o enviam: o login dava `403`. Com a sessão no cabeçalho não há cookie de terceiros, e o login funciona em qualquer navegador. Um site de fora também não consegue usar a sessão, porque o navegador não põe esse cabeçalho sozinho num pedido (o que faria com um cookie).

## Antes do primeiro deploy

Sem nenhuma conta provisionada, o backend sobe, mas **ninguém consegue entrar no painel**. Antes de levar esta versão para a produção, defina no App Service as três variáveis `ATENDENTE_PROVISIONAR_*` (veja acima). Para continuar vendo as conversas que já estavam em atendimento, use o e-mail do atendente que as assumiu.

O envio da resposta ao cliente depende do canal. O Telegram e o WhatsApp do Twilio recebem a mensagem; o WhatsApp da Meta e as conversas de teste (criadas pela API de chat) só a registram no histórico, com `entregue: false` e um aviso retornado pela API. Veja `docs/ui-fila-atendimento.md`.
