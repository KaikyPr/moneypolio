# CLAUDE.md

Instruções para agentes de IA que trabalham neste repositório. Leia tudo antes de começar qualquer tarefa.

Idioma: escreva explicações e documentação em português. Nomes de código, comandos e mensagens de commit ficam em inglês.

## 1. Visão geral

**Moneypólio** é uma API REST de controle financeiro pessoal: receitas, despesas, categorias e saldo.

O nome tem duas grafias:

- **Nome de exibição:** `Moneypólio` (com acento), usado em textos e documentação.
- **Nomes técnicos:** `moneypolio` (sem acento), usado em identificadores:
  - Repositório: `moneypolio`
  - Pacote base: `com.kaikypr.moneypolio`
  - Banco de dados: `moneypolio`
  - Usuário do banco: `moneypolio_app`

É um projeto de portfólio de um estudante de Sistemas de Informação que está aprendendo backend. Por isso:

- Explique as decisões técnicas: o que foi feito e por quê.
- Trabalhe em passos pequenos e revisáveis.
- Nunca gere grandes quantidades de código sem que isso tenha sido pedido.

## 2. Estado atual

O esqueleto do projeto Spring Boot foi criado (Fase 3, primeira tarefa):

- Projeto Maven com Maven Wrapper, Java 25 e Spring Boot 4.2.x.
- Pacote base `com.kaikypr.moneypolio`, com apenas a classe `MoneypolioApplication`.
- Dependências: Spring Web, Spring Data JPA, Validation, PostgreSQL Driver e Flyway. Segurança fica para a Fase 5.
- Conexão com o banco `moneypolio` configurada por variáveis de ambiente, lidas do arquivo `.env` (modelo em `.env.example`).

Existe a migration V1 (`V1__create_initial_schema.sql`), que cria as tabelas `users`, `categories` e `transactions` conforme o [docs/database.md](docs/database.md). As entities JPA `User`, `Category` e `Transaction` e o enum `TransactionType` estão no pacote `entity`, com testes de persistência (`@DataJpaTest`). Os repositories `UserRepository`, `CategoryRepository` e `TransactionRepository` estão no pacote `repository`, com testes (`@DataJpaTest`) e um teste de contrato, o `UserScopedRepositoryContractTest`. Ainda não existem services, DTOs, controllers nem endpoints; eles são as próximas tarefas da Fase 3. A próxima migration continua sendo a V2.

Não crie esses arquivos sem uma tarefa explícita pedindo isso.

## 3. Comandos

Pré-requisitos: JDK 25, PostgreSQL 18 rodando e um arquivo `.env` na raiz, criado a partir do `.env.example`.

| Ação | Git Bash | PowerShell |
|---|---|---|
| Ver as versões do Maven e do Java | `./mvnw -v` | `.\mvnw -v` |
| Rodar a aplicação | `./mvnw spring-boot:run` | `.\mvnw spring-boot:run` |
| Rodar os testes | `./mvnw test` | `.\mvnw test` |
| Rodar um único teste | `./mvnw test -Dtest=UserPersistenceTest` | `.\mvnw test -Dtest=UserPersistenceTest` |
| Gerar o build | `./mvnw clean package` | `.\mvnw clean package` |

Até a Fase 6, os testes precisam do PostgreSQL ligado.

Sempre use o Maven Wrapper, nunca um `mvn` instalado no sistema.

## 4. Stack

- Java 25 (LTS)
- Spring Boot 4.2.x
- Maven, sempre via Maven Wrapper (`./mvnw`)
- PostgreSQL 18
- Flyway para migrations
- JUnit 5 e Mockito para testes

Não adicione dependências que não tenham sido aprovadas pelo desenvolvedor.

## 5. Arquitetura

Arquitetura em camadas, com os pacotes:

| Pacote       | Responsabilidade                                      |
|--------------|-------------------------------------------------------|
| `controller` | Recebe requisições HTTP e devolve respostas           |
| `service`    | Regras de negócio                                     |
| `repository` | Acesso ao banco de dados                              |
| `entity`     | Entidades JPA mapeadas para tabelas                   |
| `dto`        | Objetos de entrada e saída da API                     |
| `exception`  | Exceções da aplicação e tratamento global de erros    |
| `security`   | Autenticação e autorização                            |
| `config`     | Configurações do Spring                               |

