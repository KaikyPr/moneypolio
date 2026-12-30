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


| Coluna          | Tipo                                  | Restrições                  | Descrição                                    |
| --------------- | ------------------------------------- | --------------------------- | -------------------------------------------- |
| `id`            | `BIGINT GENERATED ALWAYS AS IDENTITY` | `PRIMARY KEY`               | Identificador do usuário, gerado pelo banco. |
| `name`          | `VARCHAR(100)`                        | `NOT NULL`                  | Nome do usuário.                             |
| `email`         | `VARCHAR(255)`                        | `NOT NULL`, `UNIQUE`        | E-mail do usuário. Não pode se repetir.      |
| `password_hash` | `VARCHAR(255)`                        | `NOT NULL`                  | Hash da senha. A senha nunca é guardada.     |
| `created_at`    | `TIMESTAMP WITH TIME ZONE`            | `NOT NULL`, `DEFAULT now()` | Data e hora de criação do registro.          |


### 3.2. `categories`


| Coluna    | Tipo                                  | Restrições                                                       | Descrição                                      |
| --------- | ------------------------------------- | ---------------------------------------------------------------- | ---------------------------------------------- |
| `id`      | `BIGINT GENERATED ALWAYS AS IDENTITY` | `PRIMARY KEY`                                                    | Identificador da categoria, gerado pelo banco. |
| `name`    | `VARCHAR(50)`                         | `NOT NULL`                                                       | Nome da categoria.                             |
| `type`    | `VARCHAR(10)`                         | `NOT NULL`, `CHECK (type IN ('INCOME', 'EXPENSE'))`              | Tipo da categoria: receita ou despesa.         |
| `user_id` | `BIGINT`                              | `NOT NULL`, `FOREIGN KEY` para `users(id)`, `ON DELETE RESTRICT` | Usuário dono da categoria.                     |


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
| `user_id`     | `BIGINT`                              | `NOT NULL`, `FOREIGN KEY` para `users(id)`, `ON DELETE RESTRICT`      | Usuário dono da transação.                     |
| `created_at`  | `TIMESTAMP WITH TIME ZONE`            | `NOT NULL`, `DEFAULT now()`                                           | Data e hora de criação do registro.            |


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
- **`created_at` preenchido pelo banco com `DEFAULT now()`.**
  - Motivo: a data de criação fica correta mesmo que a aplicação não envie o valor, e todos os registros usam o mesmo relógio, o do banco.
- **`ON DELETE RESTRICT` nas chaves estrangeiras para `users`.**
  - Motivo: não existe exclusão de usuário no MVP. Com `RESTRICT`, nada é apagado implicitamente: o banco recusa a exclusão de um usuário que ainda tem categorias ou transações.
- **O `UNIQUE` do e-mail diferencia maiúsculas e minúsculas.**
  - Cuidado: para o banco, `Ana@Email.com` e `ana@email.com` são e-mails diferentes. A conversão do e-mail para minúsculas antes de salvar fica para a Fase 5, junto com o cadastro e o login.

## 5. Regras de negócio

Cada regra indica onde é garantida: no service, no banco ou nos dois.

- O `type` de uma transação deve ser igual ao `type` da sua categoria.
  - **Service:** o `TransactionService` verifica na criação e na atualização e lança `TransactionTypeMismatchException`. O banco não tem restrição para essa regra.
- O `type` de uma categoria não muda depois da criação.
  - **Service:** o `CategoryService` só permite renomear (`rename`), e a entity `Category` não tem setter para `type`. O banco não tem restrição para essa regra. Ela protege a regra anterior: se o `type` da categoria mudasse, as transações já ligadas a ela ficariam com o tipo errado.
- Uma categoria só pode ser excluída se não tiver transações.
  - **Os dois:** o `CategoryService` faz uma checagem prévia (`existsByUserIdAndCategoryId`) e lança `CategoryInUseException`. Como reserva, o `ON DELETE RESTRICT` em `transactions.category_id` recusa a exclusão (ver seção 9).
- Um usuário não pode ter duas categorias com o mesmo nome e o mesmo `type`.
  - **Os dois:** o `CategoryService` verifica na criação e na renomeação (`existsByUserIdAndNameAndType`) e lança `DuplicateCategoryException`. A restrição `UNIQUE (user_id, name, type)` garante a regra no banco e serve de reserva: se outra requisição criar o mesmo nome entre a checagem e a gravação, o `UNIQUE` recusa, e o `CategoryService` converte a `DataIntegrityViolationException` em `DuplicateCategoryException` (ver seção 9).
  - A comparação de nomes diferencia maiúsculas e minúsculas, como no e-mail: `Mercado` e `mercado` são categorias diferentes, tanto para o service quanto para o `UNIQUE`.
