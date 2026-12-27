# Nossas Finanças 💑

Um app de finanças só de vocês dois. O app fica no **GitHub Pages** e os dados no **Firebase (Firestore)**, com login Google. Não precisa de servidor nem de mensalidade.

## O que tem na versão 1

- **Rendas**: o salário líquido de cada um, com histórico de aumentos.
- **Divisão proporcional ao salário** (padrão). Também dá pra dividir meio a meio ou marcar como gasto "só de um".
- **Lançamento rápido** pelo botão `+`: valor, categoria, quem pagou, forma de pagamento e divisão.
- **Cartões de crédito** de cada um: compras parceladas vão sozinhas pra fatura certa, de acordo com o dia de fechamento.
- **Despesas fixas** (aluguel, internet...): aparecem como pendentes todo mês, e é só tocar em "Paguei".
- **Acerto entre vocês**: mostra quem deve quanto pra quem, com botão pra registrar o Pix do acerto.
- **Lançar por texto ou voz**: "45 na padaria no Pix"; a IA monta o lançamento e nada é gravado antes de tocar em **Lançar** (precisa da chave do Gemini).
- **Reservas**: quanto cada um tem guardado, mais a reserva do casal.
- **Funciona offline**: lançamentos sem internet ficam na fila e sobem quando a conexão voltar.
- **Tempo real**: o que um lança aparece na hora no celular do outro.
- **Ocultar valores** (olhinho no topo), para mostrar o app a alguém.

## Onde ficam os dados

- **Firebase**, projeto `financas-dados`: um documento por item (`tx`, `fixed`, `cards`, `merchants`...) e o resto em `config/main`.
- Só as contas Google listadas nas **regras do Firestore** (no console do Firebase, fora deste repositório) conseguem ler ou gravar.
- Os valores de `FIREBASE_CONFIG` no `index.html` não são secretos: quem protege os dados são as regras.
- Backup: **Ajustes → Backup**. "Baixar backup" salva um arquivo; "Importar backup" adiciona ou atualiza os registros do arquivo, sem apagar os outros (aceita também o `data.json` antigo do GitHub).
- O repositório `financas-dados` (GitHub) foi usado até dezembro de 2026 e ficou só como cópia antiga.

## App Android

A pasta `android/` tem o app Android: abre as telas do GitHub Pages, lê as notificações de compra do banco e faz o login com Google pela janela nativa.
Cada alteração nela gera um APK novo em **Releases** deste repositório (GitHub Actions), e o app oferece a atualização sozinho.
A chave de assinatura fica nos Secrets do repositório (`ANDROID_KEYSTORE_B64` e `ANDROID_KEYSTORE_PASSWORD`), nunca no código.

## Estrutura

```
index.html          o app inteiro (telas, cálculos, Firebase)
vendor/firebase.js  Firebase empacotado (o mesmo do app de ordens de serviço)
sw.js               funcionamento offline
android/            app Android
```
