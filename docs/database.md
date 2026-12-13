# Modelo de dados

Modelo de dados do MVP do Moneypólio.

## 1. Visão geral

O banco tem três tabelas:

- `users`: usuários da aplicação.
- `categories`: categorias de receitas e despesas de cada usuário.
- `transactions`: receitas e despesas de cada usuário.

Todos os relacionamentos são 1:N:

- Um usuário tem várias categorias.
- Um usuário tem várias transações.
- Uma categoria tem várias transações.

## 2. Diagrama

```mermaid
erDiagram
    users ||--o{ categories : "possui"
    users ||--o{ transactions : "possui"
    categories ||--o{ transactions : "classifica"

    users {
        BIGINT id PK
        VARCHAR name
        VARCHAR email UK
        VARCHAR password_hash
        TIMESTAMPTZ created_at
    }

    categories {
        BIGINT id PK
        VARCHAR name
        VARCHAR type
        BIGINT user_id FK
    }

    transactions {
        BIGINT id PK
        VARCHAR description
        NUMERIC amount
        VARCHAR type
        DATE date
        BIGINT category_id FK
        BIGINT user_id FK
        TIMESTAMPTZ created_at
    }
```

O diagrama mostra apenas os tipos básicos. Os tamanhos, a precisão e as restrições completas estão nas seções de cada tabela. `TIMESTAMPTZ` é a abreviação de `TIMESTAMP WITH TIME ZONE` no PostgreSQL.

## 3. Tabelas

### 3.1. `users`


| Coluna          | Tipo                                  | Restrições           | Descrição                                    |
| --------------- | ------------------------------------- | -------------------- | -------------------------------------------- |
| `id`            | `BIGINT GENERATED ALWAYS AS IDENTITY` | `PRIMARY KEY`        | Identificador do usuário, gerado pelo banco. |
| `name`          | `VARCHAR(100)`                        | `NOT NULL`           | Nome do usuário.                             |
| `email`         | `VARCHAR(255)`                        | `NOT NULL`, `UNIQUE` | E-mail do usuário. Não pode se repetir.      |
| `password_hash` | `VARCHAR(255)`                        | `NOT NULL`           | Hash da senha. A senha nunca é guardada.     |
| `created_at`    | `TIMESTAMP WITH TIME ZONE`            | `NOT NULL`           | Data e hora de criação do registro.          |


### 3.2. `categories`


| Coluna    | Tipo                                  | Restrições                                          | Descrição                                      |
| --------- | ------------------------------------- | --------------------------------------------------- | ---------------------------------------------- |
| `id`      | `BIGINT GENERATED ALWAYS AS IDENTITY` | `PRIMARY KEY`                                       | Identificador da categoria, gerado pelo banco. |
| `name`    | `VARCHAR(50)`                         | `NOT NULL`                                          | Nome da categoria.                             |
| `type`    | `VARCHAR(10)`                         | `NOT NULL`, `CHECK (type IN ('INCOME', 'EXPENSE'))` | Tipo da categoria: receita ou despesa.         |
| `user_id` | `BIGINT`                              | `NOT NULL`, `FOREIGN KEY` para `users(id)`          | Usuário dono da categoria.                     |


Restrição da tabela:

- `UNIQUE (user_id, name, type)`: a combinação de usuário, nome e tipo não pode se repetir.

### 3.3. `transactions`


| Coluna        | Tipo                                  | Restrições                                                            | Descrição                                      |
| ------------- | ------------------------------------- | --------------------------------------------------------------------- | ---------------------------------------------- |
| `id`          | `BIGINT GENERATED ALWAYS AS IDENTITY` | `PRIMARY KEY`                                                         | Identificador da transação, gerado pelo banco. |
| `description` | `VARCHAR(255)`                        | `NOT NULL`                                                            | Descrição da transação.                        |
| `amount`      | `NUMERIC(12,2)`                       | `NOT NULL`, `CHECK (amount > 0)`                                      | Valor da transação, sempre positivo.           |
| `type`        | `VARCHAR(10)`                         | `NOT NULL`, `CHECK (type IN ('INCOME', 'EXPENSE'))`                   | Tipo da transação: receita ou despesa.         |
| `date`        | `DATE`                                | `NOT NULL`                                                            | Data da transação.                             |
| `category_id` | `BIGINT`                              | `NOT NULL`, `FOREIGN KEY` para `categories(id)`, `ON DELETE RESTRICT` | Categoria da transação.                        |
| `user_id`     | `BIGINT`                              | `NOT NULL`, `FOREIGN KEY` para `users(id)`                            | Usuário dono da transação.                     |
| `created_at`  | `TIMESTAMP WITH TIME ZONE`            | `NOT NULL`                                                            | Data e hora de criação do registro.            |


## 4. Decisões de modelagem

- **Uma única tabela `transactions` com a coluna `type`**, em vez de tabelas separadas para receitas e despesas.
  - Motivo: o saldo sai de uma única consulta e o código não se repete.
  - Cuidado: consultas só de receitas ou só de despesas precisam filtrar por `type`.
- **`user_id` em `categories` e em `transactions`.**
  - Motivo: cada usuário tem os próprios dados, e toda consulta filtra pelo usuário autenticado.
- **`amount` em `NUMERIC(12,2)` e sempre maior que zero.**
  - Motivo: `NUMERIC` guarda dinheiro de forma exata, e o `type` indica se o valor entra ou sai.
- **IDs em `BIGINT` gerados pelo banco.**
  - Motivo: simples e suficientes para o projeto.

## 5. Regras de negócio

- O `type` de uma transação deve ser igual ao `type` da sua categoria. Essa regra é verificada no Service.
- Uma categoria só pode ser excluída se não tiver transações. Isso é garantido pelo `ON DELETE RESTRICT` em `transactions.category_id`.
- Um usuário não pode ter duas categorias com o mesmo nome e o mesmo `type`. Isso é garantido pela restrição `UNIQUE (user_id, name, type)`.
-  A categoria de uma transação deve pertencer ao mesmo usuário da transação. Essa regra é verificada no Service.