- A categoria de uma transação deve pertencer ao mesmo usuário da transação.
  - **Service:** o `TransactionService` busca a categoria com `findByIdAndUserId`; se ela não existe ou é de outro usuário, lança `ResourceNotFoundException`. O banco não tem restrição para essa regra.
- Um usuário com categorias ou transações não pode ser excluído.
  - **Banco:** `ON DELETE RESTRICT` nas chaves estrangeiras para `users`. Não existe exclusão de usuário no service.

## 6. Índices

Além dos índices criados automaticamente, a tabela `transactions` tem dois índices:

| Índice                          | Colunas           | Consultas atendidas                                                                                      | Métodos de repository                                                                          |
| ------------------------------- | ----------------- | -------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------- |
| `idx_transactions_user_id_date` | `(user_id, date)` | Listar as transações de um usuário, filtrar por período e ordenar por data; calcular o saldo do usuário; somar por categoria, mês e dia num período; calcular o saldo anterior a uma data. | `TransactionRepository.findFilteredByUserId`, `TransactionRepository.calculateBalanceByUserId`, `TransactionRepository.sumByCategoryByUserId`, `TransactionRepository.sumByMonthByUserId`, `TransactionRepository.sumByDayByUserId`, `TransactionRepository.calculateBalanceBeforeDateByUserId` |
| `idx_transactions_category_id`  | `(category_id)`   | Buscar as transações de uma categoria e verificar se uma categoria tem transações antes de excluí-la.     | `TransactionRepository.existsByUserIdAndCategoryId`                                            |

`PRIMARY KEY` e `UNIQUE` já criam um índice sozinhos. Por isso não há índices extras para `id`, para `users.email` nem para `categories (user_id, name, type)`. Esse último também atende às consultas de categorias por usuário (`CategoryRepository.findByUserIdOrderByNameAscTypeAsc` e `CategoryRepository.existsByUserIdAndNameAndType`), porque `user_id` é a primeira coluna do índice. As buscas por id (`findByIdAndUserId` e `UserRepository.findById`) usam a chave primária.

Os filtros por período e por categoria ficam no `TransactionRepository.findFilteredByUserId`, que sempre filtra por `user_id`. O índice `(user_id, date)` atende à listagem e ao filtro por período. No filtro por categoria, a escolha do índice depende do planejador do PostgreSQL e não foi medida. O desempenho das consultas dos resumos também não foi medido.

## 7. Convenção de nomes

Toda constraint e todo índice têm nome explícito, no padrão `prefixo_tabela_colunas`:

| Prefixo | Tipo                    | Exemplo                           |
| ------- | ----------------------- | --------------------------------- |
| `pk_`   | Chave primária          | `pk_users`                        |
| `uq_`   | Restrição `UNIQUE`      | `uq_categories_user_id_name_type` |
| `fk_`   | Chave estrangeira       | `fk_transactions_user_id`         |
| `ck_`   | Restrição `CHECK`       | `ck_transactions_type`            |
| `idx_`  | Índice                  | `idx_transactions_user_id_date`   |

Na chave primária, o nome leva só a tabela (`pk_users`). Num `CHECK`, o nome pode acrescentar o que a regra exige, como em `ck_transactions_amount_positive`.

## 8. Mapeamento JPA

As entities do pacote `entity` usam estes tipos Java para as colunas do banco:

| Tipo SQL                               | Tipo Java         |
| -------------------------------------- | ----------------- |
| `BIGINT GENERATED ALWAYS AS IDENTITY`  | `Long`            |
| `VARCHAR`                              | `String`          |
| `NUMERIC(12,2)`                        | `BigDecimal`      |
| `DATE`                                 | `LocalDate`       |
| `TIMESTAMP WITH TIME ZONE`             | `Instant`         |
| `type` (`categories` e `transactions`) | `TransactionType` |

`created_at` é somente leitura na aplicação: o banco preenche o valor com `DEFAULT now()`, e ele só aparece depois que a entity é recarregada do banco.

## 9. Acesso aos dados

O acesso às tabelas é feito pelos repositories do pacote `repository`.

**Saldo.** `TransactionRepository.calculateBalanceByUserId` calcula o saldo do usuário numa única consulta:

