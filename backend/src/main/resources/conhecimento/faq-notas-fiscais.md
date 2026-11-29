# Notas fiscais (conteúdo de exemplo)

## Nota fiscal rejeitada pela SEFAZ
A rejeição vem com um código e um motivo. Os mais comuns:
- Duplicidade de NF-e (código 204 ou 539): a nota com esse número já foi autorizada. Consulte a nota no portal antes de emitir de novo.
- Certificado digital vencido ou inválido: renove o certificado A1 e instale o novo no portal, em Configurações, Certificado.
- NCM ou CFOP inválido: corrija o cadastro do produto ou da operação no ERP e reenvie.
- Data de emissão fora do prazo: emita uma nota nova com a data de hoje.
Corrija o motivo e clique em "Reenviar" na nota rejeitada. Se o motivo não estiver nesta lista, ofereça abrir um chamado com o código da rejeição.

## SEFAZ fora do ar ou lenta
Quando a SEFAZ do estado está instável, as notas ficam "Em processamento". O portal tenta de novo sozinho a cada 10 minutos. Para não parar as vendas, dá para emitir em contingência (botão "Emitir em contingência"); depois que a SEFAZ volta, o portal transmite as notas sozinho.

## Cancelar uma nota fiscal
Pelo portal, a NF-e pode ser cancelada em até 24 horas depois da autorização (menu Notas, Cancelar), informando o motivo com pelo menos 15 caracteres. Depois desse prazo, o cancelamento depende da SEFAZ do estado e do contador da empresa. Para corrigir dados que não mudam valor nem destinatário, use a carta de correção.

## Carta de correção
A carta de correção (CC-e) corrige campos como endereço, transportadora e observações. Ela não corrige valores, quantidades, impostos nem o destinatário: nesses casos, cancele e emita uma nota nova. No portal: abra a nota, clique em "Carta de correção" e descreva a correção.

## Certificado digital vencendo
O portal avisa 30 dias antes de o certificado A1 vencer. Para renovar: compre o certificado novo na certificadora, baixe o arquivo .pfx e instale no portal em Configurações, Certificado, com a senha do certificado. Sem certificado válido, nenhuma nota é autorizada.
