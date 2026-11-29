# Testar a Lily sem WhatsApp

O **simulador de WhatsApp** (a tela `#/simulador`, tarefa FE-03 do [`backlog-implementacao.md`](backlog-implementacao.md))
**saiu do painel** em novembro de 2026: o painel ficou só com a fila de conversas (Aguardando, Em atendimento e
Histórico). Para conversar com a Lily sem a Meta, use um destes caminhos:

| Caminho | Bom para | Como |
|---|---|---|
| **Telegram** | Demonstração e teste de ponta a ponta: mostra o gráfico, a planilha e o botão do painel | [`telegram.md`](telegram.md) |
| **WhatsApp pelo Twilio** | Mostrar a Lily no WhatsApp de verdade (sandbox) | [`twilio-whatsapp.md`](twilio-whatsapp.md) |
| **API de chat** | Testes rápidos e scripts, sem celular | Abaixo |

Conversas criadas pela API de chat aparecem no painel com o selo **Teste** (no banco a origem continua `SIMULADOR`).

## API de chat

`POST /api/chat/mensagens` recebe a mensagem como se viesse de um cliente: `{"telefone", "nome", "texto"}`. O servidor
reconhece o cliente pelo telefone (o mesmo telefone continua a mesma conversa) e o nome só vale na primeira mensagem.
A resposta traz o `status` da conversa, a `resposta` da Lily e os `anexos` (gráfico, planilha e link do painel); veja
"Testando pela API" em [`chatbot-lily.md`](chatbot-lily.md#testando-pela-api).

Ela só existe com `chat.api.habilitada=true` (perfil `dev`, ou `CHAT_API_HABILITADA=true`), fica desligada em `prod`
(ligue só numa demonstração) e **exige o login de um atendente**, com a sessão no cabeçalho `X-Auth-Token` e o token
CSRF em `X-XSRF-TOKEN` (veja [`autenticacao-atendentes.md`](autenticacao-atendentes.md)).

No PowerShell, com o backend em `dev` na porta 8080 e uma conta de atendente provisionada. O e-mail e a senha vêm de
variáveis de ambiente, para a senha não ficar no histórico do terminal:

```powershell
$api = 'http://localhost:8080'

# 1. Uma sessão e o token CSRF
$r = Invoke-WebRequest "$api/api/auth/csrf" -UseBasicParsing
$sessao = $r.Headers['X-Auth-Token']
$csrf = ($r.Content | ConvertFrom-Json).token

# 2. Entrar (a sessão muda no login, e o CSRF vem de novo)
$login = @{ email = $env:WXN_EMAIL; senha = $env:WXN_SENHA } | ConvertTo-Json
$r = Invoke-WebRequest "$api/api/auth/login" -Method Post -ContentType 'application/json' -Body $login -UseBasicParsing `
  -Headers @{ 'X-Auth-Token' = $sessao; 'X-XSRF-TOKEN' = $csrf }
$sessao = $r.Headers['X-Auth-Token']
$csrf = ((Invoke-WebRequest "$api/api/auth/csrf" -Headers @{ 'X-Auth-Token' = $sessao } -UseBasicParsing).Content |
  ConvertFrom-Json).token

# 3. Falar com a Lily como um cliente
function Enviar($texto) {
  $corpo = [System.Text.Encoding]::UTF8.GetBytes((@{ telefone = '81999990000'; nome = 'Cliente de teste'; texto = $texto } |
    ConvertTo-Json))
  $r = Invoke-WebRequest "$api/api/chat/mensagens" -Method Post -ContentType 'application/json; charset=utf-8' `
    -Body $corpo -UseBasicParsing -Headers @{ 'X-Auth-Token' = $sessao; 'X-XSRF-TOKEN' = $csrf }
  [System.Text.Encoding]::UTF8.GetString($r.RawContentStream.ToArray()) | ConvertFrom-Json
}
Enviar 'me manda o painel de vendas'
Enviar 'quero falar com um atendente'
```

A ida e a volta são em UTF-8 de propósito: sem isso, o PowerShell 5.1 (o que vem no Windows) estraga os acentos. Com o
padrão `CHATBOT_LLM=fake`, a Lily decide por regras e responde com textos prontos; para respostas da Gemini, veja
[`chatbot-lily.md`](chatbot-lily.md#configuração-variáveis-de-ambiente).
