# API REST

Referência dos endpoints do Moneypólio: a Fase 3 (CRUD básico) e, da Fase 4, os filtros da listagem de transações e os resumos.

> [!WARNING]
> **`X-User-Id` é temporário e inseguro: qualquer cliente pode se passar por outro usuário. Ele é removido na Fase 5, quando o id passa a vir do token JWT.**
>
> Até lá, toda requisição identifica o usuário pelo cabeçalho `X-User-Id`, sem nenhuma autenticação. Não exponha esta API fora da sua máquina.

## 1. Convenções gerais

- **URL base:** `http://localhost:8080` (porta padrão do Spring Boot).
- **Formato:** os corpos de requisição e de resposta são JSON. Requisições com corpo (`POST`, `PUT`, `PATCH`) precisam de `Content-Type: application/json`.
- **Usuário:** todo endpoint exige o cabeçalho `X-User-Id` com o id numérico do usuário. Cada usuário só vê e altera os próprios dados.
- **Ids:** gerados pelo banco. Nunca são enviados no corpo; aparecem na URL e nas respostas.
- **Tipos (`type`):** `INCOME` (receita) ou `EXPENSE` (despesa).
- **Valores (`amount`, `balance`, `total`, `income`, `expense`, `net`):** número JSON com 2 casas decimais. As respostas sempre trazem 2 casas (`25.50`, `0.00`). O limite de 10 dígitos inteiros vale para o `amount`; os totais somam várias transações e podem passar dele.
- **Datas (`date`):** formato ISO `AAAA-MM-DD`, por exemplo `2026-12-01`. Meses (`month`) usam `AAAA-MM`, por exemplo `2026-12`.
- **Parâmetros de consulta:** são opcionais na listagem de transações e obrigatórios nos resumos. Um valor vazio (`?type=`) vale como ausente: na listagem, o filtro não é aplicado; nos resumos, a resposta é `400`. Nomes desconhecidos são ignorados, sem erro (por exemplo, `categoryid`, com i minúsculo). Valores de enum diferenciam maiúsculas: `EXPENSE` é aceito, `expense` não.
- **Erros:** sempre no formato `ProblemDetail` (seção 7).

Códigos de sucesso:

| Operação           | Código           | Observação                                         |
| ------------------ | ---------------- | -------------------------------------------------- |
| Criar (`POST`)     | `201 Created`    | Cabeçalho `Location` com a URL do recurso criado.  |
| Ler e alterar      | `200 OK`         | Corpo com o recurso.                               |
| Excluir (`DELETE`) | `204 No Content` | Sem corpo.                                         |

## 2. Resumo dos endpoints

| Verbo    | URL                      | Descrição                        | Sucesso |
| -------- | ------------------------ | -------------------------------- | ------- |
| `POST`   | `/api/categories`        | Cria uma categoria               | 201     |
| `GET`    | `/api/categories`        | Lista as categorias do usuário   | 200     |
| `GET`    | `/api/categories/{id}`   | Busca uma categoria              | 200     |
| `PATCH`  | `/api/categories/{id}`   | Renomeia uma categoria           | 200     |
| `DELETE` | `/api/categories/{id}`   | Exclui uma categoria             | 204     |
| `POST`   | `/api/transactions`      | Cria uma transação               | 201     |
| `GET`    | `/api/transactions`      | Lista as transações do usuário, com filtros opcionais | 200     |
| `GET`    | `/api/transactions/{id}` | Busca uma transação              | 200     |
| `PUT`    | `/api/transactions/{id}` | Substitui todos os campos        | 200     |
| `DELETE` | `/api/transactions/{id}` | Exclui uma transação             | 204     |
| `GET`    | `/api/balance`           | Saldo do usuário                 | 200     |
| `GET`    | `/api/summaries/by-category` | Total por categoria num período | 200     |
| `GET`    | `/api/summaries/by-month` | Receitas, despesas e resultado de cada mês | 200     |
| `GET`    | `/api/summaries/by-day`  | Receitas, despesas e saldo acumulado de cada dia | 200     |

