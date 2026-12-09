# Nossas Finanças 💑

Um app de finanças só de vocês dois. O app fica no **GitHub Pages** e os dados num **repositório privado**. Não precisa de servidor nem de mensalidade.

## O que tem na versão 1

- **Rendas**: o salário líquido de cada um, com histórico de aumentos.
- **Divisão proporcional ao salário** (padrão). Também dá pra dividir meio a meio ou marcar como gasto "só de um".
- **Lançamento rápido** pelo botão `+`: valor, categoria, quem pagou, forma de pagamento e divisão.
- **Cartões de crédito** de cada um: compras parceladas vão sozinhas pra fatura certa, de acordo com o dia de fechamento.
- **Despesas fixas** (aluguel, internet...): aparecem como pendentes todo mês, e é só tocar em "Paguei".
- **Acerto entre vocês**: mostra quem deve quanto pra quem, com botão pra registrar o Pix do acerto.
- **Reservas**: quanto cada um tem guardado, mais a reserva do casal.
- **Funciona offline**: lançamentos sem internet ficam na fila e sobem quando a conexão voltar.
- Cada alteração vira um **commit** no repositório de dados, então vocês têm histórico completo e backup.

## Como instalar (uns 10 minutos, uma vez só)

### 1. Repositório dos dados (PRIVADO)
1. No GitHub, vá em **New repository**.
2. Nome: `financas-dados`, visibilidade **Private** e marque **Add a README file**.
3. Clique em **Create**. O app cria o `data.json` sozinho no primeiro uso.

### 2. Repositório do app (público, só o código)
O código não tem nenhum dado nem senha, então pode ser público. O GitHub Pages é grátis em repositório público.
1. Crie outro repositório chamado `financas-app`, com visibilidade **Public**.
2. Clique em **Add file → Upload files** e envie **todos os arquivos desta pasta**.
3. Vá em **Settings → Pages → Source: Deploy from a branch**, escolha a branch `main` e a pasta `/ (root)`, e clique em **Save**.
4. Em 1 ou 2 minutos o app estará em **https://marcelom1.github.io/financas-app/**.

### 3. Tokens de acesso (um por celular)
1. Vá em **Settings → Developer settings → Personal access tokens → Fine-grained tokens → Generate new token**.
2. Nome: `financas-celular-eu`. Em Expiration, escolha até 1 ano (depois é só gerar outro).
3. Em **Repository access**, marque **Only select repositories** e escolha `financas-dados`.
4. Em **Permissions → Repository permissions → Contents**, escolha **Read and write**.
5. Gere o token e copie (começa com `github_pat_`).
6. Repita para criar o `financas-celular-ela`. Assim, se um celular for perdido, você revoga só aquele token.

> A sua namorada não precisa de conta no GitHub: o celular dela usa um token criado na sua conta.
> Se no futuro ela quiser ter conta própria, é só adicioná-la como colaboradora do `financas-dados` e ela gera o próprio token.

### 4. No celular
1. Abra o endereço do app.
2. Para instalar na tela inicial:
   - **iPhone (Safari):** Compartilhar → **Adicionar à Tela de Início**.
   - **Android (Chrome):** menu ⋮ → **Instalar app**.
3. Preencha o seu usuário do GitHub, `financas-dados` e o token, e toque em **Conectar**.
4. Em **Ajustes**: coloque os nomes, escolha "quem está usando este celular", cadastre os salários, os cartões (dia de fechamento e vencimento) e as despesas fixas.

Para só conhecer o app antes, use o botão **"Só testar (modo demonstração)"**. Ele usa dados de exemplo salvos só no aparelho.

## Lançar a partir da notificação ou do print

No botão **+** há dois atalhos:
- **📋 Colar notificação**: cole o texto da notificação ou do SMS do banco. O app preenche valor, estabelecimento, cartão (pelo final), parcelas, data e categoria.
- **📷 Ler print**: escolha um print da notificação ou do comprovante. O app lê o texto da imagem (precisa de internet).

Para o app reconhecer de qual cartão é a compra, cadastre os **4 últimos dígitos** de cada cartão em Ajustes → Cartões.

### Android
- **Compartilhar**: com o app instalado, ele aparece na lista de "Compartilhar". Mande pra ele um SMS ou um print.
- **Automático com MacroDroid** (grátis): crie uma macro com gatilho **Notificação recebida** (app do banco, texto contém `R$`) e ação **Abrir site/URL**:
  `https://marcelom1.github.io/financas-app/?texto=` + título e texto da notificação.
  Coloque `&auto=1` no fim para lançar direto, sem confirmar. Dá pra ajustar o lançamento depois, no Extrato.

### iPhone
- O iOS não deixa apps lerem as notificações, então use o **📷 Ler print**.
- Para compras com **Apple Pay**, use o app Atalhos: **Automação → Transação** (escolha os cartões) → ação **Abrir URLs**:
  `https://marcelom1.github.io/financas-app/?valor=[Valor]&desc=[Estabelecimento]&cartao=[Cartão]`
  Se o link abrir no Safari em vez do app instalado, conecte o app no Safari uma vez (mesmo usuário, repositório e token).

### Parâmetros aceitos no link
`valor`, `desc`, `cartao` (nome ou final), `parcelas`, `texto` (notificação inteira) e `auto=1` (salva direto).

## Como funciona a conta

- **Proporcional:** se um ganha R$ 6.000 e o outro R$ 4.000, um gasto de R$ 100 fica R$ 60 / R$ 40.
  O app usa o salário vigente no mês do gasto, então um aumento não muda os meses anteriores.
- **Acerto:** se a Ana pagou o mercado (proporcional), o Bruno fica devendo a parte dele pra Ana, e vice-versa. O app compensa tudo e mostra um único valor.
- **Parcelas no cartão:** cada parcela entra no mês da fatura em que cai. O acerto só conta as parcelas que já foram faturadas até o mês atual.
- **Fechamento do cartão:** compras feitas a partir do dia do fechamento vão pra fatura seguinte.

## Segurança
- Os dados ficam no repositório **privado**. O app público não tem nenhum dado.
- O token fica salvo só no celular e só tem acesso ao `financas-dados`.
- Em **Ajustes → Baixar backup** você baixa uma cópia completa em JSON.

## Próximas fases (ideias)
- Metas (viagem, casamento) com barra de progresso.
- Orçamento por categoria com alerta.
- Lembrete de contas a vencer por e-mail (GitHub Actions).
- Importar extrato do banco (OFX/CSV).
- Gráficos de evolução mês a mês.
