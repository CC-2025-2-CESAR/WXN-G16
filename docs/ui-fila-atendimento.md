# Tela da fila de atendimento

A tela (em `frontend/src/dashboard`) mostra as conversas que aguardam um
atendente humano e deixa o atendente abrir, assumir e encerrar cada uma. Ela
consome o `FilaConversasServico` por REST; o contrato está em
[`api/fila-conversas.openapi.yaml`](api/fila-conversas.openapi.yaml).

## Como subir

1. **Banco:** o PostgreSQL local do [README](../README.md) (banco
   `wxn_chatbot`, usuário `wxn_user`). As tabelas são criadas pelo Flyway
   quando o backend sobe.

2. **Backend** com o perfil `demo`, que cria dados fictícios:

   ```bash
   cd backend
   ./mvnw spring-boot:run -Dspring-boot.run.profiles=demo
   ```

   No PowerShell: `./mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=demo"`.

3. **Frontend**, em outro terminal:

   ```bash
   cd frontend
   npm install
   npm run dev
   ```

   Abra `http://localhost:5173`. O frontend procura o backend em
   `http://localhost:8080`; para outro endereço, defina `VITE_API_URL` em
   `frontend/.env`. Se o frontend não rodar na porta 5173, o backend precisa
   liberar a origem dele em `CORS_ALLOWED_ORIGINS`.

### Dados de demonstração

Só o perfil `demo` cria dados (sem ele, nada é inserido). São todos fictícios:
a "Empresa Demonstração", três atendentes (Ana Martins, Carla Nogueira, que
está **indisponível** para mostrar a regra, e Paulo Mendes) e dez conversas,
sendo sete na fila com horários de pedido diferentes, duas ainda com o chatbot
e uma já encerrada. Os tickets da fila são abertos pelo `TicketServico`, como
no fluxo real, então a urgência sai das mensagens do cliente: dois casos de
urgência alta, dois de média e três de baixa.

A criação acontece uma vez: se a "Empresa Demonstração" já existe, o backend
não cria nada de novo. Conversas assumidas ou encerradas não voltam para a
fila, então, para repetir a demonstração do zero, recrie o banco.

Junto vem a **vitrine da Lily** (`VitrineDaLily`): quatro conversas que mostram
o que ela faz sozinha, com os dados de exemplo da empresa. Carolina Prado pede
as vendas (gráfico e link do painel), Eduardo Lins a planilha das notas fiscais
e Larissa Campos a segunda via da fatura; as três terminam encerradas pela
Lily e ficam no **Histórico**. Bruno Tavares vê o gráfico de disponibilidade e
depois pede uma pessoa, então fica na fila. Diferente do resto, cada conversa
da vitrine é criada se ainda não existir (pelo telefone): um banco que já tinha
a demonstração, como o de produção, ganha as que faltam na próxima subida. Os
links dessas conversas valem um ano.

## O que a tela faz

A página é a **Fila de conversas**, com três abas: **Aguardando**, **Em atendimento** (as conversas do atendente) e
**Histórico** (as encerradas). As teclas `1`, `2` e `3` trocam de aba, `/` vai para a busca e `?` mostra os atalhos.

- **Indicadores no topo**, todos clicáveis: "Aguardando agora" (com quantos casos de cada urgência) leva à fila; "Maior
  espera" abre a conversa que espera há mais tempo; "Espera média" ordena a fila por tempo de espera (e volta para a
  ordem por urgência); "Em atendimento por você" leva às suas conversas.
- **Menu da central** (o bloco "WXN Tecnologia · Central de atendimento" na lateral; no celular, o botão no topo): mostra
  se o backend está no ar, leva às abas, aos atalhos e à conta, e tem o "Sair da central".
- Lista a fila (`GET /api/fila`) da mais urgente para a menos urgente (e por ordem de chegada entre iguais), ao abrir, no
  botão de atualizar e a cada 15 segundos. Os filtros **Todas**, **Alta**, **Média** e **Baixa** mostram quantos casos
  há de cada urgência e filtram a lista; a busca procura por nome, telefone ou motivo.
- Abre uma conversa e mostra as mensagens trocadas com a Lily (`GET /api/fila/{conversaId}`), com os **anexos** que ela
  mandou: o gráfico, a planilha para baixar e o link do painel completo.
- O atendente assume a conversa como ele mesmo: a sessão diz quem está logado
  (`POST /api/fila/{conversaId}/assumir`).
- Encerra uma conversa assumida (`POST /api/conversas/{conversaId}/encerrar`).
- No painel de uma conversa **em atendimento** há um campo para responder ao cliente. Enter envia, Shift+Enter quebra a
  linha, o limite é de 4000 caracteres e o campo fica desabilitado enquanto a mensagem é enviada
  (`POST /api/conversas/{conversaId}/atendimento/mensagens`, corpo `{"texto": "..."}`). A mensagem aparece na hora no
  histórico. Se a resposta vier com `entregue = false`, a mensagem ficou salva mas não chegou ao cliente, e o painel mostra
  o `aviso` acima do campo; se o envio falhar, o painel mostra o erro e **mantém** o texto digitado. Numa conversa que
  ainda está na fila o campo não aparece: é preciso assumir antes.
- O histórico de uma conversa em atendimento se atualiza sozinho a cada 3 segundos
  (`GET /api/conversas/{conversaId}/atendimento/mensagens`), com as mensagens novas do cliente e as do atendente. A
  atualização só roda com a aba visível; se o servidor ficar fora do ar, as mensagens já mostradas continuam na tela e
  aparece um aviso discreto até a conexão voltar. Se o servidor responder `404` ou `409` (a conversa saiu do
  atendimento), a atualização para e o campo de resposta é desabilitado. A tela só rola sozinha para as mensagens novas
  se o atendente já estava perto do fim da conversa.
- Quando o servidor recusa algo (conversa já assumida, atendente indisponível,
  conversa que sumiu), mostra o `detail` da resposta e recarrega a fila.
- Mostra um **selo de origem** ao lado do cliente, na lista e no detalhe, para ninguém confundir um teste com um cliente
  de verdade: **Demonstração** (contorno tracejado: dados fictícios do perfil `demo`), **Teste** (conversa criada por
  alguém do grupo pela API de chat; no banco a origem é `SIMULADOR`), **WhatsApp** e **Telegram** (clientes reais, cada um pelo
  seu canal; o cliente do Telegram aparece como "Telegram #id", porque não tem telefone). A origem é gravada quando a
  conversa é aberta (`conversa.origem`) e não muda depois; as conversas que já existiam antes da coluna contam como
  demonstração.

As regras vêm do backend: a fila segue a urgência e, entre iguais, a ordem de chegada, só atendente
disponível assume e, se dois assumem a mesma conversa ao mesmo tempo, um
consegue e o outro recebe `409`.

## No celular e em telas menores

Até 760 px de largura, a lateral vira uma barra no topo com o logo e o menu da central; os indicadores ficam em duas
colunas e os quatro filtros de urgência dividem a largura. Entre 761 px e 1100 px, a lateral vira um trilho só com os
ícones. Os movimentos (abas, menu, números dos indicadores) respeitam o "reduzir movimento" do sistema.

## Limitações conhecidas

- A transferência para outro atendente não existe; fica para a próxima história.
- A atualização é por consulta periódica (15 s na fila, 3 s no histórico da conversa em atendimento), sem tempo real.
- O texto digitado no campo de resposta só existe na memória da página: trocar de conversa ou recarregar descarta o rascunho.