Além dos códigos de cada endpoint, qualquer requisição pode receber os erros gerais da seção 7.2 (`400` por cabeçalho ou JSON inválido, `405`, `415` e `500`).

## 3. Categorias

Uma categoria tem `id`, `name` e `type`. O `type` é definido na criação e nunca muda.

**Resposta (`CategoryResponse`):**

```json
{
  "id": 20,
  "name": "Food",
  "type": "EXPENSE"
}
```

### 3.1. `POST /api/categories`

Cria uma categoria para o usuário.

**Corpo (`CategoryCreateRequest`):**

| Campo  | Tipo   | Regras                               |
| ------ | ------ | ------------------------------------ |
| `name` | texto  | Obrigatório, não vazio, até 50 caracteres. |
| `type` | texto  | Obrigatório: `INCOME` ou `EXPENSE`.  |

```http
POST /api/categories
X-User-Id: 1
Content-Type: application/json

{"name": "Food", "type": "EXPENSE"}
```

**Resposta:** `201 Created`, com `Location: http://localhost:8080/api/categories/20` e o corpo `CategoryResponse`.

**Erros:**

| Código | Quando                                                                                         |
| ------ | ---------------------------------------------------------------------------------------------- |
| 400    | Campo inválido (lista `errors`) ou `type` diferente de `INCOME`/`EXPENSE`.                     |
| 404    | O usuário do `X-User-Id` não existe (`User 1 not found`).                                       |
| 409    | O usuário já tem uma categoria com o mesmo `name` e `type` (`Category 'Food' (EXPENSE) already exists`). |

A comparação de nomes diferencia maiúsculas e minúsculas: `Food` e `food` são categorias diferentes. O mesmo nome pode existir uma vez como `INCOME` e outra como `EXPENSE`.

### 3.2. `GET /api/categories`

Lista as categorias do usuário, ordenadas por `name` e depois por `type`. Sem categorias, devolve `[]`.

**Resposta:** `200 OK`.

```json
[
  {"id": 20, "name": "Food", "type": "EXPENSE"},
  {"id": 21, "name": "Salary", "type": "INCOME"}
]
```

### 3.3. `GET /api/categories/{id}`

Busca uma categoria do usuário.

**Resposta:** `200 OK`, com o corpo `CategoryResponse`.

**Erros:**

| Código | Quando                                                                    |
| ------ | ------------------------------------------------------------------------- |
| 400    | O `id` da URL não é numérico.                                             |
| 404    | A categoria não existe ou é de outro usuário (`Category 20 not found`).   |

"Não existe" e "é de outro usuário" dão a mesma resposta, para não revelar que o id de outro usuário existe. Isso vale para todos os endpoints com `{id}`.

### 3.4. `PATCH /api/categories/{id}`

Renomeia uma categoria. Só o nome pode mudar; o `type` é mantido.

**Corpo (`CategoryRenameRequest`):**

| Campo  | Tipo  | Regras                                     |
| ------ | ----- | ------------------------------------------ |
| `name` | texto | Obrigatório, não vazio, até 50 caracteres. |

```http
PATCH /api/categories/20
X-User-Id: 1
Content-Type: application/json

{"name": "Groceries"}
```

**Resposta:** `200 OK`.

```json
{"id": 20, "name": "Groceries", "type": "EXPENSE"}
```

Renomear para o nome atual não é erro: a resposta é `200` com a categoria sem mudanças.

**Erros:**

| Código | Quando                                                                       |
| ------ | ---------------------------------------------------------------------------- |
| 400    | Campo inválido (lista `errors`) ou `id` não numérico.                        |
| 404    | A categoria não existe ou é de outro usuário.                                |
| 409    | O usuário já tem outra categoria com o novo nome e o mesmo `type`.           |

### 3.5. `DELETE /api/categories/{id}`

Exclui uma categoria. Só é possível se ela não tiver transações.

**Resposta:** `204 No Content`, sem corpo.

**Erros:**