Regras:

- Controller não contém regra de negócio nem acessa o banco.
- Entities nunca são devolvidas diretamente pela API; use DTOs.
- Valores monetários usam `BigDecimal` (Java) e `NUMERIC(12,2)` (banco), nunca `double`.
- Uma migration já aplicada nunca é editada. Toda mudança no schema é feita numa nova migration, com o próximo número livre, reservado pelo Arquiteto na tarefa.
- Toda consulta a dados financeiros filtra pelo usuário autenticado. O id do usuário vem do token, nunca do corpo da requisição.
- O modelo de dados está em [docs/database.md](docs/database.md) e deve ser seguido.

### Convenções das entities

- Anotações nos campos; campos `private`; nem a classe nem os campos são `final`.
- Construtor sem argumentos `protected` + construtor público com os campos obrigatórios.
- Sem setter para `id`, `createdAt` e o usuário dono do registro.
- Relacionamentos só com `@ManyToOne(fetch = LAZY)`; sem `@OneToMany` no MVP.
- Enums com `@Enumerated(EnumType.STRING)`. Datas e horas com fuso em `Instant`; datas sem hora em `LocalDate`.
- Sem `equals`, `hashCode`, `toString` nem Lombok. Bean Validation fica nos DTOs, não nas entities.
- `@Column` espelha o SQL (`nullable`, `length`, `precision`). O `validate` não confere esses atributos, então a revisão confere.

### Convenções dos repositories

- Repositories estendem `org.springframework.data.repository.Repository<T, Long>` e declaram só os métodos usados. Nunca `JpaRepository`, `CrudRepository` ou `ListCrudRepository`.
- Em `CategoryRepository` e `TransactionRepository`, todo método de leitura tem `UserId` no nome e recebe o id do usuário autenticado.
- `save` e `delete` só recebem entities carregadas por consulta filtrada ou criadas com o usuário autenticado como dono.
- Listagens têm ordenação explícita e determinística.
- Somas e agregações usam `COALESCE`, para nunca devolver `null`.
- O `UserScopedRepositoryContractTest` garante as duas primeiras regras.

## 6. Roadmap

- **Fase 3:** CRUD básico
- **Fase 4:** regras de negócio
- **Fase 5:** segurança com Spring Security e JWT
- **Fase 6:** testes e documentação

Não antecipe fases: implemente apenas o que pertence à fase da tarefa atual.

## 7. Regras de Git

Branches:

- `main`: estável e protegida
- `develop`: integração
- `feature/*`, `fix/*`, `chore/*`: toda branch nasce da `develop`

Cada tarefa é feita num worktree próprio (um workspace do Orca), criado a partir de `origin/develop`. Não use `git switch` na pasta principal para começar uma tarefa.

Commits seguem Conventional Commits, em inglês:

- `feat`, `fix`, `refactor`, `test`, `docs`, `chore`
- Exemplo: `feat: add endpoint to create expense`

Agentes **nunca** fazem push, merge, rebase, `reset --hard` ou force push sem aprovação explícita do desenvolvedor.

Agentes nunca fazem commit diretamente na main ou na develop; trabalham sempre na branch da tarefa.

## 8. Segurança

- Nunca leia, exiba ou altere o arquivo `.env`.
- Nunca escreva senhas, tokens ou chaves no código; use variáveis de ambiente.
- Nunca rode comandos destrutivos sem aprovação.

## 9. Relatório ao final de cada tarefa

Ao terminar uma tarefa, entregue um relatório com estas seções:

1. **Objetivo:** o que a tarefa pedia.
2. **Arquivos criados ou modificados:** lista com os caminhos.
3. **O que foi feito:** resumo das mudanças.
4. **Testes realizados:** o que foi testado e o resultado (ou por que não houve testes).
5. **Problemas encontrados:** erros, dúvidas ou bloqueios.
6. **Decisões técnicas:** escolhas feitas e o motivo de cada uma.
7. **Próximos passos:** o que faz sentido fazer em seguida.
