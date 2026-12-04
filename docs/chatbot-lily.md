# Como a Lily decide o que fazer (intenção, triagem e encaminhamento)

Este documento descreve o caminho de uma mensagem, da entrada (Telegram, WhatsApp ou a API de chat) até a resposta, e
como ligar a LLM real. Código em `backend/src/main/java/br/com/wxnchatbot/backend/chatbot`, `ferramenta`, `relatorio`,
`service/ChatServico`, `service/OrquestradorConversaServico` e `llm`.

## O caminho de uma mensagem

```
canal (Telegram, WhatsApp pelo Twilio ou pela Meta, ou a API de chat)
  └─ ChatServico            acha o cliente pelo telefone, acha ou abre a conversa
       │                    (conversa parada é encerrada antes, veja "Quando a Lily encerra a conversa")
       └─ OrquestradorConversaServico   grava a mensagem do cliente
            ├─ conversa na fila? a Lily avisa que o cliente continua esperando (no máximo a cada 10 minutos)
            ├─ conversa com um atendente? só grava; quem responde é o atendente
            └─ conversa com a Lily → RoteadorDeIntencao
                 ├─ tem um pedido de chamado esperando "sim"? → InterpretadorDeConfirmacao
                 ├─ a Lily ofereceu um atendente? "sim" chama, "não" segue com ela
                 ├─ a Lily perguntou se pode ajudar em mais alguma coisa e o cliente disse "não"? → encerra
                 └─ senão → ClassificadorDeIntencao → intenção → ação
```

O **orquestrador** é quem grava as mensagens, abre o ticket quando a Lily encaminha e encerra a conversa quando a Lily
decide encerrar; o **roteador** só decide. A conversa passa a `AGUARDANDO_ATENDENTE` pelo `TicketServico` (que calcula a
urgência e o resumo), e entra na fila do dashboard.

## Intenções e ações

| Intenção | O que a Lily faz |
|---|---|
| `CONSULTAR_DEMANDA` | Acha o protocolo na mensagem (regex, nunca a LLM) e chama `ConsultaDemandaFerramenta`. Sem protocolo, procura a demanda pelo título ("a do relatório de vendas") ou mostra as demandas da empresa (as em aberto primeiro, no máximo cinco) |
| `CONSULTAR_DADOS` | Busca os números da empresa no portal da WXN e responde com eles, mais um gráfico, uma planilha e o link de um painel, conforme o pedido. Veja "Painéis, planilhas e links" |
| `ABRIR_CHAMADO` | Pede os detalhes (se a mensagem for vaga), mostra título e descrição e pergunta "Posso confirmar?". **Só abre depois de um "sim" claro**. Se o cliente já contou o problema antes, usa essa descrição |
| `DUVIDA` | Responde pela LLM com o prompt da Lily, os trechos da base de conhecimento que combinam com a pergunta e o contexto do cliente (veja "Base de conhecimento"). Se a LLM cair, responde com o trecho da base que mais combina, quando há um bom o bastante. Também cobre cumprimentos |
| `FALAR_COM_HUMANO` | O atendente é o **último recurso**: quem pede logo de cara, sem ter contado nada, ouve antes o que a Lily resolve na hora. Vai direto para a fila quem insiste (pede de novo), quem já contou o problema nesta conversa, quem relata algo grave (urgência alta) ou quem pede uma pessoa logo depois de a Lily oferecer |
| `ENCERRAR` | O cliente terminou. Despedida clara ("tchau", "era só isso", "pode encerrar", "não preciso de mais nada") encerra na hora; agradecimento ou "deu certo" ganha antes um "posso ajudar com mais alguma coisa?", e o "não" seguinte encerra. Veja "Quando a Lily encerra a conversa" |
| `FORA_DE_ESCOPO` | Recusa com gentileza (o texto vem do `Redator`, veja "Quem escreve as respostas") |
| `INCERTO` | Se a base de conhecimento tem a resposta, responde; senão pede para o cliente contar de outro jeito. Na segunda vez seguida **oferece** um atendente, e só chama se o cliente aceitar |

Quando é a Lily que não consegue ajudar (mensagem confusa duas vezes, demanda sem protocolo que ela não acha pelo nome,
resposta da LLM barrada pelo filtro), ela **pergunta** se pode chamar um atendente. "Sim", "pode chamar" ou "chama, por
favor" colocam a conversa na fila com o motivo da oferta; "não" faz a Lily pedir para o cliente contar de outro jeito;
qualquer outro pedido segue o caminho normal.

