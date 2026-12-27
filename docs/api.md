# API REST

Referência dos endpoints do Moneypólio: a Fase 3 (CRUD básico) e os filtros da listagem de transações, da Fase 4.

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
- **Valores (`amount`, `balance`):** número JSON com até 10 dígitos inteiros e 2 casas decimais. As respostas sempre trazem 2 casas (`25.50`, `0.00`).
- **Datas (`date`):** formato ISO `AAAA-MM-DD`, por exemplo `2026-12-01`.
- **Parâmetros de consulta:** são opcionais, e um valor vazio (`?type=`) vale como ausente. Nomes desconhecidos são ignorados, sem erro (por exemplo, `categoryid`, com i minúsculo). Valores de enum diferenciam maiúsculas: `EXPENSE` é aceito, `expense` não.
- **Erros:** sempre no formato `ProblemDetail` (seção 6).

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

Além dos códigos de cada endpoint, qualquer requisição pode receber os erros gerais da seção 6.2 (`400` por cabeçalho ou JSON inválido, `405`, `415` e `500`).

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

A listagem de categorias, a listagem de transações e o saldo não verificam se o usuário existe: para um `X-User-Id` sem usuário, devolvem `[]` ou `{"balance": 0.00}`, e não `404`.

## 6. Erros

### 6.1. Formato `ProblemDetail`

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
- O texto de `message` vem do Bean Validation e segue o idioma do cabeçalho `Accept-Language`. Sem esse cabeçalho, usa o idioma da JVM; numa máquina em português, por exemplo, `"não deve estar em branco"`. Os exemplos acima usam `Accept-Language: en`. Duas mensagens dos parâmetros de consulta são fixas e não mudam com o idioma: `invalid value` e `startDate must not be after endDate`.
- No corpo JSON, um valor que não converte (`type` desconhecido, `date` fora do formato) ou um JSON malformado não gera a lista `errors`, só o `detail`. O mesmo vale para o `X-User-Id` ausente ou não numérico e para o `id` da URL não numérico.
- Nos parâmetros de consulta, um valor que não converte responde como um erro de validação: tem a lista `errors`, com `message` igual a `invalid value`.

### 6.2. Tabela de erros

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