| Código | Quando                                                                                       |
| ------ | -------------------------------------------------------------------------------------------- |
| 400    | O `id` da URL não é numérico.                                                                |
| 404    | A categoria não existe ou é de outro usuário.                                                |
| 409    | A categoria tem transações (`Category 20 has transactions and cannot be deleted`).           |

## 4. Transações

Uma transação é uma receita (`INCOME`) ou uma despesa (`EXPENSE`), sempre ligada a uma categoria do mesmo usuário e do mesmo `type`.

**Resposta (`TransactionResponse`):**

```json
{
  "id": 100,
  "description": "Lunch",
  "amount": 25.50,
  "type": "EXPENSE",
  "date": "2026-12-01",
  "categoryId": 20
}
```

**Corpo (`TransactionRequest`)**, o mesmo no `POST` e no `PUT`:

| Campo         | Tipo   | Regras                                                                 |
| ------------- | ------ | ---------------------------------------------------------------------- |
| `description` | texto  | Obrigatório, não vazio, até 255 caracteres.                            |
| `amount`      | número | Obrigatório, maior que zero, até 10 dígitos inteiros e 2 decimais.     |
| `type`        | texto  | Obrigatório: `INCOME` ou `EXPENSE`. Igual ao `type` da categoria.      |
| `date`        | texto  | Obrigatório, no formato `AAAA-MM-DD`.                                  |
| `categoryId`  | número | Obrigatório. Id de uma categoria do usuário.                           |

### 4.1. `POST /api/transactions`

Cria uma transação.

```http
POST /api/transactions
X-User-Id: 1
Content-Type: application/json

{
  "description": "Lunch",
  "amount": 25.50,
  "type": "EXPENSE",
  "date": "2026-12-01",
  "categoryId": 20
}
```

**Resposta:** `201 Created`, com `Location: http://localhost:8080/api/transactions/100` e o corpo `TransactionResponse`.

**Erros:**

| Código | Quando                                                                                                            |
| ------ | ----------------------------------------------------------------------------------------------------------------- |
| 400    | Campo inválido (lista `errors`), `type` desconhecido ou `date` fora do formato.                                   |
| 404    | O usuário do `X-User-Id` não existe, ou a categoria não existe ou é de outro usuário (`Category 20 not found`).   |
| 422    | O `type` da transação é diferente do `type` da categoria (`Transaction type INCOME does not match type EXPENSE of category 20`). |

### 4.2. `GET /api/transactions`

Lista as transações do usuário. Todos os parâmetros de consulta são opcionais.

**Sem parâmetros:** devolve todas as transações, da data mais recente para a mais antiga; na mesma data, a criada por último vem primeiro (`date` desc, `id` desc). Sem transações, devolve `[]`.

**Resposta:** `200 OK`.

```json
[
  {"id": 101, "description": "Salary", "amount": 1000.00, "type": "INCOME", "date": "2026-12-05", "categoryId": 21},
  {"id": 100, "description": "Lunch", "amount": 25.50, "type": "EXPENSE", "date": "2026-12-01", "categoryId": 20}
]
```

**Parâmetros de consulta:**

| Parâmetro    | Tipo   | Valores aceitos       | Padrão     | Regra                                                                   |
| ------------ | ------ | --------------------- | ---------- | ----------------------------------------------------------------------- |
| `startDate`  | data   | `AAAA-MM-DD`          | Sem filtro | Transações a partir desta data, inclusive. Não pode ser depois de `endDate`. |
| `endDate`    | data   | `AAAA-MM-DD`          | Sem filtro | Transações até esta data, inclusive.                                    |
| `categoryId` | número | Id de uma categoria   | Sem filtro | Só as transações desta categoria.                                       |
| `type`       | texto  | `INCOME` ou `EXPENSE` | Sem filtro | Só as transações deste tipo.                                            |
| `sort`       | texto  | `DATE` ou `AMOUNT`    | `DATE`     | Campo da ordenação, sempre decrescente.                                 |
| `limit`      | número | De 1 a 100            | Sem limite | Quantidade máxima de transações na resposta.                            |