Abaixo do limiar de confiança (`chatbot.intencao.limiar-confianca`, 0,7) qualquer intenção vira `INCERTO`.

### Quando a Lily pede detalhes antes de propor o chamado

"Preciso de ajuda com aquele problema do relatório" é vago: abrir um chamado com isso só dá trabalho a quem recebe. Por
isso a Lily pergunta "Me conta o que está acontecendo" antes de mostrar o resumo, e basta **um** destes dois olhares
achar pouco para ela perguntar:

* as palavras (`DetalhesDoChamado`): conta palavras que dizem alguma coisa, sem artigos, pedidos de ajuda, "aquele
  problema", "sistema" e afins. Menos de 3 = vago. Vale para as regras e é o que sobra quando o Gemini falha;
* o Gemini, que devolve `descricaoSuficiente` (verdadeiro/falso) junto com a intenção.

Depois de perguntar uma vez, ela aceita o que o cliente mandar. A lista de palavras e o limite de 3 são pontos de
partida: ajuste com mensagens reais (tarefa IA-07).

### Por que o chamado não passa pela LLM

Abrir um chamado grava na API da WXN. Por isso o "sim" é interpretado por regras (`InterpretadorDeConfirmacao`): só vale
uma mensagem feita *apenas* de palavras de concordância ("sim", "pode abrir", "isso mesmo"). "Ok, mas qual o prazo?" não
confirma; qualquer "não", "cancela" ou "deixa" cancela. O pedido pendente vale 10 minutos (`PedidosDeChamadoPendentes`).

## Painéis, planilhas e links (`CONSULTAR_DADOS`)

