# Integração com o ERP (conteúdo de exemplo)

## Pedido ou cadastro não aparece no ERP
A integração sincroniza a cada 15 minutos. Antes de tudo:
1. Espere o próximo ciclo (até 15 minutos depois de salvar no portal).
2. No portal, abra o registro e veja o selo de sincronização: "Sincronizado", "Na fila" ou "Com erro".
3. Se estiver "Com erro", clique no selo para ver a mensagem: na maioria das vezes falta um campo obrigatório no ERP (CNPJ, código do produto ou condição de pagamento).
4. Corrija o campo e clique em "Reenviar".
Se o erro continuar depois de reenviar, ofereça abrir um chamado com o número do registro e a mensagem de erro.

## Integração parou de sincronizar
Sinais: nada novo chega ao ERP há mais de 30 minutos. Confira:
1. No painel de sincronizações (a Lily pode mandar o painel), se as falhas subiram no dia.
2. Se o ERP está no ar: com o ERP fora, a integração guarda os dados na fila e reenvia sozinha quando ele volta.
3. Se a senha do usuário de integração no ERP foi trocada ou venceu: isso derruba todas as sincronizações.
Com o ERP no ar e a fila parada há mais de 1 hora, é caso urgente: ofereça abrir um chamado de prioridade alta ou chamar um atendente.

## Registro duplicado no ERP
Duplicidade costuma acontecer quando o mesmo pedido é reenviado manualmente antes de o primeiro ciclo terminar. Não apague nada no ERP sem orientar o financeiro. Anote os dois números e ofereça abrir um chamado: a equipe confere qual manter e ajusta a integração.

## Horário e frequência das sincronizações
Pedidos, clientes e estoque sincronizam a cada 15 minutos, 24 horas por dia. O financeiro (títulos e baixas) sincroniza de hora em hora. Na virada do mês, o primeiro ciclo após a meia-noite pode levar até 40 minutos por causa do volume.

## Integração com outro ERP além do Protheus
A WXN integra qualquer ERP (por API ou por troca de arquivos). Para uma integração nova, ofereça um atendente da equipe comercial, que faz o diagnóstico.