**Combinação:** todos os filtros se combinam com E: a transação só aparece se atender a todos os que foram enviados. As datas podem ser usadas juntas ou separadas; só `startDate`, por exemplo, traz tudo a partir daquele dia.

**Ordenação:**

- `DATE`: `date` desc e, no empate, `id` desc.
- `AMOUNT`: `amount` desc e, no empate, `date` desc e depois `id` desc.

O `limit` é aplicado depois da ordenação: `sort=AMOUNT&limit=5` traz os 5 maiores valores. Não há paginação, só o `limit`: não existe parâmetro para pedir a "próxima página".

**Exemplos:**

| Consulta                        | URL                                                                                                 |
| ------------------------------- | --------------------------------------------------------------------------------------------------- |
| Só um período                   | `/api/transactions?startDate=2026-12-01&endDate=2026-12-31`                                         |
| Só uma categoria                | `/api/transactions?categoryId=20`                                                                   |
| Receitas desde uma data         | `/api/transactions?type=INCOME&startDate=2026-12-01`                                                |
| Os 5 maiores gastos de um mês   | `/api/transactions?type=EXPENSE&startDate=2026-12-01&endDate=2026-12-31&sort=AMOUNT&limit=5`        |

**Quando a resposta é `[]`, e não um erro:**

- O `categoryId` é de outro usuário ou não existe. A resposta é a mesma nos dois casos, para não revelar dados de outros usuários (mesma lógica da nota da seção 3.3).
- O `categoryId` é de uma categoria de tipo diferente do `type` pedido.
- O `X-User-Id` é de um usuário que não existe (ver seção 5).

**Erros:** todos os erros dos parâmetros são `400`, com o `detail` `Validation failed for one or more fields` e a lista `errors`:

| Quando                                                                                                                          | `field`            | `message`                                                                                      |
| ------------------------------------------------------------------------------------------------------------------------------- | ------------------ | ---------------------------------------------------------------------------------------------- |
| O valor não converte: data inválida ou em outro formato, número inválido ou grande demais, enum desconhecido ou em minúsculas. | O nome do parâmetro | `invalid value`                                                                                |
| `limit` fora de 1 a 100.                                                                                                        | `limit`            | Mensagem do Bean Validation, como `must be greater than or equal to 1`.                         |
| `startDate` depois de `endDate`.                                                                                                | `periodValid`      | `startDate must not be after endDate`                                                          |

`periodValid` não é um parâmetro: o nome vem da regra que compara as duas datas.

Exemplo, para `GET /api/transactions?startDate=2026-12-31&endDate=2026-12-01`:

```json
{
  "detail": "Validation failed for one or more fields",
  "status": 400,
  "title": "Bad Request",
  "errors": [
    {"field": "periodValid", "message": "startDate must not be after endDate"}
  ]
}
```

**Um erro de conversão esconde os erros de validação.** Se algum valor não converte, as regras de `limit` e de período não são avaliadas: `?type=OTHER&limit=0` devolve só o erro de `type`, e o de `limit` aparece depois que o `type` é corrigido. Vários erros de conversão aparecem juntos, ordenados pelo nome do campo.