- Transações `INCOME` somam o `amount`.
- Transações `EXPENSE` subtraem o `amount`.
- Sem transações, o saldo é `0`: a soma usa `COALESCE(..., 0)` e nunca devolve `null`.

**Resumos.** Quatro consultas do `TransactionRepository` alimentam o `SummaryService`:

| Consulta                             | Agrupa por             | Soma                                                         |
| ------------------------------------ | ---------------------- | ------------------------------------------------------------ |
| `sumByCategoryByUserId`              | Categoria              | O `amount` das transações da categoria no período.           |
| `sumByMonthByUserId`                 | Ano e mês da `date`    | Receitas e despesas do mês, em duas somas separadas.         |
| `sumByDayByUserId`                   | `date`                 | Receitas e despesas do dia, em duas somas separadas.         |
| `calculateBalanceBeforeDateByUserId` | Não agrupa             | Receitas menos despesas de todo o histórico antes de uma data. |

- **Período:** é filtrado por intervalo de `date`, nunca por `YEAR()` ou `MONTH()` no `WHERE`, para permitir o uso do índice `(user_id, date)`. No resumo por mês, as duas funções aparecem só no `SELECT`, no `GROUP BY` e no `ORDER BY`.
- **Dias e meses vazios:** o `GROUP BY` não cria linhas para eles. Quem preenche com zeros é o `SummaryService`, que também acumula o saldo dia a dia.
- **Saldo anterior:** usa `date` estritamente menor que o início do período, porque o primeiro dia já está em `sumByDayByUserId` e contaria duas vezes. Nessa consulta, o `COALESCE` é indispensável: sem `GROUP BY`, ela sempre devolve uma linha, e sem transações anteriores o `SUM` seria `null`.
- **Duas consultas no resumo por dia:** o saldo anterior e as somas por dia são lidos em consultas separadas, sem `REPEATABLE READ`. No nível padrão do PostgreSQL, o `READ COMMITTED`, cada consulta vê os dados do momento em que ela começa, mesmo dentro da mesma transação do banco. Uma gravação entre as duas pode causar uma diferença momentânea no saldo, corrigida na leitura seguinte. É uma limitação aceita no MVP.

**Isolamento.** Em `CategoryRepository` e `TransactionRepository`, todo método de leitura recebe o id do usuário autenticado e filtra por `user_id`. Não existem métodos sem esse filtro, como `findById` ou `findAll`. `save` e `delete` só recebem entities carregadas por uma consulta filtrada ou criadas com o usuário autenticado como dono. Além de `save` e `delete`, o único método sem `UserId` é o `CategoryRepository.flush()`, que não lê dados. Ele serve às reservas da renomeação e da exclusão de categoria, descritas abaixo.

**Criação e renomeação de categoria.** A checagem prévia (`existsByUserIdAndNameAndType`) não basta sozinha: duas requisições simultâneas podem passar por ela antes que qualquer uma grave. A reserva é o `UNIQUE (user_id, name, type)`, e o `CategoryService` precisa receber o erro dentro do próprio método:

- **Criação:** com ids `IDENTITY`, o `INSERT` roda já no `save`, porque o banco precisa gerar o id. Por isso o `save` fica num `try`, e o `UNIQUE` dispara ali.
- **Renomeação:** o `UPDATE` sai por dirty checking, que normalmente só iria ao banco no commit. O `CategoryService.rename` chama `CategoryRepository.flush()` dentro de um `try`, para que o `UPDATE`, e o `UNIQUE`, rodem dentro do método.
- Nos dois casos, a `DataIntegrityViolationException` é convertida em `DuplicateCategoryException`, a mesma exceção da checagem prévia.

**Exclusão de categoria.** O `CategoryService.delete` tem três passos:

1. **Checagem prévia:** `TransactionRepository.existsByUserIdAndCategoryId` verifica se a categoria tem transações. Se tiver, lança `CategoryInUseException` sem tentar o `DELETE`.
2. **Flush:** depois do `delete`, o `CategoryService` chama `CategoryRepository.flush()`. Sem ele, o `DELETE` só iria ao banco no commit, fora do método, e o erro não poderia ser tratado ali.
3. **Reserva:** se outra transação for criada na categoria entre a checagem e o `DELETE`, o `ON DELETE RESTRICT` em `transactions.category_id` recusa a exclusão. O `CategoryService` captura a `DataIntegrityViolationException` e lança `CategoryInUseException`, a mesma exceção da checagem prévia.