"Me manda o painel de vendas" ou "quero a planilha das faturas dos últimos 3 meses": o `ExtratorDePedidoDeDados` acha o
assunto, o formato e o período (com o Gemini, o classificador também devolve `assunto`, `formatos` e `meses`). Sem uma
pista de que o cliente quer ver dados (painel, relatório, gráfico, planilha, "quantos"…), a mensagem não vira consulta;
faturas e serviços contratados dispensam a pista. Quem fala de demanda, protocolo ou andamento ("o andamento da
integração de notas") continua na consulta de demanda.

* **Assuntos** (`AssuntoDosDados`): vendas faturadas, disponibilidade do sistema, sincronizações com o ERP, notas
  fiscais emitidas, chamados de suporte, usuários ativos no portal, faturas e serviços contratados. Sem assunto, a Lily
  pergunta qual.
* **Formatos** (`FormatoDaResposta`): `GRAFICO` (PNG), `PLANILHA` (XLSX) e `PAINEL` (link). Os indicadores vão com
  gráfico, a não ser que o cliente peça só a planilha; o link do painel vai sempre; serviços contratados não têm gráfico.
* **Período:** os últimos 2 a 12 meses (6 quando o cliente não diz) **ou meses escolhidos**: "só o mês passado", "as
  vendas de março", "compare novembro com fevereiro" (até 6 meses). "Último mês" e "mês passado" são o mês anterior ao
  atual; "este mês" é o atual; mês sem ano é o mais recente que não está no futuro. O Gemini devolve os meses em
  `mesesEspecificos` (o prompt leva a data de hoje) e as regras completam o que ele esquecer.
* **Comparação:** com meses escolhidos, a Lily busca só eles (gráfico, planilha e painel só com esses meses), diz o valor
  de cada um e, com dois meses, a diferença em valor e em porcentagem, calculada no código. Mês no futuro ou mais antigo
  que os 24 meses que a API guarda é avisado ("Não tenho dados de março de 2027").
* **Continuação:** quem pede outro período sem repetir o assunto ("e do último ano?", "agora compare novembro com
  fevereiro") continua no assunto do último relatório da conversa, mesmo que a mensagem tenha sido classificada como
  dúvida. Frase longa que só cita um mês ("o sistema caiu em novembro, o que houve?") não conta.

### Dados gerados na hora (com o Gemini)

Com `CHATBOT_LLM=gemini`, quem responde o pedido de dados é o `GeradorDeRelatorioComLlm`: o Gemini gera na hora o dado
que o cliente pediu, seja qual for (outra métrica, comparação, "por produto", "por região", previsão), num JSON com
título, unidade, categorias e séries, e o código monta o relatório (gráfico, planilha e painel) com ele. Assim a
conversa não fica presa aos assuntos e períodos que o código conhece.

Para a Lily não se contradizer:

* o que o portal já tem sobre o assunto (as vendas mês a mês, as faturas, a disponibilidade...) vai no prompt como
  **dado oficial**, e o prompt manda usar esses valores e fazer detalhamentos somarem o total oficial;
* o código confere: um mês que existe no portal fica com o valor de lá, mesmo que o Gemini tenha escrito outro;
* o texto do Gemini só vai para o cliente se todos os números dele saírem dos dados (um valor, o total, a média, a
  diferença ou a variação entre dois valores, a parte no total; "R$ 346 mil" arredondado também vale). Senão, o código
  escreve o resumo a partir dos dados, e o texto sempre bate com o gráfico.

Pedido vago demais vira uma pergunta ("Você quer ver as vendas, as faturas ou outro dado?"). Se o Gemini cair ou
devolver algo inválido, a Lily usa a consulta de sempre, descrita acima.

Os números oficiais vêm do portal do cliente (`PortalDoClienteGateway`; hoje a API simulada em `/mock/wxn/portal`, com
valores fictícios que não mudam dentro do mês). Na consulta de sempre a resposta leva os números exatos: se o Gemini
mudar um número do rascunho, vale o rascunho.

O relatório fica guardado (tabela `relatorio`) com um token aleatório que vence em 30 dias. Quem tem o link vê, sem
login, como num link compartilhado:

| Endereço | O que é |
|---|---|
| `#/r/{token}` (frontend) | O painel: gráfico interativo (com os botões "Ver como"), tabela e botões para baixar |
| `GET /api/publico/relatorios/{token}` | Os dados do painel, em JSON (com `tipoDeGrafico`, `tiposPossiveis` e `emSequencia`) |
| `GET /api/publico/relatorios/{token}/grafico.png` | O gráfico em imagem; com `?tipo=PIZZA`, em outro desenho que sirva aos dados |
| `GET /api/publico/relatorios/{token}/planilha/{nome}.xlsx` | A planilha |

Cada canal entrega do seu jeito: o **Telegram** manda o gráfico como foto, a planilha como documento e um botão "Abrir
painel completo" (se a foto ou a planilha não sair, a Lily avisa e aponta o painel); o **WhatsApp pelo Twilio** manda o
link do painel no texto e o gráfico e a planilha como mídia (o Twilio baixa os arquivos pelo endereço público do
backend); a **API de chat** devolve a lista `anexos`, e o painel do atendente mostra os mesmos anexos na conversa.

### O desenho do gráfico

O gráfico tem seis desenhos (`TipoDeGrafico`). Sem pedido do cliente, a Lily escolhe pelo formato dos dados:

| Desenho | Quando a Lily escolhe sozinha |
|---|---|
| Número | Um valor só ("as vendas de novembro"): o número grande e, em cartões menores, a meta e as outras séries |
| Comparação | Dois valores de uma série ("compare novembro com fevereiro"): a diferença em destaque e uma barra para cada |
| Barras | Até 6 meses ou semanas; também nomes com mais de uma série ou com valor negativo |
| Linha | Mais de 6 meses ou semanas, ou porcentagem no tempo: 98% a 100% pede um eixo que não começa no zero, e barra cortada engana o olho |
| Ranking | Nomes (produtos, regiões), do maior para o menor |
| Pizza | Nunca no automático: só quando o cliente pede (ou o Gemini sugere), e só com partes de um total (valores que se somam, ou porcentagens que fecham 100%) |

* **Pedir no chat:** "em pizza", "gráfico de linha", "ranking", "do maior para o menor"
  (`ExtratorDePedidoDeDados.tipoDeGrafico`). "Linha", "barras" e "pizza" só contam perto de palavras de gráfico: "linha
  de produto", "código de barras" e "vendas de pizza" não pedem desenho. Com dois citados vale o último ("troca a pizza
  por barras"); o negado e o que vem depois de "em vez de" não contam.
* **Trocar depois:** logo depois de um relatório, uma mensagem curta ("e em pizza?", "outro gráfico", "mostra de outro
  jeito") manda os mesmos dados no outro desenho, sem LLM e sem gerar números de novo
  (`RoteadorDeIntencao.trocarDeGrafico`). "Outro gráfico" passa para o próximo da lista: o automático primeiro, depois
  os que mais combinam (no tempo, linha e barras; com nomes, ranking e barras). Outro assunto, outro período, um
  detalhamento ("em pizza por região") ou a planilha fazem um pedido novo.
* **Desenho que não serve:** a Lily não distorce o dado (pizza de porcentagens que não somam 100%, linha ligando
  produtos). Na troca, ela explica o motivo e oferece os que servem; no pedido junto com os dados, manda no automático e
  avisa ("Esse dado não fica bem em pizza, então mandei em barras").
* **Com o Gemini:** o JSON gerado traz `grafico`, a sugestão de desenho. Vale o pedido do cliente; sem pedido, a
  sugestão, se servir aos dados ("barras" conta como "tanto faz"); senão, o automático.
* **No painel da web:** os botões "Ver como" trocam o desenho na hora, entre os que servem aos dados, e "Baixar imagem
  do gráfico" baixa no desenho que está na tela (`grafico.png?tipo=...`). O JSON público traz `tipoDeGrafico` (o
  desenho do relatório), `tiposPossiveis` (os que servem, o automático primeiro) e `emSequencia` (os pontos seguem o
  tempo, e o mais recente vem destacado).

O desenho fica guardado no conteúdo do relatório; os relatórios de antes dele usam o automático. A imagem (`GraficoPng`)
e o painel (`frontend/src/relatorio/graficos/`) desenham os seis com as mesmas regras de escala, cor e formato de
número, para a foto do chat e o painel mostrarem a mesma coisa.

## Base de conhecimento (RAG)

Os arquivos `backend/src/main/resources/conhecimento/*.md` são o que a Lily sabe: `base-wxn.md` (quem é a WXN, os
serviços e o que a Lily faz) e um arquivo por tema (acesso ao portal, integração com o ERP e o Protheus, notas fiscais,
uso do sistema, financeiro e suporte). Cada arquivo é dividido nas suas seções `## `.

Para cada dúvida, o `BaseDeConhecimento` escolhe o que vai no prompt (o "R" do RAG):

* `base-wxn.md` vai sempre;
* das outras seções vão as 5 que mais combinam com a pergunta, pelo **BM25** (o ranking clássico dos buscadores: conta
  as palavras da pergunta em cada trecho e dá mais peso às palavras raras). As palavras são comparadas sem acento, sem o
  plural e pelos 5 primeiros caracteres ("notas" e "nota fiscal" combinam), e palavras vazias ("de", "para", "como") não
  contam;
* uma base pequena (até 6.000 caracteres) vai inteira, sem busca;
* um trecho com pontuação a partir de 4,0 "responde de verdade" à pergunta: é ele que a Lily usa sozinha quando a
  mensagem é confusa (`INCERTO`) ou quando a LLM cai.

Junto vai o contexto do cliente (`ContextoDoCliente`): a empresa, os serviços contratados e as 5 demandas mais
recentes, buscados na API da WXN e guardados por 5 minutos. Se a API não responder, a Lily segue sem eles.

Para ensinar algo novo à Lily, crie ou edite um `.md` em `conhecimento/` com seções `## ` curtas, uma por assunto,
usando as palavras que o cliente usaria. Não precisa mudar código.

## Os classificadores

`ClassificadorDeIntencao` tem duas implementações, escolhidas por `chatbot.llm`:

* **`fake`** (padrão): só `ClassificadorPorRegras` (palavras-chave) e `LlmClientFake` (resposta fixa). Não gasta cota.
* **`gemini`**: `ClassificadorComLlm`. **Toda** mensagem vai ao Gemini, que devolve um JSON
  `{intencao, confianca, descricaoSuficiente}`. Não há atalho por palavra-chave antes dele: um atalho decidia "consultar
  demanda" só porque a frase tinha "protocolo", mesmo numa pergunta como "para que serve esse protocolo?". Se o Gemini
  falhar ou devolver algo inválido, valem as regras (`ClassificadorPorRegras`).

## Quem escreve as respostas

O código decide **o que** a Lily faz e traz os **fatos** (protocolo, status, datas, título do chamado) num rascunho. Quem
escolhe as **palavras** é o `Redator`, também escolhido por `chatbot.llm`:

* **`fake`**: `RedatorPorModelos` devolve o rascunho, os textos prontos de `RoteadorDeIntencao`. É o que os testes usam.
* **`gemini`**: `RedatorComLlm` pede ao Gemini que escreva a mensagem a partir do rascunho, acompanhando o assunto da
  conversa. As dúvidas (`DUVIDA`) já eram escritas pelo Gemini com a base de conhecimento.

O Gemini não pode mudar os fatos. Se o texto dele perder um protocolo, uma data, um status ou um título entre aspas do
rascunho, citar um protocolo que não está nele, deixar de perguntar quando o rascunho pergunta (a confirmação do chamado),
vier vazio ou passar de 800 caracteres, vale o rascunho. Se o Gemini estiver fora do ar, também. Assim os dados continuam
vindo só das ferramentas, e a conversa nunca para por falha da LLM.

Como o texto da Lily deixou de ser fixo, o roteador não reconhece mais "a pergunta que ela acabou de fazer" pelo texto:
ele guarda em memória que pediu o protocolo ou os detalhes, e só vale para a **próxima** mensagem do cliente.

**Custo:** com `gemini`, cada mensagem gasta **duas chamadas** (classificar e escrever). O "sim" e o "não" da confirmação
de um chamado gastam uma só, porque quem os interpreta é o código. Confira a cota do plano grátis antes de uma
demonstração longa.

Dá para trocar por outro classificador (por exemplo um modelo próprio para decisões, como o Jev) implementando
`ClassificadorDeIntencao` e marcando o bean como `@Primary`. O roteador não muda.

## Filtro de saída e plano B

- A resposta livre da LLM (caso `DUVIDA`) passa pelo `FiltroDeSaida` antes de ir para o cliente. Ela é barrada se repetir uma linha do prompt de sistema ou se prometer uma ação que a Lily não faz sozinha (por exemplo, "abri o chamado" ou "vou abrir um chamado"). As demais respostas vêm de texto pronto do código e não passam pelo filtro.
- Se a resposta for barrada, a Lily usa o trecho da base de conhecimento que mais combina com a pergunta; sem um bom o bastante, ela oferece um atendente (só chama se o cliente aceitar).
- Se a LLM falhar ou demorar (`LlmIndisponivelException`) e não houver trecho da base para a pergunta, a Lily pede para o cliente mandar de novo daqui a pouco. A conversa **não** vai para a fila por isso: um soluço do Gemini não pode mandar todo mundo para um atendente.

## Quando a Lily encerra a conversa

* **O cliente terminou**: veja a intenção `ENCERRAR`. O resumo do encerramento fica "Encerrada pela Lily: o cliente
  terminou…" e, no histórico do painel, o atendente aparece como "Lily (assistente virtual)".
* **A conversa ficou parada**: só é olhada quando o cliente volta a escrever (nada é encerrado sozinho, então as
  conversas de demonstração na fila continuam lá). Com a Lily, depois de `CHATBOT_ENCERRAR_APOS_INATIVIDADE` (12 horas)
  sem mensagem; na fila ou com um atendente, depois de `ATENDIMENTO_DEVOLVER_A_LILY_APOS` (24 horas) sem ninguém da equipe
  responder (contando do pedido de atendente, da hora em que o atendente assumiu e da última fala dele). A Lily encerra a
  conversa velha com o motivo no resumo (o ticket fica resolvido) e atende a mensagem numa conversa nova. Sem isso, quem
  ficou com um atendente que não voltou não recebia mais resposta nenhuma.
* Enquanto a conversa espera na fila, cada mensagem do cliente recebe "Recebi sua mensagem! Você continua na fila…", no
  máximo uma vez a cada 10 minutos. Com um atendente, a Lily fica quieta.

## Configuração (variáveis de ambiente)

| Variável | Padrão | Para que serve |
|---|---|---|
| `CHATBOT_LLM` | `fake` | `fake` ou `gemini` |
| `GEMINI_API_KEY` | vazio | Chave do Google AI Studio. Obrigatória com `CHATBOT_LLM=gemini`. **Nunca vai para o repositório** |
| `GEMINI_MODELO` | `gemini-3.5-flash-lite` | Modelo usado |
| `GEMINI_NIVEL_DE_PENSAMENTO` | `low` | Nível de raciocínio do Gemini 3 (menos = mais rápido). Vazio desliga o campo |
| `CHAT_API_HABILITADA` | `false` (`true` no perfil `dev`) | Liga `POST /api/chat/mensagens` e `POST /api/conversas/{id}/mensagens` |
| `CHAT_EMPRESA_PADRAO` | vazio (`Empresa Demonstração` no perfil `dev`) | Empresa onde entram telefones ainda sem cadastro. Vazio = só atende telefones cadastrados |
| `CHAT_EMPRESA_PADRAO_ID` | vazio (`00000000-0000-0000-0000-000000000001` no perfil `dev`) | Id da empresa padrão. Quando definido, vale no lugar do nome e a empresa é criada com esse id se não existir. No `dev` é o id que a API simulada da WXN conhece |
| `WXN_API_BASE_URL` | o mock do próprio backend no `dev` | Onde a Lily busca demandas, chamados e os dados dos painéis. Obrigatória em `prod`; veja [`integracao-wxn.md`](integracao-wxn.md) |
| `RELATORIOS_VALIDADE` | `30d` | Por quanto tempo vale o link de um painel enviado pela Lily |
| `RELATORIOS_URL_DO_PAINEL` | a primeira origem de `CORS_ALLOWED_ORIGINS` | Endereço do frontend usado nos links `#/r/{token}` |
| `CHATBOT_ENCERRAR_APOS_INATIVIDADE` | `12h` | Conversa com a Lily parada por mais que isso é encerrada quando o cliente volta a escrever |
| `ATENDIMENTO_DEVOLVER_A_LILY_APOS` | `24h` | Conversa na fila ou com atendente sem resposta da equipe por mais que isso volta para a Lily (numa conversa nova) |

A API de chat exige o login de um atendente e cada chamada pode gastar a cota da LLM, por isso fica desligada em
produção. No perfil `prod,demo` ela fica ligada (o `demo` traz o `dev`): desligue com `CHAT_API_HABILITADA=false` se for
expor com Gemini.

## Testando pela API

O passo a passo (entrar, pegar o token CSRF e mandar mensagens como um cliente) está em
[`simulador-chat.md`](simulador-chat.md). O corpo é `{"telefone", "nome", "texto"}`; o mesmo telefone continua a mesma
conversa. A resposta traz:

* `status`: `COM_CHATBOT` enquanto a Lily atende, `AGUARDANDO_ATENDENTE` quando ela encaminhou (a conversa já aparece em
  `GET /api/fila`), `ENCERRADA` quando ela encerrou (a próxima mensagem abre outra conversa);
* `resposta`: o texto da Lily, ou `null` quando a conversa está com um atendente (a mensagem do cliente só fica gravada)
  ou na fila e a Lily já avisou há menos de 10 minutos;
* `anexos`: o que a Lily mandou junto (`tipo` `GRAFICO`, `PLANILHA` ou `PAINEL`, `titulo`, `caminho` público e `token`).

Os protocolos de exemplo (`WXN-2026-0001` a `0003`) só aparecem para clientes da empresa de id
`00000000-0000-0000-0000-000000000001`, a empresa padrão do perfil `dev`. Um telefone já cadastrado em outra empresa
(por exemplo, os da demonstração criada antes dessa configuração existir) recebe "não encontrei a demanda"; veja
[`docs/integracao-wxn.md`](integracao-wxn.md).

## Limitações conhecidas

* A resposta do atendente chega ao cliente pelo Telegram e pelo WhatsApp do Twilio; pelo WhatsApp da Meta ainda não sai.
* A base de conhecimento usa o que a WXN publica no site e respostas genéricas de suporte. Faltam o manual da WXN e os
  dados reais (horários, prazos, preços), e os números dos painéis são fictícios até existir a API de verdade.
* A busca da base compara palavras, não sentidos: uma palavra que não aparece em nenhuma seção não ajuda a achar o
  trecho (por isso a seção "Não consigo entrar no portal" fala em "entrar", "logar" e "login"). Escreva as seções com as
  palavras que o cliente usa.
* O pedido de chamado pendente e a lista de mensagens do WhatsApp já vistas ficam em memória: reiniciar o backend os perde.
* O limiar 0,7 e o texto do prompt de classificação são pontos de partida. Calibre com mensagens reais em português
  (tarefa IA-07 do backlog).