> [!WARNING]
> **Comportamento conhecido: cabeçalhos HTTP também preenchem os filtros.** Quando um parâmetro não está na URL, o Spring usa o valor de um cabeçalho com o mesmo nome, se houver (um cabeçalho `type`, por exemplo). Isso não faz parte do contrato da API, não deve ser usado e está registrado na [issue #22](https://github.com/KaikyPr/moneypolio/issues/22).

### 4.3. `GET /api/transactions/{id}`

Busca uma transação do usuário.

**Resposta:** `200 OK`, com o corpo `TransactionResponse`.

**Erros:**

| Código | Quando                                                                      |
| ------ | --------------------------------------------------------------------------- |
| 400    | O `id` da URL não é numérico.                                               |
| 404    | A transação não existe ou é de outro usuário (`Transaction 100 not found`). |

### 4.4. `PUT /api/transactions/{id}`

Substitui todos os campos da transação: o corpo é o `TransactionRequest` completo, com as mesmas regras do `POST`. É possível trocar a categoria e o `type`, desde que os dois continuem iguais.

```http
PUT /api/transactions/100
X-User-Id: 1
Content-Type: application/json

{
  "description": "Team lunch",
  "amount": 500.00,
  "type": "EXPENSE",
  "date": "2026-12-10",
  "categoryId": 20
}
```

**Resposta:** `200 OK`, com o corpo `TransactionResponse` já atualizado.

**Erros:**

| Código | Quando                                                                          |
| ------ | ------------------------------------------------------------------------------- |
| 400    | Campo inválido (lista `errors`) ou `id` não numérico.                           |
| 404    | A transação ou a categoria não existe ou é de outro usuário.                    |
| 422    | O `type` da transação é diferente do `type` da categoria.                       |

### 4.5. `DELETE /api/transactions/{id}`

Exclui uma transação.

**Resposta:** `204 No Content`, sem corpo.

**Erros:**

| Código | Quando                                         |
| ------ | ---------------------------------------------- |
| 400    | O `id` da URL não é numérico.                  |
| 404    | A transação não existe ou é de outro usuário.  |

## 5. Saldo

### 5.1. `GET /api/balance`

Devolve o saldo do usuário: a soma das receitas (`INCOME`) menos a soma das despesas (`EXPENSE`). Sem transações, o saldo é `0.00`. O saldo pode ser negativo.

**Resposta (`BalanceResponse`):** `200 OK`.

```json
{"balance": 1234.50}
```

A listagem de categorias, a listagem de transações, o saldo e os resumos não verificam se o usuário existe: para um `X-User-Id` sem usuário, devolvem `[]`, `{"balance": 0.00}` ou, nos resumos por mês e por dia, itens com zeros (seção 6.4), e não `404`.

## 6. Resumos

Os resumos somam as transações do usuário num período, para alimentar os gráficos. São três endpoints, todos só de leitura:

| Gráfico                                       | Endpoint       | Como usar                                                                                              |
| --------------------------------------------- | -------------- | ------------------------------------------------------------------------------------------------------ |
| Gastos por categoria                          | `/by-category` | O `total` dos itens com `type` igual a `EXPENSE`.                                                      |
| Resultado do mês                              | `/by-month`    | `income`, `expense` e `net` de cada mês.                                                               |
| Evolução do saldo                             | `/by-day`      | O `balance` de cada dia.                                                                               |
| Gasto acumulado comparado ao mês anterior     | `/by-day`      | O `expense` de cada dia dos dois meses. A API não devolve o gasto acumulado: a tela soma os `expense`. |
| Calendário de gastos                          | `/by-day`      | O `expense` de cada dia.                                                                               |

**Transações usadas nos exemplos.** Os três endpoints abaixo respondem com base nas mesmas transações:

| `date`       | Categoria        | `type`    | `amount`  |
| ------------ | ---------------- | --------- | --------- |
| `2026-09-30` | Salary (id 21)   | `INCOME`  | `500.00`  |
| `2026-11-20` | Food (id 20)     | `EXPENSE` | `80.00`   |
| `2026-12-01` | Food (id 20)     | `EXPENSE` | `25.50`   |
| `2026-12-03` | Food (id 20)     | `EXPENSE` | `40.00`   |
| `2026-12-03` | Transport (id 22) | `EXPENSE` | `4.40`    |
| `2026-12-05` | Salary (id 21)   | `INCOME`  | `1000.00` |
| `2027-01-02` | Food (id 20)     | `EXPENSE` | `30.00`   |

### 6.1. `GET /api/summaries/by-category`

Soma as transações de cada categoria no período.

**Parâmetros de consulta:**

| Parâmetro   | Tipo | Valores aceitos | Regra                                                                        |
| ----------- | ---- | --------------- | ---------------------------------------------------------------------------- |
| `startDate` | data | `AAAA-MM-DD`    | Obrigatório. Primeiro dia do período, inclusive. Não pode ser depois de `endDate`. |
| `endDate`   | data | `AAAA-MM-DD`    | Obrigatório. Último dia do período, inclusive.                               |

O período pode ter até 366 dias, contando os dois extremos.

```http
GET /api/summaries/by-category?startDate=2026-12-01&endDate=2026-12-31
X-User-Id: 1
```

**Resposta (lista de `CategoryTotalResponse`):** `200 OK`.

```json
[
  {"categoryId": 20, "categoryName": "Food", "type": "EXPENSE", "total": 65.50},
  {"categoryId": 22, "categoryName": "Transport", "type": "EXPENSE", "total": 4.40},
  {"categoryId": 21, "categoryName": "Salary", "type": "INCOME", "total": 1000.00}
]
```

- Só aparecem categorias com transações no período. Sem transações, devolve `[]`.
- O `total` é sempre positivo, inclusive nas despesas: quem diz se o valor entra ou sai é o `type`.

**Ordem:** `type` (`EXPENSE` antes de `INCOME`), depois `total` desc e, no empate, `categoryId` asc.

**Erros:** `400` por período inválido (seção 6.4).

### 6.2. `GET /api/summaries/by-month`

Soma as receitas e as despesas de cada mês do período.

**Parâmetros de consulta:**

| Parâmetro    | Tipo | Valores aceitos | Regra                                                                          |
| ------------ | ---- | --------------- | ------------------------------------------------------------------------------ |
| `startMonth` | mês  | `AAAA-MM`       | Obrigatório. Primeiro mês do período, inclusive. Não pode ser depois de `endMonth`. |
| `endMonth`   | mês  | `AAAA-MM`       | Obrigatório. Último mês do período, inclusive.                                 |

O período pode ter até 24 meses, contando os dois extremos. Cada mês entra inteiro, do primeiro ao último dia.

```http
GET /api/summaries/by-month?startMonth=2026-10&endMonth=2026-12
X-User-Id: 1
```

**Resposta (lista de `MonthlyTotalResponse`):** `200 OK`.

```json
[
  {"month": "2026-10", "income": 0.00, "expense": 0.00, "net": 0.00},
  {"month": "2026-11", "income": 0.00, "expense": 80.00, "net": -80.00},
  {"month": "2026-12", "income": 1000.00, "expense": 69.90, "net": 930.10}
]
```

- Há sempre um item por mês do período. Meses sem transações vêm com zeros.
- `income` e `expense` nunca são negativos.
- `net` é `income` menos `expense` **só daquele mês**: não acumula os meses anteriores e pode ser negativo. No exemplo, os `-80.00` de novembro não entram no `net` de dezembro.

**Ordem:** `month` asc.

**Erros:** `400` por período inválido (seção 6.4).

### 6.3. `GET /api/summaries/by-day`

Soma as receitas e as despesas de cada dia do período e mostra o saldo ao fim de cada dia.

**Parâmetros de consulta:** `startDate` e `endDate`, com as mesmas regras do `/by-category` (seção 6.1): obrigatórios, inclusivos e com até 366 dias.

```http
GET /api/summaries/by-day?startDate=2026-12-01&endDate=2026-12-05
X-User-Id: 1
```

**Resposta (lista de `DailySummaryResponse`):** `200 OK`.

```json
[
  {"date": "2026-12-01", "income": 0.00, "expense": 25.50, "balance": 394.50},
  {"date": "2026-12-02", "income": 0.00, "expense": 0.00, "balance": 394.50},
  {"date": "2026-12-03", "income": 0.00, "expense": 44.40, "balance": 350.10},
  {"date": "2026-12-04", "income": 0.00, "expense": 0.00, "balance": 350.10},
  {"date": "2026-12-05", "income": 1000.00, "expense": 0.00, "balance": 1350.10}
]
```

- Há sempre um item por dia do período. Dias sem transações vêm com `income` e `expense` iguais a zero.
- `income` e `expense` são só daquele dia e nunca são negativos.
- `balance` é **acumulado**: soma todo o histórico do usuário até o fim daquele dia, inclusive as transações anteriores ao `startDate`. Nos dias sem transações, repete o saldo do dia anterior. Pode ser negativo.

No exemplo, o saldo antes de 1º de dezembro é `420.00` (`500.00` de setembro menos `80.00` de novembro). Com os `25.50` do dia 1º, o primeiro `balance` é `394.50`.

**Diferença para o `GET /api/balance`:** o `balance` do `/by-day` para no dia do item; o do `/api/balance` soma todas as transações, inclusive as posteriores ao `endDate`. Com as transações do exemplo, o último item do `/by-day` tem `1350.10`, e o `/api/balance` devolve `1320.10`, porque desconta também os `30.00` de `2027-01-02`.

**Ordem:** `date` asc.

**Erros:** `400` por período inválido (seção 6.4).

### 6.4. Erros e casos especiais

Todos os erros de período são `400`, com o `detail` `Validation failed for one or more fields` e a lista `errors`:

| Quando                                                                      | `field`             | `message`                                                                                      |
| --------------------------------------------------------------------------- | ------------------- | ---------------------------------------------------------------------------------------------- |
| Parâmetro ausente ou vazio (`?startDate=`).                                 | O nome do parâmetro | Mensagem do Bean Validation, como `must not be null`.                                          |
| O valor não converte: data ou mês inválido ou em outro formato.             | O nome do parâmetro | `invalid value`                                                                                |
| O início é depois do fim.                                                   | `periodValid`       | `startDate must not be after endDate` ou, no `/by-month`, `startMonth must not be after endMonth` |
| O período passa do limite.                                                  | `periodWithinLimit` | `period must not exceed 366 days` ou, no `/by-month`, `period must not exceed 24 months`       |

`periodValid` e `periodWithinLimit` não são parâmetros: os nomes vêm das regras que comparam o início e o fim. Um período invertido gera só o erro `periodValid`, nunca os dois.

Exemplo, para `GET /api/summaries/by-month?startMonth=2025-01&endMonth=2027-01` (25 meses):

```json
{
  "detail": "Validation failed for one or more fields",
  "status": 400,
  "title": "Bad Request",
  "errors": [
    {"field": "periodWithinLimit", "message": "period must not exceed 24 months"}
  ]
}
```

Como na listagem de transações (seção 4.2), um erro de conversão esconde os erros de validação: `?startDate=abc`, sem `endDate`, devolve só o erro de `startDate`.

**Usuário inexistente:** os resumos não verificam se o usuário existe. Para um `X-User-Id` sem usuário, o `/by-category` devolve `[]`, e o `/by-month` e o `/by-day` devolvem todos os itens do período com zeros, inclusive no `net` e no `balance`.

**Limitações conhecidas:**

- **Cabeçalhos HTTP também preenchem os parâmetros.** Um cabeçalho chamado `endDate`, por exemplo, vale como o parâmetro que faltou na URL. É o mesmo comportamento descrito na seção 4.2, registrado na [issue #22](https://github.com/KaikyPr/moneypolio/issues/22), e não deve ser usado.
- **Datas fora do intervalo do PostgreSQL e anos com sinal.** Valores como `+999999999-12-31` passam pela validação, mas o banco não os aceita, e a resposta é `500` em vez de `400`. Está registrado na [issue #21](https://github.com/KaikyPr/moneypolio/issues/21).
- **Gravação simultânea à leitura do `/by-day`.** O saldo anterior e as somas por dia vêm de duas consultas. Uma transação gravada entre elas pode causar uma diferença momentânea no `balance`, corrigida na leitura seguinte.

## 7. Erros

### 7.1. Formato `ProblemDetail`

Todo erro tem `Content-Type: application/problem+json` e segue o formato `ProblemDetail` (RFC 9457):

| Campo    | Descrição                                                       |
| -------- | --------------------------------------------------------------- |
| `status` | Código HTTP, repetido no corpo.                                 |
| `title`  | Nome padrão do código (`Bad Request`, `Not Found`...).          |
| `detail` | Mensagem que explica o erro.                                    |
| `errors` | Só nos erros de validação: a lista de campos inválidos.         |

Exemplo de `404`:

```json
{
  "detail": "Category 20 not found",
  "status": 404,
  "title": "Not Found"
}
```

Exemplo de erro de validação (`400`), num `POST /api/transactions` sem `categoryId`, com `description` vazia e `amount` igual a zero:

```json
{
  "detail": "Validation failed for one or more fields",
  "status": 400,
  "title": "Bad Request",
  "errors": [
    {"field": "amount", "message": "must be greater than 0"},
    {"field": "categoryId", "message": "must not be null"},
    {"field": "description", "message": "must not be blank"}
  ]
}
```

- A lista `errors` traz todos os campos inválidos de uma vez, ordenados pelo nome do campo (e, no mesmo campo, pela mensagem), para que a resposta seja sempre a mesma.
- O texto de `message` vem do Bean Validation e segue o idioma do cabeçalho `Accept-Language`. Sem esse cabeçalho, usa o idioma da JVM; numa máquina em português, por exemplo, `"não deve estar em branco"`. Os exemplos acima usam `Accept-Language: en`. Cinco mensagens dos parâmetros de consulta são fixas e não mudam com o idioma: `invalid value`, `startDate must not be after endDate`, `startMonth must not be after endMonth`, `period must not exceed 366 days` e `period must not exceed 24 months`.
- No corpo JSON, um valor que não converte (`type` desconhecido, `date` fora do formato) ou um JSON malformado não gera a lista `errors`, só o `detail`. O mesmo vale para o `X-User-Id` ausente ou não numérico e para o `id` da URL não numérico.
- Nos parâmetros de consulta, um valor que não converte responde como um erro de validação: tem a lista `errors`, com `message` igual a `invalid value`.

### 7.2. Tabela de erros

| Código | Causa                                                                                                     | Exemplo de `detail`                                                    |
| ------ | --------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------- |
| 400    | Validação do corpo ou dos parâmetros de consulta falhou (Bean Validation). Com `errors`.                  | `Validation failed for one or more fields`                             |
| 400    | Valor de parâmetro de consulta que não converte. Com `errors`.                                            | `Validation failed for one or more fields`                             |
| 400    | Cabeçalho `X-User-Id` ausente.                                                                            | `Required header 'X-User-Id' is not present.`                          |
| 400    | Cabeçalho `X-User-Id` ou `id` da URL não numérico.                                                        | `Failed to convert 'X-User-Id' with value: 'abc'`                      |
| 400    | No corpo: JSON malformado, `type` desconhecido ou `date` fora do formato. Sem `errors`.                   | `Failed to read request`                                               |
| 404    | Recurso não existe ou é de outro usuário (`ResourceNotFoundException`).                                   | `Category 20 not found`                                                |
| 404    | Usuário do `X-User-Id` não existe (`UserNotFoundException`). Passa a ser `401` na Fase 5.                 | `User 1 not found`                                                     |
| 405    | Verbo não suportado na URL. A resposta traz o cabeçalho `Allow` com os verbos aceitos.                    | `Method 'PUT' is not supported.`                                       |
| 409    | Categoria duplicada (`DuplicateCategoryException`).                                                       | `Category 'Food' (EXPENSE) already exists`                             |
| 409    | Categoria com transações (`CategoryInUseException`).                                                      | `Category 20 has transactions and cannot be deleted`                   |
| 415    | `Content-Type` diferente de `application/json` numa requisição com corpo.                                 | `Content-Type 'text/plain;charset=UTF-8' is not supported.`            |
| 422    | `type` da transação diferente do `type` da categoria (`TransactionTypeMismatchException`).                | `Transaction type INCOME does not match type EXPENSE of category 20`   |
| 500    | Erro inesperado. O `detail` é sempre genérico: detalhes internos (SQL, stack trace) só vão para o log.    | `An unexpected error occurred`                                         |
